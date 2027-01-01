# Action cameras

Start and stop your action camera from the map or with the handlebar remote. Northstar talks to the camera by Bluetooth; the videos stay on the camera.

```{admonition} What has been tested
:class: warning

Tried so far: **Insta360 Ace Pro 2** and **GoPro MAX**. Other models can be added, but may not work. Two cameras at once have not been tried. Insta360 does not document this connection, so a camera update can change it.
```

## Setting up

**Insta360:** on the camera, switch on **Bluetooth Wakeup** in its settings. Without it, Northstar cannot start a camera that is asleep.

**GoPro:** the first time, the camera must be in pairing mode. You find it in the connection menu of the camera.

1. Close the Insta360 or GoPro app on all phones and switch the camera on.
2. Open **Settings › Camera** and switch on **Camera control**. Allow “Nearby devices” (Bluetooth) when Android asks.
3. Tap **Add camera** and choose your camera. The list says who made each one. Confirm the pairing when Android asks for it.
4. Switch on **Start with remote** for each camera that the handlebar remote should start.

```{figure} ../images/settings-camera.webp
:alt: Camera settings with one camera

Settings › Camera (simulated camera)
```

### Settings

- **Show on map:** a tile for each camera on the map and the dashboard.
- **Keep camera ready:** Northstar stays connected while you ride, so a recording starts faster. This uses more of the camera's battery, and the maker's app cannot use the camera meanwhile.
- **Remote button for start / stop:** press **A twice**, hold **B**, or **Off**. “A twice” works while the map follows you and no button is framed. With **B held**, that button no longer saves a waypoint.

## Recording

Tap the camera's tile, or use the remote button. The remote starts every camera with **Start with remote**. If one of them is already recording, it stops them all. With the BMW Wonder Wheel, use the tile: the wheel has no movement for the cameras.

```{figure} ../images/camera-tile.webp
:alt: Tile of a camera on the full-screen map

The tile of a camera at the lower left (simulated camera)
```

The tile turns red only when the camera confirms that it is recording. Wait for it before you rely on the video.

| Camera | Time until it records |
|---|---|
| Insta360, awake | about 3 seconds |
| Insta360, asleep | about 20 seconds |
| GoPro, connected | about 1 second |
| GoPro, just fallen asleep | about 12 seconds |

Measured with one Ace Pro 2 and one GoPro MAX. Waking a GoPro after a long sleep has not been tried. For a moment you don't want to miss, start early.

### What the tile shows

- **Battery:** ready. The level is from the last contact with the camera.
- **waking … / starting …:** the camera is not recording yet.
- **Red with a time:** recording. Tap to stop.
- **?:** the connection broke during a recording. The camera may still be recording, so look at it, or tap the tile to ask it again. The remote button tries to stop the camera then, it does not start it.
- **not reachable:** the camera was not found. Check that it is close, charged and, with an Insta360, has Bluetooth Wakeup switched on. After ten seconds the tile goes away. It comes back when **Keep camera ready** finds the camera, when you try again with the remote, after restarting Northstar, or with **Show** in **Settings › Camera**.
- **not recording:** the camera did not start, for example because its card is full.
- **restart camera:** the camera is connected but does not answer. Switch it off and on again.

## Using the maker's app as well

The camera works with one device at a time. While the Insta360 or GoPro app is using it, Northstar cannot start it.

- To watch videos in the app, stop the recording first. With **Keep camera ready** off, Northstar lets the camera go by itself after each recording.
- After using the app, close it before you ride.
