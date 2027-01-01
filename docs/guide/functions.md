# Functions

**Settings › System › Functions.** The riding aids are on by default; all other functions (modules) are off until you switch them on. A function that is off runs no code. Offline routing needs no switch, it [comes with the maps](navigation.md#routing-files). Handlebar remote, camera control, iPhone messages, LoRa group ride, US public lands and UK byways are not on this page: they are switched on and set up in their own settings (Remote, Camera, iPhone, LoRa, Map).

## Riding aids

```{figure} ../images/functions.webp
:alt: Riding aids and the first functions

Riding aids and the first functions
```

- **Off-track warning:** red frame around the map when you leave the track; a tap on the red card routes back to the nearest point.
- **Quick waypoint:** hold button B on the handlebar remote to save your position into “My POIs”.
- **Fuel on track warning:** warns you when your range gets tight for the next fuel station on the track, or does not reach it, see [Fuel warning](riding-screens.md#fuel-warning).
- **Fuel nearby:** shows the direction and straight distance to the nearest fuel station, while you follow a track only in place of “Fuel on track”, if it is clearly nearer than the next one on the track (see [](riding-screens.md#fuel-nearby)).
- **Daylight:** shows sunset and the remaining daylight in the status bar (calculated offline).

## Modules

```{figure} ../images/functions-modules.webp
:alt: Functions page with the modules

The modules further down the page
```

- **Ride recording:** records your ride as a GPX file.
- **Online routing:** calculates routes and finds addresses with GraphHopper. You need internet and your own API key.
- **Start with the device:** opens Northstar when the device starts – for tablets wired to the bike.
- **Debug log:** records data for troubleshooting. It is not needed for riding. The log contains your positions.

## Ride recording

With Ride recording switched on, the map bar has a white record button (a dot in a ring). Tap it to start: it turns red, and the recording continues in the background, with the screen off and after a restart, until you finish it. While it runs, the button opens this panel:

```{figure} ../images/recording.webp
:alt: Recording panel on the map

Recording panel on the map
```

- **Pause / Resume:** interrupts the recording, for example during a break.
- **Add waypoint:** saves your position as a waypoint in the recording. The button shows its name for a moment.
- **Finish:** asks first. **Save** stops the recording and stores it, **Cancel** carries on recording.

The panel stays open, and your position on the map moves up so that it stays visible above it. Close the panel with **✕** to have the map to yourself again. The recording goes on. To bring the panel back, tap the map to show the map bar and tap the red record button (amber while paused).

```{figure} ../images/recording-finish.webp
:alt: Question before the recording is saved

Finishing and saving a recording
```

Two files are saved: the original and a copy “… clean.gpx” without GPS jumps. The first 20 seconds after the GPS starts are left out, because the position can still be far off. If the storage is full, “NOT RECORDING” appears in the status line. On the function page you can share, save, add as track or delete recordings. The info button shows the figures of a ride and lets you rename it, see [](tracks-and-pois.md).

## Start with the device

For tablets that are wired to the bike: Northstar opens by itself when the device starts. Android only lets an app open itself with the permission “Display over other apps”. As long as it is missing, the function does not work and the switch says “Not working yet” in red; tap **Allow** and switch the permission on for Northstar.

```{figure} ../images/autostart.webp
:alt: Start with the device without its permission

Not working yet: the permission is still missing
```
