# Northstar GoPro Test

A small app of its own, not part of Northstar: can a GoPro (HERO9 and newer, meant for the HERO13 Black) be paired, started,
stopped and woken over Bluetooth LE? It writes a report to send back. No internet permission.

- Protocol and course of things: `core/src/main/kotlin/app/northstar/core/gopro/` (plain Kotlin, tests in `GoProTest`).
- Bluetooth, screen and report: here. The debug build has a "Demo GoPro" that needs no camera.
- Build: `gradlew.bat :goprotest:assembleFieldtest` (signed with the debug key of the PC that builds it).

## Sources

Not reverse engineered: GoPro documents this interface ("Open GoPro").

- Setup, pairing, waking: https://gopro.github.io/OpenGoPro/ble/protocol/ble_setup.html
- Packets: https://gopro.github.io/OpenGoPro/ble/protocol/data_protocol.html
- Shutter, keep alive, sleep, control: https://gopro.github.io/OpenGoPro/ble/features/control.html
- Field layouts, status types and the pairing message: GoPro's Python package `open_gopro` 0.22.0 from PyPI (MIT), read and not copied.
  The messages in `GoProTest` ("messages match GoPro's own package") were printed by that package.

## What happens

1. Search for service `FEA6` or a name that starts with "GoPro".
2. Connect, pair (Android bond), listen to every characteristic that notifies. This is needed anew for each connection.
3. Say that pairing is finished, ask for the hardware info until the camera answers (up to 30 s, it may just be waking up).
4. Register for status changes: the camera then reports start and stop by itself.
5. Keep alive (`5B 01 42` to `0074`) every 3 seconds.
6. Start/stop = `01 01 01` / `01 01 00` to `0072`. It only counts once the camera reports that it is recording.

## Not known yet (nobody has tried this with a camera)

- Whether the camera refuses the shutter with a menu open. If it does, the app claims control once and tries again.
- How long waking takes, and whether it works after switching the camera off with its button. GoPro only promises: reachable
  for 8 hours after falling asleep, and a connection wakes it.
- Whether the keep alive really prevents falling asleep, and how long the camera stays connected without it.
- What happens while the Quik app is connected.
