# CLAUDE.md – Northstar, the navigator

Offroad-Motorradnavigation für Android (Kotlin, Jetpack Compose, Mapsforge). Offline-Karten (OpenAndroMaps),
GPX-Tracks folgen, große Bedienelemente für Handschuhe. Kein Konto, keine Cloud, kein Tracking.
Details: `README.md`, Modul-Architektur: `MODULES.md`, Lizenzen: `THIRD_PARTY.md`.

## Arbeitsweise

- Der Code liegt im GitHub-Repo `duc985/Northstar-Offroad-Navigation` (Branch `main`), **öffentlich** seit 24.12.2026: auch Commits, Branches und Pull Requests sind für jeden sichtbar. Keine Secrets, Keystores, APKs, Karten oder Tracks committen.
- Entwicklung unter Windows: `gradlew.bat …` statt `./gradlew …`.
- Antworten an den Nutzer auf Deutsch; Code, Kommentare und Commit-Texte auf Englisch wie im bestehenden Code.

## Build und Tests

Voraussetzungen: JDK 17+, Android SDK (compileSdk 37), minSdk 29.

```sh
gradlew.bat assembleDebug                  # Debug-Build (mit "Simulate ride")
gradlew.bat test lint                      # alle Unit-Tests + Lint
gradlew.bat :core:test                     # nur reine Logik (schnell)
gradlew.bat :app:testDebugUnitTest --tests "app.northstar.gpx.*"   # gezielt
gradlew.bat test -Pfuzz.iterations=20000   # tiefer Fuzz-Lauf
gradlew.bat :core:replay                   # Ride-Logs aus testdata/ridelogs gegen aktuellen Code
gradlew.bat assembleRelease                # signiert nur mit keystore/keystore.properties
```

- Tests laufen auf der JVM (JUnit 5); Android-Aufrufe liefern Defaults (`unitTests.isReturnDefaultValues`).
- Testpyramide: Logik als JVM-Test in `:core` (Regelfall). Abläufe von der Datei bis zum Ergebnis (Trackanalyse, Back to track, Dots
  on tracks) mit den künstlichen Dateien in `core/src/test/resources/fixtures/` (erfundene Orte im Atlantik, erzeugt von
  `tools/fixtures/make_fixtures.py`; nie echte Tracks). Kosten der BRouter-Profile rechnet `BrfProfile` in `RoutePenaltyTest` nach.
  Byways-Werkzeuge: `python3 -m unittest discover -s tools/overlays/tests` (braucht Pillow).
- Gerätetests (`app/src/androidTest`) nur für Android-Grenzen: Berechtigungen, Einstellungen sichern/laden, Drehen, Neustart. Nur im Emulator
  über `tools/device-tests.sh`, **nie** `connectedAndroidTest` (löscht die App samt Karten und Tracks vom Gerät; ist gesperrt).
- Gerätetests laufen im Debug-Build; was erst der Optimierer (R8) im Feldtest-/Release-Build kaputt macht, prüft `tools/optimized-test.py` (Teil von
  `tools/device-tests.sh`, allein: `tools/device-tests.sh optimized`) von außen über die Texte auf dem Bildschirm. Felder, die nur etwas festhalten (schwach gehaltene
  Listener wie bei SharedPreferences), brauchen `@Keep`, sonst entfernt R8 sie.
- CI: `.github/workflows/ci.yml` bei jedem Push (Unit-Tests, Lint, Debug-Build); `device-tests.yml` nur von Hand oder mit dem Label
  `device-tests` am Pull Request: vier Emulatoren nebeneinander (`SHARD`/`SHARDS` in `tools/device-tests.sh`; ein neuer Gerätetest muss dort eingetragen
  sein, sonst bricht das Skript ab). Die Tests müssen in jeder Reihenfolge laufen.
- Configuration Cache ist an (`gradle.properties`): Build-Skripte dürfen beim Ausführen nicht auf `project` zugreifen. Einmal ohne: `--no-configuration-cache`.
- Handbuch: `docs/` (Englisch, Markdown, Sphinx + Furo), gebaut von Read the Docs bei jedem Push auf `main`; lokal
  `pip install -r docs/requirements.txt`, dann `sphinx-build -W docs docs/_build`. Deutsch: Texte in `docs/locale/de/LC_MESSAGES/*.po` (englische Zeile geändert = dort nachziehen, `sphinx-build -b gettext docs <pot>` und `sphinx-intl update -p <pot> -d docs/locale -l de`), gebaut mit `GUIDE_LANGUAGE=de` in den Unterordner `de/` (`.readthedocs.yaml`); Release-Texte bleiben Englisch. Handbuch-Text und Bilder kommen erst bei der
  Release-Vorbereitung dran, einmal pro Version: Ändert ein Pull Request etwas, das der Fahrer sieht, nur in dessen Text notieren, was in `docs/guide/`
  und an Bildern nachzuziehen ist. Bilder in `docs/images/` nie von Hand: `screenshots.yml` nimmt sie im Emulator auf und committet die geänderten;
  startet nur mit dem Label `screenshots` am Release-Pull-Request (in dessen Branch) oder von Hand, nie von selbst. Szenen in
  `app/src/androidTest/…/guide/GuideScreenshots.kt` (finden Knöpfe über ihren Text: umbenannte Knöpfe dort nachziehen), Demo-Tracks =
  öffentliche Byways in `androidTest/assets/guide/tracks.txt`. Von Hand sind nur `docs/images/fixed/` (US-Karten, Remote-Schaubild aus `tools/screenshots/remote-dashboard.html`) und
  das Video der Startseite (`docs/_static/features.mp4` mit `features-poster.jpg`, Version steht in der Bildunterschrift in `docs/index.md`).
  Die Routen in den Bildern sind echt: `tools/guide-screenshots.sh` legt die Routing-Datei von Wales (brouter.de) neben die Karte.
  `docs/screenshots/` gehört zum README. Letztes Kapitel = `docs/more/release-notes.md`: pro Version den Release-Text oben einfügen (ohne Quellcode-/SHA-Zeilen,
  Links ins Handbuch relativ) und "Published" bei der Vorversion nachtragen, falls es fehlt.
- Nach jeder Änderung an Abhängigkeiten die Checksummen erneuern:
  `gradlew.bat --write-verification-metadata sha256 assembleDebug assembleRelease assembleDebugAndroidTest test lint`
  (sonst schlägt der Build an `gradle/verification-metadata.xml` fehl).
- Version: bei **jeder** neuen APK hochzählen (ab 0.5: 0.5.1, 0.5.2 …) – `versionName` in `app/build.gradle.kts` und Dateiname immer
  gleich, `versionCode` jedes Mal +1. APK und zip nach `..\apk\`: `Northstar-<version>-<JJJJ-MM-TT>-<HHMM>-fieldtest.apk`.
- App-ID `io.github.duc985.northstar` (seit dem Umstieg für F-Droid, vorher `app.northstar`), nie wieder ändern; Code-Paket und
  `namespace` bleiben `app.northstar`. `fieldtest` und `release` werden mit dem Release-Schlüssel aus `keystore/` signiert (nur auf
  dem Entwicklungs-PC und als Secret im Environment `release` von northstar-releases, nie ins Repo). Fehlt er, nimmt `fieldtest` den Debug-Schlüssel: solche APKs nie an Tester geben.
- Versionen für Tester baut der Workflow "Release" im Repo `duc985/northstar-releases` (Anleitung dort: `RELEASING.md`): nimmt `main`, testet,
  signiert nach Freigabe durch den Nutzer (GitHub-Environment `release`) und legt einen **Entwurf** mit `Northstar-<version>.apk` an (`assembleRelease`,
  gleiche APK wie F-Droid). Zu den Testern kommt er erst mit "Publish release"; das macht nur der Nutzer oder jemand auf seine ausdrückliche Freigabe.
  Danach kommt die Markierung `v<version>` in dieses Repo, genau auf den gebauten Commit (steht am Ende des Release-Texts); F-Droid soll neue Versionen daran erkennen.
- F-Droid: Der Release-Build muss reproduzierbar bleiben (gleicher Quellcode = gleiche APK; keine Zeitstempel, Pfade oder Git-Daten
  einbauen). Texte und Bilder für den Store-Eintrag liegen in `fastlane/metadata/android/en-US/` (`short_description.txt` höchstens
  80 Zeichen, kein Markdown); zu jeder Version gehört `changelogs/<versionCode>.txt` (höchstens 500 Zeichen, Englisch).
- Mapsforge und BRouter kommen von jitpack.io (nicht Maven Central).

## Projektstruktur

```
:core               reines Kotlin, kein Android: GPX, Track-Matching, Navigation (nav/), Geoid, SunTimes, Ride-Log-Format
:module-api         was Feature-Module nutzen dürfen: NorthstarModule, ModuleHost, MapOverlay, StatusChip, UI-Bausteine, Theme (Inter)
:app                die App: map/, location/ (NavService), download/, gpx/, screen/, ui/, settings/, modules/Modules.kt
:modules:recording  Fahrt aufzeichnen (GPX-Export)
:modules:ridelog    Ride-Log für Feldtests (Debug-Modul)
:modules:autostart  Start beim Booten (fest verbaute Navi-Tablets): BootReceiver reagiert schon auf LOCKED_BOOT_COMPLETED, wartet auf
                    das Entsperren und ruft AppStarter.ensureStarted() (NorthstarApp wartet im gesperrten Zustand); fehlende Erlaubnis
                    zeigt NorthstarModule.attention() rot am Schalter (ui/ModuleAttentionUi.kt)
:modules:remote     Lenker-Fernbedienung DMD Remote 2 (DMD-Kabel-Broadcast oder Bluetooth-Tasten), andere Remotes per Anlernen
                    (core/remote/RemoteKeyMap.kt, Seite RemoteKeysUi.kt, Prefs "remote"); gezeigt in Settings › Remote (ui/RemoteSection.kt);
                    Tastenlogik in core/remote/RemoteInput.kt, Ausführung in app screen/RemoteSync.kt,
                    Bluetooth-Tasten auch in Popups (Dialoge, Menü-Sheet = eigene Fenster) über app RemoteKeyRouter.kt;
                    Joystick = gelber Rahmen auf beiden Dashboards, im Menü und in jedem Popup (app screen/RemoteFrame.kt), nur auf der Karte
                    allein verschiebt er sie; ein Ausschlag = ein Schritt, der nächste erst nach der Mitte (core remote/StickGate.kt);
                    A = drücken, B = zurück; Rückfragen nur als Popup oder den Fokus mitnehmen (sonst ist der Rahmen weg). Zurück im Popup (Back über den Back-Dispatcher des Dialogs,
                    ein injizierter Back-Key wirkt mit Predictive Back nicht); Anlernen tauscht bei Konflikt (RemoteKeyMap.teach),
                    gelber Fokusrahmen = FocusFrameIndication (module-api ui/FocusFrame.kt, über NorthstarTheme); Knöpfe von Material zeigen ihn
                    nicht von selbst: `app.northstar.ui.IconButton` bzw. `Modifier.framedOnFocus`; Rückfrage in einer Liste: `rememberQuestionFrame` (Zurück/B schließt dann nur die Frage);
                    das Fadenkreuz überspringt der Rahmen auf den Dashboards (A ohne Rahmen öffnet dessen Menü);
                    A lang = Menümodus: der Rahmen geht auch auf der Karte allein, zuerst auf den Pin der Fahrt-Box (`RemoteFrame.showOnMap`; vom Parkplatz des Fokus finden Pfeiltasten keinen Knopf);
                    Zeile, die selbst ein Knopf ist und weitere Knöpfe enthält: `Modifier.buttonsInside()`, sonst kommt der Rahmen nicht hinein
                    BMW Wonder Wheel über WunderLINQ (Bluetooth-Tastatur, Modus "Default"): Schalter auf der Remote-Seite (Prefs "remote" `wheel`,
                    eigene angelernte Tasten `wheelKeys`), Logik core/remote/WheelInput.kt: Drehen zoomt auf der Karte, mit Rahmen/Menü/Dialog Knopf für
                    Knopf (ohne StickGate, jede Raste zählt); alle anderen Remotes sind dann aus, auch das DMD-Kabel (`keys` bleibt gespeichert)
:modules:brouter    Offline-Routing zum Ziel mit eingebautem BRouter-Kern (`brouter-core` von jitpack, eigene Profile in assets/brouter, `lookups.dat`
                    muss zur BRouter-Version passen): BRouterEngine (ohne Android, Test mit erfundenem Straßennetz), läuft im eigenen
                    Prozess `:routing` (RoutingService; NorthstarApp startet dort nichts). Immer an (`alwaysOn`), ohne Schalter und Seite:
                    die Routing-Dateien (.rd5, 5°×5°, brouter.de) kommen mit jeder Karte (`mapCompanion` der Modul-API → RoutingFiles,
                    SegmentStore; geladen in app `download/DownloadService.kt`, Größe vorab aus dem Anfang der Karten-ZIP über core
                    `download/MapZipHeader.kt`, Abfrage/Liste `ui/CompanionCard.kt`). Fehlt eine Datei für eine Route: Knopf an der Zielkarte
                    (`screen/MissingRoutingFiles.kt`). Welche Kacheln eine Karte braucht: core `route/RoutingTiles.kt` mit `regions.txt` aus
                    `tools/routing/make_regions.py`; Ablage `<files>/brouter/`
:modules:graphhopper Online-Routing + Online-Adresssuche über die GraphHopper Directions API (eigener API-Key)
:modules:publiclands US-Overlays: USFS Motor Vehicle Use Map (MapServer-Export je Kachel, Zoom 11–14, 512 px) und BLM Surface
                    Management (Kachelcache, Zoom 6–12), beide Overlays standardmäßig aus, halbtransparent (30–60 %, Standard 40 %) über `mapOverlay`; nur offline aus
                    `<files>/publiclands/<layer>/<z>/<x>/<y>.img`, geladen per "Download visible area" (sichtbarer Kartenausschnitt aus dem
                    letzten Overlay-Frame); Kachel-Logik in core `publiclands/PublicLandTiles.kt`, Prefs "publiclands" (im Backup);
                    gezeigt am Ende von Settings › Map (ui/PublicLandsSection.kt); wie Remote und LoRa nicht auf der Seite "Functions" (`ui/RailModules.kt`)
:modules:overlays   "UK byways" (BOATs, 8 Regionen): MBTiles-Pakete (Zoom 8–14) aus dem öffentlichen Repo `duc985/northstar-overlays`
                    (raw.githubusercontent.com), geladen erst wenn der Fahrer eine Region einschaltet oder "Check for updates" tippt;
                    PackStore (Liste + Dateien, SHA-256), PackSource (URL), RegionOverlay (unter den Tracks, `belowTracks`), TrackDots
                    (grüne Punkte auf Tracks, `trackOverlay`; Logik core `overlay/TrackStretches.kt`); Quellen/Lizenzen in About über
                    `credits()`. Pakete bauen: `tools/overlays/build_pack.py` + `datasets.json` (Lizenzfreigabe und Sperrungen mit Beleg),
                    dann `manifest.json` nach `modules/overlays/src/main/assets/overlays/` kopieren. Prefs "overlays" (im Backup);
                    gezeigt am Ende von Settings › Map (ui/OverlaysSection.kt)
:modules:group      Gruppenfahrt über LoRa: eigener Meshtastic-Node per Bluetooth LE (MeshLink.kt, GATT-Phone-API Firmware 2.x),
                    Mitfahrer als Marker (letzte Position bleibt, wird blasser/grau), 4 Schnellmeldungen + Treffpunkt im
                    MapPanel über der Kartenleiste, Mitglieder (Node-ID → Name/Farbe) in Prefs "group" (im Backup);
                    Protokoll und Logik in core `mesh/` (eigener Protobuf-Leser, Funkpakete = nicht vertrauenswürdig → MeshFuzzTest);
                    Debug-Build: "Demo riders" auf der Modulseite simuliert Mitfahrer ohne Funk. Kein USB-Serial (bewusst).
                    Gruppe = Meshtastic-Kanal (Name + eigener 256-bit-Schlüssel) als SECONDARY in einem freien Slot des
                    Nodes (GroupSetup.kt, core `mesh/MeshChannels.kt`): "Create group" schreibt per AdminMessage set_channel
                    (vom verbundenen Telefon ohne Session-Key, Primärkanal bleibt), QR-Code/Link im Meshtastic-Format
                    `meshtastic.org/e/?add=true#…` (ZXing; auch mit der Meshtastic-App scanbar), "Leave group" leert den Slot.
                    Nur der Gruppenname liegt in Prefs "group" (groupName), der Schlüssel nur auf dem Node. Positionen,
                    Schnellmeldungen und Treffpunkte gehen auf den Gruppenkanal, sonst Kanal 0. Links = nicht vertrauenswürdig
                    (MeshFuzzTest). Mit echtem Node ungetestet (Testgerät: Elecrow ThinkNode M1, 868 MHz, ab Januar 2027).
:modules:camera     Insta360- und GoPro-Kameras per Bluetooth LE starten/stoppen (Insta360: inoffizielles Protokoll, erprobt nur mit Ace Pro 2; GoPro: "Open GoPro",
                    Test-App erprobt mit GoPro Max; X5, HERO und zwei Kameras offen). Ein "Add camera" für alle: Hersteller = `CameraMaker` in core
                    `camera/PairedCamera.kt` (GoPro am Dienst FEA6; am Namen nur, wenn schon mit Android gekoppelt). Der Ablauf kennt nur `CameraTalk` (core `camera/CameraTalk.kt`: Insta360 =
                    `CameraSession`, GoPro = `gopro/GoProTalk.kt`; ungetestete GoPro-Modelle nennt die Karte, Liste `TRIED`). GoPro braucht die Android-Kopplung und kein
                    Wecksignal, jede Verbindung weckt sie (`GoProRadio.kt`/`GoProBleLink.kt`); während der Aufnahme meldet sie immer "busy".
                    Ablauf je Kamera in core `camera/CameraKeeper.kt` auf eigenem Thread (wecken, verbinden, starten, freigeben; startet nie wegen einer
                    neuen Verbindung, verlorene Verbindung während der Aufnahme = "unknown", nie "stopped"), Entscheidungen und gespeicherte Kameras in
                    core `camera/PairedCamera.kt`, Bluetooth in `BleRadio.kt`/`BleLink.kt`, Zustand und Einstellungen in `CameraHub.kt` (Prefs "camera" im
                    Backup, "cameraState" nicht). Kachel je Kamera über `MapTiles`, kurze Meldung über `mapNote`, Remote über `onRemotePress`
                    (A zweimal, wenn die Karte folgt und kein Knopf gerahmt ist, oder B halten, dann kein Wegpunkt). "Keep camera ready" hält die Verbindung
                    nur während der Fahrt (bis 5 min nach dem letzten Meter). Bei einem Startversuch nicht gefunden (`CameraView.away`): Kachel geht nach 10 s weg (`CameraHub.hidden`),
                    nie nach einer Verbindung, die während der Aufnahme verloren ging. Debug-Build: "Demo Cam", "Silent Cam", "Far Cam" und "Demo GoPro" unter "Add camera".
                    Gezeigt in Settings › Camera (ui/CameraSection.kt)
:modules:phone      "iPhone messages": Nachrichten und Anrufe eines iPhones als Banner im `MapPanel` (unter den Warnungen; 5 s, Anruf solange es klingelt; Tipp blendet aus),
                    über Apples Dienst ANCS (Bluetooth LE, das iPhone ist der Server), nur anzeigen. `PhoneLink.kt` = Verbindung auf eigenem Thread (Fehler dort beenden
                    nur sie), `PhonePairing.kt` = erstes Koppeln (Tablet sucht oder lässt sich finden; Kameras und LoRa-Nodes nie koppeln), `PhoneHub.kt` = Zustand.
                    Protokoll, Banner-Regeln und App-Schalter in core `phone/` (`PhoneApps`: Messenger an, alles andere erst nach Einschalten). Prefs "phone" im Backup,
                    "phoneDevice" (Adresse des iPhones) nicht; Namen und Texte nie speichern oder loggen. Debug-Build: "Demo message"/"Demo call".
                    Gezeigt in Settings › iPhone (ui/PhoneSection.kt)
:cameratest         eigene kleine App in `tools/cameratest/` (nicht Teil von Northstar): prüft Insta360 X5/Ace Pro 2 per Bluetooth LE (Start/Stop,
                    Status, Akku) mit Bericht zum Zurückschicken; Protokoll und Ablauf in core `camera/` (inoffiziell, Quellen im README dort)
:goprotest          ebenso für GoPro (HERO9 bis HERO13, gedacht für die HERO13) in `tools/goprotest/`: koppeln, Start/Stop, wecken, Bericht; Protokoll und
                    Ablauf in core `gopro/` nach der offiziellen Schnittstelle "Open GoPro" (Quellen und Messwerte im README dort). Erprobt mit einer GoPro Max, HERO13 offen
:phonetest          ebenso in `tools/phonetest/`: zeigt Nachrichten und Anrufe eines iPhones über Bluetooth LE (Apples Dienst ANCS, ohne iPhone-App),
                    drei Wege zum Koppeln, Bericht ohne Namen und Texte; Protokoll, Ablauf und Banner-Regeln in core `phone/` (nicht vertrauenswürdig →
                    `PhoneTest`). Erprobt mit einem iPhone am Nor7 (Weg 1: Nachricht, Anruf, Bluetooth aus/an); daraus wurde `:modules:phone`
```

Routing zum Ziel: Logik in `core/…/core/route/` (Route, Maneuver, RouteGuidance, RerouteGate, Antwort-Formate von
BRouter/GraphHopper, eigener JSON-Leser in `core/json/`), Ablauf in `app/…/routing/RouteNavigator.kt`, Anzeige in
`screen/RouteUi.kt` (Offline/Online-Knöpfe unter der DestinationCard, `rememberHints` = die nächsten zwei Hinweise) und `ui/HintBox.kt`. Der Fahrer
wählt Offline oder Online immer selbst – nie automatisch umschalten. Die Route wird als `Northstar route.gpx` in die
Trackliste geschrieben und wie ein Track verfolgt; abseits der Route wird mit demselben Router neu berechnet. Mehrmals hintereinander wachsen die Pausen bis 2 min (core `RerouteGate`, kurz erst wieder nach 30 s auf der Route).
Die Fahrtrichtung geht als `heading` an BRouter (`direction` wirkt dort nicht), nur in Fahrt (`GpsFix.courseDeg`). Die letzte Route hilft BRouter beim Neuberechnen (`LastRoute.kt` im Modul), immer als "dirty": sonst hört er zu früh auf und führt manchmal einen großen Umweg.
Wenden am Start kostet rund 500 m (core `route/TurnRound.kt`): beginnt die Route gegen die Fahrtrichtung, sucht BRouter noch einmal mit einer Linie hinter dem Fahrer, die extra kostet. Dort nie sperren (`nogos`): dann legt BRouter den Start auf eine andere Straße.
"Start" auf einem Track routet zum Trackanfang und übergibt dort an den Track (`RouteNavigator.TrackRef`); eine
laufende Navigation wird in den Prefs "routing" gemerkt und nach einem App-Neustart neu berechnet. Endet die Route (Ankunft, `RouteNavigator.stop()`, weiter zu einem Track), verschwindet auch ihr Ziel (Pin und Karte). Als angekommen gilt auch, wer 20 s höchstens 60 m neben dem Ziel steht (core `route/ParkedThere.kt`). "Avoid motorways"/"Avoid toll roads"/
"Avoid bad ways" (`smoothness` ab very_bad) stehen im Profil-Menü (`ProfileButton`, Prefs "routing") und hinter den drei Punkten der Fahrt-Box
(`screen/RouteOptions.kt`, "Update route" rechnet die laufende Route neu), Logik in core `route/RouteAvoid.kt`: BRouter bekommt die
Schalter `avoid_motorways`/`avoid_toll`/`avoid_bad_ways` im Profiltext gesetzt (beide .brf deklarieren sie), GraphHopper ein Custom Model per
POST (`ch.disable`). "Prefer curvy roads" (`RouteAvoid.curvy`, selbe Stellen): BRouter kennt nur Tags, keine Kurven. Deshalb nennt das Profil dann ein eigenes Pfadmodell
(`modules/brouter/…/btools/router/CurvyModel.kt`, Bewertung core `route/Curviness.kt`): Geraden kosten mehr (`straightcost`, Straße ×3, Offroad ×2), Kurven zählen nur außerorts und nie im Kreisverkehr
(`curvescount`). Zu einer Tankstelle gilt es nie (`RouteAvoid.toward`). Bei einer neuen BRouter-Version `CurvyPath` mit deren `StdPath` vergleichen. Vermeiden = starke Strafe (Faktor ~10 bzw. Priorität 0.01), nie Verbot – sonst gäbe es oft keine Route.
Profile: Road, Offroad light/medium/hard (`RouteProfile`; medium heißt gespeichert weiter `OFFROAD`) = eine .brf mit `offroad_level` 1–3; online gibt es nur ein Offroad.
"Road blocked" (`routing/RoadBlocked.kt`, Logik core `route/RoadBlock.kt`): die nächsten 100 m/500 m/2 km als Kreise (`RouteAvoid.blocked`, BRouter `nogos`), der Umweg wird erst
gezeigt, "Take detour" übernimmt ihn. Auf einem Track führt er hinter die Sperrung und übergibt dort an den Track. Gilt nur für diese Navigation (auch nach einem Neustart);
wer selbst durch die gesperrte Stelle fährt, hebt sie auf (core `RoadBlock.Ridden`; nur bis zur Absperrung vorrollen nicht, dann fehlen allein dem Router die Kreise um das Motorrad: `clearOf`), und auf einem Track gilt der dann nach 100 m wieder als erreicht (`RoadBlocked.rejoinedAt`).
"Other route" (drei Punkte der Fahrt-Box, nur auf einer Route; `routing/OtherRoute.kt`, Fenster mit eigener kleiner Karte `screen/OtherRouteUi.kt`, Logik core `route/RouteChoice.kt`): zweite Route vom selben
Router (`RouteProvider.routes`: BRouter `alternativeIdx` 1, GraphHopper `alternative_route`), nur wenn sie wirklich anders ist; erst "Take other" wechselt. Die gewählte (`Active.chosen`, Prefs "routing") bleibt beim
Neuberechnen, bei einer Umfahrung und nach einem Neustart: dann wird von beiden die genommen, die auf der bisherigen Linie weiterführt (`RouteChoice.like`), sonst nur die beste gerechnet.

Remote im Emulator testen (Kabel-Weg): `adb shell am broadcast -a com.thorkracing.wireddevices.keypress --ei key_press 136`
und danach `--ei key_release 136` (19–22 Joystick, 66 A, 111 B, 136/137 Wippe). Bluetooth-Weg: `adb shell input keyevent 22`.

Wegweiser in `:app` (`app/src/main/kotlin/app/northstar/`) und `:core` – wo was liegt:

```
core/…/core/search/   Ortssuche als reine Logik: PlaceClassifier (OSM-Tags → Ort, Kategorien Tankstelle/Café/Hotel/Restaurant/Werkstatt; OpenAndroMaps kennt
                      nur Händler, `shop=motorcycle`/`shop=car`, keine reinen Werkstätten),
                      PlaceSearch (Treffer sortieren, nächste einer Kategorie), distanceLabel
search/               MapSearch (liest Namen/POIs aus den installierten Karten, POIs erst ab Zoom 16 vollständig), Destination (gewähltes Ziel, gespeichert;
                      Startpunkt fürs spätere Routing mit BRouter/GraphHopper)
map/                  alles, was Mapsforge zeichnet: NorthstarMap (Karte + Layer), TracksLayer (eigene POIs, Start/Ziel in `symbols` über den Kartensymbolen), PositionLayer,
                      DestinationLayer (Ziel-Pin), PoiIcons (Garmin-<sym> → eigene Symbole)
map/ Themen           MapTheme (Liste der eingebauten Themen + ThemeId), ThemeLoader (Thema laden, Elevate-Preset),
                      ThemeFiles (importierte .zip-Themen: Prüfung, Ablage, Löschen)
fuel/                 FuelTrip (Tankinhalt, Reichweite)
settings/             Settings (alle Einstellungen als SharedPreferences), ScreenOrientation (Landscape = Standard/Portrait/Auto, dazu
                      "Turn by 180°" = orientationFlipped, Settings › Dashboard). Android 16+ ignoriert feste Ausrichtung auf
                      Tablets: Manifest-Property PROPERTY_COMPAT_ALLOW_RESTRICTED_RESIZABILITY hebt das auf, solange targetSdk ≤ 36.
                      Der Tablet-Emulator ignoriert sie trotzdem (Display-Flag): `adb shell wm set-ignore-orientation-request false`.
                      Geräte, die den Wunsch ignorieren (DMD Nor7): `ApplyScreenOrientation` merkt es daran, dass sich der Bildschirm nicht dreht (oder sich später dreht, das Fenster aber nicht),
                      stellt auf Auto zurück und die Settings sagen es, ohne "Turn by 180°" (`deviceIgnoresOrientation`, Prefs "device", nicht im Backup)
screen/               Kartenbildschirm: NavigationScreen (Aufbau), MapOverlays (was über der Karte liegt),
                      Dashboard (7"-Querformat: Tempo- und Tankpanel; Tempo-Panel ohne Uhr/GPS – die stehen in der Statuszeile –, Kühlwasser/Batterie nur als farbige Werte: <60 °C blau, ab der Warntemperatur rot (Settings › OBD2 "Coolant warning", Standard 105 °C, Logik core `obd/CoolantWarning.kt`); <12,5 V oder >14,7 V rot; Tank-Zeilen mit grauen Symbolen, Reichweite mit "~" als Schätzung), DashBar (untere Knöpfe), PortraitBar (dieselben Knöpfe ohne Drehzahl/Tank: im Hochformat immer, mit Dashboard dazu Home und Map, auf Handys im Querformat bei eingeschaltetem Dashboard – das braucht ≥ 480 dp Höhe), RevScale (Drehzahlskala mit Tausender-Ziffern),
                      UprightDashboard (Dashboard im Hochformat, Tablet und Handy: Karte oben, Leiste mit Tempo/Kurve/Motorwerten auf jeder Seite, darunter die Seite, die
                      "Home" wechselt: Fahren, Tank, Apps; Maße, Mindestgrößen und Seitenfolge in core `UprightLayout.kt`, unter 520 dp Breite `narrow` = Handy: fünf Knöpfe,
                      ganze Karte über den Knopf auf der Karte; zu wenig Höhe = Karte mit PortraitBar wie bisher; der Rahmen der Remote beginnt dort auf "Home"),
                      ShrinkingGaps (Zeilen im Tankpanel rücken bei wenig Höhe zusammen, "Filled up" bleibt ganz),
                      DashGauges (Tank-Skala E–F mit Symbolen; Blau GAUGE_BLUE in jedem Akzent),
                      MapToolButtons (gemeinsamer ToolDialog; GPX/Lupe/Layer sitzen in der Popup-Leiste "Dock" in MapOverlays), SearchDialog (+ DestinationCard),
                      ThemeDialog (Kartenthema wählen/importieren), TopStatusBar (Statuszeile: schmaler eigener Streifen ganz oben, der Rest liegt darunter; links Akku, Uhr, Modul-Marker,
                      Sonnenuntergang, Mitte GPS + Höhe, rechts Bluetooth-Geräte: OBD2 aus den Settings, Module über `device` (Remote, LoRa),
                      blau = verbunden, grau = nicht; Darstellung in ui/StatusLine.kt. Ohne Motordaten (`Settings.engineData`) gibt es weder Drehzahlskala noch Motorzeile, Karte und Panels sind dann höher. Kein "OBD2" mehr an der Drehzahlskala, Adapter in Settings › OBD2)
                      AppsDashboard (zweites Dashboard: "Home" schaltet um – Karte + Lieblings-Apps + ein Widget, ohne Tempo/Tank/Drehzahl;
                      Schalter Settings › Dashboard "Apps dashboard"; Logik in apps/DashApps.kt (Favoriten) und apps/DashWidget.kt
                      (AppWidgetHost, Widget-ID in Prefs "dashWidget", nicht im Backup; Favoriten in Prefs "dashApps", im Backup))
ui/                   Menü: MenuSheet (Rahmen, Seiten, Zurück-Logik; Karten-, Modul- und About-Unterseiten),
                      MenuTracks (GPX-Seite, "Start" → screen/TrackStartDialog: zum Trackstart navigieren oder sofort folgen;
                      "Following" → Umkehren/Stop), TrackFigures (ⓘ-Trackinfo-Kacheln),
                      MenuSettings (zentrale Einstellungsseite, ⓘ oben rechts = About; links Kategorien-Leiste `ui/SettingsRail.kt`,
                      im Hochformat nur Icons; Werte als große Segment-Tasten, keine Schieberegler), DownloadPage, NavPanel, StatusLine,
                      TerrainCard (Höhendaten: "für alle Karten laden", Stand pro Karte, eigener .hgt-Ordner als Experten-Option).
                      Schalter "USGS 3DEP for the USA" (`Settings.usgsElevation`, Standard aus): US-Kacheln als 3DEP-1"-GeoTIFF laden,
                      auf dem Gerät in .hgt umwandeln (core `dem/GeoTiffDem.kt`, nicht vertrauenswürdig → GeoTiffFuzzTest), Ablage
                      `files/dem/usgs/` (ersetzt die SRTM-Kachel; `<Kachel>.none` = 3DEP hat keine Daten → SRTM); welche Kacheln fehlen:
                      core `download/TerrainTiles.kt`, Namen/URL `download/Usgs3dep.kt`. Kein 1/3" (10 m): Mapsforge-Hillshading rechnet
                      pro 1°-Kachel im RAM, das wären 120–470 MB.
module-api ui/        Depth.kt: Look Flat/Raised/Glass (Standard Raised) für Panels, Kacheln und Knöpfe.
                      RaisedButtons.kt: alle Knöpfe erhaben wie auf dem Dashboard – Button/FilledTonalButton/OutlinedButton/
                      TextButton/Switch gleichnamig zu Material, also `app.northstar.ui.Button` importieren, nie die aus
                      material3; Auswahl-Chips (Sortierung, Settings-Tabs, Segmente) = RaisedChip.
                      Auswahl aus festen Werten: `ChoiceChips` (ChoiceChips.kt, in den Settings `Segments`), nie eine eigene Reihe – bricht bei wenig
                      Breite oder großer Systemschrift in gleich breite Reihen um (core `ButtonRows.kt`). Schrift verkleinern immer messen, nicht
                      rechnen: Android vergrößert kleine Schrift stärker als große (`shrinkToFit` in `ui/SurfaceLeft.kt`).
                      Keine Startseite mehr: ☰ öffnet GPX, "Settings" die Einstellungen.
```

Fahrhilfen (Settings › Functions, oben "Riding aids", Schalter in `Settings`, standardmäßig an): roter
Kartenrahmen bei Off-Track; Tipp auf die vorhandene rote "to track"-Karte (NavPanel / Dashboard-Guidance) öffnet
"Back to track" (routet zum nächsten Trackpunkt) – kein zusätzliches Banner, keine Peilungszeile; "Fuel on track"-Warnung,
Tageslicht in der Statuszeile – UI in `screen/RidingAids.kt`, Logik in core `nav/FuelAhead.kt`,
`nav/TrackJoin.kt`, `Daylight.kt`. Ohne Track: nächste Tankstelle (Luftlinie, bis 50 km, Tipp = Info mit "Navigate here") in `screen/NearestFuelUi.kt`,
gelesen in `fuel/FuelStations.kt`, Logik in core `nav/NearestFuel.kt` (neu gelesen erst, wenn eine ungelesene Tankstelle näher sein könnte). Schneller Wegpunkt: Remote B halten → `screen/Waypoints.kt` schreibt in "My POIs" (kein
"Mark"-Knopf mehr). Punkt-Menü `screen/MapPoint.kt`: Karte verschoben (Hand/Joystick, `camera.follow` aus) →
Fadenkreuz in der Kartenmitte; Tipp darauf, Remote A oder langer Druck auf die Karte öffnet "This point" (Name,
"Save as POI", "Navigate here" = Ziel setzen + Route); Remote: A erneut/B schließt bzw. zurück zur Position. Tipp auf Track (auch den verfolgten) oder POI auf der Karte → Info mit
"Start" bzw. "Navigate here" (`screen/MapInfo.kt`), auch ein POI genau unter dem Fadenkreuz. Der Ziel-Pin liegt darüber und kommt zuerst: Tipp auf seinen Kopf (core `overlay/PinTap.kt`) öffnet `screen/DestinationInfo.kt`. Reihenfolge der Treffer in `TracksLayer.onTap`: eigener POI,
Hindernis des gefolgten Tracks (F/G/B ab Zoom 13 → `screen/ObstacleDialog.kt`, Logik core `nav/ObstacleAhead.kt`),
Karten-POI (gezeichnetes Symbol aus `map/SymbolLayer.kt`, was es ist: core `SpotLookup.placeAt`), Track (core `overlay/TrackTap.kt`), sonst Dock. Start-Dialog (`screen/TrackStartDialog.kt`): Richtung (Forward/Reverse), dann der Weg zum Track ("Navigate to the start", "Navigate to the nearest point", "Follow without navigation"; Vorauswahl core `nav/TrackStart.kt`: am Track (< 150 m) folgen, sonst zum Start), darunter nur die Knöpfe zum gewählten Weg; die anderen behalten unsichtbar ihren Platz, damit das Fenster nicht springt. Remote: A auf einem Weg setzt den Rahmen auf den Knopf, der ihn startet. Auto-Zoom
behält eigene Zoomschritte als Offset (`MapCamera.zoomOffset`). Vor neuen Funktionen prüfen, ob es sie schon gibt.

Ruhige Karte: Im Stand bleiben Position und Richtung stehen (core `nav/Standstill.kt`), der Kompass dreht die Karte nur, solange es noch keine
Fahrtrichtung gibt. Auto-Zoom-Stufen in core `nav/AutoZoom.kt` (unter 30 km/h wie im Stand, dann 55 und 75), der Übergang läuft in
`map/NorthstarMap.update` stufenlos (core `nav/ZoomGlide.kt`; nur dabei ist Mapsforges `FRACTIONAL_ZOOM` an). Erster Start mit Karte
(keine gemerkte Zoomstufe): Übersicht der ganzen Karte, mit der ersten Position einmalig auf Stufe 14 (core `nav/StartZoom.kt`); die unberührte Übersicht wird nicht gemerkt. Track zu Ende gefahren: Folgen endet
von selbst (core `nav/TrackFinish.kt`, `screen/TrackFinishSync.kt`), die nächste Etappe derselben Datei bleibt 5 Minuten als Angebot stehen.

Karten über der ganzen Karte: links `screen/LeftCards.kt` (Tempo, Abbiegungen, Kameras), rechts `screen/RightCards.kt` (Fahrt-Box, unten rechts "Elevation" **oder** "Track overview": nie beide,
das Einschalten des einen schaltet das andere aus, `Settings.elevationCard`/`overviewMap`). Tempo, Höhenprofil und Übersicht gibt es nie auf der kleinen Karte der Dashboards, Höhenprofil und Übersicht auch nicht auf dem Handy quer. Kameras: hoch und auf den Dashboards
unten nebeneinander, Tablet quer links, Handy quer unten rechts.

Dashboard ausgeschaltet, Querformat (`mapOnly` in `screen/MapOverlays.kt`): nur Karte, keine Knopfleiste. Der Dock (Tipp auf die Karte) ist der
einzige Weg zurück und hat dort zusätzlich "Back to dashboard" (schaltet die Einstellung wieder ein, nur wo das Dashboard Platz hat)
und "Settings"; er erscheint von selbst, sobald das Menü geschlossen ist.
GPX-Knopf im Dock: nur in der Akzentfarbe gefüllt, solange ein Track auf der Karte liegt (sichtbar, verfolgt oder für die Tankstelle verlassen); dieselbe Regel
wie beim Zeichnen: `screen/TracksOnMap.kt`.

Farben: Petrol dunkel (`NorthstarColors`: Night, Tile, Raised, `Inset` = in eine Kachel eingelassenes Feld), Symbole der Knöpfe immer in der
Akzentfarbe (`accentColors.ink`), nie jede in einer eigenen. Ein Knopf hat drei Gesichter (module-api `ui/ButtonFace.kt`, `Modifier.buttonFace`):
dunkel, gewählt (getönt, Rand im Akzent), unter dem Rahmen der Remote weiß mit dunkler Schrift (`FocusInk`); Schalter, Listen und Zeilen bekommen
nur den Rahmen. Grün/Gelb/Rot (`Trail`/`Warn`/`Danger`) sind Signale, Text darauf `OnSignal`; Kontraste prüft `AccentTest`.
Kurve: Zeichen auf Farbfeld (`CurveSign`), Hinweise immer zu zweit in einem Feld mit Trennstrich
(`ui/HintBox.kt`: `HintBox` auf der Karte, `HintPanel` in den Dashboards): oben der nächste, darunter "then" mit dem Abstand **von dort**, egal wie weit. Tracks: Kurven und
Kreisverkehre (core `nav/Hints.kt`), eigene Route: nur Abbiegungen (core `route/RouteHints.kt`; ein vom Router zerlegter Kreisverkehr zählt einmal, Kurven der Straße nicht).
Tankwarnung = ganze Karte, gelb (Reichweite < 30 km über der Tankstelle) oder rot (reicht nicht): Text core `nav/FuelNotice.kt`, ohne Flackern über
`FuelCheck.steady`, Anzeige `screen/FuelNoticeCard.kt` (im Tankpanel, sonst auf der Karte, dort per ✕ bis zur nächsten Stufe ausblendbar; Tipp öffnet die Tankstelle).
Tipp auf die Ankunft wechselt zur Restzeit und zurück (`Settings.timeLeft`, core `nav/TimeLeft.kt`), mit der Remote über die Zeile "Track end"
(nur noch ohne Fahrt-Box). Fahrt-Box (`ui/TripBox.kt`, `ui/NavPanel.kt` auf der Karte, `screen/TrackAhead.kt` auf den Dashboards): Ankunft, Restzeit, Strecke, Balken mit rotem Pfeil,
"unpaved left", Tankinhalt als Tropfen (nie Zapfsäule, das ist die Tankstelle), Pin = Wegpunkt hier, "End" fragt nach (`StopDialog`). Auf dem Weg zur Tankstelle hat sie auf der
ganzen Karte auch "Back to track"; die Zielkarte links fehlt dann. Eine Tankstelle, die schon das Ziel ist, steht dort nur einmal (core `FuelStation.isAt`). Auf der Route zu einer Tankstelle gilt diese überall als die nächste (core `NavState.toStation`), keine andere steht da und gelb gewarnt wird nicht; erst wenn die Reichweite nicht reicht, kommen rote Warnung und nähere Tankstelle. "paved" steht bewusst nicht da (Gesamtstrecke reicht).

Zur Tankstelle und zurück: Tipp auf "Fuel on track"/"Fuel nearby" öffnet die Tankstelle, "Offline"/"Online" startet die Route. Der verlassene Track mit Richtung
und Abzweigstelle bleibt in `routing/TrackDetour.kt` (Prefs "trackDetour", nicht im Backup, nach 36 h vergessen; Logik core `nav/LeftTrack.kt`), nur für Ziele der Art "fuel".
Stehen an der Tankstelle gilt als angekommen. Danach Karte `screen/BackToTrackCard.kt`: "Nearest point" (ganzer Track, auch schon gefahren; ab 100 m neben der Abzweigstelle, "skips"/"repeats") vor "Where you turned off", über 10 km oder wenn die Straße dorthin über die Abzweigstelle führt umgekehrt (`LeftTrack.nearestFirst`, `routing/WayBackCheck.kt` rechnet im Stand einmal offline, unterwegs beim Öffnen der Auswahl), mit demselben
Router; auf der Karte allein öffnet Remote A die Auswahl. ✕ fragt nach (`ForgetWayBackDialog`). Am Track folgt Northstar ab dieser Stelle weiter (`resumeAtM`), nicht ab dem nächsten Punkt irgendwo.
Fährt man auf dem Rückweg einfach am Track weiter, gilt er als erreicht, sobald die Route auf dem Track verlassen ist, sonst nach 100 m (core `nav/TrackRejoin.kt`).
Wird die Tankstelle erst kurz davor gewählt (unter 150 m), merkt sich Northstar den Track trotzdem: Route ab 60 m, näher gilt sie als erreicht. Das ✕ der Zielkarte beendet nur die Navigation
zu diesem Ziel, nie eine zum Track (`RouteNavigator.removeDestination`). Auswahl und "Back to track"-Dialog bleiben offen, bis die Route da ist, dann kommt eine Meldung: nie still enden lassen.
Was die Navigation tut und warum, steht ohne Orte und Namen im Logcat (`RouteNavigator.note`).
"Simulate ride" (nur Debug; in der ⓘ eines Tracks, `ui/SimulateRow.kt`, nie neben "Start") fragt nach, endet von selbst, sobald das GPS echte Fahrt meldet (core `nav/RealRide.kt`), und zählt nicht für Trips und Tank.

Tankstellen heißen überall "Fuel on track" (nächste am Track, Strecke am Track) und "Fuel nearby" (nächste rundherum, Luftlinie). Es steht immer nur eine da: "Fuel nearby" (mit Richtungspfeil) nimmt den Platz von "Fuel on track" ein,
wenn sie deutlich näher ist; auf der ganzen Karte in der Fahrt-Box, eigene Karte nur ohne Box und abseits des Tracks. Nur neben der Tankwarnung (die gilt der Tankstelle am Track) bleibt sie dazu stehen. Farbe bei "Fuel nearby":
Luftlinie × 2,5 (core `NearestFuel.MOUNTAIN_DETOUR`, an Pyrenäen-Routen gerechnet), der Vergleich zweier Tankstellen bleibt bei × 1,4.
Rückfragen `screen/ConfirmDialogs.kt` als eigenes Fenster (Remote: A/B): "Reverse" am gefolgten Track; "Stop following" auf der GPX-Seite; "Routing files are ready", wenn die App
während des Downloads geschlossen wurde (`routing/WaitingRoute.kt`, Prefs "waitingRoute", nicht im Backup) – startet dann nie von selbst.

Fadenkreuz: springt nach `Settings.crosshairSeconds` (Aus/10/30/60 s) ohne Bedienung zur Position zurück, auch im Stand
(`MapCamera.autoResume`; Menü oder Dialog offen = Countdown wartet). Ausnahme "auf Karte zeigen" (Track, POI, Suchtreffer: `MapCamera.showArea`, `viewing`): bleibt im Stand
unbegrenzt, beim Fahren zurück nach 30 s ohne Berührung (core `nav/MapReturn.kt`), dazu Knopf "Back to my position". Karten-POIs: Kachel "Map POIs" mit Zahnrad
(`screen/PoiCategoriesDialog.kt`), Kategorien in core `search/MapPoiCategory.kt`, ausgeblendet in `map/PoiHidingDataStore.kt`.
Elevate führt Tankstellen unter "shops": dieses Overlay ist in `ThemeLoader` immer an (sonst fehlen sie), Tankstellen haben
Vorrang vor Nachbarsymbolen. "Symbol size" (`Settings.poiSize`) gilt für eigene und Karten-POIs; `map/ThemeSymbols.kt` zeigt die
echten Symbole des Themas in den Settings.
GPX-Seite oben (`ui/GpxHeader.kt`) bewusst nur zwei Reihen, damit die Liste Platz hat: Titel mit Sync-Ordner/letztem Sync, Lupe (Suchfeld ersetzt den Titel) und Sync;
darunter Filter und Sortier-Knopf. Text zum Sync nur bei einem Problem (`FolderSyncState.problem`).
GPX-Seite: Karten für Tracks, POI-Dateien und einzelne POIs sind dieselbe Zeile `ui/GpxRow.kt`. Sync-Ordner: eine Ebene Unterordner unter
`tracks/` und `poi/` (z. B. Tagestrips) wird mit eingelesen, tiefere Ordner bewusst ignoriert; die Trackliste bleibt flach, der Ordner
kommt aus dem Sync-Pfad (core `gpx/GpxFolders.kt`) und erscheint als zugeklappte Gruppe mit +/− und Auge (`ui/GpxFolderRow.kt`).
In den Sync-Ordner nie direkt schreiben, nur über `SyncFolder.intoFolder` (GPX aus der Trackliste) oder `SafeReplace`: Android kann eine Datei dort nicht in einem Schritt tauschen. Vorher merkt sich Northstar
den Vorgang (core `gpx/FolderWrite.kt`, Prefs "sync_folder" `writes`), ein Abbruch wird beim nächsten Start oder Sync aus der Kopie in der Trackliste fertig geschrieben; was inzwischen aus der Cloud kam, gewinnt. Test: `SyncFolderBreakOffTest`.
Dateinamen aus Titeln immer über core `gpx/GpxFileName.kt` (Umlaute bleiben). Ein anderer Sync-Ordner fängt neu an (`SyncFolder.connect`): alle Aufnahmen werden hineinkopiert, die Trackliste bleibt.
Verschieben in einen anderen Ordner behält die lokale Kopie (gleicher Inhalt wird übernommen). Stift (Name + Symbol, `ui/PoiEditDialog.kt`), Mülleimer und
Auge sitzen an jedem POI (`ui/PoiRow.kt`), "My POIs" selbst hat nur den Pfeil. Ändern/Löschen in core `gpx/PoiFile.kt` (Ergebnis wird
zurückgelesen), Symbol als GPX-`<sym>` (`PoiSymbols.symOf`), Sichtbarkeit pro POI über Position + Beschreibung (`gpx/PoiVisibility.kt`).
Datei mit Tracks und POIs: der Mülleimer löscht nur den Teil, an dem er sitzt (core `gpx/GpxParts.kt`, Prefs "tracks" `removed_parts`); die Datei bleibt
ganz, damit Umbenennen oder POI-Änderungen nie eine halbe Datei in den Sync-Ordner schreiben. Erneuter Import oder Änderung dort bringt den Teil zurück.
Trip 1/2 (`screen/TripRow.kt`): Tippen markiert nur; der Knopf darunter heißt dann "Reset Trip …", ohne Markierung "Filled up" für den Tank (mit Rückfrage), nie beides (core `TripMarks.kt`; Markierung verfällt nach 15 s).
Trip-Verlauf (`fuel/TripLog.kt`, Logik core `TripHistory.kt`, Settings › System "Trip history"): gelesene Werte bei jedem Start, jeder Reset, in `files/trips/`; nie gesendet, nicht im Backup.
Tankbalken: 50-km-Segmente aus core `Fuel.kt` (`FuelGauge.segments`), alle gefüllten in der Farbe der Reichweite, der leere Rest neutral (Gelb und Rot nur, wenn sie stimmen). Ruhe beim Tanken: core `route/RerouteHold.kt`,
Tankstellen/Parkplätze aus der Karte über `routing/StopFinder.kt`. Aufnahme-Knopf in der Dock-Leiste = `mapButton` der
Modul-API: startet; läuft die Aufnahme, öffnet er das Feld `RecordingPanel.kt` (Distanz, Pause/Resume, Finish mit Rückfrage Cancel/Save, Add waypoint; bleibt offen bis ✕; die eigene Position rückt darüber, core `nav/LookAhead.kt`).
Pause = neues GPX-Segment, übersteht einen Neustart; Wegpunkte liegen bis zum Stoppen neben der Aufnahme (`.gpx.wpt`) und kommen dann
vor den Track in die Datei (core `gpx/RecordedWaypoints.kt`). Speicher voll: Chip "NOT RECORDING", jeder neue Punkt versucht es wieder (neues Segment); geschrieben wird nur über `GpxRecording.append` (ganz oder gar nicht), eine Datei ohne Ende wird beim nächsten Auflisten fertig geschrieben. Beim Stoppen entsteht neben dem Original eine "… clean.gpx" ohne GPS-Sprünge (core `gpx/TrackCleaner.kt`).
ⓘ einer Aufnahme (GPX-Seite `ui/RecordingRow.kt` und Modulseite → `RecordingInfo.kt` im Modul): Zahlen aus core `gpx/RecordingStats.kt`, Umbenennen über
`TrackRecorder.rename` (nimmt die "clean"-Kopie mit, behält das Datum; Kopie im Sync-Ordner über `onRenamed`). Angezeigter Name = Name im GPX, nicht der Dateiname.
Motorwerte statt vom OBD2-Adapter aus der WunderLINQ-App (Settings › OBD2, `wunderLinqData`, nur eine Quelle zugleich): `obd/WunderLinq.kt` hört
deren Broadcast (nicht vertrauenswürdig, Prüfung und Verfall in core `obd/BikeData.kt`: die App wiederholt alte Werte), Anzeige über `ObdHub.state`,
Reichweite über `FuelTrip.setBikeRange` (dann ohne "~"); keine Fehlercodes (`readsFaults`).
OBD2-Adapter: das Gespräch (Kennung, Abfragen, was bei fehlender Antwort gilt) steht in core `obd/ObdReader.kt`, app `obd/Obd.kt` macht nur Bluetooth. Drei fehlende Antworten in Folge =
Wert weg, nie ein alter; schweigt der Adapter ganz, wird neu verbunden. Getestet mit dem nachgestellten Motorrad `core/src/test/…/obd/SimulatedBike.kt` (`ObdReaderTest`): neue Fälle dort ergänzen.
OBD2-Fehlerspeicher: core `obd/Dtc.kt` (`DtcMonitor`: erst nach 2 min Motorlauf, Fehler zählt nach zwei Abfragen
in Folge), Motorlampe und Popup in `obd/EngineFault.kt` (nur auf dem Dashboard zwischen Kühlwasser und Batterie unten im Tempo-Panel, nicht auf der Karte;
nur mit eingeschalteten Motordaten (`Settings.engineData`), dann immer da: hellgrau ohne Fehler, gelb mit Fehler), Texte in `assets/obd_dtc_en.json`.

Absturzbericht: `crash/CrashLog.kt` (Handler, als Erstes in `NorthstarApp.onCreate`) schreibt nach `files/crash/`, die letzten drei bleiben; nach dem
Neustart einmal ein Hinweis auf der Karte, sonst Settings › System (`crash/CrashUi.kt`). Text und Ablage in core `crash/`. Der Bericht landet in
öffentlichen Issues: Meldungen von Exceptions nur aus der festen Liste in `CrashReport` (Laufzeitfehler von Java/Kotlin), nie eigene, sie könnten Orte
oder Tracknamen enthalten. Release-Builds sind deshalb nicht verschleiert (`-dontobfuscate`); genaue Zeilen: `retrace`, siehe `app/proguard-rules.pro`.

Settings-Datei: `settings/SettingsSync.kt` schreibt sie wenige Sekunden nach jeder Änderung in den Sync-Ordner und liest sie bei jedem Start (nur wenn neuer, Entscheidung in core
`settings/AutoSettings.kt`); je Gerät und App eine eigene Datei (`SettingsFile.kt`, Kennung übersteht die Neuinstallation). Übernommen wird immer erst beim Prozessstart, bevor etwas die
Settings liest (`takeIncoming`), auch bei "Load settings"; solange ein Download oder eine Aufnahme läuft (auch in Modulen: `NorthstarModule.running()`, core `settings/RestartHold.kt`), startet Northstar
dafür nicht neu, die Datei wartet auf den nächsten Start (`SettingsSync.waiting`); Trips und Tankstrecke setzt eine Datei nie zurück, auch nicht "Load settings" (fragt nach, `screen/LoadSettingsDialog.kt`). Kein "Save settings"-Knopf mehr, ohne Sync-Ordner keine Datei. Ist die eigene Datei nach einem Abbruch beschädigt (`AutoSettings.isWhole`), schreibt der nächste Start sie neu; eine neuere ganze Datei geht vor (`SettingsFileBreakOffTest`). Liegt im Ordner die Datei dieses Geräts von vor einer Neuinstallation, wird sie erst nach der Antwort auf "Use these settings?" überschrieben (`SettingsSync.question`, `SettingsFile.fromBefore`; ohne Antwort fragt der nächste Start wieder). Jede neue Einstellung gehört in
`SettingsBackup` oder mit Grund in die Liste in `SettingsBackupCoverageTest` (der Test schlägt sonst fehl).

SOS-Bildschirm (`screen/SosCard.kt`): schließt nur über "Close" oder Zurück, nie durch einen Tipp daneben. "Share position" teilt Text statt Bild (core `EmergencyMessage.kt`: reines ASCII, aktuelle Position passt in eine
SMS; ohne aktuelles GPS steht das mit dem Alter in der Nachricht). Position nur aus `location/LastPosition.kt` (zuletzt wirklich vom GPS gemessen, Logik core `nav/LastFix.kt`,
Prefs "lastFix", nicht im Backup), nie aus `Settings.lastPosition()` (nur die Kartenmitte für den nächsten Start) und nie aus einer simulierten Fahrt; gibt es keine, steht das groß da.
Über LoRa gehen auf Tippen nur aktuelle, gemessene Positionen hinaus (`GpsFix.forRadio`); nur "Breakdown / help!" nimmt auch eine alte mit, im Text mit ihrem Alter
(core `mesh/HelpMessage.kt`; das `[ns:sos]` bleibt am Ende, daran erkennen ältere Versionen die Meldung). Ohne GPS bleibt der letzte Fix stundenlang in `NavState.fix`: Was "hier" passiert
(Wegpunkt, Routenstart, Einstieg in den Track), prüft `GpsFix.isCurrent` bzw. `currentFix` (`screen/CurrentFix.kt`); eine Route wartet dann auf die nächste Position. Notrufnummern 112 und 911 immer beide mit Region zeigen, nie aus Position oder Gerät raten.

Rest des gefolgten Tracks nach Untergrund (paved, unpaved = gravel+unpaved+trail, unknown nie still zuschlagen): Logik in core `nav/SurfaceProgress.kt`,
Ankunft in core `nav/ArrivalEstimator.kt` (eigenes Tempo je Untergrund, ohne Pausen; gelernt in `location/RidePace.kt`), Anzeige `ui/SurfaceLeft.kt`
(NavPanel, Track-Info) und `screen/TrackAhead.kt` (Karte auf dem Dashboard); Schalter in Settings › Tracks (`ui/AheadSettings.kt`).

Kreisverkehre auf Tracks und Routen: Die OpenAndroMaps-Karten kennen kein `junction=roundabout`; core `nav/Roundabouts.kt` erkennt den Ring an der Form (kleiner runder
Kreis aus Einbahnstraßen) und zählt die Ausfahrten entlang des gefolgten Tracks. Unklar = keine Nummer, nie raten. Auf einer eigenen Route gilt die Nummer des Routers
(core `route/RouteHints.kt`). Liegt die Stelle, an der eine Route den Track erreicht, auf einem Kreisverkehr, geht die Route dort auf den Track über und mit ihm aus dem Ring hinaus
(core `route/RoundaboutJoin.kt`, app `routing/OntoTrack.kt`): sonst führt der Router einmal herum und zählt nur bis zu dieser Stelle. Nach jedem Router-Aufruf mit Ziel Track `RouteNavigator.ontoTrack`. Die Karte teilt Wege an Kachelgrenzen: Reste davon (`dropCutEnds`) zählen sonst als Straßen. Anzeige `ui/RoundaboutSign.kt`,
steht als nächster Hinweis da, egal wie weit (auf der ganzen Karte bei Tracks ab 1,5 km, wie Kurven). Biegungen im Ring sind keine Kurven (`CurveDetector(without = …)`), ein Abzweig davor wird nie verdeckt (`isFirst`).

Einheiten: intern ist alles metrisch; jeder angezeigte Text für Distanz, Tempo, Höhe, Temperatur, Uhrzeit, Tank und Verbrauch geht
über `units` (core `Units.kt`: `clock()` 18:05 / 6:05 PM, `volume()`/`consumption()` L und L/100 km / US-Gallonen und mpg), nie "km",
"°C", "L" oder ein eigenes "HH:mm" direkt schreiben. Auswahl in Settings › Units (`ui/UnitChoice.kt`), Geräte-Automatik in
`settings/UnitSettings.kt` (Uhr: 24-h-Einstellung des Geräts, Gallonen: nur US-System, nicht UK); nach einer Änderung wird der
Bildschirm neu aufgebaut. Gespeichert wird immer in Litern; die Gallonen-/mpg-Knöpfe rasten auf 0,1 gal / 1 mpg.

GPS-Start (core `nav/GpsStart.kt`): in den ersten 20 s nach dem Einschalten oder einer Lücke ab 10 s kann der Empfänger kilometerweit falsch liegen –
die Aufnahme lässt sie aus, und `nav/AltitudeFilter.kt` hält unplausible Höhen zurück. Angezeigt und aufgezeichnet wird `NavState.altitudeM`, nie
`fix.altitudeM` (Rohwert, nur fürs Ride-Log).
Den GPS-Dienst fordert `NavService.start` erst an, wenn der Hauptthread nach dem Aufbau des Bildschirms wieder mitkommt (core `CalmThread.kt`): Android beendet die App,
wenn der Dienst danach nicht binnen 10 s bereit ist. Geht Northstar vorher in den Hintergrund und wird GPS gebraucht, sofort (`startNow`).
Nach einem Trackwechsel gilt der letzte `NavState` noch für den vorigen Track: in der Oberfläche immer `NavState.on(track, reversed)` lesen (macht `NavigationScreen`).
Standort in Android erst nach dem Start eingeschaltet: Android 16 bedient eine Anfrage von vorher nie (`dumpsys location`: `{na} … (inactive)`), Android 14 schon.
`location/GpsRenewal.kt` fragt deshalb nach dem Einschalten neu an.

GPX-Dateien von und zu anderen Apps und Geräten (Quick Share): Android kennt keinen Typ für `.gpx` und meldet sie als `application/octet-stream` oder XML,
deshalb stehen diese Typen im Manifest bei VIEW und SEND (nicht BROWSABLE). Welche Datei importiert wird: `gpx/IncomingFile.kt`. Teilen über "Share GPX file"
in der Track-Info (`gpx/TrackShare.kt`, immer die ganze Datei) und in der Info einer Aufnahme; Test `ShareDeviceTest`.

Adresse eines POI (ⓘ in `ui/PoiRow.kt` → `ui/PoiInfoDialog.kt`): offline aus den Karten, gelesen in `search/SpotReader.kt`, Logik in core
`search/SpotLookup.kt`. Schalter in den Settings sind flache Kacheln (`ToggleTile` in `ToggleGrid`: breit zwei nebeneinander, sonst eine).
Akzentfarben: `NorthstarAccent` (Ice blue, Rally Red, Enduro Orange, Trail Green; keine Markennamen), gespeichert als Name ("accentName").
Trackfarbe: eigene Farbe pro Track (ⓘ, `ui/ColorRow.kt`) vor der gemeinsamen aus Settings › Tracks vor der automatischen (Farbe aus der GPX-Datei, core `gpx/GpxColors.kt`, sonst eine pro Datei); Ablage in core `gpx/TrackColors.kt`
und Prefs "tracks" (nicht im Backup, wie die Sichtbarkeit). Automatisch behält jede Datei ihren Farbplatz, auch wenn andere dazukommen oder gehen.
Der gefolgte Track und die Route sind breiter und kräftig blau (`TracksLayer.FOLLOWED`, nachts ein eigenes Blau mit hellem Rand, weil der Nachtfilter es sonst blass macht: core `TrackLook`), außer der Fahrer hat selbst eine Farbe gewählt; der eigene Standort ist ein roter Pfeil mit weißem Rand (`PositionLayer`).
Helle Trackfarben (Gelb) bekommen tags einen dunklen Rand und nachts eine Gegenfarbe zum Nachtfilter (core `overlay/TrackLook.kt`).
Untergrundfarben nur aus `TracksLayer.SURFACE_COLORS` (Karte, Legende und Trackinfo über `ui/SurfaceLegend.kt`).
"Track by surface": Blöcke in der Untergrundfarbe auf allen sichtbaren Tracks, nur abseits von Asphalt, dazwischen die Trackfarbe (core `overlay/SurfaceBlocks.kt`,
gezeichnet in `TracksLayer.drawSurface`); gelesen nacheinander im Hintergrund (`screen/SurfaceSync.kt`), gemerkt in `cache/surface/` (`data/SurfaceStore.kt`).

Startbildschirm: dunkel mit dem Logo über zwei Bergketten, ohne Wartezeit und ohne Bibliothek. Theme `Theme.Northstar` in `values/` (Android 10/11 als
Fensterhintergrund), `values-v31/` (Splash von Android 12+), `values-v33/` (Logo auch beim Autostart); bis die Karten offen sind, zeigt `screen/StartPicture.kt`
dasselbe Bild. `splash_icon.xml` nie von Hand ändern, sondern über `tools/splash/make_splash.py`; Farbe = `NorthstarColors.Night` (`SplashScreenTest`).

Neue Funktionen bekommen eine eigene Datei statt bestehende große Dateien zu verlängern; Logik ohne Android nach `:core`.

## Architekturregeln (nicht brechen)

- Navigations- und Geo-Logik gehört nach `:core` – ohne Android-Abhängigkeiten, damit sie auf der JVM testbar bleibt
  und `:core:replay` sie nutzen kann.
- Feature-Module hängen **nur** von `:module-api` ab, nie von `:app`. Der Core kennt Module nur über die Liste in
  `app/src/main/kotlin/app/northstar/modules/Modules.kt`.
- Module erscheinen nur an den festen Stellen der API (MenuCard, Page, statusChip, mapOverlay, notificationText,
  onFix, onNavigation, onTrack …). Neue Stellen nur, wenn ein konkretes Modul sie braucht. Module ändern nie die
  Core-Seiten (Tracks, Maps, Map style, Cockpit).
- Alle Module sind standardmäßig aus (Ausnahme `alwaysOn`: Offline-Routing, kommt mit den Karten); ein abgeschaltetes Modul führt keinen Code aus. Fehler in Modulen dürfen die
  Navigation nie stoppen.
- Einstellungen, die im Backup sind, immer über `settingsPrefs(name)` (module-api) lesen: Eine beschädigte Datei führt sonst bei jedem Start zum Absturz.
- Neues Modul: siehe "Adding a module" in `MODULES.md`.

## Produktprinzipien

- Offline zuerst: Netz nur für vom Nutzer gestartete Aktionen – Downloads (Kartenliste/Karten vom GWDG-Mirror,
  Höhendaten von AWS Open Data, optional USGS 3DEP für US-Kacheln von prd-tnm.s3.amazonaws.com) und, nur mit eingeschaltetem
  Modul "Online routing", Route/Adresssuche bei graphhopper.com, wenn der Fahrer "Online" tippt; nur mit Modul "US public lands"
  Kacheln von apps.fs.usda.gov (MVUM) und gis.blm.gov (BLM SMA), wenn der Fahrer "Download visible area" tippt; nur mit Modul "UK byways"
  Pakete von raw.githubusercontent.com (Repo northstar-overlays), wenn der Fahrer eine Region lädt oder nach Updates sucht; Routing-Dateien
  von brouter.de zusammen mit einer Karte, die der Fahrer lädt (abwählbar), oder wenn er sie für eine Route antippt. Keine Analytics,
  keine automatisch gesendeten Crash-Reports (der Absturzbericht bleibt auf dem Gerät, teilen kann ihn nur der Fahrer), keine weiteren Netzwerkziele.
- Schlank bleiben: Northstar ist ein Track-Navigator mit Navigation zu einem Ziel (Routing-Module), kein Routenplaner
  (keine Zwischenziele, kein Routen-Editor). Keine Sounds – Abbiegehinweise nur visuell.
- Bedienung mit Handschuhen und am Lenker: große Touch-Ziele, Hoch- und Querformat, Nachtmodus/hoher Kontrast.
- Akku und GPS: der Hintergrund-GPS-Dienst (`NavService`) läuft nur, wenn nötig.

## Sicherheit

- GPX-, ZIP-, Kartenkatalog- und `.map`-Dateien sind **nicht vertrauenswürdig** (Import über "Teilen mit Northstar").
  Parser-Änderungen immer mit den Fuzz-Tests (`fuzz/`, `GpxSecurityTest`) absichern und ggf. neue Fälle ergänzen.
- `testdata/`, Ride-Logs und GPX-Dateien enthalten echte Positionen: nie ins Projekt übernehmen, zitieren oder
  weitergeben. `testdata/`, `*.map` und `keystore/` sind gitignored.

## Lizenzen

- Northstar: GPL-3.0. Elevate-Theme (`app/src/main/assets/Elevate.zip`) nur **unverändert und vollständig** ausliefern.
- OpenAndroMaps-Karten: CC BY-NC-ND 4.0 – nichts daran darf kostenpflichtig werden. Attributions in "About" und auf
  den Download-Seiten erhalten.
