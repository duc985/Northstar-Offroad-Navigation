---
name: northstar-fieldtest
description: Baut eine neue Feldtest-APK der Navi-App Northstar - Version hochzählen, Tests und Lint, assembleFieldtest, APK prüfen, benennen und nach apk\ legen. Verwenden, wenn der Nutzer eine neue APK, Version, einen Build fürs Tablet oder ein Release von Northstar will ("bau 0.7.4", "neue APK", "Version fürs Tablet").
---

# Northstar: Feldtest-APK bauen

Ergebnis: `Navi_APP\apk\Northstar-<version>-<JJJJ-MM-TT>-<HHMM>-fieldtest.apk`, deren Dateiname, `versionName` und
`versionCode` zusammenpassen.

## PC oder Cloud?

Die APK fürs Tablet entsteht **nur auf dem Windows-PC des Nutzers**, denn dort liegt der Schlüssel, mit dem alle bisherigen
Feldtest-APKs signiert sind. Eine APK aus der Cloud oder CI hat einen anderen Schlüssel und lässt sich nicht als Update installieren:
nie als Feldtest-APK herausgeben.

In einer Cloud-Session (Linux, Checkout des Repos) deshalb nur:
1. Version in `app/build.gradle.kts` hochzählen (Schritt 2, ohne den Vergleich mit `apk\`; stattdessen die Git-Historie ansehen).
2. `./gradlew test lint assembleDebug --continue` und die Ergebnisse unter `**/build/test-results/` auswerten.
3. Auf einem Branch committen, Pull Request öffnen und dem Nutzer sagen, dass die APK noch auf dem PC gebaut werden muss.

Alles Weitere hier gilt für den PC.

## Regeln

- Buildtyp ist immer **`assembleFieldtest`** (optimiert wie Release, mit dem Debug-Schlüssel signiert, installiert sich über
  ältere Versionen). Nicht `assembleDebug` (Menüs öffnen auf dem Tablet spürbar spät) und nicht `assembleRelease` (auf diesem PC
  liegt kein Keystore, die APK wäre unsigniert).
- Jede APK, die herausgegeben wird, bekommt eine neue Version: `versionName` hoch, `versionCode` +1. Eine Nummer nie zweimal vergeben.
- `%USERPROFILE%\.android\debug.keystore` nie löschen oder neu erzeugen: Er signiert alle Feldtest-APKs. Ohne ihn geht ein
  Update nur über Deinstallieren, und das löscht Karten und Tracks vom Gerät.
- Vorhandene APKs und Quellordner nicht löschen oder überschreiben.

## 1. Quellordner bestimmen

Arbeitet die Session schon in einem Git-Checkout von Northstar (`settings.gradle.kts` im Hauptordner), ist das der Quellordner.
Sonst liegen die Quellen als entpackte Zips unter `%USERPROFILE%\AndroidBuild\northstar-*`. Der Ordnername ist nicht verlässlich (in `northstar-0.7.1-source`
steckt 0.7.2), es zählt der Inhalt:

```powershell
Get-ChildItem "$env:USERPROFILE\AndroidBuild" -Directory -Filter 'northstar-*' | ForEach-Object {
  $g = Join-Path $_.FullName 'app\build.gradle.kts'
  if (Test-Path $g) { "$($_.Name): " + ((Select-String $g -Pattern 'version(Code|Name) = .*' | ForEach-Object { $_.Matches[0].Value }) -join ', ') }
}
```

Nimm den Ordner mit den Änderungen, um die es geht. Ist das nicht eindeutig, frag nach. Ordner wie `northstar-lora-group` sind
Seitenzweige und nicht automatisch die Basis.

## 2. Version hochzählen

Beide Werte stehen nur in `app/build.gradle.kts` (`defaultConfig`). Ohne andere Vorgabe die letzte Stelle +1. Vorher mit `apk\`
vergleichen, ob die Nummer schon vergeben ist.

## 3. Testen und bauen

`gradlew.bat` über den vollen Pfad aus PowerShell aufrufen. `cmd /c gradlew.bat` schlägt hier fehl. Das Log gehört in den
Scratchpad-Ordner, nicht in den Projektordner.

```powershell
$p = "<voller Pfad des Quellordners>"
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

Vergleichswert ist die Notiz zum letzten Release in den Projektnotizen (`release-…`). Stand 0.7.3: Lint 0 Fehler, 467 Tests, 1 übersprungen, 1 rot: `RecordedWaypointsTest`
("waypoints end up before the track…"). Der Test scheitert nur unter Windows, weil `File.renameTo` dort keine vorhandene Datei
ersetzt. **Jeder andere rote Test und jeder Lint-Fehler ist neu:** melden und klären, bevor die APK herausgeht.

Meldet der Build fehlende Prüfsummen (`gradle/verification-metadata.xml`), wurde eine Abhängigkeit geändert. Dann den
`--write-verification-metadata`-Befehl aus der `CLAUDE.md` des Quellordners nehmen und nachsehen, ob nur erwartete Einträge dazukamen.

## 4. Ablegen und prüfen

```powershell
$src = "$p\app\build\outputs\apk\fieldtest\app-fieldtest.apk"
$v = (Get-Content "$p\app\build\outputs\apk\fieldtest\output-metadata.json" -Raw | ConvertFrom-Json).elements[0]
$dst = "$env:USERPROFILE\Documents\Navi_APP\apk\Northstar-$($v.versionName)-$((Get-Item $src).LastWriteTime.ToString('yyyy-MM-dd-HHmm'))-fieldtest.apk"
if (Test-Path $dst) { throw "gibt es schon: $dst" }
Copy-Item $src $dst
"versionCode $($v.versionCode)"; (Get-FileHash $src).Hash -eq (Get-FileHash $dst).Hash
& java -jar "$env:LOCALAPPDATA\Android\Sdk\build-tools\37.0.0\lib\apksigner.jar" verify --print-certs $dst
```

- Der Hash-Vergleich muss `True` ergeben. Der überwachte Ordnerzugriff von Windows kann Schreibvorgänge unter `Documents`
  still verwerfen.
- Das Zertifikat muss dasselbe sein wie bei der vorigen APK in `apk\` (`CN=Android Debug`, gleicher SHA-256).
- Versionen am Hash unterscheiden, nicht an der Dateigröße, die ist oft gleich.

## 5. Abschluss

- Im Emulator prüfen, wenn der Nutzer das will oder sich die Oberfläche geändert hat: Skill `northstar-emulator`.
- Dem Nutzer nennen: Dateiname, Version, was neu ist, Testergebnis mit Zahlen und was **nicht** geprüft wurde (echtes Tablet,
  GPS-Fahrt, OBD2, Bluetooth).
- Prüfen, ob der Quellordner ein Git-Checkout ist. Auf dem PC gab es bisher kein git, Änderungen dort kommen dann nicht von selbst
  zu GitHub. Sag das dazu, wenn der Quellcode geändert wurde.
