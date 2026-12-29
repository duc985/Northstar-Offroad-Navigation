# Settings

The settings are sorted into categories in a bar on the left: **Dashboard, Map, Tracks, POIs, GPS & Fuel, OBD2, Remote, LoRa and System**. A tap shows that category on the right; in portrait the bar shows only the icons. When not all categories fit, an arrow at the bottom of the bar shows that it scrolls. Values are chosen with large buttons instead of sliders – easy to hit with gloves. The “i” at the top right opens the About page. Changes are saved at once and kept after a restart.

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
- **Elevation:** elevation profile of the track ahead, on the map while you follow a track.
- **Track overview:** small map with the whole track at the bottom left. It steps aside where the other cards leave no room for it.
- **Auto-zoom:** shows more of the way ahead the faster you ride. Below 30 km/h (19 mph) the map is as close as while standing, then it gets wider in three steps, at 30, 55 and 75 km/h (19, 34 and 47 mph). It glides from one step to the next and waits a few seconds, so that braking for a bend changes nothing. Your own zoom steps are kept as an offset.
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

- **While following, what is left:** switches the card on the dashboard's map on or off, and chooses what it and the card on the full map show: the bar, the distance left on unpaved and paved, and the arrival. All are on at the start. See [What is left, paved and unpaved](navigation.md#what-is-left-paved-and-unpaved).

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
- **Reset:** sets the distance since the last fill-up to zero.

With **Fuel: Gallons** under Units, tank size and consumption are shown in US gallons and mpg.

## OBD2

```{figure} ../images/settings-obd2.webp
:alt: OBD2 adapter, coolant warning and Max RPM

OBD2 adapter, coolant warning and Max RPM
```

- **OBD2 adapter:** switches the connection to a classic Bluetooth adapter (ELM327) on or off: rpm, coolant temperature, battery voltage and fault codes. While it is on, “OBD2” appears in the status line, blue when the adapter is connected. The rev bar on the dashboard also leads here with a tap.
- **Adapter:** chooses the adapter.
- **Coolant warning:** the temperature from which the coolant is red and blinks on the dashboard, or Off.
- **Max RPM:** the end of the rev bar. Set it to the rev limit of your engine.

### Choosing the OBD2 adapter

Pair the adapter in the Bluetooth settings of the device first. The PIN is usually 1234 or 0000. Northstar also needs the “Nearby devices” permission.

```{figure} ../images/obd2-adapter.webp
:alt: Choice of the OBD2 adapter

Adapter choice
```

- **Automatic:** uses the saved adapter, otherwise paired devices with a typical adapter name (OBD, ELM, vLinker …).
- **Pair …:** use it when the adapter is not paired yet.

## Remote

Switch on **Handlebar remote** to operate Northstar with the DMD Remote 2 – connected by the DMD cable or by Bluetooth. The keys are preset for the DMD Remote 2.

```{figure} ../images/settings-remote.webp
:alt: Remote settings with the functions of the keys

Functions of the keys
```

**Another remote:** tap a function, then press the button on the remote that should do it. If that button already had another function, the two swap and Northstar says so above the list. For remotes without a joystick, “Next button” moves the yellow frame from button to button and “Select” presses the framed one (under “More functions”). “Reset all keys to the DMD Remote 2” undoes your changes, and the key monitor at the bottom lists every input the remote sends while this page is open. With “Test the buttons” they only appear there and move nothing, until you tap “Stop the test” or press no button for 15 seconds.

### Buttons of the handlebar remote

| Button | Dashboards | Full-screen map | Menus and dialogs |
|---|---|---|---|
| **Joystick** | Move the yellow frame over the buttons | Move the map – a crosshair appears | Move the yellow frame |
| **A** | Press the framed button; without a frame: back to your position; map moved: menu for the crosshair point | Back to your position; map moved: menu for the crosshair point | Press the framed button |
| **B** | Take the frame away; without a frame: track up / north up | Switch track up / north up | One step back / close; an open delete question first |
| **Rocker** | Zoom in and out (hold to keep zooming) | Zoom in and out (hold to keep zooming) | Move the frame five rows |
| **B, held** | Save a waypoint into “My POIs” | Save a waypoint into “My POIs” | – |
| **A, held** | Menu mode on or off | Menu mode on or off: the frame moves over the buttons on the map | – |

```{figure} ../images/fixed/remote-dashboard.webp
:alt: The dashboard with the frame on “GPX”, dashed lines around everything the joystick can reach, and the functions of joystick, A, B and rocker

What the joystick reaches on the dashboard. The dashed lines are drawn into the picture, the app does not show them
```

- **One push, one step:** let the joystick go back to the middle, then push again for the next button.
- **The first push** on a dashboard only shows the frame, on “GPX”, in portrait on “Home”. It goes away after 10 seconds without a push or when you touch the screen. The frame passes the crosshair on the map by.
- **Exit** asks first when you press it with the remote, so that one wrong press does not end the navigation.
- **Only by touch:** the gears and the rev bar on the dashboard (their pages are in the settings too), the widget on the apps dashboard, and text fields.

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
:alt: Functions, saving and loading settings, About

Functions, saving and loading settings, About
```

- **Functions:** opens the page for riding aids and extra functions, see [](functions.md). The row counts the riding aids and the modules that are on.
- **Save settings:** writes all settings to a file, including the members of your LoRa group. The file also contains your key for online routing, so do not pass it on. Maps, tracks and downloaded overlays are not in it.
- **Load settings:** reads a saved file, for example after a new installation, and restarts the app. Every setting is then as it was when you saved, also those you have changed since.
- **Crash report:** only there after Northstar has crashed, see [](../more/crash-reports.md).
- **About Northstar:** version, licenses and map attribution.
