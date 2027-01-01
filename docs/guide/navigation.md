# Following and navigating

## Following a track

While a track is followed, the map shows the next two hints on the left and the trip box on the right. The followed track is a wide blue line, you are the red arrow.

```{figure} ../images/map-following.webp
:alt: Following a track on the full-screen map

Following a track: the next two hints on the left, the trip box on the right
```

### The next two hints

The next hint is on top. Below the line, after “then”, is the one that follows, with its distance **from the first one**.

- **On a track:** curves and roundabouts. The arrow stands on a green, yellow or red field: the redder, the tighter the curve.
- **On a route:** only the turns, not the bends of the road.
- **Roundabout:** the symbol shows its roads and your way through, the number is the exit to take. Without a number Northstar could not count the exits reliably; then only “roundabout” is shown.

Curves and roundabouts come from the shape of the track and the installed map. They do not replace your own judgement of the road.

### The trip box

The trip box shows what is still to come. On the dashboards it is a card on the map.

- **Arrival, time and distance left:** to the end of the track or route. They are calculated from your own pace, separately for paved and unpaved; at the start of a ride rough averages (50 and 30 km/h) stand in. Breaks you have made don't slow the estimate down, and breaks still to come are not included.
- **Bar:** the whole track from start to end, with a red arrow for you. The part behind you is pale. Amber is unpaved, light grey is paved, dark grey is unknown. So you also see where the unpaved stretches are still to come.
- **Unpaved left:** gravel, unpaved and trail sections together. “Unknown” gets its own line when the map says nothing about the surface of more than 5 % of what is left.
- **Drop:** the estimated fuel in the tank, on the full-screen map only. Next to it, with the pump, is the next fuel station; tap it to [ride there](#to-the-fuel-station-and-back).
- **Pin:** saves this place as a waypoint in “My POIs”. It needs a current GPS position.
- **End:** ends following or the navigation. It asks first.
- **Three dots:** the [route options](#route-options).

The surface comes from the installed map. Without a map of the area only arrival, time and distance are shown. Choose the lines of the box under [Settings › Tracks](settings.md#tracks), where the card on the dashboard can also be switched off.

The kilometers **ridden**, paved and unpaved, are in the [track info](tracks-and-pois.md#track-information) of the followed track. “Ridden” is the part of the track behind you: if you join a track in the middle, it includes the part before that point.

### Reverse or stop

To ride the followed track the other way round or to end it, tap the track on the map or “Following” on the GPX page. To end it you can also tap **End** in the trip box. Both ask first, so that a touch by mistake changes nothing: **Reverse now** or **Keep direction**, **Stop now** or **Keep following**. If you ride against the track, a banner offers **Reverse track**; that one acts at once.

### At the end of the track

Following ends by itself when you have ridden the track and passed its last point, or parked close to it. Northstar shows “Track finished” with the name of the track. If the GPX file has another stage, the banner **Next: …** offers it with the button **Follow** for five minutes; the cross closes it. Loops and tracks that end near their start only count as ridden after half their length.

### Off the track

When you leave the track the map gets a red frame and a red card shows the distance and the direction “to track”.

```{figure} ../images/map-off-track.webp
:alt: Red frame and red card off the track

Off the track
```

Tap **Back to track** on the red card to navigate to the nearest point of the track; there Northstar continues with the track.

```{figure} ../images/back-to-track.webp
:alt: “Back to track” dialog

“Back to track”
```

If you meet the track again on the way there, just ride on along it: after 100 m at the latest Northstar follows the track again.

## To the fuel station and back

You can leave the track to fill up, and Northstar brings you back to it.

1. Tap **Fuel on track**, **Fuel nearby** or the fuel warning. The station opens with its name and distance.
2. Tap **Offline** or **Online**. Northstar leads you to the station and remembers your track, its direction and where you turned off.
3. Fill up and tap **Filled up**.
4. The card **Back to track** offers the ways back. Tap one, then Northstar follows the track again in the same direction.

```{figure} ../images/way-back.webp
:alt: Card “Back to track” with the buttons “Nearest point” and “Where you turned off”

Back to the track after filling up
```

- **Nearest point:** the nearest place on the whole track. The button says what it costs, for example “skips 1.7 km of track” or “repeats 280 m of track”.
- **Where you turned off:** the place where you left the track. It comes first when the nearest point would skip or repeat more than 10 km, or when the road there leads past it anyway.
- **Follow track again:** is there instead when you are right beside the track.

Good to know:

- The way back is kept for 36 hours, also when Northstar was closed. The **✕** on the card discards it, but asks first.
- **Back to track** is also in the trip box while you are still on the way to the station, in case you change your mind.
- With the remote on the full-screen map, button A opens the choice.
- This works for fuel stations only. For other destinations start the track again yourself.

## Navigating to a destination

Choose a destination in the [search](search.md) or with “Navigate here”. A pin marks it, and the destination card offers the **offline** (BRouter) and **online** (GraphHopper) buttons – you always choose yourself, Northstar never switches on its own. The next two turns are shown as on a track, see [The next two hints](#the-next-two-hints). Street names are shown with online routing only.

Offline routing has no fixed distance limit, but it gives up when a route takes about a minute to calculate. How far that is depends on the device, and Offroad reaches less far than Road: on a DMD Nor7 about 550 km in a straight line with Road and 300 km with Offroad. For destinations that are probably too far (more than 500 km with Road, 300 km with Offroad), a yellow note above the buttons says so before you start, also when you navigate to a track. It also appears when offline routing has given up. Use **Online** then. **Cancel** ends a calculation that takes too long.

Without a current GPS position Northstar waits for the next one and then starts the route.

Off the route Northstar calculates a new one with the same router; while you stop at a fuel station or parking place it waits. The route is saved as “Northstar route.gpx” in the track list, and a running navigation continues after a restart of the app.

```{figure} ../images/route.webp
:alt: Navigating to a destination with the turn card

Navigating to a destination with the turn card
```

### The destination on the map

Tap the head of the pin to open the destination: name, distance, address, **Save as POI** and **Stop navigation**. Without a running navigation it has **Remove destination** and the buttons for the route instead.

The destination goes away by itself when its route ends: on arrival, with **End**, or when you go on to a track. You have also arrived when you stand for 20 seconds within 60 m of it. A POI you saved stays. The **✕** on the destination card ends only the navigation to this destination.

### Routing files

Offline routing needs routing files, one for each area of 5° × 5° (up to 250 MB). They come with every map you download; there is nothing to switch on. What each map has, and how to update or delete files, is on the page [Installed maps & terrain](maps.md#routing-files-of-the-maps).

If a route needs a file you don't have – between two maps, or for a map added as a file – the destination card says so with the size and offers **Download routing files**. The card stays until you tap **Not now**. **Offline** is missing from it until the files are there; the route is then calculated by itself. While they load, the card shows the progress and **Online**.

```{figure} ../images/routing-files.webp
:alt: Destination card with the buttons “Download routing files”, “Not now” and “Online”

Routing files for this route are missing
```

If Northstar was closed during the download, it asks at the next start whether to begin the route; it never starts by itself then. If the download was cut off, the card offers it again.

The files come from brouter.de. An interrupted download continues with the next try. An installed BRouter app is not needed, and its files can't be taken over.

## Route options

The three dots in the trip box open the route options. The profile and what to avoid are also behind the profile button on the destination card. Your choice is remembered.

```{figure} ../images/route-options.webp
:alt: Route options with “Road blocked”, “Other route”, the profiles and what to avoid

Route options on the way to a destination
```

If you change something on the way, tap **Update route**. Northstar then calculates the route again. A track you follow stays as it is: the options count for ways to a track or destination and round a blocked road.

### Profile

| Profile | What it looks for |
|---|---|
| **Road** | Paved roads, small ones before motorways |
| **Offroad light** | Firm gravel and farm tracks |
| **Offroad medium** | Gravel and farm tracks, some of them soft |
| **Offroad hard** | Soft and rough tracks; expect ruts, mud and rocks |

Online routing knows only one offroad level.

```{warning}
The profile uses what the map says about a way. It does not know how the way looks today, whether it is closed, or whether you may ride there. Check that yourself.
```

### Avoid

- **Motorways** and **Toll roads**
- **Bad ways:** ways that the map marks as very rough.

Avoiding is a strong penalty, not a ban: where there is no other way, the route still uses such a road. Offline routing needs nothing else for it. Online, GraphHopper only does this with a paid plan and refuses such a route with a free key.

### Road blocked

The road ahead is closed? Tap **Road blocked** and choose how far: 100 m, 500 m or 2 km. Northstar looks for a way round and shows how much longer it is. Only **Take detour** changes the route.

```{figure} ../images/road-blocked.webp
:alt: “Road blocked” with a detour that is no longer than the route before

The detour is shown before you take it, here one that is no longer
```

- It also works on a track: the detour leads behind the closed stretch, and the track goes on there.
- The closed stretch counts for this navigation only. If you ride through it after all, Northstar drops it.
- Online this needs a paid GraphHopper plan, like “Avoid”.

### Other route

Only on a route to a destination or to a track: **Other route** shows a second way next to yours on a small map, with length, time and the unpaved part. **Take other** changes to it, **Keep route** leaves everything as it is. If there is no second way that is really different, the window says so.

```{figure} ../images/other-route.webp
:alt: Two routes on a small map, your route in blue and the other one in magenta

Your route in blue, the other one in magenta
```
