# Erweiterung der REST-API — Plan

Stand: 2026-08-19. Geprüft gegen JVerein **4.2.2** (installiert), Jameica-webadmin 2.11.0-nightly,
H2 1.4.x, gegen eine reale Vereinsdatenbank mit 3.930 Buchungen.

Ziel: Buchungs-CRUD, Jahresabschluss, Wirtschaftsplanung, Anlagen/Anlagenverzeichnis —
bedienbar durch einen KI-Agenten und robust gegen Änderungen im JVerein-Code.

---

## 0. Entwicklungsumgebung — Regel

**Entwicklung läuft niemals gegen die produktive Instanz oder Datenbank.**

| | Produktion | Entwicklung |
|---|---|---|
| Container | der produktive | ein zweiter, eigener |
| Daten | das Arbeitsverzeichnis | eine Kopie davon (hier 609 MB) |
| REST | der produktive Port | ein eigener Port |
| Modus | GUI über VNC | Jameica **Server-Mode** (`-d -n`), ohne X11 |

Die konkreten Namen, Pfade und Adressen stehen bewusst nicht hier, sondern in den
internen Notizen — dieses Repository ist öffentlich.

Start der Dev-Instanz:

```bash
JAMEICA_PASSWORD=...   # Masterpasswort, nicht ins Repository

docker run -d --name "$DEV_CONTAINER" -p "$DEV_PORT":8081 \
  -e JAMEICA_PASSWORD="$JAMEICA_PASSWORD" \
  -v "$DEV_DATEN":/home/jverein/.jameica \
  --restart no --entrypoint /bin/bash "$IMAGE" -c "
    chown -R jverein:jverein /home/jverein/.jameica
    rm -f /home/jverein/.jameica/jameica.lock
    su - jverein -c 'cd /opt/jameica && ./jameica.sh -d -n -f /home/jverein/.jameica -p "$JAMEICA_PASSWORD"'"
```

Server-Mode ist dem GUI-Start vorzuziehen: ohne ihn startet Jameica über `start.sh`
vor Xvnc und stirbt mit `SWTError: No more handles [gtk_init_check() failed]`.

**Die Kopie enthält bewusst keine Bankzugangsdaten** — `hibiscus/`, die HBCI-Wallets
und die Backup-Zips sind ausgenommen. Eine Dev-Instanz, die SEPA-Lastschriften
einreichen könnte, wäre gefährlicher als das Problem, das die Trennung löst.

Sie enthält allerdings **echte Mitgliederdaten**, unanonymisiert. Für einen dauerhaften
Betrieb wäre das zu klären.

Aufräumen: Container entfernen und das Kopie-Verzeichnis löschen.


## 1. Was die Plattform vorgibt

Diese Punkte sind aus Bytecode und Laufzeit verifiziert, nicht angenommen. Sie
bestimmen das Design stärker als jede Architekturpräferenz.

**Kein HTTP-Verb-Dispatch.** `RestServiceImpl` ruft `request.getMethod()` nie auf.
`@Path` hat nur `value()`. Verben müssen in den Pfad. Folge: `GET /jverein/mitglied/create`
**schreibt** — und HTTP-Clients wiederholen GETs automatisch, weil GET als idempotent gilt.

**Routing ohne definierte Reihenfolge.** Die Regexes werden über eine Map-`keySet()`
iteriert, erster Treffer gewinnt. Zwei überlappende `@Path`-Ausdrücke routen
nichtdeterministisch.

**Alle Fehler sind HTTP 500 mit HTML.** Es gibt genau einen Fehlerpfad:
`sendError(500, msg)`. 404, 409 und 422 sind ununterscheidbar. Dass `MitgliedBean`
teilweise `{"error": …}` mit HTTP 200 zurückgibt, ist deshalb keine Schlamperei,
sondern die einzige Möglichkeit, strukturiert zu antworten.

**Content-Type nur für JSON-Typen.** `application/json` wird ausschließlich für
`JSONObject`/`JSONArray` gesetzt, sonst greift `Object.toString()`.

**Eine JDBC-Connection pro JVM — das ist der schwerwiegendste Befund.**
`DBServiceImpl.getConnection()` cacht nach `getClientIdentifier()`; lokal ist das eine
Konstante. GUI-Thread und alle Jetty-Worker teilen sich **eine** Verbindung mit
`autoCommit=false`. `DBTransaction` ist ein statisches, nicht-reentrantes Singleton:
ein zweites `starten()` loggt nur und kehrt zurück, das erste `commit()` schreibt dann
die halbfertige Arbeit des anderen mit. Die Transaktionsregistry hat zusätzlich eine
TTL von 5 Minuten, absolut ab `begin()`.

> Konsequenz: **Transaktionale Isolation zwischen REST und Desktop-GUI existiert nicht.**
> Keine Architekturvariante ändert das. Wer atomare Aggregat-Operationen verspricht,
> während die GUI im VNC läuft, verspricht etwas, das die Plattform nicht hergibt.

**ID-Vergabe per `SELECT MAX(id)`**, nicht `getGeneratedKeys()`. Zwei parallele Inserts
können dieselbe ID lesen.

---

## 2. Architekturentscheidung

Vier Analysen mit gegensätzlichem Auftrag sind unabhängig beim selben Ergebnis gelandet:

**Lesen per SQL, Schreiben über die Fachobjekte.**

### Lesen: `JVereinDBService.execute()`

Das ist öffentliche JVerein-API, läuft über dieselbe Connection und ist damit
transaktional korrekt eingebettet. Gründe:

- Der heutige Weg (`createList` + `JsonUtil`) erzeugt bei 3.930 Buchungen rund
  **16.000 Einzelqueries**. `JsonUtil` reflektiert über alle Getter; `getJahresabschluss()`
  macht pro Zeile ein eigenes SELECT, `getKonto()`/`getSaldo()` ebenso.
- `JsonUtil` liefert **alles als String**, auch Beträge — für Summen-Invarianten untauglich.
- Ein Feld-Rename in JVerein ändert die JSON-Antwort **still**. Beim 4.x-Sprung
  verschwanden so 12 `ktoi*`-Felder ohne einen einzigen Compilerfehler.
- Es gibt **keinen Index auf `BUCHUNG.DATUM`**. Jede Datumsfilterung ist ein Full Scan.

Deshalb: explizite Projektionen, **eigene** JSON-Feldnamen, ein Roundtrip.

### Schreiben: `BuchungImpl.store()`

`insertCheck()`/`deleteCheck()` enthalten 21 fachliche Regeln, die es nur in Java gibt —
darunter steuerrelevante wie „Keine manuelle Buchung auf Steuerbuchungsart" und
„Umsatzsteuer statt Vorsteuer gewählt". Eine Zweitimplementierung in SQL würde bei
jedem JVerein-Update auseinanderlaufen, ohne dass etwas bricht.

Statt eines selbstgebauten `allowClosedYear` ist `updateForced()`/`deleteForced()` zu
verwenden — der von JVerein vorgesehene Escape-Hatch.

### Verworfen: Invarianten per DB-Constraint

Experimentell gegen die Produktionskopie geprüft:

| Versuch | Ergebnis |
|---|---|
| `CHECK` mit Subquery auf Splitsumme | H2 wertet **nur die geänderte Zeile** aus. Typ-3-Betrag ändern oder löschen wird **akzeptiert** — falsche Sicherheit |
| Trigger auf Splitgruppe | funktioniert, **legt aber JVereins eigenen Split-Dialog lahm**, weil `SplitbuchungsContainer` zeilenweise schreibt |
| `DEFERRABLE` Constraints | von H2 1.4.199 nicht unterstützt |
| exakte Geldgleichheit | unmöglich, `BETRAG` ist `DOUBLE` (reale Drift: 2·10⁻¹² auf 15.000 €) |

Die Datenbank hat **0 CHECK-Constraints auf 592 Spalten**. Erzwingbar sind nur
zeilenlokale Bedingungen (`splittyp ∈ {1,2,3}`, `splittyp=1 ⇒ splitid=id`) — und die
sind nicht das Problem.

### Leitsatz: Befund statt Vorbedingung

**Invarianten, die die GUI verletzen kann, dürfen keine Vorbedingung sein.**
Eine API, die 422 wirft, weil ein Geldtransit unpaarig ist, sperrt genau Buchung 6373
aus — die, die repariert werden muss. Solche Regeln gehören in Prüf-Endpunkte
(read-only Report), nicht in Schreib-Wächter.

Belege aus dem Bestand, die das erzwingen:

- Geldtransit hat **keinen Verknüpfungsschlüssel**. 686 Buchungen der Buchungsart 13720,
  keine einzige verknüpft. `DEPENDENCYID` ist ausschließlich NULL oder −1 und
  anderweitig belegt. Die Paarigkeit existiert nur als Absicht.
- **4 von 16 Abrechnungsläufen** sind unausgeglichen (Lauf 5: +5.096,00 · Lauf 14: +273,00
  ohne jede Gegenbuchung · Lauf 51: −37,00 · Lauf 55: +72,00).
- **198 Vorzeichenverstöße** (166 Einnahmearten mit negativem, 32 Ausgabearten mit
  positivem Betrag).
- `BUCHUNG.ABSCHLUSS` sieht aus wie die Abschluss-Sperre, ist aber nur in 8 von 3.930
  Zeilen gesetzt. Die echte Sperre ist ein Datums-Range-Lookup in
  `BuchungImpl.getJahresabschluss()`.

### Nicht nachbauen

`AfaUtil` hat einen Konstruktor, der die gesamte Arbeit tut, alles andere ist `private`,
liegt im GUI-Package und koppelt an `ProgressMonitor`/SWT. Es gibt **keine
wiederverwendbare API für die Abschreibungsberechnung** — für niemanden. Anlagen-Endpunkte
dürfen den Jahresabschluss nur **anstoßen**. Dasselbe gilt für die Beitragsberechnung
(`AbrechnungSEPA`, Altersstaffeln, Familienbeiträge).

---

## 3. Stufenplan

### Stufe 0 — Absicherung ✔ erledigt

Voraussetzung für alles Weitere, weil Fachregeln, die erst in Beans verwoben sind,
nur noch mit laufender Instanz testbar wären.

- `src/de/jost_net/JVerein/rest/regeln/` — `Cent`, `SplitRegel`, `Abschlusssperre`,
  `TransitRegel`. **Ohne jeden JVerein-/Jameica-Import.**
- `test/` — 25 JUnit-5-Tests gegen echte Datensätze, Laufzeit 35 ms
- Ant-Targets `test-init` / `test-compile` / `test`; `lib.test` und `bin.test` waren
  in `.gitignore` bereits vorgesehen
- `.github/workflows/test.yml` — Job `unit` plus `compile-matrix` gegen
  4.1.5 / 4.2.3 / 4.3.0-nightly (letzteres `continue-on-error`, täglicher Cron).
  Die Matrix lädt fertige Release-Zips statt Quellbau.

Nebenbei behoben: `zusatzfelderList` gab eine `HashMap` zurück (kein JSON),
beide Release-Workflows referenzierten falsche Step-IDs und einen falschen
Artefaktpfad, `SystemBean.restart()` rief `System.exit(0)` mit unerreichbarem
`Application.shutDown()` dahinter, `plugin.xml` sagte Kompatibilität ab
JVerein 3.1.0 zu, während gegen 4.1.5 gebaut und auf 4.2.2 ausgeliefert wird.

### Stufe 1 — Fundament (erledigt)

76 Tests, alle ohne Jameica lauffähig, Laufzeit unter 100 ms.

**Envelope und Eingabeprüfung** (`rest/api/`)

- `Fehlercode` — acht stabile Codes, jeder mit der Angabe, ob eine Wiederholung
  Aussicht auf Erfolg hat. Ohne diese Angabe muss ein automatisierter Aufrufer bei
  jedem Fehler wiederholen, und genau das erzeugt Doppelbuchungen.
- `Antwort` — der Envelope, **ohne Abhängigkeit auf org.json**, damit er ohne
  Plugin-Jars testbar bleibt. Die Feldreihenfolge der Map ist stabil, die des
  ausgelieferten JSON **nicht**: `org.json.JSONObject` hält seine Einträge in einer
  HashMap. Felder sind am Namen zu erkennen, nicht an der Position.
- `Parameter` — typisierte Query-Parameter über eine Nachschlagefunktion statt über
  `HttpServletRequest`, dadurch ohne Servlet-Umgebung prüfbar. Datum als
  `yyyy-MM-dd` oder `dd.MM.yyyy`, Beträge deutsch wie englisch. Ein angegebener,
  aber unverständlicher Wert ist ein Fehler und wird nie ersetzt —
  `ohneBeleg=vielleicht` als `false` zu lesen liefert eine plausible falsche Antwort.
- `Schluesselkatalog` — liest die Schlüsselverzeichnisse von JVerein per Reflexion.
  Begründung unten.

**Abfragen** (`rest/sql/`) — rein, erzeugen SQL und Bind-Parameter, führen nichts aus.

- `BuchungAbfrage` — die Suche. Limit auf 500 gedeckelt.
- `StammdatenAbfrage` — Konten, Buchungsarten, Buchungsklassen, Projekte.
- `Schemapruefung` — die Probe. Der Vertrag ist die Spaltenliste, nicht die
  Versionsnummer: welche `VERSION`-Nummer zu welcher JVerein-Version gehört, ist
  nirgends zugesichert, eine geratene Untergrenze würde funktionierende
  Installationen aussperren. Zwei Tests halten Spaltenliste und Abfragen zusammen —
  eine in den Abfragen benutzte, aber nicht deklarierte Spalte fällt auf, und eine
  deklarierte, die keine Abfrage benutzt, ebenso.

**Endpunkte** (`rest/v1/`)

| Pfad | Zweck |
|---|---|
| `buchung/suche` | gefiltert, seitenweise |
| `buchung/suche/erklaerung` | zeigt das SQL, ohne es auszuführen |
| `stammdaten` | alles in einem Aufruf, 51 KB in 0,19 s |
| `stammdaten/{konten,buchungsarten,buchungsklassen,projekte}` | einzeln |
| `stammdaten/schluessel` | Bedeutung der numerischen Schlüssel |
| `system/info` | Versionen und Schemazustand |
| `system/schema`, `system/schema/neu` | Probe, gemerkt bzw. erneut |
| `system/index/anlegen` | legt den Suchindex an |

Gegen die Dev-Instanz gemessen (Kopie mit 3.922 Buchungen):

| Aufruf | Ergebnis |
|---|---|
| `buchung/suche?von=…&bis=…&ohneBeleg=true&limit=5` | 4,4 KB in 0,09–0,12 s, 928 Treffer |
| `stammdaten` (Bündel) | 51 KB in 0,19 s |
| Alt-Endpunkt `buchung/list` | 2.108.680 Bytes in 5,18 s |

**Startup-Probe.** Läuft über einen Zuhörer auf `SystemMessage.SYSTEM_STARTED`, nicht
in `Plugin.init()`: dort gibt es die Service-Factory noch nicht, JVerein baut sich
deshalb im eigenen `init()` eine eigene Instanz des DB-Service und stoppt sie wieder.
Das nachzumachen hieße, an der einen geteilten Connection zu rütteln, bevor sie jemand
braucht. Einschränkung: Jameica verschickt diese Nachricht nur im Serverbetrieb, nicht
in der Oberfläche — verkraftbar, weil die Probe spätestens beim ersten v1-Zugriff läuft.
Im Log der Dev-Instanz: `jverein.rest: Schema geprueft, Version 507 - keine Befunde`.

**Index.** `IX_JVREST_BUCHUNG_DATUM_KONTO` auf `BUCHUNG(DATUM, KONTO)`. JVerein legt
auf `DATUM` keinen an, obwohl die Suche danach filtert und sortiert — bestätigt: elf
Indizes auf `BUCHUNG`, keiner auf `DATUM`. Bewusst **kein Automatismus beim Start**,
sondern ein eigener Aufruf: es ist eine Schemaänderung an der Datenbank des Vereins.
Sie ist harmlos und umkehrbar — eigener Namensraum `IX_JVREST_`, jederzeit löschbar —
aber sie ungefragt beim Hochfahren durchzuführen ist etwas anderes, als sie anzubieten.

#### Beim Umsetzen aufgefallen

**Die Schlüsselklassen von JVerein ändern sich binärinkompatibel.**
`ArtBuchungsart.getArray()` liefert in 4.2.2 eine `ArrayList`, in der aktuellen Quelle
ein Array. Gegen die eine übersetzt und mit der anderen betrieben ergibt das einen
`NoSuchMethodError` — zur Laufzeit, beim ersten Aufruf des Endpunkts, ohne dass beim
Übersetzen irgendetwas auffällt. Genau so ist es hier passiert: gegen den Quell-Checkout
gebaut, gegen die installierte 4.2.2 ausgeliefert, Endpunkt mit HTTP 500 gestorben.

Konsequenz: `Schluesselkatalog` stützt sich nur auf das, was über alle betrachteten
Versionen gleich ist — die `public static final int`-Konstanten und
`static String get(int)`. Auch einzelne Konstanten werden *gelesen* statt benutzt,
denn `static final int` wird beim Übersetzen in den Aufrufer kopiert; änderte JVerein
den Wert, bliebe das hier unbemerkt. Sieben Tests gegen Nachbauten beider Formen.

Daraus folgt für den Betrieb: **gegen die Version übersetzen, die installiert ist.**
Die CI-Matrix (4.1.5 / 4.2.3 / nightly) fängt genau diesen Fall — sie hätte den
Bruch beim Übersetzen gegen 4.1.5 gezeigt.

**Zwei Fehler, die erst die Tests zutage gefördert haben:**

- `LocalDate.of` wirft bei `32.01.2026` eine `DateTimeException`, nicht die abgefangene
  `DateTimeParseException`. Der Fehler wäre als HTTP 500 beim Aufrufer gelandet.
- `Json` stand im Testpfad, obwohl sie die einzige Klasse mit org.json-Bindung ist —
  genau deswegen ist sie abgetrennt. Ant-Ausschlussmuster gelten je `srcdir`-Eintrag,
  nicht ab Projektwurzel.

### Ursprüngliche Planung Stufe 1 (~2 PT)

**`/jverein/v1/` für alles Neue.** Kostet beim Schreiben eines Regex null und ist
später nicht nachrüstbar — bestehende Pfade lassen sich nicht rückwirkend versionieren.

**Einheitlicher Fehler-Envelope.** Weil die Plattform bei jeder Exception hart
`sendError(500)` macht, ist der einzige Weg zu strukturierten Fehlern: **nicht werfen**,
sondern HTTP 200 mit

```json
{ "ok": false, "code": "ABSCHLUSS_GESPERRT", "message": "...", "details": { } }
```

Heute existieren vier verschiedene Antwortformen in fünf Beans. Für einen Agenten sind
das vier Fallunterscheidungen, die er raten muss.

**Suche per SQL** — `von`, `bis`, `konto`, `buchungsart`, `betrag`, `zweck~`,
`ohneBeleg`, `limit`/`offset`. Dazu ein Index außerhalb des JVerein-Namensraums:

```sql
CREATE INDEX IF NOT EXISTS IX_JVREST_BUCHUNG_DATUM_KONTO ON BUCHUNG(DATUM, KONTO);
```

**Discovery-Endpunkte** für Buchungsarten, Buchungsklassen, Konten, Projekte. Ohne sie
muss ein Agent IDs raten oder hartkodieren.

**Startup-Probe.** `SELECT VERSION FROM VERSION` (Ist: 507) gegen eine erwartete Spanne,
plus Existenzprüfung aller in `addFilter`-Strings benutzten Spalten. Das ist der einzige
billige Detektor für stille Schema-Brüche — `Update0499` hat `mitgliedskonto` zu
`sollbuchung` umbenannt, ein solcher Bruch fällt sonst erst im Betrieb auf.

### Stufe 2 — Schreiben (erledigt)

| Pfad | Zweck |
|---|---|
| `buchung/anlegen` | einzelne Buchung |
| `buchung/{id}/aendern` | nur angegebene Felder |
| `buchung/{id}/loeschen` | entfernt auch die Belege aus dem Archiv |
| `buchung/{id}/split` | vollständiger Soll-Zustand der Gruppe |
| `buchung/transfer` | beide Seiten einer Umbuchung |

Alle nehmen Query-Parameter **oder** einen JSON-Körper (der Körper hat Vorrang),
alle kennen `dryRun=true` und `clientRef`.

**Schreib-Lock.** `DBTransaction` ist ein statischer Singleton mit *einem* Feld und
ohne jeden Thread-Schutz. Läuft schon eine Transaktion, meldet `starten()` nur
„läuft bereits" und kehrt zurück — das eigene `commit()` macht dann die fremde,
womöglich halbfertige Transaktion dauerhaft. Jetty bedient nebenläufig, das ist
kein theoretischer Fall. Dazu vergibt JVerein IDs per `SELECT MAX(id)`.

Deshalb eine faire prozessweite Sperre um jeden Schreibvorgang, mit 5 s Wartezeit,
danach `SCHREIBZUGRIFF_BELEGT` (wiederholbar). Gemessen: acht gleichzeitige
`anlegen`-Aufrufe ergaben acht Buchungen mit acht verschiedenen IDs.

**Was die Sperre nicht kann:** die Oberfläche von JVerein kennt sie nicht. Als
Milderung prüft jeder Schreibvorgang vorher per Reflexion auf `DBTransaction`, ob
bereits eine fremde Transaktion läuft, und lehnt dann ab. Der Blick ist lesend und
abgesichert; ist er nicht möglich, gilt wieder nur die eigene Sperre. Gegen die
installierte 4.2.2 funktioniert er — im Log steht kein einziges
„nicht feststellbar".

**Aggregate als Ganzes.** `SplitPlan` bildet die Differenz zwischen Ist und Soll.
Teil hinzufügen, ändern und entfernen sind damit derselbe Aufruf; es gibt keinen
Zwischenzustand, in dem die Summenbedingung verletzt ist. Die Gegenbuchung gibt der
Aufrufer nie an — sie wird abgeleitet wie in `SplitbuchungsContainer`. Eine leere
Teileliste löst die Gruppe auf. Buchungen einer Gruppe sind über `aendern` und
`loeschen` gesperrt, mit Verweis auf den Split-Endpunkt.

Die zwei Befundlisten sind der Kern: `befundeSoll` verhindert das Schreiben,
`befundeIst` nicht. Eine kaputte Gruppe wie 8516/8906 — Teil mit `splitid`, aber
ohne Gegenbuchung — bleibt damit reparierbar und wird beim Reparieren geheilt,
statt ausgesperrt zu werden.

**Transfer.** Eine Angabe, zwei Buchungen, ein Schreibvorgang. Die Richtung steckt
in `vonKonto`/`nachKonto`, nicht im Vorzeichen; ein negativer Betrag wird abgelehnt,
weil es sonst zwei Schreibweisen für dieselbe Umbuchung gäbe. Grund für den eigenen
Endpunkt: die beiden Seiten sind im Schema durch nichts verbunden. Wer sie einzeln
anlegt und beim zweiten Aufruf abbricht, hinterlässt genau das, was als Buchung 6373
in den Echtdaten liegt und den Geldtransit-Saldo 2025 auf −73,00 hält.

**Idempotenz.** `clientRef` vom Aufrufer, nicht aus dem Inhalt gehasht — 222
Buchungen teilen sich Konto, Datum, Betrag und Zweck. Gemerkt werden nur Erfolge und
erst nach dem Commit: davor gemerkt bekäme eine Wiederholung eine Erfolgsmeldung für
etwas, das nie geschrieben wurde. Nur im Arbeitsspeicher, 24 h, höchstens 1000
Einträge.

#### Gegen die Dev-Instanz durchgespielt

| Fall | Ergebnis |
|---|---|
| `dryRun` beim Anlegen | nichts geschrieben |
| Pflichtfelder fehlen | `PFLICHTFELD_FEHLT`, drei einzelne Befunde |
| Wiederholung mit gleichem `clientRef` | dieselbe Antwort, `wiederholung:true`, 1 Buchung |
| Splitgruppe anlegen | Typ 1/2/3 mit korrekter Summe |
| Gruppe umbauen | ein Aufruf: AENDERN + ANLEGEN + LOESCHEN |
| Teil einzeln ändern | `FACHLICH_ABGELEHNT` mit Verweis auf `/split` |
| Gruppe auflösen | `splitid` und `splittyp` wieder leer |
| Buchung in abgeschlossenes Jahr | `FACHLICH_ABGELEHNT`, nichts geschrieben |
| Split mit Teil in abgeschlossenem Jahr | Rollback, keine halbe Gruppe |
| 8 gleichzeitige Schreibzugriffe | 8 Buchungen, 8 verschiedene IDs |

Danach alle Probedaten wieder gelöscht.

#### Bewusst nicht geschrieben

`abschluss`, `abrechnungslauf`, `sollbuchung`, `spendenbescheinigung`, `splitid` und
`splittyp` sind über `anlegen`/`aendern` nicht setzbar. Sie gehören Vorgängen, die
JVerein selbst führt; wer sie von außen setzen könnte, könnte einen Abrechnungslauf
zerlegen, ohne dass etwas fehlschlägt.

#### Verb-Wächter

Schreibende Endpunkte lehnen `GET`, `HEAD`, `OPTIONS` und `TRACE` ab, mit dem Code
`METHODE_NICHT_ERLAUBT`. Die Plattform wertet die Methode nicht aus, also tut es die
v1-Schicht selbst. Warum das nötig ist:

- Ein Vorschau- oder Sicherheitsdienst, der Links abklappert, bucht.
- Zwischenspeicher und Gegenstellen dürfen ein `GET` von sich aus wiederholen, weil
  es als unschädlich gilt. Aus einer Wiederholung wird eine zweite Buchung.
- Die vollständige Angabe steht in der URL und damit in jedem Zugriffsprotokoll.

Geprüft wird gegen die **unschädlichen** Methoden, nicht für eine Liste erlaubter:
die Regel lautet „auf einer unschädlichen Methode wird nicht geschrieben". Damit sind
`POST`, `PUT`, `PATCH` und `DELETE` gleichermaßen brauchbar, ohne dass jemand eine
Liste pflegen muss. Nicht feststellbare Methode gilt als erlaubt — ohne
Servlet-Umgebung soll die Prüfung nicht alles sperren.

Ein Probelauf (`dryRun=true`) darf per `GET` kommen: er schreibt nichts, und so
bleibt das Erkunden der Schnittstelle im Browser möglich.

Gemessen: alle fünf Endpunkte per GET abgelehnt, nichts geschrieben; dieselben
Aufrufe per POST, PATCH und DELETE gehen durch; lesende Endpunkte unverändert.

#### Korrektur: Textfelder leeren geht auch per Query-Parameter

Hier stand, das gehe nur über den JSON-Körper. Das war falsch. Der Servlet-Container
unterscheidet beides schon: `?zweck=` liefert eine leere Zeichenkette, ein fehlendes
`zweck` liefert `null`, und `Parameter.roh()` reicht das unverändert durch. Gegen die
Dev-Instanz nachgeprüft — `?zweck=` leert das Feld, `kommentar` blieb dabei stehen.
Zwei Tests halten das Verhalten jetzt fest.

### Prüf-Endpunkte (erledigt)

Read-only, keine Wächter. Drei Invarianten haben in der Datenbank keine
Entsprechung — ein Geldtransit verbindet seine beiden Seiten durch nichts, eine
Splitgruppe hält nur über `splitid` zusammen, ein Abrechnungslauf hat keine
Summenspalte. Verletzungen bleiben deshalb unsichtbar, in der Oberfläche wie in
der Datenbank.

```
GET /jverein/v1/pruefung                      alle drei
GET /jverein/v1/pruefung/geldtransit?jahr=    Salden je Jahr und Buchungsklasse
GET /jverein/v1/pruefung/splits               strukturell defekte Gruppen
GET /jverein/v1/pruefung/abrechnungslauf      Gegenbuchung vs. Einzelbuchungen
```

`ok` bezieht sich auf den Aufruf, nicht auf den Zustand der Daten — eine Prüfung,
die Fehler findet, ist ein gelungener Aufruf. Der Zustand steht in `sauber`.

**Gegen die Dev-Kopie gelaufen:**

| Prüfung | Ergebnis |
|---|---|
| Geldtransit | 2022–2024 und 2026 ausgeglichen, **2025 −73,00** im Geschäftlichen Bereich bei 41 Buchungen |
| Splitgruppen | 87 Gruppen, 0 defekt |
| Abrechnungsläufe | 14 mit Buchungen, **4 unausgeglichen**: 5 (+5.096,00), 14 (+273,00), 51 (−37,00), 55 (+72,00) |

Die Cent-Rundung ist hier nicht kosmetisch: die Jahre 2023 und 2024 zeigen roh
eine Binärdrift von 4,6·10⁻¹² und 1,6·10⁻¹². Exakt verglichen wären sie Befunde.

**Die Buchungsart des Geldtransits wird über den Namen gesucht**, nicht über eine
ID — die ID ist je Verein anders (hier 14). Das Muster ist über `muster`
überschreibbar, und welche Buchungsart getroffen wurde, steht in der Antwort.

**Beim Abrechnungslauf wird nur der Saldo bewertet, nicht die Zusammensetzung.**
Das ist der Unterschied zwischen einem brauchbaren und einem lästigen Prüfer: die
Echtdaten enthalten Läufe mit einer Gegenbuchung und 524 Einzelbuchungen, aber
auch zwei mit 47 bzw. 61 Buchungen ohne Sollbuchung — und die gehen auf. Wer die
Zusammensetzung zur Regel macht, meldet sie fälschlich. Sie erscheinen jetzt als
*Beobachtung* ohne Befund.

Lauf 59 ist nicht mehr auffällig; die Korrektur an Buchung 7888 hat gewirkt.

**Zur Aussagekraft der Null bei den Splits:** dass keine defekte Gruppe gemeldet
wird, wurde nicht einfach geglaubt. Unabhängiges SQL gegen eine ältere Kopie
findet dort zwei defekte Gruppen; auf der Dev-Kopie existieren die beteiligten
Buchungen nicht mehr. Zusätzlich eine Positivkontrolle: eine neu angelegte Gruppe
hebt die Zählung von 87 auf 88 und wird bewertet. Die *Erkennung* der Defektformen
selbst ist durch Unit-Tests abgedeckt, nicht durch einen Lauf gegen echte Daten —
dafür müsste man die Datenbank absichtlich beschädigen.

### Stufe 3 — restliche Entitäten (erledigt, lesend)

```
GET /jverein/v1/jahresabschluss        3 Abschlüsse, mit Buchungszahl im Zeitraum
GET /jverein/v1/wirtschaftsplan        2 Pläne, mit Postenzahl
GET /jverein/v1/wirtschaftsplan/{id}   Posten und Summe je Art
GET /jverein/v1/anlage                 17 Anlagen mit Afa-Feldern
```

**Warum lesend.** Einen Jahresabschluss anzulegen sperrt einen Zeitraum für alle
weiteren Buchungen und erzeugt in JVerein zugleich die Abschreibungsbuchungen. Die
AfA-Rechnung nachzubauen ist ausdrücklich ausgeschlossen — ein halb nachgebauter
Abschluss wäre schlimmer als keiner. Und eine Anlage ist kein eigener Datensatz,
sondern ein Konto mit AfA-Feldern; sie zu schreiben hieße dasselbe. Beides bleibt
der Oberfläche vorbehalten. Was hier fehlt, fehlt bewusst; ein Aufrufer soll es
aus der Dokumentation erfahren und nicht aus einem Fehlschlag.

**Anlagen sind keine eigene Tabelle** — gefiltert wird auf `KONTO.KONTOART` mit dem
Schlüssel aus `Kontoart.ANLAGE.getKey()`, nicht auf die 2. `getKey()` ist ein
Methodenaufruf und keine einkopierte Konstante; anders als bei den int-Konstanten
der Schlüsselklassen genügt das hier.

Gegen unabhängiges SQL abgeglichen: Wirtschaftsplan 1 ergibt Art 0 = 1.000,00 und
Art 1 = −520,00, Plan 2 ist ein leeres Budget. Die Zahl der Anlagen (17) und der
Jahresabschlüsse (3) stimmt.

**Der Vertrag der Schema-Probe ist mitgewachsen**: `ABRECHNUNGSLAUF`,
`WIRTSCHAFTSPLAN`, `WIRTSCHAFTSPLANITEM`, die AfA-Spalten von `KONTO` und die
übrigen Felder des Jahresabschlusses stehen jetzt darin. Die beiden Tests, die
Spaltenliste und Abfragen in beide Richtungen zusammenhalten, decken sie mit ab.


---

## 4. Offene Entscheidungen

- **`pom.xml`** ist eine Kopie von JVereins eigener POM (`io.github.openjverein:jverein:3.3.0`),
  führt weder jverein noch webadmin als Abhängigkeit und baut nichts. Löschen oder zu
  einer echten Plugin-POM machen?
- **`jameica.webadmin.version=master`** in `build.properties` ist ein unpinnter Branch
  als Build-Input. Solange das so ist, ist jeder rote Build mehrdeutig.
- ~~**Verb-Semantik.**~~ Erledigt in Stufe 2: schreibende v1-Endpunkte lehnen die
  unschädlichen Methoden ab. Die Altpfade (`mitglied/create`, `system/restart`,
  `system/backup`) schreiben weiterhin per GET — dort wäre es eine Änderung am
  bestehenden Vertrag und gehört gesondert entschieden.

---

## 5. Nicht tun

- Trigger oder CHECK-Constraints für Aggregate — getestet, brechen JVereins GUI oder
  erzeugen falsche Sicherheit
- Invarianten als Vorbedingung erzwingen — sperrt reparaturbedürftige Daten aus
- AfA oder Beitragsberechnung nachbauen
- `JsonUtil` für neue Endpunkte verwenden — für den Bestand bleibt es, für Neues
  explizite Writer
- Statische `SimpleDateFormat` — nicht thread-sicher, webadmin bedient nebenläufig
  (`BuchungBean` hat heute einen)
- Nach dem Upload per Doc-ID löschen — die Reihenfolge „erst anlegen, dann alte ID
  löschen" hat real den gerade angelegten Datensatz entfernt. Ursache ungeklärt;
  bis dahin: erst löschen, dann anlegen.
