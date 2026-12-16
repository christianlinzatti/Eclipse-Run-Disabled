# Eclipse-Run-Disabled

Eclipse-Plugin, das JUnit-5/6-Tests **trotz `@Disabled`** ausführt – auch `@QuarkusTest`-Klassen mit
Quarkus 3.22+ (getestet gegen den Quellcode von Quarkus **3.27.2 LTS** und dem aktuellen `main`).

Kontextmenü (Package Explorer, Editor, Outline):

```
Run As   > JUnit Test (inkl. @Disabled)
Debug As > JUnit Test (inkl. @Disabled)
```

Der normale Eintrag „JUnit Test“ bleibt unverändert: `@Disabled` wird dort weiterhin respektiert.

## Warum reicht `-Djunit.jupiter.conditions.deactivate=...` nicht mehr?

1. Für JUnit selbst funktioniert die Property weiterhin – das korrekte Muster ist aber
   `org.junit.*DisabledCondition` (ein Muster wie `org.junit*Disabled` passt nicht, weil es den ganzen
   Klassennamen `org.junit.jupiter.engine.extension.DisabledCondition` treffen muss).
2. Seit dem Umbau des Test-Classloadings (Quarkus 3.22) entscheidet Quarkus' `FacadeClassLoader`
   **vor** JUnit, ob eine Klasse ein `@QuarkusTest` ist. Ist die Klasse mit `@Disabled` annotiert, wird
   sie absichtlich **nicht** in den `QuarkusClassLoader` geladen („do not bother creating a quarkus app
   for it“). Führt JUnit sie wegen der Property trotzdem aus, scheitert `QuarkusTestExtension` mit:

   ```
   ... should have been loaded with a QuarkusClassLoader, but instead it was loaded with AppClassLoader.
   This is caused by the FacadeClassLoader not correct identified this class as a QuarkusTest
   ```

## Lösung

Das Plugin startet den Test-JVM mit einem kleinen Java-Agent (`-javaagent:…`, keine Abhängigkeiten),
der

1. `junit.jupiter.conditions.deactivate=org.junit.*DisabledCondition` setzt (ein bereits gesetzter Wert
   wird ergänzt, nicht überschrieben), und
2. dafür sorgt, dass Quarkus' `FacadeClassLoader` `@Disabled` nicht mehr sieht. Quarkus lädt für
   seine Prüfung eine eigene Kopie von `@Disabled` in einen privaten Classloader
   (`ParentLastURLClassLoader`). Nur in dieser Kopie wird `@Retention(RUNTIME)` beim Laden zu
   `CLASS`, die Annotation ist für Quarkus damit unsichtbar – unabhängig davon, wann Quarkus prüft.
   Zusätzlich wird (wie bis 1.1) das Feld `disabledAnnotation` des `FacadeClassLoader` umgestellt.
   Dadurch werden `@Disabled`-Testklassen korrekt als `@QuarkusTest` erkannt und im
   `QuarkusClassLoader` geladen. Das echte `@Disabled`, das JUnit verwendet, bleibt unverändert.

Ohne Quarkus im Classpath macht Punkt 2 einfach nichts. In der Konsole erscheint:

```
[Eclipse-Run-Disabled] aktiv - @Disabled wird ignoriert (junit.jupiter.conditions.deactivate=org.junit.*DisabledCondition)
[Eclipse-Run-Disabled] Quarkus-Check auf @Disabled deaktiviert (io.quarkus.test.junit.classloading.ParentLastURLClassLoader)
[Eclipse-Run-Disabled] Quarkus FacadeClassLoader angepasst: @Disabled-Testklassen werden mit dem QuarkusClassLoader geladen
```

**Ältere Eclipse-Versionen:** Bis Mitte 2025 (eclipse.jdt.ui, Commit `6e94b0f3`, Issue #2257) übergibt
Eclipses JUnit-5-Runner beim Start einer ganzen Testklasse ein bereits mit dem AppClassLoader geladenes
`Class`-Objekt (`selectClass(clazz)`). Damit wird Quarkus' `FacadeClassLoader` komplett umgangen –
mit genau derselben Fehlermeldung, egal ob `@Disabled` oder nicht. Für den Start **einer**
Quarkus-Testklasse übergibt das Plugin deshalb zusätzlich `-uniqueId [engine:junit-jupiter]/[class:…]`. Damit wählt jede
Eclipse-Version die Klasse über den Namen aus, und Quarkus lädt sie richtig. Methoden-, Paket- und
JUnit-Ansicht-Starts verwenden ohnehin Namen bzw. Unique-IDs. Nicht abgedeckt ist bei alten
Eclipse-Versionen der Start eines ganzen Source-Ordners/Projekts mit mehreren Klassen.

Als Quarkus-Testklasse zählt eine Klasse mit `@QuarkusTest`, `@QuarkusMainTest` (oder einer anderen
`@Quarkus…Test`-Annotation), mit `@ExtendWith(QuarkusTestExtension.class)` oder mit einer eigenen
Annotation, die eine davon trägt – jeweils auch über eine Oberklasse oder, bei `@Nested`-Klassen, über
die umschließende Klasse.

**`@QuarkusIntegrationTest`:** `@Disabled` funktioniert auch hier; Quarkus lädt Integrationstests immer
mit dem normalen Classloader (auch wenn sie von einer `@QuarkusTest`-Klasse erben). Zusätzlich wird
`@DisabledOnIntegrationTest` ignoriert (`io.quarkus.test.junit.DisabledOnIntegrationTestCondition`).
Solche Tests nutzen oft Injection o. Ä., was gegen die gepackte Anwendung nicht geht – sie können dann
fehlschlagen. Abschalten mit dem VM-Argument `-Drundisabled.disabledOnIntegrationTest=false`.
Wie immer bei `@QuarkusIntegrationTest` muss die Anwendung vorher gebaut sein (z. B.
`mvn package -DskipTests`), Eclipse/IntelliJ erzeugen das Artefakt nicht.

**`@QuarkusTest` und `@QuarkusMainTest`:** Beide funktionieren mit `@Disabled` an Klasse oder Methode.
`@QuarkusTest`-Klassen lädt Quarkus mit dem `QuarkusClassLoader`; `@QuarkusMainTest`-Klassen bleiben
(wie von Quarkus vorgesehen) beim normalen Classloader – der Agent ändert daran nichts.

Die Konsole zeigt, wie ausgewählt wurde, z. B.:

```
[Eclipse-Run-Disabled] Eclipse-Runner: Auswahl per Unique-ID, org.eclipse.jdt.junit5.runtime_1.1.300.v2025…
```

## Installation

Voraussetzung: Eclipse 2024-06 oder neuer mit Java-Entwicklungstools (JDT); die Tests laufen mit Java 17+.

**Variante A – Update-Site (empfohlen):**
`Help > Install New Software… > Add… > Archive…` und `eclipse-run-disabled-updatesite.zip` auswählen,
Kategorie „Run @Disabled JUnit Tests“ anhaken, installieren, Eclipse neu starten.

**Variante B – dropins:** `io.github.christianlinzatti.rundisabled_<version>.jar` in den Ordner
`<eclipse>/dropins/` kopieren und Eclipse neu starten.

Beide Dateien gibt es unter *Releases* bzw. als Artefakt des GitHub-Actions-Builds.

## Verwendung

- Rechtsklick auf Projekt, Package, Testklasse oder Testmethode → **Run As > JUnit Test (inkl. @Disabled)**.
- Es entsteht eine eigene Run Configuration vom Typ **„JUnit (inkl. @Disabled)“** (Name endet auf
  „(inkl. Disabled)“). Sie hat dieselben Reiter wie eine normale JUnit-Konfiguration; „Rerun“ im
  JUnit-View verwendet sie automatisch weiter.
- **JUnit-Ansicht:** Rechtsklick auf einen Test (z. B. einen übersprungenen `@Disabled`-Test) →
  **Run (inkl. @Disabled)** bzw. **Debug (inkl. @Disabled)** (unten im Menü). Wie beim eingebauten
  „Run/Debug“ wird die Run Configuration des Testlaufs übernommen (VM-Argumente, Umgebung,
  Classpath) und nur auf den gewählten Test bzw. die gewählte Klasse eingeschränkt.
- Für beliebige andere Launch-Konfigurationen gibt es die Variable `${run_disabled_agent}`, z. B. als
  VM-Argument: `-javaagent:${run_disabled_agent}`

## IntelliJ IDEA (und andere IDEs)

Das Quarkus-Problem ist unabhängig von der IDE, und der Agent funktioniert in jeder JVM.

1. `run-disabled-agent.jar` aus dem Release herunterladen und ablegen, z. B. unter
   `C:\tools\run-disabled-agent.jar`.
2. Für den Test eine eigene Run Configuration anlegen, z. B. mit Rechtsklick auf die Testklasse →
   *More Run/Debug → Modify Run Configuration…* und als Namen „… (inkl. Disabled)“.
3. *Modify options → Add VM options* und eintragen:
   `-javaagent:C:\tools\run-disabled-agent.jar`
4. Starten. In der Konsole steht `[Eclipse-Run-Disabled] aktiv - @Disabled wird ignoriert …`.

Hinweise:
- Den Eintrag nicht in die Vorlage (*Edit configuration templates → JUnit*) aufnehmen, sonst laufen
  **alle** Tests inkl. `@Disabled`.
- Lässt IntelliJ die Tests über Maven oder Gradle laufen (*Settings → Build Tools → … → Run tests
  using: Gradle/Maven*), wirkt die VM-Option nicht. Dann bei Maven
  `-DargLine=-javaagent:C:\tools\run-disabled-agent.jar` übergeben (z. B. in einer Maven-Run-Configuration) bzw. bei Gradle
  `test { jvmArgs '-javaagent:…' }`, besser nur in einer eigenen Task.
- Die Unique-ID-Korrektur für ältere Eclipse-Versionen braucht IntelliJ nicht, es übergibt
  Testklassen ohnehin per Namen.

Selbst bauen: `tools/build-agent.sh` (nur JDK 17+ nötig) erzeugt `dist/run-disabled-agent.jar`.

## Hinweise

- **JBoss LogManager:** Liegt `org.jboss.logmanager.LogManager` im Classpath (Quarkus) und ist
  `java.util.logging.manager` nicht gesetzt, setzt der Agent die Property, wie es Quarkus-Projekte in
  der Surefire-Konfiguration tun. Damit entfällt die Meldung „The LogManager accessed before the
  "java.util.logging.manager" system property was set“. Für normale JUnit-Starts in Eclipse kann man
  dafür `-Djava.util.logging.manager=org.jboss.logmanager.LogManager` als VM-Argument eintragen.

- Ignoriert werden `@Disabled` und `@DisabledOnIntegrationTest`. `@DisabledOnOs`, `@DisabledIf…`,
  `@EnabledIf…` usw. bleiben aktiv.
- Für eine `@Disabled`-Klasse startet Quarkus jetzt (wie für jeden anderen `@QuarkusTest`) die
  Anwendung inkl. Dev Services.
- **Hängende Test-JVM:** Eclipse beendet die Test-JVM am Ende eines Laufs mit `System.exit(0)`.
  Blockiert dabei ein Shutdown-Hook oder Thread (z. B. Quarkus-App/Dev Services eines vorher
  deaktivierten Tests), beendet der Agent die JVM nach 15 s selbst und schreibt die noch laufenden
  Threads in die Konsole (`[Eclipse-Run-Disabled] Test-JVM endet nach …`). Zeit ändern mit
  `-Drundisabled.exitTimeout=<Sekunden>` (VM-Argument), `0` schaltet das ab.
  Hängt dagegen ein Test selbst (die JUnit-Ansicht zeigt ihn noch als laufend), greift das nicht –
  oft ist genau das der Grund für das `@Disabled`.
- Der Agent greift per Reflection auf interne Quarkus-Felder zu (`CustomLauncherInterceptor.facadeLoader`,
  `FacadeClassLoader.disabledAnnotation`). Ändert Quarkus diese, erscheint eine Meldung in der Konsole
  und nur Punkt 1 wirkt.

## Bauen

```bash
tests/agent-selftest/run.sh   # Selbsttest des Agents gegen einen nachgebauten FacadeClassLoader (nur JDK nötig)
mvn verify                    # Tycho-Build: Plugin, Feature, Update-Site (Java 21, Maven 3.9+)
```

Ergebnisse: `site/target/repository/plugins/*.jar` (dropins) und `site/target/*.zip` (Update-Site).
Ein Tag `v*` erzeugt über GitHub Actions automatisch ein Release mit beiden Dateien.

Zum Entwickeln: Ordner `plugin/` in Eclipse (mit PDE) importieren und als Eclipse Application starten.
