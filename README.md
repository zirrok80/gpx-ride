# GPX Ride

Android-App ab Android 12 für eigene Indoor-Routen mit dem Wahoo KICKR CORE 2 und den Schaltknöpfen des Zwift Ride. Die App zeigt die Strecke auf OpenStreetMap, die virtuelle Position, das Höhenprofil, Watt, Trittfrequenz, Tempo, Steigung, Restdistanz, Gang und Puls. Die Variante mit Beispielstrecke kann zusätzlich eine Fahrt mit simulierten Fahrdaten anzeigen.

## App-Updates

Unter **Einstellungen → App → Über** stehen die installierte Version und der Update-Status. **Prüfen** fragt das neueste öffentliche [GitHub-Release](https://github.com/zirrok80/gpx-ride/releases/latest) ab. Die Handy-App prüft auch beim Öffnen außerhalb einer Fahrt und speichert erfolgreiche Ergebnisse für 24 Stunden. Dafür werden keine Fahrtdaten übertragen. Der Dummy prüft nur beim Aufruf von „Über“ und bietet keine Handy-APK an.

Bei einem Update öffnet **Download** die APK im Browser. Die heruntergeladene Datei öffnen und das Update in Android bestätigen. Die bisherige App nicht deinstallieren. Für die Erkennung müssen stabile Releases einen Tag wie `v0.1.15` und den Anhang `GPX-Ride.apk` haben.

## Mehrere Personen auf einem Gerät

Tippe unter **Einstellungen** auf die Profilkarte. Der grüne Haken markiert das aktive Profil. Tippe auf einen Namen, um zu wechseln, oder auf den Stift daneben, um das Profil umzubenennen. So gibst du auch dem ersten Profil „Fahrer 1“ deinen Namen. Über **Neues Profil erstellen** legst du ein weiteres Profil an und wechselst direkt dorthin. Die App merkt sich die Auswahl und zeigt den Namen unter dem Streckentitel an.

Alle Profile auf diesem Gerät teilen die Tourenbibliothek und die Segmente. Importiere eine GPX-Datei nur einmal. Auch ein später angelegtes Profil kann sie unter **Touren** öffnen. Dieselbe Datei erscheint bei erneutem Import nur einmal. Änderungen an Sprint, KOM und Zeitfahren gelten für alle Profile.

Favoriten, zuletzt geöffnete und gefahrene Touren, Einstellungen, Aktivitäten, Geister, Ranglisten und Statistiken gehören zum jeweiligen Profil. Die lokalen Profile sind ohne Passwort für alle zugänglich, die das Gerät bedienen können. Die gemeinsame Bibliothek startet leer. Touren, Segmentdefinitionen und Fahrten aus den früheren Entwicklungsständen werden nicht übernommen.

Beende eine laufende oder pausierte Fahrt vor dem Wechsel. Verbinde Bluetooth-Geräte danach erneut.

## Eine Strecke fahren

1. **GPX-Ride.apk** auf dem Android-Gerät installieren. Über **GPX öffnen** in der leeren Karte oder **Fahrt wählen → GPX-Tour → GPX importieren** einen Export mit Höhenpunkten auswählen. Die App übernimmt GPX-Tracks und -Routen über den Android-Dateidialog.
2. Über das Zahnrad oben rechts die **Einstellungen** öffnen. Unter **Fahrprofil** das Gesamtgewicht von Fahrer und virtuellem Fahrrad eintragen. Das Gewicht wird beim Abschließen der Eingabe oder beim Verlassen des Felds gespeichert. Vorgabe sind 85 kg.
3. Unter **Geräte** den Trainer aufwecken, suchen und verbinden. Danach beide Lenkerseiten aufwecken und bei **Zwift Ride** auf **Suchen** tippen. Einen Bluetooth-Pulsmesser kannst du in derselben Liste verbinden. Einen Brust- oder Armgurt dafür anlegen. Bei einer Sportuhr zuerst die Bluetooth-Pulsübertragung aktivieren. Andere Apps mit Trainersteuerung schließen.
4. Die Fahrt über **▶** unten links in der Karte starten oder fortsetzen. Während der Fahrt kannst du dort mit **⏸** pausieren. Die linken Schaltknöpfe am Lenker schalten leichter, die rechten härter.

Komoot-Strecken werden als GPX-Datei importiert. Komoot verlangt für den Export eine freigeschaltete Startregion. Importierte GPX-Dateien werden lokal in der **Tourenbibliothek** gespeichert. Unter **Touren** zeigt jede importierte Strecke ihren Verlauf und bei vorhandenen Höhendaten ein kleines Höhenprofil. Tippe auf die Karte, um die Strecke zu öffnen, oder auf den Stern, um sie als Favorit zu markieren. Über den grünen Plus-Button unten rechts importierst du weitere GPX-Dateien.

**Strecke löschen** · Tippe unter **Touren** auf den Papierkorb unter dem Stern und bestätige mit **Löschen**. Damit entfernst du die importierte Strecke, ihre Segmente und Favoriten für alle Profile auf dem Gerät. Beende eine laufende oder pausierte Fahrt auf dieser Strecke zuerst. Die ursprüngliche GPX-Datei, gespeicherte Fahrten und Statistiken bleiben erhalten. Importierst du dieselbe unveränderte Datei wieder, erscheinen die früheren Fahrten erneut unter **Aktivitäten**.

### GPX World Studio

Ab GPX Ride **0.1.16** kannst du den `.gpxworld`-Export aus GPX World Studio aufs Gerät kopieren und unter **Touren → GPX World importieren** auswählen. Die Strecke erscheint in der gemeinsamen Tourenbibliothek. Die App liest Paketversion 2. Ältere Pakete im Studio neu exportieren und erneut importieren. Der Bibliothekseintrag zeigt, wie viel Platz das entpackte 3D-Modell belegt. Tippe in der Fahransicht auf **3D**, sobald die Schaltfläche verfügbar ist. Die 3D-Fahrt funktioniert offline. Trainer, Aktivitäten, Favoriten, Segmente und Geister funktionieren wie bei anderen importierten Touren.

Importierst du ein neu gerendertes Paket mit derselben Fahrlinie und denselben Höhen, ersetzt es die bisherigen 3D-Daten. Fahrten, Bestzeiten und Segmentdefinitionen bleiben der Strecke zugeordnet. Eine geänderte Fahrlinie oder geänderte Höhen ergeben eine eigene Tour. Der Papierkorb entfernt auch das installierte 3D-Paket. Die Originaldatei und gespeicherte Fahrten bleiben erhalten.

### Sprints, KOMs und Zeitfahren

Etwa zwei Minuten vor einer Wertung erscheint unter der Karte oder 3D-Ansicht eine Zeile mit dem Segmentnamen und der geschätzten Zeit bis zum Start. Die Schätzung folgt dem über etwa drei Sekunden geglätteten Fahrtempo. Bei Stillstand oder Pause verschwindet die Vorschau. Auf der Karte markieren **S** und **Z** die Grenzen. Im Höhenprofil zeigen Pins die kommenden Starts in der Gesamtansicht und im 1-km-Ausschnitt. Grün steht für Sprint, Rot für KOM und Blau für Zeitfahren. Der nächste Pin ist größer. Sobald du den Start passiert hast, verschwindet er. Tippe auf einen Pin, um die Segmentdetails zu öffnen. Die letzten zehn Sekunden vor dem Start sind farblich hervorgehoben. Während der Wertung siehst du die verbleibenden Meter, die laufende Zeit und deinen Fortschritt. Im Fahrtergebnis stehen alle vollständig gefahrenen Wertungen.

Bei Strecken mit Höhenwerten schlägt die App automatisch grüne Sprints und rote KOMs vor. Der erste automatische Sprint beginnt frühestens nach 2,5 km. Das lässt bei 30 km/h fünf Minuten zum Einfahren. Ein Sprint ist 250 m lang und bleibt in jedem 50-m-Abschnitt zwischen −2 und +2 % Steigung. Zwischen Sprintstarts liegen mindestens 5 km. Für eine Bergwertung muss ein erkannter Anstieg mindestens 300 m lang und im Schnitt mindestens 3,5 % steil sein. Zwischen vorgeschlagenen Bergwertungen bleiben mindestens 400 m frei.

Tippe vor der Fahrt am Höhenprofil auf **Segmente**. Wähle eine Wertung zum Ändern oder Löschen oder erstelle über **+ Neu** eine eigene, auch ohne Höhendaten. Wähle Sprint, KOM oder Zeitfahren. Tippe im Profil erst den Start, dann das Ziel an oder gib die Positionen in Metern ab Streckenbeginn ein. Wertungen müssen mindestens 20 m lang sein und dürfen sich weder überschneiden noch GPX-Lücken überqueren. Die Auswahl wird für alle Profile dieser Installation auf dieser Strecke gespeichert. **Automatik** ersetzt nach Bestätigung alle eigenen Wertungen durch neue Vorschläge.

Der Geist startet bei jeder Wertung gleichzeitig mit dir. Die Einstellung für die letzte oder schnellste Fahrt gilt innerhalb einer Wertung für die letzte oder schnellste **Segmentzeit**. Ein lila Punkt im Balken zeigt die Position des Geists, der Text deinen zeitlichen Vorsprung oder Rückstand. Die App berechnet die Zeiten aus gespeicherten Fahrtspuren, auch rückwirkend für geänderte Segmente und vollständig gefahrene Abschnitte einer Teilfahrt. Bei älteren oder stark verdichteten Spuren sind die Zeiten Näherungen. Pausenzeiten zählen wie bei der übrigen Fahrt nicht mit.

### Segmenttöne und persönliche Rangliste

Vor dem Start hörst du bei genügend Anlauf drei kurze Pieptöne. Ein längeres Signal markiert den Start und ein Kameraverschluss das Ziel. Unter **Einstellungen → Anzeige und Ton → Segment- und Intervalltöne** kannst du die Töne für dein Profil ausschalten.

Nach dem Ziel zeigt die App vier Sekunden lang deine Zeit und anschließend acht Sekunden lang die Rangliste. Die aktuelle Fahrt ist mit **Jetzt** markiert. Du siehst maximal fünf Zeiten, darunter immer den ersten Platz und deine aktuelle Platzierung. Bei einem direkt folgenden Segment hat der nächste Start Vorrang. Die aktuelle Zeit bleibt nur erhalten, wenn du die Fahrt speicherst.

Für die Rangliste zählen die letzten 90 Tage und zusätzlich deine Allzeitbestzeit, falls sie älter ist. Ältere Fahrten bleiben gespeichert. Gleiche Zeiten auf eine Zehntelsekunde teilen sich den Platz. Eine erste Fahrt setzt die Vergleichszeit. Bei einer neuen Allzeitbestzeit gibt es goldenes Konfetti und einen Pokal. Verbesserst du deine bisherige Zeit aus den letzten 90 Tagen, während ein älterer Rekord schneller ist, gibt es buntes Konfetti. Beide Rekorde begleitet eine kurze Fanfare.

### Höhenprofil und 3D

In der **3D-Ansicht** markieren farbige Bögen und Linien den Start und das Ziel. Der Startbogen trägt den Namen und die Länge der Wertung, bei Bergwertungen mit Höhendaten auch die mittlere Steigung. Fahnen und Markierungen am Fahrbahnrand kündigen den Start an. Das Ziel erkennst du an den karierten Flächen und den seitlichen Absperrungen.

Vor dem Start stehen am rechten Straßenrand je nach verfügbarem Anlauf Schilder bei 300, 200, 100 und 50 m. Vor dem Ziel kommen bei längeren Wertungen 500 und 1.000 m hinzu. Die Schilder liegen innerhalb des jeweiligen Anlaufs oder Segments. Bei einer gemeinsamen Start- und Ziellinie steht nur ein Zielbogen. Die Markierungen werden beim Bearbeiten der Segmente unabhängig vom Landschaftsmodell neu aufgebaut.

Bei Strecken mit Höhendaten zeigt das Höhenprofil den nächsten Anstieg mit Entfernung, Länge und durchschnittlicher Steigung. Es markiert Abschnitte ab 5 % Steigung gelb und ab 10 % rot. **1 km** zeigt den nächsten Kilometer ab der aktuellen Position. GPX-Dateien ohne Höhenwerte lassen sich mit flachem Profil abfahren.

Im Querformat öffnet das Symbol mit vier Ecken neben der Kartentaste die 3D-Ansicht im Vollbild. Fahrdaten, Segment und Höhenprofil liegen über der Strecke. Tempo und Durchschnittsleistung lassen sich weiterhin durch Antippen umschalten. Über dasselbe Symbol oder die Zurück-Geste verlässt du das Vollbild. Die Auswahl wird je Fahrer gespeichert. Im Hochformat und auf der Karte bleibt die übliche Ansicht erhalten.

Beim Öffnen einer GPX-Strecke erscheint die Karte. Die App lädt europäische OpenStreetMap-Daten und Höhendaten aus dem Internet. Daraus erzeugt das Handy im Hintergrund das Gelände, Straßen und Kreuzungen sowie einfache Gebäude und Bäume. Sobald für die aktuelle Position ein Modell vorliegt, öffnet **3D** oben rechts die Fahrerperspektive mit Rennradlenker und Händen. Fehlt ein Modell, zeigt die App die Karte. Die GPX-Datei und die Fahrdaten bleiben auf dem Handy. [OpenStreetMap-Mitwirkende](https://www.openstreetmap.org/copyright) · [Overpass](https://ovp.dresel.systems/en/) · [Mapterhorn und Quellen der Höhendaten](https://mapterhorn.com/attribution/)

Ab Version 0.1.12 bevorzugt die 3D-Ansicht Gebäude in Streckennähe. Bereite bereits gespeicherte 3D-Strecken nach dem Update erneut für die Offline-Nutzung vor.

Automatisch erzeugte 3D-Strecken zeigen texturierten Asphalt und Schotter, Bankette an ausgewählten Landstraßen, unterschiedliche Baumkronen und Fassadendetails in Streckennähe. Mit verfügbaren Höhenkacheln zeigt die App Hügel und Berge in bis zu knapp fünf Kilometern Entfernung. Wo eine Straße in OpenStreetMap fehlt, stellt die App den GPX-Verlauf als einfachen Weg dar.

**3D offline** – Nach dem Import bereitet Android automatisch alle 420-Meter-Abschnitte vor, auch ohne gestartete Fahrt. Unter **Touren** siehst du die Zahl der gespeicherten Abschnitte. Warte vor einer Fahrt ohne Netz auf **3D offline verfügbar**. Nach einem Verbindungsabbruch setzt die App die Vorbereitung fort, sobald Android den Hintergrundauftrag wieder ausführt. Das gilt auch für bereits importierte Touren. Für fehlende Daten ist Internet erforderlich, auch über Mobilfunk. Die 2D-Kartenkacheln und das Live-Wetter sind nicht Teil des Offline-Modells.

Die fertigen 3D-Modelle bleiben in den App-Daten gespeichert und können bei langen Strecken mehrere Gigabyte belegen. Der 512-MiB-Cache enthält nur temporäre Quelldaten. Bei knappem Speicher pausiert die Vorbereitung.

Unter **Einstellungen → Fahrprofil → Herzfrequenzbereiche** kannst du aus Maximal- und Ruhepuls fünf Pulsbereiche berechnen und die vier Untergrenzen anpassen. Beim Verlassen der Seite übernimmt die App das gültige Profil automatisch. Bei ungültigen Werten kannst du sie korrigieren oder den Entwurf verwerfen. Die Pulszahl zeigt während der Fahrt die Farbe des aktuellen Bereichs. Mit **Bereiche zurücksetzen** kehrt die Pulsanzeige zur Standardfarbe zurück.

Unter **Einstellungen → Fahrprofil → Leistungszonen** kannst du eine FTP in Watt eingeben und fünf, sechs oder sieben Bereiche berechnen. Die Untergrenzen lassen sich direkt anpassen. Die App übernimmt das gültige Profil beim Verlassen der Seite automatisch. Mit weniger Zonen fasst sie die oberen Bereiche zusammen. Die beim Start eingestellten Zonen bestimmen die Farbe der Wattzahl und die erfasste Zeit pro Bereich. Während der Fahrt zeigt der Balken zwischen den Messwerten die Zeitanteile von der niedrigsten bis zur höchsten Zone. Die Zeiten stehen im Fahrergebnis. Änderungen während einer Fahrt gelten ab der nächsten Fahrt.

Mit **Einstellungen → Fahrprofil → Windsimulation** kannst du optional die aktuellen Winddaten von [Open-Meteo](https://open-meteo.com/en/license) für mehrere Punkte entlang deiner GPX-Strecke abrufen. Der Pfeil unten rechts auf der Karte zeigt, wohin der Wind weht, und die Zahl zeigt die Windgeschwindigkeit. Für die Simulation zählt der Windanteil in Fahrtrichtung. Er beeinflusst das virtuelle Tempo und wird am Trainer als gedämpfter Auf- oder Abschlag auf die Steigung umgesetzt. Ohne verfügbare Winddaten kannst du normal weiterfahren.

Im Ziel öffnet sich die Seite **Fahrtergebnis** mit der Fahrtstatistik und den Optionen **Speichern** und **Löschen**. Sie zeigt die beste Durchschnittsleistung über 5 Sekunden, 1 Minute, 5 Minuten und 20 Minuten, sobald für die jeweilige Dauer ein durchgehender Abschnitt mit Leistungsdaten vorliegt. Wenn du eine Fahrt vorzeitig beenden möchtest, pausiere sie und tippe unten links auf **■** neben dem grünen Knopf zum Weiterfahren. Beim vorzeitigen Beenden oder beim Wechsel zu einer anderen GPX-Strecke kannst du die Abfrage zusätzlich abbrechen und die bisherige Fahrt fortsetzen. Unter **Einstellungen → Aktivitäten** findest du die gespeicherten Fahrten der geöffneten Strecke, einschließlich Teilfahrten. Jeder Eintrag zeigt Streckenname, Datum, Distanz und Fahrzeit. Tippe auf eine Fahrt, um ihr vollständiges Fahrtergebnis zu öffnen.

Unter **Einstellungen → Statistiken** stehen Gesamtdistanz, Fahrzeit, Höhenmeter bergauf, mechanische Arbeit und die höchsten Leistungswerte aus allen gespeicherten Fahrten. Bei Teilfahrten zählt der bis dahin gefahrene Streckenabschnitt.

Im **Fahrtergebnis** stehen die Leistungswerte neben den bis dahin besten Werten aller gespeicherten Fahrten. Ein erster oder höherer Wert erscheint grün als **Neuer Bestwert**.

Wische im **Fahrtergebnis** seitlich oder tippe oben auf **Übersicht**, **Leistung** oder **Herzfrequenz**. Unter **Leistung** findest du die Zeit pro Wattbereich. Unter **Herzfrequenz** stehen Durchschnitts- und Maximalpuls sowie die Zeit pro Pulsbereich. Tippe auf einen Balken, um Dauer und Anteil an der jeweiligen Messzeit zu sehen. Eingerichtete Zonen erscheinen als farbiger Hintergrund und mit Dauer und Anteil unter dem Diagramm. Die App speichert die Verteilungen mit den Zonengrenzen vom Fahrtstart. Bei älteren Fahrten steht weiterhin der gespeicherte Durchschnittspuls zur Verfügung.

Unter **Einstellungen → Anzeige und Ton → Geist anzeigen** kannst du **Letzte Fahrt** oder **Schnellste Fahrt** wählen. Der Geist zeigt die Position dieser Fahrt zur gleichen Fahrzeit. Auf der Karte erscheint er als violetter Punkt, in der 3D-Ansicht als violetter Radfahrer auf der Strecke vor dir. Für den Geist zählen die gespeicherten Fahrten bis ins Ziel auf der aktuell geöffneten Strecke. Im Ziel werden Fahrzeit, Durchschnittsleistung und durchschnittlicher Puls mit der letzten Fahrt verglichen. Die Hintergrundkarte lädt sichtbare Kartenkacheln über das Internet.

Bei einem Zwift Ride V2 ab Firmware 1.3 kann es nötig sein, die Lenkerknöpfe zuerst in der Zwift-App zu verbinden. Danach Zwift schließen und erneut in GPX Ride suchen. [BikeControl – Hinweise zum Zwift Ride V2](https://bikecontrol.app/blog/zwift-click-v2-with-other-trainer-apps/)

## Workouts

Unter **Fahrt wählen → Workout** findest du sechs Kategorien mit eigenen Symbolen. In **Erholung**, **Ausdauer**, **Tempo & Sweet Spot**, **Schwelle**, **VO₂max** und **Sprint & Anaerob** sind die Einheiten nach Dauer sortiert. Die Vorschau zeigt Ablauf und Zielwattwerte für die vorhandene FTP aus dem Fahrprofil. Das FTP-Feld in der Vorschau gilt für die ausgewählte Einheit.

Über **Bis 30 Minuten** kommst du direkt zu den kürzesten Einheiten. Die Liste zeigt Dauer, Trainingskategorie und Leistungsprofil. Beispiele sind **Control the Burn** (15 min 20 s), **At/Overs** (20 min) und **Emily’s Short Mix** (30 min).

Leistungsrampen werden in GPX Ride als gleichmäßige Abschnitte mit mittlerem Wattziel gefahren. Trittfrequenzangaben im Ablauf sind Hinweise.

Tippe in der Vorschau auf **Strecke wählen**, such dir eine Runde aus und bereite die Einheit mit **Workout öffnen** vor. Vorausgewählt ist immer der Silbersee.

- **Silbersee** führt auf 1,07 km Asphalt am Bergsee entlang.
- **Costa Serena** ist eine fiktive Mittelmeerküste mit 2,38 km pro Runde. Sie führt über Hafenpromenade, Wachturm, Strand, Leuchtturm und Steinbrücke und zurück durch Zypressen, Olivenhaine und ein Dorf.

Beide Strecken sind eben, und nach jeder Runde geht es durchgehend weiter. Die 3D-Modelle sind offline verfügbar. Über **2D** und **3D** wechselst du jederzeit die Ansicht. Die App merkt sich die Auswahl je Fahrerprofil.

Zielwatt, aktuelle Watt und die Restzeit des laufenden Intervalls stehen groß nebeneinander. Im Querformat öffnet das Symbol mit den vier Ecken die 3D-Welt im Vollbild. Dort stehen diese drei Werte mittig über der Strecke. Die Restzeit des gesamten Workouts, Trittfrequenz und Puls findest du oben. Unten zeigt das Balkenprofil die Wattvorgaben mit dem aktiven Abschnitt und der aktuellen Position im Workout. Über das Eckensymbol oder die Zurück-Geste kehrst du zur geteilten Ansicht zurück. Der Puls erscheint auch in der geteilten Ansicht, sobald der Pulsmesser Daten liefert.

Die Zeit steuert die Blockwechsel, und du fährst im manuellen Modus mit der Leistung deiner Wahl. Die Hinweise neben der Live-Leistung erscheinen bei längeren Abweichungen. Die Toleranz beträgt 10 % des Ziels, mindestens 10 W. Nach einem Blockwechsel hast du acht Sekunden Zeit, dich einzupendeln. Start, Pause und Stopp findest du unten links. Beide Restzeiten stehen während einer Pause still.

Im Ergebnis stehen Soll- und Ist-Leistung pro Abschnitt und die gemessene Zeit im Zielbereich. Du kannst auch eine vorzeitig beendete Einheit speichern. Über **Gespeicherte Einheiten** auf der Workout-Vorschau öffnest du die früheren Ergebnisse dieses Fahrerprofils.

## Entwickeln und prüfen

Die Workout-Strecken entstehen mit Python 3.12 ohne Zusatzpakete über `python tools/build-silbersee.py` und `python tools/build-costa-serena.py`. Gemeinsame Geometrie und GLB-Export liegen in `tools/workout_world.py`. Die Skripte schreiben `model.glb` und `track.bin`. Das Vorschaubild `preview.jpg` ist ein Ausschnitt aus der Fahransicht.

Die [Projektübergabe für weitere Chats](AGENTS.md) fasst Code-Einstieg, Release-Ablauf und offene Hardwaretests zusammen.

Neue Funktionen sammeln und im Dummy-Emulator prüfen. Ein neues Handy-Release mit **GPX-Ride.apk** und erhöhter Versionsnummer erst erstellen, wenn der Projektbesitzer es ausdrücklich beauftragt.

Die Silbersee-Welt und ihre Fahrlinie lassen sich mit `python tools/build-silbersee.py` reproduzieren. Der Generator verwendet die Python-Standardbibliothek und braucht keine Kartendaten. Im Dummy bewegen **Bild ab/auf** und **Pfeil rechts/links** die 3D-Vorschau vor dem Start entlang der Runde. **Pos1** springt zurück.

Unter Windows startet dieses Kommando die Test-App im Android-Emulator. Es baut den aktuellen Stand, übernimmt die Installation im Emulator und öffnet die App. Nach einer Änderung denselben Befehl erneut ausführen.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\run-dummy.ps1
```

Im Dummy kannst du GPX-World-Pakete aus der Tourenbibliothek mit simulierten Fahrdaten testen. Die eingebaute Teststrecke **Werne in 3D** ist unter **3D-Teststrecken** verfügbar.

In **GPX Ride Dummy** kann die Beispielstrecke oder eine beliebige GPX-Datei als Testfahrt gestartet werden. Fahrdaten, Puls und Gangwechsel sind simuliert. Mit **-Gpx** kann das Skript eine Datei in den Emulatorordner **Downloads / GPX-Ride** kopieren. **-Avd** wählt ein bestimmtes virtuelles Gerät.

Importierte Strecken verwenden im Dummy dieselbe 3D-Berechnung auf dem Gerät wie der Trainer-Build. Die grob abgetastete Schauinsland-Beispielstrecke ist für die Kartenansicht vorgesehen.

Für einen Test der automatisch erzeugten Bergstrecke importiere [Ebringen als GPX](app/src/dummy/assets/ebringen/route.gpx) über **Touren → GPX importieren**. An der Kuppe und in der Abfahrt ist das Fernterrain sichtbar.

Im Dummy öffnet **Touren → Freiburg in 3D** die Kreuzung Stühlingerstraße/Klarastraße. **Touren → Bergstrecke in 3D** startet die rund 730 Meter lange Testfahrt auf der Schönbergstraße und der Ebringer Umgehungsstraße. Sie führt über eine kurvige Steigung zur Kuppe bei den Berghauser Matten und weiter in die Abfahrt. Filament bewegt die Kamera auf Augenhöhe entlang der Strecke. Mit **3D** öffnest du die Fahreransicht. Das Kartensymbol bringt dich zurück zur Karte. Beide vorbereiteten Modelle stehen offline zur Verfügung. Beim Start eines neuen Emulators aktiviert das Skript die Grafikbeschleunigung des Rechners. [Filament](https://github.com/google/filament)

Neben jeder vorbereiteten `route.gpx` liegt eine `crossfall.txt` für die Fahrbahnmarkierungen. Jede Zeile enthält die Querneigung in Promille, positiv nach rechts ansteigend. Die Werte sind gleichmäßig von Streckenstart bis Streckenende im Abstand von etwa zwei Metern verteilt. Sie stammen aus dem Höhenunterschied der Asphaltflächen 1,8 m rechts und links der Spur im unkomprimierten Modell. Bei einem neuen Export die GPX-Höhen und die Querneigung gegen das Modell prüfen. Für importierte Strecken speichert die App die Querneigung direkt im 3D-Cache. Ältere Cache-Abschnitte ohne diesen Wert verwenden eine waagerechte Querlinie.

Die beiden Modelle wurden mit OSM2World 0.4.0 aus OpenStreetMap-Auszügen erzeugt. Für das Gelände nutzt der Export `NaturalNeighborInterpolator` mit den auf drei Bogensekunden heruntergerechneten Mapzen-Höhenkacheln. gltfpack komprimiert die GLB-Dateien und begrenzt ihre Texturen auf 256 Pixel. [OpenStreetMap-Mitwirkende](https://www.openstreetmap.org/copyright) · [OSM2World](https://osm2world.org/) · [Mapzen Terrain Tiles](https://registry.opendata.aws/terrain-tiles/)

- Freiburg umfasst 47.99355° bis 47.99715° Nord und 7.8349° bis 7.83965° Ost. Die Höhenkacheln sind N47E007 und N48E007. Ein direkt auf der Strecke kartierter Baum ist im Modell ausgeblendet.
- Ebringen umfasst 47.9478° bis 47.9588° Nord und 7.7790° bis 7.7958° Ost. Die Höhenkachel ist N47E007. Die Strecke folgt den OpenStreetMap-Wegen 236129924, 45566472, 236082693, 236082692 und 236050662. Ihre GPX-Höhen sind in Abständen von höchstens neun Metern auf der modellierten Fahrbahn abgetastet.

Beim erneuten Ebringen-Export wird [ClipRoadTerrain.java](tools/ClipRoadTerrain.java) zwischen OSM2World und gltfpack ausgeführt. Der Schritt schneidet Gelände aus dem asphaltierten Bereich und verbindet die Schnittkante auf Fahrbahnhöhe. Er setzt außerdem die exportierten Materialien für Laub und Fahrbahnmarkierungen auf matt.

```powershell
java -cp 'build/osm2world/lib/jts-core-1.19.0.jar;build/osm2world/lib/gson-2.11.0.jar' tools/ClipRoadTerrain.java build/ebringen-height.glb build/ebringen-clean-raw.glb
```

- Die Android-Studio-Variante **dummyDebug** verwendet die eigene App-ID **de.gpxride.dummy** und eigene Einstellungen.
- Das Projektverzeichnis in Android Studio öffnen. Für Gradle sind JDK 17, Gradle 8.13 und Android SDK 36 vorgesehen. Die Variante **trainerDebug** startet mit der GPX-Auswahl. **demoDebug** enthält die Beispielstrecke.
- Unter Windows erzeugt **build-apk.ps1 -TrainerOnly** mit JDK 17 sowie SDK-Plattform und Build Tools 36.0.0 die signierte **build/GPX-Ride.apk**. **build-apk.ps1** erzeugt die Variante mit Beispielstrecke unter **build/GPX-Ride-debug.apk**. Beide verwenden dieselbe App-ID und denselben lokalen Debug-Schlüssel. Das Skript nutzt die Umgebungsvariablen ANDROID_HOME und JAVA_HOME.
- **checks/run.ps1** prüft GPX-Import, virtuelle Fahrphysik und BLE-Nutzdaten auf dem JDK.
- Android-Emulatorprüfung auf API 36 mit GPX-Dateiauswahl, 6-%-Profil, OpenStreetMap, Demo und Hoch-/Querformat. Pulskopplung, Live-Anzeige und Verwerfen veralteter Messwerte sind mit einem simulierten Bluetooth-Pulsmesser geprüft.

## Schnittstellen

Auf Geräten mit dem Zwift-Trainerdienst überträgt die App die Steigung und das virtuelle Übersetzungsverhältnis getrennt. Wenn der Trainer ausschließlich FTMS anbietet, berechnet sie den Widerstand aus Streckensteigung und Gang. In beiden Fällen zeigt die App die Steigung aus dem GPX-Profil. Fehlende Trainerdaten pausieren eine laufende Fahrt.

- [Bluetooth SIG – Fitness Machine Service](https://www.bluetooth.com/specifications/specs/fitness-machine-service-1-0-1/)
- [Bluetooth SIG – Heart Rate Service](https://www.bluetooth.com/specifications/specs/heart-rate-service-1-0/)
- [Zwift Ride – Bluetooth-Protokoll](https://www.makinolo.com/blog/2024/07/26/zwift-ride-protocol/)
- [Zwift-Trainer – Bluetooth-Protokoll](https://www.makinolo.com/blog/2024/10/20/zwift-trainer-protocol/)
- [OpenStreetMap – Kartenkacheln](https://operations.osmfoundation.org/policies/tiles/)

