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
6. Start waits until the camera is not busy and has read its card. Start/stop = `01 01 01` / `01 01 00` to `0072`. It only counts once the camera reports that it is recording.

## Measured: GoPro Max (model 51, firmware H19.03.02.06.00), Android 16, app 0.1, 2026-12-31

GoPro does not list this camera for the interface, yet pairing, start, stop, status and reports of changes work.

| | |
|---|---|
| Start until it records (awake) | 0.7 to 0.8 s |
| Stop until it is idle | 1.1 to 1.7 s |
| After the sleep command: connected | 7.1 s after the tap |
| Memory card read (status 33: `FF`, `04`, `00`) | 8.2 s |
| Recording | 12.0 s, about 3 s of it lost by the app |

- It refuses to record (`01 02`) until it has read its card. Since 0.2 the app waits for status 33 = 0.
- It refuses the keep alive: `5B 01`. Whether it stays awake while connected is open.
- It doesn't know "camera control" and answers `F1 02`, without the action.

## Not known yet

- Anything about the HERO13.
- Whether waking works after hours of sleep or after switching the camera off with its button. GoPro only promises: reachable
  for 8 hours after falling asleep, and a connection wakes it.
- How long the camera stays connected with and without the keep alive.
- What happens while the Quik app is connected.
