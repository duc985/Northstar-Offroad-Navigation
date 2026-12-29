# Following and navigating

## Following a track

While a track is followed, the map shows the next curve (left) and the remaining distance, the distance to the track, the next fuel station and the climb still ahead (right).

```{figure} ../images/map-following.webp
:alt: Following a track on the full-screen map

Following a track
```

### Reverse or stop

To ride the followed track the other way round or to end it, tap the track on the map or “Following” on the GPX page. Both ask first, so that a touch by mistake changes nothing: **Reverse now** or **Keep direction**, **Stop now** or **Keep following**. If you ride against the track, a banner offers **Reverse track**; that one acts at once.

### At the end of the track

Following ends by itself when you have ridden the track and passed its last point, or parked close to it. Northstar shows “Track finished” with the name of the track. If the GPX file has another stage, the banner **Next: …** offers it with the button **Follow** for five minutes; the cross closes it. Loops and tracks that end near their start only count as ridden after half their length.

### What is left, paved and unpaved

The card also shows how much **unpaved** and **paved** riding is still ahead, so you can see at a glance whether there is much off-road left when you are getting tired. On the dashboard the same figures are in a card at the top left of the map.

- **Bar:** the whole track from start to end. The white mark is you, the pale part is behind you. Amber is unpaved, light grey is paved, dark grey is unknown. So you also see where the unpaved stretches are still to come.
- **Unpaved:** gravel, unpaved and trail sections together.
- **Unknown:** the map says nothing about the surface there. It gets its own line when it is more than 5 % of what is left.
- **Arrival:** estimated time at the end of the track. It is calculated from your own pace, separately for paved and unpaved; at the start of a ride rough averages (50 and 30 km/h) stand in. Breaks you have made don't slow the estimate down, and breaks still to come are not included.

The kilometers **ridden**, paved and unpaved, are in the [track info](tracks-and-pois.md) of the followed track. “Ridden” is the part of the track behind you: if you join a track in the middle, it includes the part before that point.

Choose what is shown under [Settings › Tracks](settings.md#tracks), where the card on the dashboard can also be switched off.

The surface comes from the installed map. Without a map of the area only the arrival is shown.

When you leave the track the map gets a red frame and the card turns red.

```{figure} ../images/map-off-track.webp
:alt: Red frame and red card off the track

Off the track
```

Tap **Back to track** on the red card to navigate to the nearest point of the track; there Northstar continues with the track.

```{figure} ../images/back-to-track.webp
:alt: “Back to track” dialog

“Back to track”
```

## Navigating to a destination

Choose a destination in the [search](search.md) or with “Navigate here”. A pin marks it, and the destination card offers the **offline** (BRouter) and **online** (GraphHopper) buttons – you always choose yourself, Northstar never switches on its own. The turn card shows the next turn and its distance.

Offline routing has no fixed distance limit, but it gives up when a route takes about a minute to calculate. How far that is depends on the device, and Offroad reaches less far than Road: on a DMD Nor7 about 550 km in a straight line with Road and 300 km with Offroad. For destinations that are probably too far (more than 500 km with Road, 300 km with Offroad), a yellow note above the buttons says so before you start, also when you navigate to a track. It also appears when offline routing has given up. Use **Online** then. **Cancel** ends a calculation that takes too long.

Off the route Northstar calculates a new one with the same router; while you stop at a fuel station or parking place it waits. The route is saved as “Northstar route.gpx” in the track list, and a running navigation continues after a restart of the app.

```{figure} ../images/route.webp
:alt: Navigating to a destination with the turn card

Navigating to a destination with the turn card
```

### Routing files

Offline routing needs routing files, one for each area of 5° × 5° (up to 250 MB). They come with every map you download; there is nothing to switch on. What each map has, and how to update or delete files, is on the page [Installed maps & terrain](maps.md#routing-files-of-the-maps).

If a route needs a file you don't have – between two maps, or for a map added as a file – the destination card says so with the size and offers **Download routing files**. The card stays until you tap **Not now**. **Offline** is missing from it until the files are there; the route is then calculated by itself. While they load, the card shows the progress and **Online**.

```{figure} ../images/routing-files.webp
:alt: Destination card with the buttons “Download routing files”, “Not now” and “Online”

Routing files for this route are missing
```

If Northstar was closed during the download, it asks at the next start whether to begin the route; it never starts by itself then. If the download was cut off, the card offers it again.

The files come from brouter.de. An interrupted download continues with the next try. An installed BRouter app is not needed, and its files can't be taken over.

### Avoid motorways and toll roads

The profile button on the destination card (Road or Offroad) opens a menu with the routing profile and the switches “Avoid motorways” and “Avoid toll roads”. Your choice is remembered. Offline routing needs nothing else for it; online, GraphHopper only does this with a paid plan and refuses such a route with a free key. Avoiding is a strong penalty, not a ban: where there is no other way, the route still uses such a road.

```{figure} ../images/route-profile.webp
:alt: Profile menu with “Avoid motorways” and “Avoid toll roads”

Profile menu
```
