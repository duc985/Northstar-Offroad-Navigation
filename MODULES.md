# Northstar - Offroad Navigation and Dashboard: modules

Northstar has a stable core – map, tracks, navigation, cockpit – and optional **feature modules** on top.
The rider switches modules on in Menu → Modules; all are off by default. A module that is off runs no
code and shows nothing.

## Gradle modules

```
:core               pure Kotlin logic (GPX, matching, geoid) – no Android
:module-api         what a feature module may use: NorthstarModule, ModuleHost, MapOverlay/MapFrame,
                    StatusChip, shared menu building blocks (app.northstar.ui: Card, Tile, TileGrid, ToggleTile, ToggleRow, NorthstarIcons, theme with the Inter font, km)
:app                the core app; Modules.kt lists the built-in modules and switches them
:modules:recording  ride recording (first module)
:modules:ridelog    ride log for field tests (debug module)
:modules:autostart  Northstar opens by itself after the device started (hardwired navigation tablets)
:modules:remote     handlebar remote (DMD Remote 2 over the DMD cable broadcast or Bluetooth keys):
                    zoom, pan, recenter, north-up; menu mode moves a focus frame over the buttons; keys of other
                    remotes are taught by the rider (core RemoteKeyMap). Its page is shown as Settings > Remote
:modules:brouter    offline routing to the destination with the built-in BRouter engine (own process; always on, its routing files
                    from brouter.de come with the maps)
:modules:graphhopper online routing and address search via the GraphHopper Directions API (own API key)
:modules:publiclands US public lands: USFS Motor Vehicle Use Map and BLM Surface Management as semi-transparent
                    tile overlays (mapOverlay), downloaded for the visible map area on request, drawn from the device
:modules:camera     camera control: starts and stops Insta360 and GoPro cameras over Bluetooth LE from a tile on the map or the remote; one
                    thread per camera (core camera/CameraKeeper). Its page is shown as Settings > Camera
:modules:phone      iPhone messages: new messages and calls of an iPhone for a few seconds on the map (MapPanel), over Bluetooth LE with
                    Apple's notification service (core phone/); shows only. Its page is shown as Settings > iPhone
:modules:overlays   "UK byways": region overlays from MBTiles packs, downloaded per region from the public repository
                    northstar-overlays; packs and their manifest come from tools/overlays/build_pack.py, checked by core
                    overlay/OverlayPack.kt; the app brings the manifest of its release (assets/overlays)
```

A feature module depends on `:module-api` only (which brings `:core`), never on `:app` – the build
fails if it reaches into the core. The core does not know any module except for the one list in
`app/.../modules/Modules.kt`.

## Where a module may appear (fixed places)

| Place | API | Example (recording) |
|---|---|---|
| Card on the menu start page | `MenuCard()` | start/stop |
| Own page in Menu → Modules | `Page()` | start/stop + recordings list |
| Marker in the status line | `statusChip` | red "● REC", with a shorter text for phones held upright (also pushes the corner cards down on narrow phones) |
| Bluetooth device at the right of the status line | `device` | – (group: "LoRa", remote: "Remote", iPhone; blue = connected) |
| Button in the bar on the map | `mapButton`, `onMapButton()` | starts the recording; while it runs it opens the panel |
| Layer on the map (above tracks, below the followed track; `belowTracks`: below all) | `mapOverlay` | red breadcrumb |
| Marks on the shown tracks, above all of them | `trackOverlay` | – (region overlays: green dots where a track runs on a byway) |
| Sources and licenses in "About" (asked also while the module is off) | `credits()` | – (region overlays) |
| Text of the GPS notification | `notificationText` | "Recording ride · 42.3 km" |
| GPS stays on in the background | `keepsGpsRunning` | while recording |
| Every GPS fix | `onFix()` | writes points |
| Something a restart of Northstar would cut off (loaded settings then wait for the next start) | `running()` | while recording; also the downloads of US public lands and UK byways |
| Navigation result per fix | `onNavigation()` | ride log: match, off-track … |
| Followed track changed (and once when switched on) | `onTrack()` | ride log: track line + track copy |
| Drawing statistics (once a minute while visible) | `wantsFrameStats` + `onFrames()` | ride log |
| Hardware keys while Northstar is in front (first module that handles one wins) | `onKey()` | remote: Bluetooth remote keys |
| Last position measured by the GPS, with its age | `ModuleHost.lastFix()` | group (call for help) |
| Ask Northstar to zoom/pan/recenter/move the focus frame | `ModuleHost.remote(RemoteAction)` | remote (carried out by `screen/RemoteSync.kt`) |
| Own manifest entries (receiver, permissions) – enabled only while on | `onEnable()`/`onDisable()` switch the component | start with the device: boot receiver |
| Router for "Navigate" below the destination card (one button per module, the rider picks); other ways to choose from with `RouteProvider.routes` | `routeProvider` | offline (BRouter), online (GraphHopper) |
| Files for the area of every map, loaded together with it and listed on the Maps page | `mapCompanion` | – (offline routing: routing files) |
| Source in the search dialog besides the offline map search (the rider picks) | `placeSearch` | online address search (GraphHopper) |
| Small tiles in the lower left of the map, there all the time (side by side on the dashboards and in portrait) | `MapTiles()` | – (cameras: record button, battery) |
| Short message at the top of the map for a few seconds | `mapNote` | – (cameras: "2 cameras recording") |
| Press of the remote without another meaning at that moment (A twice, B held; first module that uses it wins) | `onRemotePress()` | – (cameras: start/stop) |
| Panel on the map above the button bar, below the core's banners (short alerts, large buttons while riding) | `MapPanel()` | group ride: "Tom: Breakdown / help! · 1.4 km", quick messages; iPhone: message or call |

Map overlays get the map rotation in `MapFrame.rotationDegrees`; `MapFrame.upright()` draws labels upright on a track-up map.

A module with `alwaysOn = true` has no switch and no page (offline routing). Only for a module that does nothing until the rider
uses it and needs no setup.

Modules with `debug = true` (testing, field tests) are listed in their own "Debug" section of Menu → Modules.
Shared helpers for module files: `shareFile()` and `rememberSaveAs()` (module-api); each module that shares files
declares its own FileProvider subclass and authority (e.g. `${applicationId}.ridelog`).

## Ride log and replay

The ride log (debug module) writes `Android/data/io.github.duc985.northstar/files/ridelog/ride-log_<day>.jsonl` – format in
`core/.../ridelog/RideLogFormat.kt` – plus a copy of every followed track in `ridelog/tracks/<fingerprint>.gpx`.
GPS inputs are logged at full precision, so a replay feeds the navigation exactly the same fixes:

    adb pull /sdcard/Android/data/io.github.duc985.northstar/files/ridelog testdata/ridelogs
    ./gradlew :core:replay                      # or --args="<logs or folders> [--gpx <folder>]"

Subfolders count (the pull above creates `testdata/ridelogs/ridelog/`); each folder is replayed as one history.

It reports, per result field (off-track, wrong direction, snapping, curves, distances …), where the current
code now decides differently than on the road.

To *watch* a logged ride, the Ride log page has a Replay button per file (1×/5×/20×): `ModuleHost.replay()` plays the
fixes instead of GPS (marked simulated, not recorded or logged) and follows the logged tracks – found in the track list
by fingerprint, or added from the log's copy. A bar on the map shows the ride's time of day; its slider jumps to any
point (pauses shortened to 3 s; the track followed there is followed, the navigation starts afresh) and a button
changes the speed. When it ends (or "Stop replay"), the track followed before returns. The core test `RideLogReplayTest` also prints a report for
logs in `testdata/ridelogs` (gitignored – they contain positions).

Modules never change the core's pages (Tracks, Maps, Map style, Cockpit). New places are added to
the API only when a concrete module needs one.

## Lifecycle

- `onEnable(host)`: when switched on and at every app start while on (the recording continues an
  interrupted ride here).
- `onDisable()`: when switched off – finish what is running, keep the user's data. If switching off
  ends something, `disableWarning()` returns the question shown first.
- Errors thrown by a module are logged by `Modules` and never stop navigation.

## Adding a module

1. `modules/<name>/build.gradle.kts` like `modules/recording` (Android library, depends on `:module-api`),
   include it in `settings.gradle.kts`, add `implementation(project(":modules:<name>"))` to `:app`.
2. One `object <Name>Module : NorthstarModule()` with a stable `id`.
3. Add it to `Modules.all`.
