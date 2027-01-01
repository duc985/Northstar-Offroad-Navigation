# When something does not work

Look for what you see. If it is not here, ask in the forum.

(support)=
## Support

```{admonition} Northstar support: www.koveforum.de
:class: tip

Questions, problems and ideas about Northstar belong in the section “Support & Anregungen” of the forum: [www.koveforum.de](https://www.koveforum.de/f36281-Support-Anregungen.html). You can read it without an account; to write, you need to register. Say which version of Northstar you use, which device you have and what you see on the screen.
```

If you have a GitHub account, you can also report a bug with the [form on GitHub](https://github.com/duc985/northstar-releases/issues/new?template=bug_report.yml). GPX tracks and debug logs contain the places you rode, so do not post them in public.

## Dashboard and screen

| What you see | What helps |
|---|---|
| The dashboard is missing in landscape | It needs a screen of about 7 inches or more. On a 7-inch tablet choose a smaller display size in the Android settings. On a phone turn the screen to portrait |
| Only the map, no buttons | The dashboard is switched off. Tap the map, then **Back to dashboard** |
| The screen does not turn | That is intended: landscape is the standard. Change it under **Settings › Dashboard › Screen orientation**, see [Screen orientation](../guide/riding-screens.md#screen-orientation) |
| No rev bar, no coolant, no battery voltage | They are there only with engine data. Switch on **OBD2 adapter** or **WunderLINQ (BMW)** under **Settings › OBD2** |
| The map jumps back to your position | After moving the map by hand it returns by itself. Choose the time under **Settings › Map › Crosshair off after** |

## Position

| What you see | What helps |
|---|---|
| “Waiting for GPS” | Go where the device sees the sky. The first position can take a while |
| Still no position | Check that location is switched on in the Android settings, and that Northstar is allowed to use the precise location |
| “GPS: location off – tap” | Location is switched off in Android. Tap the message and switch it on; the position then comes by itself |
| No elevation at the start | Northstar holds back implausible values for the first moments. Wait a little |

## Tracks and maps

| What you see | What helps |
|---|---|
| No surface, no fuel stations in the track info | These come from the installed map. Download the map of the area |
| No climb and no elevation profile | Download the elevation data, see [Installed maps and terrain](../guide/maps.md#installed-maps-and-terrain) |
| “No access to the sync folder any more” | Tap the message on the GPX page and choose the folder again |
| “Settings are not backed up” | No sync folder is chosen, or it can't be found. Choose it on the GPX page |
| Settings are gone after a new installation | Choose the same sync folder again, see [Your settings are kept](../guide/settings.md#your-settings-are-kept) |
| A GPX file does not open with Northstar | Use “Share” instead of “Open” and choose Northstar |
| A deleted track is back | Deleting does not touch the file in the sync folder. If that file changes, its tracks come back |

## Navigation

| What you see | What helps |
|---|---|
| **Offline** is missing on the destination card | Routing files are missing. Tap **Download routing files** |
| “Destination too far for offline routing” | Use **Online**, or choose a destination closer by |
| “destination is cut off from your position”, “no road near …” | Try the other profile, Road or Offroad |
| A roundabout has no number | Northstar could not count the exits reliably. Count them yourself |
| “No second route here that is really different.” | The router knows no other sensible way |
| **Online** does not work | It needs internet, the [Online routing](../guide/functions.md#modules) function switched on and your own GraphHopper key |
| “needs a paid plan” | With a free GraphHopper key “Avoid” and “Road blocked” only work offline. Switch them off or use **Offline** |

## Remote Controller

| What you see | What helps |
|---|---|
| No button does anything | Switch on **Handlebar remote** under **Settings › Remote**. With Bluetooth, pair the remote in the Android settings first |
| The remote is on, still nothing happens | Open **Settings › Remote** and press a button. The key monitor at the bottom lists what arrives. If nothing appears, the remote is not connected |
| The monitor says “not used” | That button has no function yet: [teach it](../guide/devices.md#another-remote) |
| The DMD Remote 2 stopped working | Is **BMW Wonder Wheel** switched on? Then every other remote is off, the DMD cable too |
| The wheel does nothing | In the WunderLINQ app choose the mode “Default”, not “Media” or “Direct” |

## Action camera

| What you see | What helps |
|---|---|
| The camera is not found | Switch it on and close the Insta360 or GoPro app on every phone nearby. A GoPro must be in pairing mode the first time |
| “not reachable” | The camera is off, too far away or its battery is empty. With an Insta360 check **Bluetooth Wakeup** |
| The tile is gone | The last start did not find the camera. Tap **Show** under **Settings › Camera** |
| “restart camera” | Switch the camera off and on again |

## iPhone

| What you see | What helps |
|---|---|
| “Connected”, but no messages | On the iPhone open **Settings › Bluetooth**, tap ⓘ next to this device and switch on **Share System Notifications** |
| One app is missing | It is listed once it has sent something. Switch it on under **Settings › iPhone** |
| “Not paired any more” | Remove the iPhone under **Settings › iPhone** and connect it again |

## Engine data

| What you see | What helps |
|---|---|
| “Searching …” does not end | Switch the ignition on, and pair the adapter in the Bluetooth settings of the device (PIN usually 1234 or 0000) |
| The adapter is paired but not found | Choose it by hand under **Settings › OBD2 › Adapter**. “Automatic” only tries adapters with a typical name |
| The adapter never connects | Adapters with Wi-Fi or only Bluetooth LE do not work. It has to be classic Bluetooth and ELM327-compatible |
| No fault codes | Northstar reads them after the engine has run for two minutes. With the WunderLINQ as the source there are none |

## Northstar crashed

After the next start Northstar offers a report, see [](crash-reports.md). What is known not to be perfect yet is listed under [](limitations.md).
