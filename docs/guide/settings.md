# Settings

The settings are sorted into categories in a bar on the left: **Dashboard, Map, Tracks, POIs, GPS & Fuel, OBD2, Remote, Camera, iPhone, LoRa and System**. A tap shows that category on the right; in portrait the bar shows only the icons. When not all categories fit, an arrow at the bottom of the bar shows that it scrolls. Values are chosen with large buttons instead of sliders – easy to hit with gloves. The “i” at the top right opens the About page. Changes are saved at once and kept after a restart.

## Dashboard

```{figure} ../images/settings-dashboard.webp
:alt: Dashboard switches and screen orientation

Dashboard switches and screen orientation
```

- **Dashboard:** shows the speed and fuel panels; in landscape on screens of about 7 inches or more, in portrait on phones too, see [Dashboard in portrait](riding-screens.md#dashboard-in-portrait). When off, portrait shows the map with a button bar, and landscape shows the map only: tap the map for its buttons, where “Back to dashboard” switches the panels on again and “Settings” opens the settings.
- **Status bar:** a thin bar at the very top with battery, clock, sunset, GPS, altitude and the Bluetooth devices, see [Status line](riding-screens.md#status-line).
- **Screen orientation:** Auto, Landscape (default) or Portrait, and “Turn by 180°”, see [Screen orientation](riding-screens.md#screen-orientation).
- **Apps dashboard:** adds a second dashboard, in portrait a page, with your favourite apps and a widget, see [Apps dashboard](riding-screens.md#apps-dashboard).

```{figure} ../images/settings-portrait.webp
:alt: Settings in portrait
:width: 50%

Settings in portrait: the bar on the left shows only the icons
```

## Map

```{figure} ../images/settings-map-1.webp
:alt: Map settings with theme buttons and the map pages

Theme buttons and the map pages
```

- **Map type & theme:** large buttons for Offroad, Gravel, City and Motorider; “More …” opens all themes and the import. Download maps and Installed maps & terrain open the pages described in [](maps.md).
- **Map size:** enlarges the whole map: roads, symbols, names and tracks.
- **Label size:** enlarges only the names, on top of the map size.
- **Crosshair off after:** time until a map moved by hand returns to your position (Off, 10, 30 or 60 s). A track, POI or search result you had shown stays while you stand; riding, the map returns after half a minute at the earliest.
- **Night mode:** off, on, or automatic at sunset and sunrise.

```{figure} ../images/settings-map-2.webp
:alt: Map and label size, crosshair and night mode

Map and label size, crosshair and night mode
```

- **Accent color:** Ice blue, Rally Red, Enduro Orange or Trail Green for menus, buttons and the cards on the map.
- **Look:** Flat, **Raised** (default: shadows and a light edge, buttons look like real keys) or Glass (see-through over the map).

```{figure} ../images/settings-map-3.webp
:alt: Accent color, look and display options

Accent color, look and display options
```

- **Speed card:** large speed display at the top left of the map. It shows on the map; the dashboard has its own speed panel.
- **Elevation:** elevation profile of the track ahead, at the bottom right of the full-screen map while you follow a track.
- **Track overview:** small map with the whole track, in the same place. Elevation and overview share it: switching one on switches the other off. Neither is shown on the dashboards’ map or on a phone held sideways.
- **Auto-zoom:** shows more of the way ahead the faster you ride. Below 30 km/h (19 mph) the map is as close as while standing, then it gets wider in three steps, at 30, 55 and 75 km/h (19, 34 and 47 mph). It glides from one step to the next and waits two seconds, so that a short touch of the brakes changes nothing. Your own zoom steps are kept as an offset.
- **High contrast:** stronger colors for bright sunlight.
- **Map POIs:** shows the POIs of the map itself (fuel, food, lodging …). The gear opens the [choice of categories](#map-poi-categories).
- **US public lands** and **UK byways:** see [](overlays.md).

## Tracks

```{figure} ../images/settings-tracks.webp
:alt: Line width, opacity, color and track by surface

Line width, opacity, color and track by surface
```

- **Line width and Opacity:** change how tracks are drawn, in steps; lower opacity lets the map shine through.
- **Color:** one color for all tracks, or “Auto”. With “Auto”, a track gets the color stored in its GPX file (for example by Garmin BaseCamp); without one, each file gets a color, which it keeps when others are added or deleted. A color chosen for a single track in its [track information](tracks-and-pois.md#track-information) comes first. Light colors such as yellow get a dark edge, so they stand out from the roads of the map.
- **Track by surface:** shows on all visible tracks where they leave the asphalt: blocks in yellow for gravel, brown for unpaved and red for trail, with the color of the track between them. Paved stretches keep the color of the track. The surface comes from the installed maps; reading it takes a moment for each new track and is then remembered.

```{figure} ../images/map-surface.webp
:alt: Track with colored blocks off the asphalt

“Track by surface”: colored blocks where a track leaves the asphalt
```

- **While following, what is left:** switches the trip box on the dashboard's map on or off, and chooses what it shows there and on the full map: the bar, the distance left on unpaved ways, and the arrival. All are on at the start. See [The trip box](navigation.md#the-trip-box).

## POIs

```{figure} ../images/settings-pois.webp
:alt: Color of your own POIs and the symbols in use

Color of your own POIs and the symbols in use
```

- **Symbol size:** applies to your own POIs and those of the map.
- **Color of your own POIs:** a color named in the GPX symbol (e.g. “Flag, Blue”) takes priority.
- **Symbols:** follow the GPX symbol name, e.g. the standard Garmin names “Gas Station”, “Campground”, “Restaurant”.

### Map POI categories

The gear on the Map POIs tile (Settings › Map) opens this window. Choose which POIs the map shows and tap Apply.

```{figure} ../images/poi-categories.webp
:alt: Categories of the map POIs

Categories of the map POIs
```

## GPS and Fuel

```{figure} ../images/settings-gps-fuel.webp
:alt: GPS options, tank size and consumption

GPS options, tank size and consumption
```

- **GPS in the status bar:** shows signal and accuracy in the status bar.
- **Compass when standing:** turns the map before you ride off, as long as there is no riding direction yet. Once you have ridden, the map keeps its direction at every stop, because metal and magnets near the device can mislead a compass. The device needs a compass.
- **Tank size and Consumption:** the basis for fuel left and range on the dashboard. Enter the values of your motorcycle.
- **Filled up:** tap it after filling up; it asks first. Northstar then reckons with a full tank.

With **Fuel: Gallons** under Units, tank size and consumption are shown in US gallons and mpg.

## OBD2

```{figure} ../images/settings-obd2.webp
:alt: OBD2 adapter, coolant warning and Max RPM

OBD2 adapter, coolant warning and Max RPM
```

- **OBD2 adapter:** switches the connection to a classic Bluetooth adapter (ELM327) on or off: rpm, coolant temperature, battery voltage and fault codes. Only when this or the WunderLINQ is on does the dashboard have a rev bar and engine values. While it is on, “OBD2” appears in the status line, blue when the adapter is connected. The rev bar on the dashboard also leads here with a tap.
- **Adapter:** chooses the adapter.
- **WunderLINQ (BMW):** takes the engine values from the WunderLINQ app instead of an adapter.
- **Coolant warning:** the temperature from which the coolant is red and blinks on the dashboard, or Off.
- **Max RPM:** the end of the rev bar. Set it to the rev limit of your engine.

How to pair and choose the adapter, and how to use a WunderLINQ X instead, is described under [Devices](devices.md#obd2-adapter).

## Remote

```{figure} ../images/settings-remote.webp
:alt: Remote settings with the functions of the keys

Functions of the keys
```

- **Handlebar remote:** switches the remote on or off.
- **BMW Wonder Wheel (WunderLINQ):** the wheel of a BMW takes the place of all other remotes.
- **Functions:** tap one, then press the button that should do it.
- **Key monitor:** lists what the remote sends while this page is open.

Connecting, teaching and using a remote is described under [Devices](devices.md#remote-controller), all buttons are on [one page to print](remote-buttons.md).

## Camera

The **Camera control** switch is off by default. Switched on, this section has your cameras, **Add camera** and the button of the remote. Everything about it is described in [](camera.md).

```{figure} ../images/settings-camera.webp
:alt: Camera settings with one camera

Camera control with one camera (simulated)
```

## iPhone

The **iPhone messages** switch is off by default. Switched on, this section connects your iPhone and lets you choose what is shown. Everything about it is described in [](iphone.md).

```{figure} ../images/settings-iphone.webp
:alt: iPhone settings, no iPhone connected yet

iPhone messages switched on, no iPhone connected yet
```

## LoRa

The **LoRa group ride** switch is off by default. Switched on, this section shows your node, your group, the LoRa users nearby and the settings of the group ride. How to ride with it is described in [](group-ride.md).

```{figure} ../images/settings-lora.webp
:alt: LoRa settings, switched on

LoRa group ride switched on, no node chosen yet
```

## Units

```{figure} ../images/settings-units.webp
:alt: Units of distance, temperature, time and fuel

Distance, temperature, time and fuel
```

- **Distance and speed:** Automatic, kilometers or miles.
- **Temperature:** Automatic, °C or °F.
- **Time:** Automatic, 24-hour (18:00) or 12-hour (6:00 PM) clock.
- **Fuel:** Automatic, liters (L/100 km) or US gallons (mpg).

“Automatic” follows the device: the region for distance and temperature, the 24-hour setting of the device for the clock, and US gallons only for the US system (not UK). After a change the screen is built again. Tank values are always stored in liters; in gallons the buttons step by 0.1 gal and 1 mpg.

```{figure} ../images/dashboard-us-units.webp
:alt: Dashboard with US units

Dashboard with US units: miles, mph, 12-hour clock and gallons
```

## System

```{figure} ../images/settings-system.webp
:alt: Functions, settings file, trip history, About

Functions, settings file, trip history, About
```

- **Functions:** opens the page for riding aids and extra functions, see [](functions.md). The row counts the riding aids and the modules that are on.
- **Auto-save settings:** keeps a file with your settings in the sync folder, see [below](#your-settings-are-kept). The line shows when it was last saved, or why not. Without a sync folder it says “Settings are not backed up”.
- **Load settings:** reads a settings file you choose, for example from another device. Northstar names the file and asks, then restarts with its settings. Trip 1, Trip 2 and the fuel level stay as they are.
- **Trip history:** the values of Trip 1 and Trip 2 at every start and every reset. It helps to find out why a trip is suddenly lower. It contains times and distances, no places, and stays on the device until you share it.
- **Crash report:** only there after Northstar has crashed, see [](../more/crash-reports.md).
- **About Northstar:** version, licenses and map attribution.

### Your settings are kept

Northstar keeps your settings in a file in the [sync folder](tracks-and-pois.md#gpx-page), so that they come back after a new installation. There is nothing to tap.

- **Saved by itself:** a few seconds after every change, and when you leave Northstar.
- **Read at every start:** only if the file is newer than the settings in the app. Northstar then restarts once.
- **One file per device:** `northstar-settings <device> <code>.json`. Tablet and phone can share a folder.
- **After a new installation:** choose the same sync folder again. Northstar finds its file and restarts with your settings. The trips start at zero then, and the tank counts as full.
- **On a new device:** choose the sync folder. Northstar asks whether to use the settings it finds there.

What you have to do again yourself: download maps, elevation data, overlays and imported map themes; allow the permissions; pair the OBD2 adapter, GoPro, iPhone and LoRa node; choose the widget; and set the colors of single tracks and which tracks are hidden.

```{important}
Keep the file to yourself. It contains your key for online routing and the members of your LoRa group.
```
