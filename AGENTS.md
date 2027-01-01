# GPX Ride – Einstieg für weitere Chats

Arbeite im Git-Repo von GPX Ride, in der aktuellen Windows-Umgebung unter `D:/KI/vscode-projects/gpx-ride`. Die [README](README.md) beschreibt Bedienung, Build und Schnittstellen. Prüfe zu Beginn `git status --short` und `git log -5 --oneline`.

## Entwickeln und veröffentlichen

- GPX Ride ist eine native Android-App in Java für Android 12 und neuer. Die Befehle laufen im Projektordner. Windows-Builds verwenden `JAVA_HOME` für JDK 17 und `ANDROID_HOME` für Android SDK und Build Tools 36.0.0.
- Automatisierte Prüfungen laufen mit `powershell -NoProfile -ExecutionPolicy Bypass -File ./checks/run.ps1`. UI-Änderungen lassen sich mit `powershell -NoProfile -ExecutionPolicy Bypass -File ./run-dummy.ps1` testen. Der Dummy verwendet die separate App-ID `de.gpxride.dummy` und simuliert Trainer, Puls und Schaltung. `-Gpx` kopiert eine Teststrecke in den Emulator.
- Ein Handy-Release entsteht auf ausdrücklichen Auftrag. Erhöhe `versionCode` und `versionName` in [app/build.gradle](app/build.gradle) und [build-apk.ps1](build-apk.ps1). Baue mit `./build-apk.ps1 -TrainerOnly` die Datei `build/GPX-Ride.apk` mit der App-ID `de.gpxride`. Für einen separaten Hardwaretest kann `-OutputPath` die APK in einem eigenen Ordner ablegen.
- Für Updates auf einem bestehenden Handy dieselbe Signatur verwenden. Das Windows-Skript nutzt `build/debug.keystore`. Bei einem Rechnerwechsel den vorhandenen Schlüssel geschützt übertragen. APKs, Schlüssel und lokale Build-Dateien gehören in Git-ignorierte Verzeichnisse.

## Wo der Code liegt

Die Java-Dateien liegen unter [app/src/main/java/de/gpxride](app/src/main/java/de/gpxride).

- `MainActivity.java` enthält die Fahransicht, Einstellungen, Tourenbibliothek, Aktivitäten und das Fahrtergebnis. `RideColors.java` enthält die Graphit-Palette. `ResultPager.java` und `DistributionChart.java` gehören zur Ergebnisansicht. Die Verteilungsdiagramme nutzen das lokal gebündelte Apache ECharts 6.1.0 unter `app/src/main/assets/charts/`. Die Android-View verwaltet Auswahl und Bedienung. Die native Zeichnung dient als Fallback.
- `Route.java` liest GPX und berechnet Position, Steigung und Anstiege. `RouteMap.java` zeichnet die Strecke über OpenStreetMap. `RoadView.java` zeigt 3D-Modelle mit dem Cockpit. `RidePhysics.java` berechnet das virtuelle Tempo. `RouteWind.java` und `OpenMeteoWind.java` liefern Wind entlang der Strecke, wenn der Schalter im Fahrprofil aktiv ist.
- `BikeBluetooth.java` verwaltet BLE-Verbindungen und steuert den Trainer per Zwift-Protokoll oder FTMS. `BikeProtocol.java` codiert Befehle und liest Messwerte und Tastendrücke. Am Zwift Ride schalten beide linken Tasten leichter und beide rechten härter.
- `FilamentRoadScene.java` rendert die Fahrersicht im Trainer-Build und im Dummy. Der Dummy enthält zusätzlich **Freiburg in 3D** und **Bergstrecke in 3D** aus `app/src/dummy/assets/`. `RoadView.PreparedScene` enthält die Exportursprünge.
- Für importierte GPX-Dateien plant `GeneratedRoadScenes.java` überlappende Abschnitte im Hintergrund. `LocalRoadData.java` lädt europäische OSM-Auszüge und Mapterhorn-Höhenkacheln (WebP, 512 Pixel, Zoom 14, ersatzweise 12, Fernbereich 10) und verwaltet den Android-Cache. `LocalRoadScene.java` baut die Geometrie in Metern, `LocalRoadMesh.java` schreibt sie als GLB für Filament. `OfflineRoadJob.java` bereitet alle Abschnitte importierter Touren vor. Fertige GLBs liegen dauerhaft unter `files/road-scenes`, temporäre Quelldaten unter `cache/road-scenes`. Der Datenabruf, Modellbau und Cache gehören zum Trainer-Build und zum Dummy. Solange kein Modell zur Position vorliegt, läuft die Fahrt auf der Karte weiter.
- `WorkoutWorld.java` listet die mitgelieferten Workout-Runden **Silbersee** (Vorauswahl) und **Costa Serena**. Modelle, Fahrlinien und Vorschaubilder liegen unter `app/src/main/assets/workout-*`, die Generatoren unter `tools/`. Eine neue Runde braucht einen Eintrag im Enum und für `model.glb` einen in der `--no-compress`-Zeile von `build-apk.ps1`.
- `RideRecording.java` zeichnet Fahrtdaten auf. `RouteLibrary.java` verwaltet GPX-Dateien und Fahrten lokal. Bei Änderungen am SQLite-Schema alte Fahrten per Migration weiter unterstützen. Leistungs- und Pulsdiagramme verwenden gespeicherte Messzeiten und die beim Fahrtstart gültigen Zonen. Alte Fahrten können nur den Durchschnittspuls enthalten.
- `StudioPackage.java` prüft und entpackt `.gpxworld` (Paketversion 2). Abschnitte (`part-N.gltf`) teilen sich Geometrie in `tiles/` und Bilder in `textures/`. `TileCodec.java` stellt beim Import die Geometriepuffer her und muss zu `tilecodec.py` im Studio passen. Importierte Welten stehen in der gemeinsamen Tourenbibliothek. Der Schlüssel aus Fahrlinie und Höhen bleibt beim Austausch der Geometrie erhalten. Datenbankschema 2 übernimmt bisherige Dummy-Importe und deren Fahrten. Die fest eingebauten Beispiele bleiben Teil des Dummys.

## Stand vom 01.01.2027

- Das Handy-Release **0.1.16** liest `.gpxworld`-Pakete der Version 2 mit gemeinsam genutzter Geometrie und gemeinsamen Texturen. Ältere Pakete müssen neu exportiert und importiert werden.
- Das Handy-Release **0.1.14** importiert `.gpxworld`-Pakete unter **Touren**. Die Welten sind offline in 3D mit dem Trainer fahrbar. Neue Exporte derselben Fahrlinie mit identischen Höhen behalten Aktivitäten, Segmente und Bestzeiten.
- Das Handy-Release **0.1.13** ermöglicht das Löschen importierter Strecken unter **Touren**. Gespeicherte Fahrten und Statistiken bleiben erhalten.
- Das Handy-Release **0.1.12** bevorzugt Gebäude entlang der GPX-Strecke und schlägt Sprints frühestens ab Kilometer 2,5 vor. Offline-Modelle aus 0.1.11 müssen neu vorbereitet werden.
- Das Handy-Release **0.1.11** ergänzt den optionalen 3D-Vollbildmodus im Querformat, einen neuen Segmentstartton und die Offline-Vorbereitung importierter 3D-Strecken. Die Vollbildauswahl wird je Fahrer gespeichert.
- Mit **0.1.10** kamen Zielbögen und Fahrten im Hintergrund.

- Das Handy-Release **0.1.9** zeigt texturierte Fahrbahnen, abwechslungsreichere Vegetation und bei verfügbaren Höhenkacheln Fernterrain bis knapp fünf Kilometer. Der bisherige Detailgrad **Detailreich** gilt für alle importierten Strecken.
- Das Handy-Release **0.1.8** zeigt die Live-Leistung als gleitenden Drei-Sekunden-Mittelwert und hält die 3D-Ansicht beim Abschnittswechsel sichtbar. Über das Kartensymbol kehrst du zur Karte zurück.
- Das Handy-Release **0.1.7** bringt die überarbeiteten Leistungs- und Pulsdiagramme mit Apache ECharts und die 3D-Streckenerzeugung auf dem Gerät für importierte GPX-Dateien.
- Das Handy-Release **0.1.6** ergänzt die Fahrerperspektive mit Lenker, Händen, GPX-Kurven und Abzweigungen aus OpenStreetMap. Die beiden vorbereiteten Filament-Modelle sind in der Dummy-Variante verfügbar.
- Mit **0.1.5** kamen ausgerichtete Dauer- und Prozentspalten in den Zonenlisten, grüne Schalter, automatisch speichernde Einstellungen und Steigungsfarben im Höhenprofil.
- Die GPX-Auswahl läuft über **Touren → GPX importieren** oder **GPX öffnen** auf der leeren Karte. Beim Streckenwechsel während einer Fahrt bleibt die Abfrage zum Speichern, Löschen oder Abbrechen erhalten. Vorzeitiges Beenden läuft über **Pause → ■** auf der Karte.
- **Aktivitäten** zeigt die Fahrten der geöffneten Strecke. Die Gesamtsummen und Leistungsbestwerte aller Strecken stehen unter **Statistiken**.
- Am echten Rad stehen noch die Prüfung der oberen Zwift-Schaltknöpfe und der Windeffekt am KICKR CORE 2 aus. Die Schaltcodes wurden per Pakettest geprüft. Windberechnung, Live-Wetterabruf und Anzeige wurden im Emulator geprüft.
- Zurückgestellt sind ein direkterer Komoot-Zugang und ein neuer Energievergleich. Der GPX-Import ist der bestehende Einstieg für Komoot-Strecken.
