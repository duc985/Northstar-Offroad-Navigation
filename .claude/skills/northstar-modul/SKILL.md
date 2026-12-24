---
name: northstar-modul
description: Legt ein neues Funktionsmodul in der Navi-App Northstar an oder erweitert ein bestehendes nach den Architekturregeln (nur :module-api, standardmäßig aus, Logik in :core, feste Anzeigeplätze). Verwenden, wenn Northstar eine neue optionale Funktion, ein Overlay, einen Router, eine Geräteanbindung oder ein "Modul" bekommen soll.
---

# Northstar: Modul anlegen

Verbindlich sind `CLAUDE.md` und `MODULES.md` im Quellordner. Das ist der Git-Checkout, in dem die Session arbeitet, oder auf dem
Windows-PC ohne Checkout ein Ordner unter `%USERPROFILE%\AndroidBuild\northstar-*` (welcher: Skill `northstar-fieldtest`, Schritt 1). Lies beide zuerst. Weichen sie von diesem Skill ab, gelten sie.

## 1. Erst klären, ob es ein neues Modul braucht

- Such im Code nach vorhandenen Einstellungen und Anzeigen zum Thema. Regel des Nutzers: **Vorhandenes erweitern, nichts doppelt
  bauen**, keine zweiten Schalter oder Anzeigen.
- Ein Modul passt für etwas Optionales, das man ganz abschalten kann. Eine Kernfunktion der Navigation gehört nach `:core`/`:app`.
- Passt es zum Produkt? Northstar bleibt ein schlanker Track-Navigator: kein Routenplaner mit Zwischenzielen, keine Sounds, kein
  Konto, keine Analytics.
- **Frag vorher nach**, wenn das Modul ein neues Netzwerkziel, eine neue Berechtigung, eine neue Bibliothek oder einen neuen Platz
  in der Modul-API braucht. Netz ist nur für Aktionen erlaubt, die der Fahrer selbst auslöst.

## 2. Regeln, die nicht gebrochen werden

- Das Modul hängt nur von `:module-api` ab (bringt `:core` mit), nie von `:app`. `:app` kennt Module nur über `Modules.kt`.
- Standardmäßig aus. Ausgeschaltet läuft kein Code. Receiver im Manifest stehen auf `android:enabled="false"` und werden in
  `onEnable`/`onDisable` geschaltet.
- Rechnen, Parsen und Entscheiden gehört als reines Kotlin nach `:core`, dort testbar ohne Android.
- Das Modul erscheint nur an den festen Plätzen (Tabelle in `MODULES.md`) und ändert keine Kernseiten.
- `onFix`, `onNavigation`, `onTrack` und `onKey` kurz halten, Dateien und Netz im Hintergrund.
- Daten von außen (Dateien, Funk, Links, Server) sind nicht vertrauenswürdig: Größen begrenzen, Fehler abfangen, Fuzz-Test dazu.

## 3. Anlegen

Vorlage ist ein bestehendes Modul ähnlicher Art: `autostart` (klein, mit Receiver und Berechtigung), `recording` (Knopf,
Status, Karten-Overlay), `publiclands`/`overlays` (Kartenebenen mit Download), `brouter`/`graphhopper` (Routing), `group`
(Bluetooth, `MapPanel`).

1. `modules/<name>/build.gradle.kts` aus der Vorlage übernehmen, `namespace = "app.northstar.<name>"`. Das Code-Paket bleibt
   `app.northstar`, auch wenn die App-ID `io.github.duc985.northstar` heißt. Wo die App-ID gebraucht wird (z. B. FileProvider-Authority),
   im Manifest `${applicationId}` und im Code `context.packageName` nehmen, nie eine der beiden Kennungen fest schreiben.
2. In `settings.gradle.kts` `":modules:<name>"` ergänzen und in `app/build.gradle.kts`
   `implementation(project(":modules:<name>"))`.
3. `modules/<name>/src/main/kotlin/app/northstar/<name>/<Name>Module.kt`:

```kotlin
package app.northstar.<name>

import androidx.compose.runtime.Composable
import app.northstar.module.ModuleHost
import app.northstar.module.NorthstarModule
import app.northstar.ui.Hint
import app.northstar.ui.NorthstarIcons

/** Module "<title>": what it does for the rider, in one sentence. */
object <Name>Module : NorthstarModule() {
    override val id = "<name>"           // stored setting – never change it
    override val title = "<title>"
    override val description = "<one line for the module list>"
    override val icon = NorthstarIcons.<Icon>

    override fun onEnable(host: ModuleHost) { /* also called at every app start while on */ }
    override fun onDisable() { /* stop everything, keep the rider's data */ }

    @Composable
    override fun Page(host: ModuleHost) {
        Hint("…")
    }
}
```

4. In `app/src/main/kotlin/app/northstar/modules/Modules.kt` in die Liste von `Modules` aufnehmen. Die Reihenfolge dort ist die
   Reihenfolge in der App. Module zum Testen bekommen `debug = true`.
5. Fehlt dem Modul noch etwas, etwa eine Android-Erlaubnis: `attention()`. Beendet Ausschalten etwas Laufendes: `disableWarning()`.
   Zeigt es fremde Daten: `credits()`.
6. Der Schalter erscheint von selbst auf der Seite "Functions" (Settings › System). Nur wenn das Modul einen eigenen Platz in den
   Settings bekommt, kommt es zusätzlich in `RAIL_MODULES` (`ui/RailModules.kt`), sonst steht es doppelt da.

## 4. Oberfläche

- Texte in der App auf Englisch, ebenso Code und Kommentare. Antworten an den Nutzer auf Deutsch.
- `Button`, `TextButton`, `Switch` usw. aus `app.northstar.ui` importieren, nie aus `material3`. Auswahl als `RaisedChip`.
- Bedienbar mit Handschuhen: große Ziele, sichtbare Symbole statt langem Drücken, heller Text auf dunklem Grund.
- Distanz, Tempo, Höhe, Temperatur, Zeit und Tank nur über `units` anzeigen, nie "km" oder "°C" fest schreiben.
- Quer- und Hochformat, Nachtmodus.

## 5. Tests und Doku

- Logiktests in `:core`, Modultests in `modules/<name>/src/test` (JUnit 5, wie in der Vorlage). Mindestens: aus = kein Code,
  Ein- und Ausschalten, fehlerhafte Eingaben.
- Neue Abhängigkeit: in `gradle/libs.versions.toml` eintragen, Prüfsummen mit dem Befehl aus der `CLAUDE.md` erneuern, Lizenz in
  `THIRD_PARTY.md`. Sie muss zur GPL-3.0 passen. Für F-Droid sind nur freie Bibliotheken erlaubt (keine Google Play Services, kein Firebase),
  und der Release-Build muss reproduzierbar bleiben: keine Zeitstempel, Pfade oder Git-Daten einbauen.
- Eigene Einstellungen in SharedPreferences mit dem Namen des Moduls. Sollen sie ins Backup, den Namen in `PREFS` in
  `SettingsBackup.kt` (`:app`) ergänzen. Geheime Schlüssel und Gerätebezogenes gehören nicht hinein, ohne den Nutzer zu fragen.
- Modul in den Listen von `MODULES.md` und `CLAUDE.md` ergänzen, ein neues Netzwerkziel auch unter "Produktprinzipien".

Windows-PC:

```powershell
$p = "<voller Pfad des Quellordners>"
& "$p\gradlew.bat" -p $p :core:test testDebugUnitTest lint assembleDebug --continue
```

Cloud (Linux):

```sh
./gradlew :core:test testDebugUnitTest lint assembleDebug --continue
```

Im Git-Checkout auf einem eigenen Branch committen (Commit-Text auf Englisch) und einen Pull Request öffnen, nicht direkt auf `main`.

Danach auf dem PC im Emulator prüfen (Skill `northstar-emulator`): einschalten, benutzen, App neu starten, ausschalten. Nach dem Ausschalten
darf nichts mehr davon zu sehen sein. Eine APK für das Tablet baut der Skill `northstar-fieldtest`.
