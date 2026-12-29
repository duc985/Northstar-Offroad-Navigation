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

| 2026-12-29 | 0.2 | Ace Pro 2 | Nor7 (Android 16) | Waking works: after falling asleep by itself and after being switched off with its button, it records. Not reachable while the Insta360 app on an iPhone holds it, nor after that app was closed, until the camera was restarted. Times below |

Not tested yet: X5, two cameras at once, together with remote/OBD2/LoRa, the Insta360 app on the same device.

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

### Waking and releasing (since 0.2)

"Record and release" does what a module would do on a press of the remote: look for the camera, wake it if it doesn't show itself,
connect, record 10 s, stop, disconnect. Every step is in the report with its time since the tap.

- Wake signal: a Bluetooth advertisement shaped like an iBeacon with "ORBIT" and the last six characters of the camera's name
  (`CameraProtocol.wakeData`). Seen to work by others with X3, X5 and GO 3S
  ([insta360_ble_esp32](https://github.com/pchwalek/insta360_ble_esp32), [esp32-insta360-ble-remote](https://github.com/adriannnpv/esp32-insta360-ble-remote),
  [instago3s-fpv-bridge](https://github.com/GinLemon-glitch/instago3s-fpv-bridge), all MIT). On the Ace Pro 2 it works too, from Android
  (our own test, 2026-12-29). The maker lists it for
  "Bluetooth Wakeup", but for the Ace series says iOS only (or the maker's remote). The setting must be on in the camera.
- Some devices cannot advertise at all; the report says whether this one can. The emulator cannot.
- Release: a camera that is not connected is free for the Insta360 app. From the first report: 1.8 s from connecting to the first
  answer, then 1.7 s until it records, so about 3.5 s from the tap with the camera awake, against 1.7 s when the connection is held.
- A camera connected to another app on the same device doesn't show up in a search, but Android lists it: the test then joins that
  connection. One connected to another phone looks the same as one that is asleep.

- Measured with 0.2, from the tap to a confirmed recording: awake 2.9 s, asleep 18.6 s, switched off 20.3 s. The camera shows itself 12.7 and
  13.9 s after the wake signal; 3 s went into looking for an awake camera first. 0.3 calls and looks at the same time.
- While the Insta360 app on an iPhone used the camera, it could be found and connected but answered nothing, not even the sync. The second
  try, after that app was closed, went over the same old connection, so whether a new one would have been enough is open; after a restart
  of the camera it answered. 0.3 drops a silent connection and tries new ones for about a minute and a half. Turning Wi-Fi and Bluetooth
  off on the iPhone did not help. The maker's manual: one phone at a time.
- Whether a held connection keeps the camera awake is not known: with 0.1 it was lost 2 min after the last recording in spite of the queries.

Build: `gradlew.bat :cameratest:assembleFieldtest`. Count `versionCode`/`versionName` up for every APK handed out.

The protocol is not documented by Insta360 and may change with a firmware update. What is known comes from
[insta360-x5-toolkit](https://github.com/soul667/insta360-x5-toolkit) (X5, MIT),
[KarooInsta360Ctl](https://github.com/jpa5635/KarooInsta360Ctl) (Ace Pro 2, Apache-2.0) and
[AceFlash](https://github.com/be-yourself-never-surrender/AceFlash) (Ace Pro 2, MIT); the code here is written anew.
Not affiliated with Insta360.
