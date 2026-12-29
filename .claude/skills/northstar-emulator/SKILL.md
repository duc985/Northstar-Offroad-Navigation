---
name: northstar-emulator
description: Testet die Navi-App Northstar im Android-Emulator - Emulator starten, APK installieren, GPS und Fahrt simulieren, DMD-Lenker-Remote per adb nachstellen, Hoch- und Querformat prüfen, Screenshots machen. Verwenden, wenn Northstar im Emulator geprüft, eine Änderung in der laufenden App bestätigt oder Bilder für die Anleitung gemacht werden sollen.
---

# Northstar im Emulator testen

**Nur auf dem Windows-PC des Nutzers.** Emulatoren, Karten und Testdaten liegen dort. In einer Cloud-Session gibt es sie nicht:
dann die JVM-Tests laufen lassen, für Berechtigungen, Backup und Neustart den CI-Workflow `device-tests.yml` vorschlagen (Label
`device-tests` am Pull Request) und dem Nutzer sagen, was auf dem PC noch im Emulator zu prüfen ist. Nie behaupten, etwas sei
in der laufenden App geprüft, wenn es nur Tests waren.

**App-ID und Code-Paket sind verschieden:** Für adb (`install`, `pm`, `am force-stop`, `monkey`, `run-as`) heißt die App ab 0.7.4
`io.github.duc985.northstar`. Klassen, Logs und Stacktraces heißen weiter `app.northstar`. Eine installierte App `app.northstar` ist die
alte Version bis 0.7.3, mit eigenen Karten und Tracks.

## Regeln

- **Nur Emulatoren, nie ein echtes Gerät.** Jeder adb-Befehl bekommt `-s emulator-<port>`.
- **Nie `adb uninstall`, `pm clear` (egal ob neue oder alte App-ID) oder `connectedAndroidTest`:** Das löscht Karten (über 1 GB) und Tracks.
  Auch `tools/device-tests.sh` deinstalliert die App und nimmt einfach den ersten laufenden Emulator. Nur nach Rückfrage
  und nur auf einem Emulator, dessen Daten entbehrlich sind. Das Skript braucht außerdem bash, das es auf diesem PC bisher nicht gibt.
- Andere Sessions testen manchmal gleichzeitig. Läuft ein Emulator schon und du hast ihn nicht gestartet, nimm einen anderen AVD
  oder frag. Beende nur Emulatoren, die du selbst gestartet hast.
- **Querformat ist Standard**, das Gerät des Nutzers ist quer montiert und er schaut beim Testen zu. Hochformat nur kurz prüfen
  und sofort zurückdrehen.
- Keine Screenshots nach Tipp auf "Apps": Der Launcher kann private Inhalte zeigen. Gespeicherte Einstellungsdateien enthalten
  den GraphHopper-Schlüssel, Kopien danach löschen.
- Echte Tracks und Positionen nicht zitieren oder ins Projekt übernehmen. Zum Testen reichen die erfundenen Tracks aus
  `core/src/test/resources/fixtures/`.

## Emulatoren

| AVD | Port | Wofür |
|---|---|---|
| `Ivan_Tablet7` | 5556 | 7"-Tablet, 1280×800 quer, 213 dpi: der Normalfall |
| `Northstar_Check7` | 5560 | gleiche Größe, wenn 5556 belegt ist |
| `Ivan_Pixel` | 5554 | Handy, Hochformat |

"Ivan" ist der alte Name der App und kommt nur noch in den AVD-Namen vor. In der App, in Texten und Dateinamen immer "Northstar".

## 1. Starten

`ANDROID_SDK_HOME` zeigt auf einen Ordner, den es nicht gibt, und muss für den Start leer sein, sonst hängt der Emulator.

```powershell
$sdk = "$env:LOCALAPPDATA\Android\Sdk"; $adb = "$sdk\platform-tools\adb.exe"
& $adb devices                     # was läuft schon?
$env:ANDROID_SDK_HOME = $null
$emu = Start-Process "$sdk\emulator\emulator.exe" -ArgumentList '-avd','Ivan_Tablet7','-port','5556','-no-snapshot-load' -PassThru
"PID $($emu.Id)"
$s = 'emulator-5556'
& $adb -s $s wait-for-device shell 'while [ -z "$(getprop sys.boot_completed)" ]; do sleep 1; done; echo ready'
& $adb -s $s shell wm set-ignore-orientation-request false
```

`-no-snapshot-load` startet kalt und behält die Daten. Schnellstarts aus dem Snapshot blieben schon hängen (adb "offline").
Die letzte Zeile braucht die Sperre auf Querformat, sie kann nach jedem Neustart verloren gehen.

## 2. Installieren

- **Debug-Build** (`assembleDebug`) für Funktionstests: Nur er hat "Simulate ride" auf der GPX-Seite und "Demo riders" beim LoRa-Modul.
- **Feldtest-APK** für die Abnahme und für alles, was mit Geschwindigkeit zu tun hat.

Beide haben dieselbe App-ID, aber **verschiedene Schlüssel** (Debug-Schlüssel und Release-Schlüssel) und installieren sich nicht
übereinander. Meldet `install` den Fehler `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, ist die jeweils andere Sorte drauf: einen anderen AVD nehmen
oder den Nutzer fragen, nicht deinstallieren. Am besten bleibt jeder AVD bei einer Sorte.

```powershell
$app = 'io.github.duc985.northstar'
& $adb -s $s shell pm list packages northstar      # auch die alte app.northstar da?
& $adb -s $s install -r $apk
$onDevice = (& $adb -s $s shell pm path $app | Select-Object -First 1) -replace '^package:',''
(& $adb -s $s shell md5sum $onDevice).Split(' ')[0] -eq (Get-FileHash $apk -Algorithm MD5).Hash.ToLower()
& $adb -s $s shell monkey -p $app -c android.intent.category.LAUNCHER 1
```

Der Vergleich muss `True` sein, sonst testest du womöglich die APK einer anderen Session.

Ist die alte App noch installiert, vor dem Test beenden: `& $adb -s $s shell am force-stop app.northstar`. Sonst laufen womöglich zwei
Northstars gleichzeitig, und beide reagieren auf GPS und Remote. Im Launcher auf das richtige Symbol achten.

## 3. Bedienen und nachstellen

```powershell
& $adb -s $s emu geo fix 5.1214 52.0907        # GPS: erst Länge, dann Breite (Utrecht, liegt auf der NL-Karte)
& $adb -s $s shell am broadcast -a com.thorkracing.wireddevices.keypress --ei key_press 136    # Remote über DMD-Kabel
& $adb -s $s shell am broadcast -a com.thorkracing.wireddevices.keypress --ei key_release 136  # immer auch loslassen
& $adb -s $s shell input keyevent 22           # Remote über Bluetooth
```

Tasten: 19-22 Joystick, 66 A, 111 B, 136/137 Wippe. Das Modul muss unter Settings › Remote eingeschaltet sein. Den ersten
`keyevent` nach einer Berührung verschluckt Android, der zweite kommt an.

**Hochformat:** In der App über Settings › Dashboard › Screen orientation umstellen, danach zurück auf Landscape.
`user_rotation` wirkt nur, wenn die App auf "Auto" steht und `accelerometer_rotation` auf 0 ist.

**Handy im Querformat:** `wm size 1280x576` und `wm density 224`, danach `wm size reset` und `wm density reset`.

**Fahrt:** Track importieren, dann "Simulate ride" auf der GPX-Seite. `geo fix` liefert immer Kurs 0, damit dreht sich
die Karte also nicht.

## 4. Screenshots

Bilder auf dem Gerät speichern und holen. Die Umleitung mit `>` in PowerShell zerstört PNGs.

```powershell
& $adb -s $s shell 'input tap 640 400; sleep 1; screencap -p /sdcard/ns.png'
& $adb -s $s pull /sdcard/ns.png "<zielordner>\01-dashboard.png"
& $adb -s $s shell rm /sdcard/ns.png
```

Sieh dir jedes Bild an, bevor du es als Beleg nimmst. Bilder für die Anleitung kommen nach `docs\screenshots-<version>\` mit
fortlaufender Nummer, Testbilder in einen eigenen Ordner. Standard-Aussehen für die Anleitung: Ice blue, Raised, metrisch, 24 h.

**Stolperfallen**
- Die Knopfleiste auf der Karte verschwindet nach 10 s. Der erste Tipp weckt sie nur. Tippen, Warten und Bild deshalb
  in einen einzigen `adb shell`-Aufruf packen.
- `uiautomator dump` dauert Sekunden und lässt die lange Settings-Seite springen. Dort besser Screenshots nehmen.
- "Track up"/"North up" nennt den aktuellen Zustand, nicht die Aktion.
- Nach dem Kaltstart kann die Karte leer sein. Das allein ist kein App-Fehler.
- Die Emulatoren stehen auf en-US, "Automatic" zeigt also Meilen und °F.
- Farben, die von einer Einstellung abhängen, im Stand prüfen. Während der Fahrt verdeckt das Neuzeichnen Fehler.

## 5. Mindestprüfung

1. App startet, Dashboard und Karte erscheinen, kein Absturz: `& $adb -s $s logcat -d -b crash` enthält nichts von
   `io.github.duc985.northstar` oder `app.northstar`.
2. Die geänderte Funktion, auch nach `am force-stop io.github.duc985.northstar` und Neustart.
3. GPX-Seite und Settings öffnen und schließen.
4. Remote: Wippe zoomt, Joystick verschiebt, A zentriert.
5. Hochformat kurz, dann zurück.

## 6. Aufräumen und berichten

Geänderte Einstellungen, Größe und Ausrichtung zurückstellen, Testdateien entfernen (Aufnahmen landen auch im Sync-Ordner).
Selbst gestarteten Emulator mit `& $adb -s $s emu kill` beenden.

Berichte, was geprüft wurde, was auffiel und was der Emulator nicht zeigen kann: echtes GPS, OBD2-Adapter, Bluetooth-Remote,
LoRa-Funk, Tempo auf dem Tablet.
