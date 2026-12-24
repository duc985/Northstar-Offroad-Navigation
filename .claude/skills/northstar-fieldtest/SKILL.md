---
name: northstar-fieldtest
description: Baut eine neue Feldtest-APK der Navi-App Northstar - Version hochzählen, Tests und Lint, assembleFieldtest, APK prüfen, benennen und nach apk\ legen. Verwenden, wenn der Nutzer eine neue APK, Version, einen Build fürs Tablet oder ein Release von Northstar will ("bau 0.7.5", "neue APK", "Version fürs Tablet").
---

# Northstar: Feldtest-APK bauen

Ergebnis: `Navi_APP\apk\Northstar-<version>-<JJJJ-MM-TT>-<HHMM>-fieldtest.apk`, deren Dateiname, `versionName` und
`versionCode` zusammenpassen.

## PC oder Cloud?

Es gibt zwei Wege zu einer APK mit dem Release-Schlüssel (alle ab 0.7.4):

- **Version für Tester:** der Workflow "Release" in `duc985/northstar-releases`, der PC muss dafür nicht laufen. Siehe "Version über GitHub".
- **APK nur zum Ausprobieren:** auf dem Windows-PC des Nutzers, Schritte 1 bis 5.

Eine APK, die in der Cloud-Session selbst oder von der CI im Code-Repo gebaut wurde, hat nur einen Debug-Schlüssel und lässt sich nicht als
Update installieren: nie herausgeben. Den Schlüssel nie in eine Cloud-Session holen.

In einer Cloud-Session (Linux, Checkout des Repos) deshalb nur:
1. Version in `app/build.gradle.kts` hochzählen und Änderungstext schreiben (Schritt 2, ohne den Vergleich mit `apk\`; stattdessen die Git-Historie ansehen).
2. `./gradlew test lint assembleDebug --continue` und die Ergebnisse unter `**/build/test-results/` auswerten.
3. Auf einem Branch committen und Pull Request öffnen. Nach dem Merge weiter mit "Version über GitHub".

## Version über GitHub

Der Ablauf steht in `RELEASING.md` von `duc985/northstar-releases`. Voraussetzung: Die neue Version samt Änderungstext ist auf `main`.

1. Den Workflow "Release" starten (Actions › Release › Run workflow), aber nur, wenn der Nutzer diese Version bauen lassen will.
2. Der Nutzer gibt den Lauf selbst frei ("Review deployments"). Erst dann wird signiert. Diese Freigabe nie für ihn erteilen.
3. Dem Nutzer den Link zum Entwurf geben, damit er die APK ausprobieren kann.
4. **"Publish release" ist die Freigabe an alle Tester** und lässt sich nicht zurückholen: nur der Nutzer, oder auf seine ausdrückliche
   Freigabe genau dieser Version. Den Entwurfstext vorher auf Englisch ausformulieren, ein neueres Handbuch als `Northstar-User-Guide.pdf` anhängen.

Alles Weitere hier gilt für den PC.

## Regeln

- Buildtyp ist immer **`assembleFieldtest`** (optimiert wie Release und mit dem Release-Schlüssel signiert, installiert
  sich über Versionen ab 0.7.4). Nicht `assembleDebug`: Menüs öffnen auf dem Tablet spürbar spät, und der Schlüssel ist ein anderer.
- **APKs mit Debug-Signatur nie an Tester geben.** Fehlt `keystore\` im Quellordner, nimmt `assembleFieldtest` ohne Fehlermeldung den
  Debug-Schlüssel. Deshalb Schritt 3 (Schlüssel bereitlegen) und die Zertifikatsprüfung in Schritt 4 nie auslassen.
- App-ID ist `io.github.duc985.northstar` und wird nie wieder geändert. `namespace` und Code-Paket bleiben `app.northstar`.
- Jede APK, die herausgegeben wird, bekommt eine neue Version: `versionName` hoch, `versionCode` +1. Eine Nummer nie zweimal vergeben.
- **Der Release-Schlüssel und sein Passwort sind geheim.** `%USERPROFILE%\AndroidBuild\keystore` nie löschen, ändern oder neu erzeugen: Ohne ihn
  geht ein Update nur über Deinstallieren, und das löscht Karten und Tracks vom Gerät. Den Inhalt von `keystore.properties` nie anzeigen,
  zitieren oder ins Log schreiben. Der Ordner `keystore\` darf nie in einen Commit, in eine Quell-Zip oder in die Projektdateien.
- Vorhandene APKs und Quellordner nicht löschen oder überschreiben.

## 1. Quellordner bestimmen

Arbeitet die Session schon in einem Git-Checkout von Northstar (`settings.gradle.kts` im Hauptordner), ist das der Quellordner.
Sonst liegen die Quellen als entpackte Zips unter `%USERPROFILE%\AndroidBuild\northstar-*`. Der Ordnername ist nicht verlässlich (in `northstar-0.7.1-source`
steckt 0.7.2), es zählt der Inhalt:

```powershell
Get-ChildItem "$env:USERPROFILE\AndroidBuild" -Directory -Filter 'northstar-*' | ForEach-Object {
  $g = Join-Path $_.FullName 'app\build.gradle.kts'
  if (Test-Path $g) { "$($_.Name): " + ((Select-String $g -Pattern '(applicationId|versionCode|versionName) = .*' | ForEach-Object { $_.Matches[0].Value }) -join ', ') }
}
```

Nimm den Ordner mit den Änderungen, um die es geht. Ist das nicht eindeutig, frag nach. Ordner wie `northstar-lora-group` sind
Seitenzweige und nicht automatisch die Basis. Steht dort noch `applicationId = "app.northstar"`, ist der Quellstand älter als 0.7.4: daraus
keine APK mehr bauen, sondern den aktuellen Stand von `main` nehmen.

## 2. Version hochzählen

Beide Werte stehen nur in `app/build.gradle.kts` (`defaultConfig`). Ohne andere Vorgabe die letzte Stelle +1. Vorher mit `apk\`
vergleichen, ob die Nummer schon vergeben ist.

Zu jeder Version gehört der Änderungstext für F-Droid: `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, Englisch, höchstens
500 Zeichen, aus Sicht des Fahrers und ohne Markdown.

## 3. Testen und bauen

`gradlew.bat` über den vollen Pfad aus PowerShell aufrufen. `cmd /c gradlew.bat` schlägt hier fehl. Das Log gehört in den
Scratchpad-Ordner, nicht in den Projektordner.

Zuerst den Schlüssel in den Quellordner kopieren (`keystore/` ist in `.gitignore`):

```powershell
$p = "<voller Pfad des Quellordners>"
if (-not (Test-Path "$p\keystore\keystore.properties")) {
  New-Item "$p\keystore" -ItemType Directory -Force | Out-Null
  Copy-Item "$env:USERPROFILE\AndroidBuild\keystore\*" "$p\keystore"
}
Test-Path "$p\keystore\keystore.properties"      # muss True sein, sonst nicht bauen, sondern den Nutzer fragen
```

Dann bauen:

```powershell
& "$p\gradlew.bat" -p $p test lint assembleFieldtest --continue | Out-File "<scratchpad>\build.log" -Encoding utf8
"exit $LASTEXITCODE"
```

Mit warmem Cache dauert das etwa eine Minute, sonst länger (dann im Hintergrund laufen lassen).

`--continue` baut die APK auch bei roten Tests. Deshalb Tests und Lint immer selbst auswerten:

```powershell
$t = $f = $s = 0
Get-ChildItem $p -Recurse -Filter 'TEST-*.xml' | Where-Object { $_.FullName -match '\\build\\test-results\\' } | ForEach-Object {
  $x = ([xml](Get-Content $_.FullName -Raw -Encoding utf8)).testsuite
  $t += [int]$x.tests; $f += [int]$x.failures + [int]$x.errors; $s += [int]$x.skipped
  $x.testcase | Where-Object { $_.failure -or $_.error } | ForEach-Object { "ROT: $($_.classname) > $($_.name)" }
}
"$t Tests, $f rot, $s übersprungen"
```

Direkt nach dem vollen Lauf auswerten: Ein gezielter Lauf mit `--tests` ersetzt die Ergebnisse des Moduls, danach ist die Zahl zu klein.

Vergleichswert ist die Notiz zum letzten Release in den Projektnotizen (`release-…`). Stand 0.7.4: Lint 0 Fehler, 467 Tests, 1 übersprungen, 1 rot: `RecordedWaypointsTest`
("waypoints end up before the track…"). Der Test scheitert nur unter Windows, weil `File.renameTo` dort keine vorhandene Datei
ersetzt. **Jeder andere rote Test und jeder Lint-Fehler ist neu:** melden und klären, bevor die APK herausgeht.

Meldet der Build fehlende Prüfsummen (`gradle/verification-metadata.xml`), wurde eine Abhängigkeit geändert. Dann den
`--write-verification-metadata`-Befehl aus der `CLAUDE.md` des Quellordners nehmen und nachsehen, ob nur erwartete Einträge dazukamen.

## 4. Ablegen und prüfen

```powershell
$src = "$p\app\build\outputs\apk\fieldtest\app-fieldtest.apk"
$want = '990c3c98d1704a95143ca11482ba63d4a659aefae35cd4c83d31f27b7e893393'      # Zertifikat des Release-Schlüssels, nicht geheim
$cert = @(& java -jar "$env:LOCALAPPDATA\Android\Sdk\build-tools\37.0.0\lib\apksigner.jar" verify --print-certs $src |
  Select-String 'certificate SHA-256 digest: ([0-9a-f]{64})' | ForEach-Object { $_.Matches[0].Groups[1].Value } | Select-Object -Unique)
if ($cert.Count -ne 1 -or $cert[0] -ne $want) { throw "falscher Schlüssel, APK nicht herausgeben: $cert" }
$v = (Get-Content "$p\app\build\outputs\apk\fieldtest\output-metadata.json" -Raw | ConvertFrom-Json).elements[0]
$dst = "$env:USERPROFILE\Documents\Navi_APP\apk\Northstar-$($v.versionName)-$((Get-Item $src).LastWriteTime.ToString('yyyy-MM-dd-HHmm'))-fieldtest.apk"
if (Test-Path $dst) { throw "gibt es schon: $dst" }
Copy-Item $src $dst
"versionCode $($v.versionCode)"; (Get-FileHash $src).Hash -eq (Get-FileHash $dst).Hash
```

- Der Hash-Vergleich muss `True` ergeben. Der überwachte Ordnerzugriff von Windows kann Schreibvorgänge unter `Documents`
  still verwerfen.
- Bricht die Zertifikatsprüfung ab, fehlte meist `keystore\` beim Bauen: Schlüssel bereitlegen und neu bauen. APKs bis 0.7.3 in `apk\`
  tragen noch den Debug-Schlüssel (`CN=Android Debug`) und taugen nicht als Vergleich.
- Versionen am Hash unterscheiden, nicht an der Dateigröße, die ist oft gleich.

## 5. Abschluss

- Im Emulator prüfen, wenn der Nutzer das will oder sich die Oberfläche geändert hat: Skill `northstar-emulator`.
- Dem Nutzer nennen: Dateiname, Version, was neu ist, Testergebnis mit Zahlen und was **nicht** geprüft wurde (echtes Tablet,
  GPS-Fahrt, OBD2, Bluetooth).
- Wer noch 0.7.3 oder älter hat, bekommt die neue Version als **zweite App** daneben. Dazusagen: in der alten App "Save settings", in der
  neuen "Load settings", Sync-Ordner neu wählen, Karten neu laden, und die alte App erst löschen, wenn alles übernommen ist.
- Prüfen, ob der Quellordner ein Git-Checkout ist. Auf dem PC gab es bisher kein git, Änderungen dort kommen dann nicht von selbst
  zu GitHub. Sag das dazu, wenn der Quellcode geändert wurde.
