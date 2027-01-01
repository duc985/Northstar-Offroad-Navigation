# Devices

Northstar works without any of these. Every section says how to connect the device, what to set and how to use it.

(remote-controller)=
## Remote Controller

A remote on the handlebar zooms the map, presses the buttons, works the menus and saves waypoints, so your hands stay on the bars. Northstar is set up for the **DMD Remote 2**; you can use [another remote](#another-remote) as well.

### Connecting

- **DMD cable:** nothing to pair. The remote works through the cable of the DMD tablet.
- **Bluetooth:** pair the remote in the Bluetooth settings of the device.

Then switch on **Settings › Remote › Handlebar remote**. With the status bar switched on, “Remote” is blue there when the remote is connected; with the cable it turns blue at the first press.

```{figure} ../images/settings-remote.webp
:alt: Remote settings with the functions of the keys

Settings › Remote: the functions and their keys
```

### Using it

The joystick moves a yellow frame over the buttons, **A** presses the framed one, **B** goes back. On the full-screen map the joystick moves the map. All buttons are on [one page to print](remote-buttons.md).

- **One push, one step:** let the joystick go back to the middle, then push again for the next button.
- **The first push** on a dashboard only shows the frame, on “GPX”, in portrait on “Home”. It goes away after 10 seconds without a push or when you touch the screen. The frame passes the crosshair on the map by.
- **Exit** asks first, so that one wrong press does not end the navigation.
- **Buttons on the full-screen map:** hold **A** for about a second. The frame then moves over the buttons there, first to the pin of the trip box. Hold **A** again to go back.
- **Only by touch:** the gears and the rev bar on the dashboard (their pages are in the settings too), the widget on the apps dashboard, and text fields.

### Another remote

1. Pair the remote in the Bluetooth settings of the device and switch on **Handlebar remote**.
2. Under **Settings › Remote** tap a function, then press the button on the remote that should do it. You have 15 seconds.
3. Repeat this for every function you want.

- **Without a joystick:** under “More functions”, “Next button” moves the yellow frame from button to button and “Select” presses the framed one. You move the map by touch.
- **Button already in use:** the two functions swap, and Northstar says so above the list.
- **Reset all keys to the DMD Remote 2** undoes your changes.
- **Key monitor:** the list at the bottom shows every input the remote sends while this page is open. With “Test the buttons” they only appear there and move nothing, until you tap “Stop the test” or press no button for 15 seconds.

(wonder-wheel)=
## BMW Wonder Wheel

The wheel on the left grip of a BMW works Northstar through a **WunderLINQ X**.

```{admonition} What has been tested
:class: warning

The wheel was tried with a WunderLINQ X on a motorcycle at a standstill, not yet while riding.
```

1. Pair the WunderLINQ X in the Bluetooth settings of the device.
2. In the WunderLINQ app choose the mode **Default**, not “Media” or “Direct”.
3. Switch on **Settings › Remote › Handlebar remote**, and there **BMW Wonder Wheel (WunderLINQ)**. Every other remote is off meanwhile, the DMD cable too; its taught buttons are kept.

| Movement | On the map | On buttons, in menus and dialogs |
|---|---|---|
| **Turn up / down** | Zoom in / out | Previous / next button |
| **Push left** | Show the yellow frame | Back |
| **Push right** | Track up / north up | Press the framed button |
| **Hold left** | Back to the app before | Back |
| **Hold right** | Back to your position | Press the framed button |

After 10 seconds without a movement the frame goes away and the wheel zooms again. If a movement does the wrong thing, tap it in the list and make the movement on the bike; turn slowly.

## Action camera

Northstar starts and stops Insta360 cameras and the GoPro MAX by Bluetooth, from a tile on the map or with the Remote Controller. Setting up and recording is described in [](camera.md).

## iPhone

New messages and calls of your iPhone appear on the map for a moment. Connecting it is described in [](iphone.md).

(obd2-adapter)=
## OBD2 adapter

An adapter in the diagnostic socket of the motorcycle brings engine speed, coolant temperature, battery voltage and fault codes to the dashboard. It has to be **ELM327-compatible with classic Bluetooth**. Adapters with Wi-Fi or only Bluetooth LE do not work.

1. Plug the adapter in and switch the ignition on.
2. Pair it in the Bluetooth settings of the device. The PIN is usually 1234 or 0000.
3. Switch on **Settings › OBD2 › OBD2 adapter** and allow “Nearby devices” when Android asks.
4. Tap **Adapter** if it is not found by itself.

```{figure} ../images/obd2-adapter.webp
:alt: Choice of the OBD2 adapter

Adapter choice
```

- **Automatic:** uses the saved adapter, otherwise paired devices with a typical adapter name (OBD, ELM, vLinker …).
- **Pair …:** opens the Bluetooth settings when the adapter is not paired yet.

What the values and the engine lamp mean is described in [](engine-data.md).

(wunderlinq-values)=
## WunderLINQ X: values of a BMW

Instead of an OBD2 adapter the WunderLINQ app can deliver the engine values: engine speed, engine temperature, voltage and the range the motorcycle reports. That range then takes the place of the estimate.

```{admonition} Not yet checked on a motorcycle
:class: warning

These values have been tried with simulated data only.
```

1. Install the WunderLINQ app on the same device and connect it to the WunderLINQ X.
2. Switch on **Settings › OBD2 › WunderLINQ (BMW)**. The OBD2 adapter is switched off then; only one source works at a time.

If “No values yet” stays, switch the ignition on and open the WunderLINQ app once. There are no fault codes this way.

## Meshtastic node

One LoRa node per rider shows your group on the map without mobile network. Setting up and riding with it is described in [](group-ride.md).
