# Dashboard

## Dashboard (Home)

```{important}
In landscape the dashboard needs a screen of about 7 inches or more. Held upright it also works on phones, with other pages: see [Dashboard in portrait](#dashboard-in-portrait). Where there is no room for it – phones in landscape, small phones, split screen – Northstar shows the full-screen map with a button bar instead; all other functions are the same. If the dashboard is missing on a 7-inch tablet, choose a smaller display size in the Android settings.
```

Where it fits, the dashboard is the start screen. The full-screen map has [a page of its own](map-view.md).

```{figure} ../images/dashboard.webp
:alt: Dashboard with map, speed panel and fuel panel

Map, speed panel and fuel panel
```

- **Map (left):** your position, tracks and POIs. The gear opens the map settings. While you follow a track or a route, the [trip box](navigation.md#the-trip-box) shows what is left and when you arrive.
- **Speed (center):** heading and speed in large digits, below them the next two hints. At the bottom: coolant temperature, engine lamp and battery voltage. They are there only when OBD2 or the WunderLINQ is switched on.
- **Coolant and battery colors:** coolant below 60 °C is blue (engine still cold), then white, and red and blinking from the warning temperature on (105 °C unless you change it under Settings › OBD2). The battery is white between 12.5 and 14.7 V and red below 12.5 V (battery weak) or above 14.7 V (charging regulator). While the adapter is not connected both show a dash.
- **Next hints:** on a track the next curve or roundabout, on a route the next turn; below the line, after “then”, the one that follows, see [The next two hints](navigation.md#the-next-two-hints). Off the track the field turns red and points back; tap it to navigate back to the track.
- **Fuel (right):** tank scale (E–F), estimated fuel and range. The “~” in front of the range marks it as an estimate. Each segment of the bar stands for 50 km. The filled segments have the color of your range: green, amber or red.

```{figure} ../images/dashboard-panels.webp
:alt: Speed panel and fuel panel

Speed panel (left) and fuel panel (right)
```

- **Since fill-up and Today:** the distances since you last filled up and since this morning.
- **Trip 1 and Trip 2:** tap one or both to mark them. The button below then says “Reset Trip 1”, for example, and sets only the marked trips to zero. A mark goes away after 15 seconds or with a second tap.
- **Fuel on track:** distance to the next fuel station on the track and, below it, the detour off the track to reach it (e.g. “0.7 km” and “+4.9 km”); the color shows whether the range reaches it (green = yes, amber = less than 30 km left on arrival, red = no). Tap it to [ride to the station](navigation.md#to-the-fuel-station-and-back).
- **Fuel nearby:** takes the place of “Fuel on track” while you follow no track, or when another station is clearly nearer, see [below](#fuel-nearby).
- **Filled up:** tap it after filling up and confirm with “Tank full”. It is there while no trip is marked.
- **Rev bar:** engine speed with the thousands as digits; the last fifth is red. A tap on it opens Settings › OBD2. Without engine data there is no rev bar, and the map and the panels are higher.
- **Exit:** asks before it closes Northstar and ends the navigation.

```{note}
Fuel and range are estimates based on your tank size, your consumption and the distance ridden. They are not measured in the tank.
```

### Fuel nearby

Without a track Northstar shows the nearest fuel station from your offline maps, within 50 km (31 mi): on the dashboard in the fuel panel, on the full-screen map in a card.

```{figure} ../images/nearest-fuel.webp
:alt: Full-screen map without a followed track, the nearest fuel station at the top right

Fuel nearby on the full-screen map
```

- **Arrow and distance:** the direction and the straight-line distance to the station; the road there is usually longer.
- **Color:** whether your range reaches it (green = yes, amber = less than 30 km left on arrival, red = no). For the color Northstar reckons with a road 2.5 times as long as the straight line, as in the mountains. In flat country it therefore warns earlier than needed.
- **Tap:** opens the station with its address and **Navigate here**.

Only one station is shown at a time. While you follow a track or a route, that is the next one along it (“Fuel on track”, distance along the track). Another station, off the track or behind you, takes its place when it is clearly nearer, even with a detour on the road. It is marked **Fuel nearby** and has an arrow: straight-line distance, not along the track. Next to a fuel warning both are shown. You can switch this off under **Settings › System › Functions › Fuel nearby**.

### Fuel warning

If your range gets tight for the next station on the track, a card takes the place of the station:

- **Yellow:** you reach the station, but with less than 30 km of range left.
- **Red:** your range does not reach it.

Tap the card to open the station. On the full-screen map the card has a **✕** that hides it until the warning changes. You can switch the warning off under **Settings › System › Functions › Fuel on track warning**.

### With the handlebar remote

The joystick of the [handlebar remote](devices.md#remote-controller) moves a yellow frame over the buttons of both dashboards, button A presses the framed one. In landscape it starts at “GPX”, in portrait at “Home”. The frame goes away with button B, with a touch or after 10 seconds without a push.

```{figure} ../images/remote-frame.webp
:alt: Dashboard with the yellow frame of the remote around the GPX button

The yellow frame of the remote, here on “GPX”
```

### Engine lamp

The engine lamp sits on the dashboard between the coolant and battery values. It is there when OBD2 or the WunderLINQ is switched on. It is light grey as long as there is no fault and turns yellow when the engine control reports one. Tap it to see the fault codes (see [](engine-data.md)). The lamp is shown on the dashboard only, not on the full-screen map.

### Status line

Switched on under **Settings › Dashboard › Status bar**, a thin line at the very top shows:

```{figure} ../images/status-line.webp
:alt: Status line at the top of the screen

Status line
```

- **Left:** battery of the device, clock, markers of switched-on functions (e.g. the group ride) and, with the Daylight riding aid, sunset and the daylight left.
- **Middle:** GPS accuracy and altitude. On phones held upright the altitude is left out, so the devices on the right stay fully visible.
- **Right:** the Bluetooth devices in use – OBD2, Remote, iPhone and LoRa – each with a Bluetooth symbol: blue when connected, grey when not. A device appears only when its function is switched on.

## Dashboard in portrait

Held upright, tablets and phones show the map on top and the dashboard below it.

```{figure} ../images/portrait.webp
:alt: Dashboard in portrait with map, strip and the riding page
:width: 50%

Dashboard in portrait on a tablet: the riding page
```

- **Strip below the map:** on every page the speed and the next two hints (red with the way back when you are off the track); with engine data also coolant, battery and the engine lamp.
- **Home** goes to the next page below the strip; the dots on the button show which one you see. Android's Back leads to the riding page.
- **Riding page:** fuel and range, the trip box with the arrival and what is left, and the fuel station that matters; with engine data also the rev bar. Without a track it shows today's distance.
- **Fuel page:** trips, distance today and since the fill-up, fuel stations and **Filled up** after filling up.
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

A second dashboard for the stop or the ride to the trail: the map, your favourite apps and one widget – without the speed, fuel and rev panels. “Home” in the button bar switches between the two dashboards. If you don’t need it, switch it off under **Settings › Dashboard › Apps dashboard**. In portrait it is one of the [pages of Home](#dashboard-in-portrait).

```{figure} ../images/apps-dashboard.webp
:alt: Apps dashboard with map, favourite apps and a widget

Apps dashboard before apps and a widget are chosen
```

- **Apps:** tap an app to open it; “Add” adds an app to your favourites.
- **Widget:** “Choose widget” places one Android widget, for example weather, a music player or a messenger.
- **Backup:** the favourite apps are part of the settings backup; after a new installation the widget has to be chosen again.

## Screen orientation

Landscape is the standard. The screen does not turn by itself, so the picture stays steady on the bike. Change it under **Settings › Dashboard › Screen orientation**:

- **Landscape (default) or Portrait:** holds the screen in that orientation.
- **Auto:** follows the device, in all four directions.
- **Turn by 180°:** turns the held orientation upside down, for a device mounted the other way round. Tap it again to turn back.

Some navigation tablets, for example the DMD Nor7, do not let an app turn the screen. Northstar notices this after a few seconds, goes back to **Auto** and says so in the settings. From then on it leaves out **Turn by 180°**, which has no effect there. The rotation setting of the device itself may still turn the screen: switch on auto-rotate on the device, hold it the new way, then switch auto-rotate off again so that it does not turn on the way.

What the dashboard looks like upright is described under [Dashboard in portrait](#dashboard-in-portrait).
