# Northstar - Offroad Navigation and Dashboard

Off-road motorcycle navigation for Android: offline maps, GPX tracks to follow, large controls for gloves.
No account, no cloud, no ads, no tracking, no sounds.

<p>
  <img src="fastlane/metadata/android/en-US/images/sevenInchScreenshots/1.png" width="820" alt="Dashboard: map with the followed track and what is left of it, speed, the next two curves, fuel range and trip figures">
</p>
<p>
  <img src="fastlane/metadata/android/en-US/images/sevenInchScreenshots/2.png" width="407" alt="Full-screen map with the followed track, the next two curves, arrival, distance and unpaved part left">
  <img src="fastlane/metadata/android/en-US/images/sevenInchScreenshots/4.png" width="407" alt="Track info opened with a tap on the map: surface, climb, fuel stations, riding time and color">
</p>

**[User guide](https://northstar-offroad-navigation-and-dashboard.readthedocs.io/en/latest/)** – every screen and setting explained, with pictures.

## What it does

- **Offline map** – [OpenAndroMaps](https://www.openandromaps.org) (Mapsforge format) with the Elevate theme: track
  grades, contour lines, hillshading. Several maps at once (across borders). Download regions in the app or add
  `*.map` files you already have.
- **Follow a GPX track** (TET, ACT, your own): direction arrows, start and finish symbols, distance left, arrow back to the track when off it, wrong-direction
  warning, next curve, gates, barriers and fords, the next fuel station, climb ahead, reverse direction, next stage of
  a multi-day file. GPX and ZIP import, also via "share with Northstar".
- **What is still ahead** – unpaved and paved distance left, and the arrival estimated from your own pace on each surface.
  Colored blocks show where a track leaves the asphalt, if you like.
- **Tap the map** – a track opens its info (surface, climb, fuel stations, riding time, color) with "Start"; a point of interest its
  address with "Navigate here".
- **Fuel** – tank level and range from your consumption, a warning when the next station on the track is out of range, and the
  nearest station, beside a followed track only when it is clearly nearer.
- **Built for riding** – track-up or north-up, auto-zoom by speed, night map, high contrast, dark "Northstar Night" look,
  portrait and landscape (bike mount), screen stays on, GPS keeps running in the background, 1–10 Hz receivers.
- **Navigate to a destination** – offline search for towns, streets, fuel stations, cafés, restaurants, hotels and motorcycle dealers, then a route with turn
  instructions and re-routing: offline with the built-in [BRouter](https://github.com/abrensch/brouter) engine,
  or online with [GraphHopper](https://www.graphhopper.com) and your own API key. Avoids motorways and toll roads if you like.
- **SOS screen** – your position in large type, offline, to read out or share as text.
- **Dashboard** – map, speed, fuel and rev scale side by side in landscape on screens of about 7 inches or larger. In
  portrait the map stays on top and "Home" goes through riding data, fuel and apps below it. Phones in landscape and
  small screens show the full-screen map instead.
- **Engine data** – rpm, coolant temperature, battery voltage and fault codes from a Bluetooth OBD2 adapter (ELM327).
- **Handlebar remotes** – DMD Remote 2, and other remotes by teaching their keys.
- **Cameras** – start and stop an Insta360 or GoPro over Bluetooth, from the map or the remote. Tried with the Ace Pro 2 and the GoPro MAX.
- **iPhone messages** – new messages and calls of your iPhone on the map for a few seconds, over Bluetooth, nothing is stored.
- **Group ride over LoRa** – riders on the map, quick messages and a meeting point through your own Meshtastic node, without a
  mobile network. Not yet tested on a real ride.
- **Overlays** – UK byways (BOATs) and US public lands (USFS Motor Vehicle Use Map, BLM), downloaded once, then offline.
- **More options** – ride recording (GPX export, figures of each ride), start with the device (hardwired navigation tablets), ride log (debug).

Online routing, engine data, remotes, cameras, iPhone messages, group ride, overlays and recording are optional and off until you switch them on.
How the modules are built: [MODULES.md](MODULES.md).

## Install

Download the APK from the [releases repository](https://github.com/duc985/northstar-releases/releases) and install it (Android 10 or newer; allow installing from this
source). Northstar needs the location permission; notifications are used for the background GPS and downloads.

Northstar goes online only for things you start yourself:

- **Maps and elevation data:** the map list and maps from the OpenAndroMaps mirror (GWDG), elevation tiles from AWS Open Data
  (optionally USGS 3DEP for the USA, also on AWS).
- **Offline routing:** routing files from `brouter.de`, together with a map you download (can be left out) or when you tap a download. The routes themselves need no internet.
- **Overlays, if switched on:** UK byways from GitHub (`raw.githubusercontent.com`), US public lands from `apps.fs.usda.gov` and
  `gis.blm.gov` – for US public lands the request names the map area you download.
- **Online routing, if switched on:** start and destination of the route, or the address you search for and the place on the map,
  go to graphhopper.com with your API key; off the route the new route is requested from your position.

No analytics, and nothing is sent by itself. After a crash Northstar writes a report that stays on your device; only you can share it
([what is in it](https://northstar-offroad-navigation-and-dashboard.readthedocs.io/en/latest/more/crash-reports.html)).
The LoRa group ride uses no internet: your node sends your position by radio to the group.

Northstar is young. It is tested with unit and fuzz tests, on phones, a tablet and real rides; the long field test on
a dedicated navigation tablet is still ahead. Reports of anything odd are welcome (see below).

## Build

Requirements: JDK 17+, Android SDK (compileSdk 37).

```sh
./gradlew assembleDebug        # debug build (includes "Simulate ride")
./gradlew test lint            # unit tests and lint
./gradlew assembleRelease      # release build
```

The unit tests include fuzz tests for untrusted files (GPX, ZIP, map catalog, map files) with a few hundred
mutated inputs each; a deeper run: `./gradlew test -Pfuzz.iterations=20000`.

GitHub Actions runs unit tests, lint and a debug build on every push (`.github/workflows/ci.yml`). Tests on an Android
emulator (permissions, settings backup, restart) run on demand: Actions › Device tests, the label `device-tests` on a
pull request, or `tools/device-tests.sh` with a running emulator.

The release and field-test builds are signed with the release key if `keystore/keystore.properties` exists (not in the
repository; without it the release build stays unsigned and the field-test build uses the debug key):

```properties
storeFile=../keystore/your-release.jks
storePassword=…
keyAlias=…
keyPassword=…
```

Dependencies are checked against the checksums in `gradle/verification-metadata.xml`. After changing a dependency,
update them with `./gradlew --write-verification-metadata sha256 assembleDebug assembleRelease assembleDebugAndroidTest test lint`.

Project layout: `:core` (pure Kotlin: GPX, track matching, navigation), `:module-api`, `:app`, `:modules:*` –
details in [MODULES.md](MODULES.md).

The application id is `io.github.duc985.northstar`; the package of the code stays `app.northstar`. The release build is
reproducible: the same source gives the same APK in any folder, so that F-Droid can compare its own build with the
published APK. Texts and pictures for the app store entry are in `fastlane/metadata/android/en-US/`.

## Feedback and test data

Northstar is tested on real rides, but every rider, bike and region is different – feedback of any kind is welcome:
bugs with the [bug report form](https://github.com/duc985/northstar-releases/issues/new?template=bug_report.yml), ideas as
[issues](../../issues), improvements as pull requests (for larger changes please open an issue first: Northstar stays a lean offline track navigator).

Especially helpful are **GPX tracks** you ride and **debug logs** (Settings → System → Functions → Debug log, see
[MODULES.md](MODULES.md)): they let me replay your ride and check track matching, warnings and performance on other
devices and in other terrain. These files contain your positions, so please don't attach them to a public issue –
open an issue saying what you have, and we agree on a private way to send it. Your data is treated confidentially:
used only for testing Northstar, never published or passed on, and deleted whenever you ask.

You are also welcome to dig in yourself: the Ride log page replays a logged ride on the map (slider, 1×/5×/20×),
and `./gradlew :core:replay` runs your logs against the current code and reports every point where the navigation
now decides differently – handy for finding a problem and for checking a fix (see
[MODULES.md](MODULES.md#ride-log-and-replay)). An issue or pull request based on such a finding is very welcome;
describe the spot (time of day, km along the track) instead of attaching the log if you'd rather keep your
positions private.

## License

Northstar is free software under the [GNU General Public License v3.0](LICENSE).

**Origin:** Northstar is a modified version of **Ivan, the navigator** (ivan-navigator), original repository:
[github.com/dbuelow/ivan-navigator](https://github.com/dbuelow/ivan-navigator). All copyright and license notices of the original work are kept.
Modified by Northstar, 2026 – based on ivan-navigator (renamed, dashboard, OBD2, routing, search, settings and more).
The modified work is licensed under the same GPL-3.0; the source code must be passed on with every APK.

It bundles third-party components with their own licenses – among them the Elevate map theme by Tobias Kühn, included
unmodified (CC BY-NC-SA 4.0 / CC BY-ND 4.0). OpenAndroMaps maps are licensed CC BY-NC-ND 4.0; map data © OpenStreetMap
contributors (ODbL). See [THIRD_PARTY.md](THIRD_PARTY.md).
OpenAndroMaps is free and financed by donations – if you use its maps, consider
[supporting it](https://www.openandromaps.org/en/donate).
