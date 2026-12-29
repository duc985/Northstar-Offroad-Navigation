# Dashboard and map

## Dashboard (Home)

```{important}
In landscape the dashboard needs a screen of about 7 inches or more. Held upright it also works on phones, with other pages: see [Dashboard in portrait](#dashboard-in-portrait). Where there is no room for it – phones in landscape, small phones, split screen – Northstar shows the full-screen map with a button bar instead; all other functions are the same. If the dashboard is missing on a 7-inch tablet, choose a smaller display size in the Android settings.
```

Where it fits, the dashboard is the start screen.

```{figure} ../images/dashboard.webp
:alt: Dashboard with map, speed panel and fuel panel

Map, speed panel and fuel panel
```

- **Map (left):** your position, tracks and POIs. The gear opens the map settings. While you follow a track, a card shows how much unpaved and paved riding is left and when you arrive, see [](navigation.md).
- **Speed (center):** heading and speed in large digits, below them the guidance box. At the bottom: coolant temperature and battery voltage from the OBD2 adapter, each with its symbol, and the engine lamp centered below them.
- **Coolant and battery colors:** coolant below 60 °C is blue (engine still cold), then white, and red and blinking from the warning temperature on (105 °C unless you change it under Settings › OBD2). The battery is white between 12.5 and 14.7 V and red below 12.5 V (battery weak) or above 14.7 V (charging regulator). Without an OBD2 connection both show a dash.
- **Guidance box:** the next curve of the followed track. Off the track it turns red and points back; tap it to navigate back to the track.
- **Fuel (right):** tank scale (E–F), estimated fuel and range. The “~” in front of the range marks it as an estimate. Each segment of the bar stands for 50 km.

```{figure} ../images/dashboard-panels.webp
:alt: Speed panel and fuel panel

Speed panel (left) and fuel panel (right)
```

- **Since fill-up, Today, Trip 1, Trip 2:** distances, each with a grey symbol in front. Tap a trip, then “Reset?” to set it to zero.
- **Fuel on track, Track end:** distance to the next fuel station on the track and, below it, the detour off the track to reach it (e.g. “0.7 km” and “+4.9 km”); the color shows whether the range reaches it (green = yes, amber = less than 30 km left on arrival, red = no). Track end: remaining distance and estimated arrival at the end of the track, without breaks.
- **Fuel nearby:** takes the place of “Fuel on track” while you follow no track. On a track it appears as well when another station is clearly nearer, see [below](#fuel-nearby).
- **Reset:** tap it after filling up and confirm with “Reset – tank full”.
- **Rev bar:** engine speed from the OBD2 adapter with the thousands as digits; the last fifth is red. A tap on the rev bar opens Settings › OBD2, where you choose the adapter.

```{note}
Fuel and range are estimates based on your tank size, your consumption and the distance ridden. They are not measured in the tank.
```

### Fuel nearby

Without a track Northstar shows the nearest fuel station from your offline maps, within 50 km (31 mi): on the dashboard in the fuel panel, on the full-screen map in a card at the top right.

```{figure} ../images/nearest-fuel.webp
:alt: Full-screen map without a followed track, the nearest fuel station at the top right

Fuel nearby on the full-screen map
```

- **Arrow and distance:** the direction and the straight-line distance to the station; the road there is usually longer.
- **Color:** whether your range reaches it (green = yes, amber = less than 30 km left on arrival, red = no). For the color Northstar reckons with a road 2.5 times as long as the straight line, as in the mountains. In flat country it therefore warns earlier than needed.
- **Tap:** opens the station with its address and **Navigate here**.

While you follow a track or a route, the next station along it comes first (“Fuel on track”, distance along the track). Another station, off the track or behind you, is shown as well when it is clearly nearer, even with a detour on the road. It is marked **Fuel nearby**: straight-line distance, not along the track. On a low screen it takes the place of “Since fill-up”. You can switch this off under **Settings › System › Functions › Fuel nearby**.

### With the handlebar remote

The joystick of the [handlebar remote](settings.md#buttons-of-the-handlebar-remote) moves a yellow frame over the buttons of both dashboards, button A presses the framed one. In landscape it starts at “GPX”, in portrait at “Home”. The frame goes away with button B, with a touch or after 10 seconds without a push.

```{figure} ../images/remote-frame.webp
:alt: Dashboard with the yellow frame of the remote around the GPX button

The yellow frame of the remote, here on “GPX”
```

### Engine lamp

The engine lamp sits on the dashboard, centered below the coolant and battery values; it is there even without an OBD2 adapter. It is light grey as long as there is no fault and turns yellow when the engine control reports one. Tap it to see the fault codes (see [](engine-data.md)). The lamp is shown on the dashboard only, not on the full-screen map.

### Status line

Switched on under **Settings › Dashboard › Status bar**, a thin line at the very top shows:

```{figure} ../images/status-line.webp
:alt: Status line at the top of the screen

Status line
```

- **Left:** battery of the device, clock, markers of switched-on functions (e.g. the group ride) and, with the Daylight riding aid, sunset and the daylight left.
- **Middle:** GPS accuracy and altitude. On phones held upright the altitude is left out, so the devices on the right stay fully visible.
- **Right:** the Bluetooth devices in use – OBD2, Remote and LoRa – each with a Bluetooth symbol: blue when connected, grey when not. A device appears only when its function is switched on.

## Dashboard in portrait

Held upright, tablets and phones show the map on top and the dashboard below it.

```{figure} ../images/portrait.webp
:alt: Dashboard in portrait with map, strip and the riding page
:width: 50%

Dashboard in portrait on a tablet: the riding page
```

- **Strip below the map:** on every page the speed, the next curve (red with the way back when you are off the track), coolant, battery and the engine lamp.
- **Home** goes to the next page below the strip; the dots on the button show which one you see. Android's Back leads to the riding page.
- **Riding page:** rev bar, fuel and range, what is left of the track by surface with the arrival, and the fuel station that matters.
- **Fuel page:** trips, distance today and since the fill-up, fuel stations and **Reset** after filling up.
- **Apps page:** your favourite apps and the widget, only with the [apps dashboard](#apps-dashboard) switched on.

```{figure} ../images/portrait-fuel.webp
:alt: Dashboard in portrait with the fuel page
:width: 50%

The fuel page
```

Tablets have the buttons Home, Map, GPX, SOS, Apps, Settings and Exit. On phones **Map** and **Apps** are missing from the bar: the button with the two arrows on the map opens the whole map, **Home** leads back. The fuel page of a phone shows a little less.

```{figure} ../images/portrait-phone.webp
:alt: Dashboard in portrait on a phone, with the button for the whole map at the top right
:width: 40%

On a phone
```

The whole map has no warnings for coolant and engine; they are on the pages of Home. If you want the map alone in portrait, switch the dashboard off under **Settings › Dashboard**; that also applies in landscape.

## Apps dashboard

A second dashboard for the stop or the ride to the trail: the map, your favourite apps and one widget – without the speed, fuel and rev panels. Switch it on under **Settings › Dashboard › Apps dashboard**; then “Home” in the button bar switches between the two dashboards. In portrait it is one of the [pages of Home](#dashboard-in-portrait).

```{figure} ../images/apps-dashboard.webp
:alt: Apps dashboard with map, favourite apps and a widget

Apps dashboard before apps and a widget are chosen
```

- **Apps:** tap an app to open it; “Add” adds an app to your favourites.
- **Widget:** “Choose widget” places one Android widget, for example weather, a music player or a messenger.
- **Backup:** the favourite apps are part of the settings backup; after a new installation the widget has to be chosen again.

## Map view

The map fills the screen. A short tap on the map shows the button bar for about ten seconds.

```{figure} ../images/map-dock.webp
:alt: Full-screen map with the button bar

Full-screen map with the button bar
```

The buttons from left to right:

- **Back:** returns to the dashboard.
- **GPX:** opens the tracks and POIs.
- **Search:** finds a place.
- **Layers:** changes the map theme.
- **Arrow:** switches between “track up” (the map turns with you) and “north up”.
- **Position:** centers the map on your position again and follows you.
- **Minus and plus:** zoom out and in. While the map follows you, your position keeps its place on the screen.

When **Ride recording** is switched on the bar also has a record button (white, red while recording), and with the **LoRa group ride** switched on a group button; both sit after Layers.

### Tap a track or a POI

A tap on a track on the map opens its [track information](tracks-and-pois.md#track-information) with the button **Start**, which asks how to [start the track](tracks-and-pois.md#starting-a-track). For the track you are following, the window has **Reverse** and **Stop following** instead; both ask once more.

A tap on a ford (F), gate (G) or barrier (B) of the followed track shows how far away it is and which ones come after it.

A tap on a POI shows its address and distance; below them, **Navigate here** takes you there. This works for your own POIs and for those of the map, such as fuel stations, cafés and named peaks. A POI of the map also has **Save as POI**, which copies it into “My POIs”.

**Show on map** moves the map to the whole track. The map then stays there as long as you stand still, however long you look; it also does so when you have a POI or a search result shown. **Back to my position** at the bottom takes you back. If you ride, the map returns by itself after half a minute without a touch. It then has the zoom it had before.

A tap anywhere else on the map shows the button bar.

```{figure} ../images/map-track-info.webp
:alt: Track information opened from the map, with the Start button

A tap on a track on the map
```

```{figure} ../images/map-poi-info.webp
:alt: Address of a POI opened from the map, with Navigate here below it

A tap on a POI on the map
```

```{figure} ../images/map-track-shown.webp
:alt: The whole track on the map with the button Back to my position

A track shown on the map: it stays until you go back
```

### A point on the map

If you move the map by hand (or, on the full-screen map, with the joystick of the remote), a crosshair appears in the middle. Tap it, press button A on the remote, or press and hold any spot on the map to open **This point**:

- **Name and Save as POI:** saves the point into “My POIs”.
- **Navigate here:** sets the point as destination and calculates the route; choose Road or Offroad and **Offline** or **Online**.

If the crosshair is right on a POI, the POI opens instead.

After the time set under “Crosshair off after” (10 s by default) without operation, the map jumps back to your position.

```{figure} ../images/map-point.webp
:alt: “This point” menu

“This point” menu for a point on the map
```

## Screen orientation

Landscape is the standard. The screen does not turn by itself, so the picture stays steady on the bike. Change it under **Settings › Dashboard › Screen orientation**:

- **Landscape (default) or Portrait:** holds the screen in that orientation.
- **Auto:** follows the device, in all four directions.
- **Turn by 180°:** turns the held orientation upside down, for a device mounted the other way round. Tap it again to turn back.

Some navigation tablets, for example the DMD Nor7, do not let an app turn the screen. Northstar notices this after a few seconds, goes back to **Auto** and says so in the settings. From then on it leaves out **Turn by 180°**, which has no effect there. The rotation setting of the device itself may still turn the screen: switch on auto-rotate on the device, hold it the new way, then switch auto-rotate off again so that it does not turn on the way.

What the dashboard looks like upright is described under [Dashboard in portrait](#dashboard-in-portrait).

## SOS

This page shows your own position in large type so you can read it out to the rescue service. It works without internet.

```{figure} ../images/sos.webp
:alt: Emergency card

Emergency card with the position in three formats
```

- The position is shown as decimal degrees, as degrees, minutes and seconds, and as a Plus Code.
- The time of the GPS position, its accuracy and the altitude are shown above it.
- Without a current GPS position, the last known position is shown and marked as such.
- **Share position** sends the position as text, for example by SMS or messenger.
- The page does not make a call. It shows the emergency numbers 112 and 911 with the regions where they apply; dial yourself. Tap anywhere to close the page.
