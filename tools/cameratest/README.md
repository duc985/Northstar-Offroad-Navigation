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
| 2026-12-29 | 0.1 | Ace Pro 2, firmware 2.0.51 | Nor7 (Android 16) | All 7 steps of the guided test passed, the tester found the video on the camera. Connection lost 2 min after the last recording, see below |

Not tested yet: X5, two cameras at once, together with remote/OBD2/LoRa, reconnecting, waking a sleeping camera.

### What the Ace Pro 2 report shows, for a later module

- Same frames as the X5; answers without authorization or a question on its screen (so CHECK/REQUEST_AUTH stays a fallback).
- BE81 takes writes with an answer only (properties 0A). No battery or device information service: battery only by GET_OPTIONS,
  the firmware version is not readable from what is known. The battery answer has no scale field: the level is in percent.
- START is answered with OK at once, but the status turns to recording only 1.5 s later: show "starting", wait for the status.
  STOP is answered (with the file name) after the file is written, the idle notification follows about 0.1 s later.
- Start and stop are pushed (0x2010), also when done with the button on the camera. The status query is only a backstop.
- Status (idle) keeps the length of the last recording in field 2: show seconds only while recording.
- The link ended without a goodbye: a write timed out (133), then GATT status 8 (link timeout), no shutdown notification. This was
  2 min after the last recording and in spite of a status query every 3 s. Cause unknown (camera switched itself off, or out of reach).
  The unexplained 0x201B notification (values 0 to 3) came 10 s earlier, but also at other times.

So the module must: reconnect by itself with growing pauses, ask for the status right after connecting, treat the recording state as
unknown (not "stopped") while disconnected since the camera may go on recording, never start a recording because of a reconnect, and
drop status and battery values with the connection. Whether a camera that switched itself off can be woken decides how useful the
handlebar button is; to be tested first.

Build: `gradlew.bat :cameratest:assembleFieldtest`. Count `versionCode`/`versionName` up for every APK handed out.

The protocol is not documented by Insta360 and may change with a firmware update. What is known comes from
[insta360-x5-toolkit](https://github.com/soul667/insta360-x5-toolkit) (X5, MIT),
[KarooInsta360Ctl](https://github.com/jpa5635/KarooInsta360Ctl) (Ace Pro 2, Apache-2.0) and
[AceFlash](https://github.com/be-yourself-never-surrender/AceFlash) (Ace Pro 2, MIT); the code here is written anew.
Not affiliated with Insta360.
