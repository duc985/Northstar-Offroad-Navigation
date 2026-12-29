# Northstar Camera Test

A small app of its own (not part of Northstar): can an Insta360 X5 or Ace Pro 2 be started and stopped over Bluetooth LE, and does
it report what it is doing? For testers who own a camera; if it works, the same code (`core/…/camera/`) can go into a Northstar module.

- `CameraProtocol` / `CameraSession` in `:core`: frames, handshake, start/stop, status, battery, guided test – tested on the JVM against
  `DemoCamera`, an imitated camera. That proves the logic, not the behaviour of real cameras.
- `BleLink`: the Bluetooth connection. `Report`: log and results, shared by the tester. No internet permission.
- Debug build: "Demo camera" shows the whole flow without hardware.

## Results on real cameras

| Date | App | Camera | Tablet | Result |
|------|-----|--------|--------|--------|
| 2026-12-29 | 0.1 | Insta360 that records `.mp4`, presumably an Ace Pro 2 (model and firmware to be confirmed) | Nor7 | All 7 steps of the guided test passed: status, battery, start, 10 s recording, stop with file name, start and stop with the button on the camera noticed. Still open: a look at the recorded video, the report (log) |

Not tested yet: X5, two cameras at once, together with remote/OBD2/LoRa, reconnecting, waking a sleeping camera.

Build: `gradlew.bat :cameratest:assembleFieldtest`. Count `versionCode`/`versionName` up for every APK handed out.

The protocol is not documented by Insta360 and may change with a firmware update. What is known comes from
[insta360-x5-toolkit](https://github.com/soul667/insta360-x5-toolkit) (X5, MIT),
[KarooInsta360Ctl](https://github.com/jpa5635/KarooInsta360Ctl) (Ace Pro 2, Apache-2.0) and
[AceFlash](https://github.com/be-yourself-never-surrender/AceFlash) (Ace Pro 2, MIT); the code here is written anew.
Not affiliated with Insta360.
