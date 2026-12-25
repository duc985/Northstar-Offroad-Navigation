# Following and navigating

## Following a track

While a track is followed, the map shows the next curve (left) and the remaining distance, the distance to the track, the next fuel station and the climb still ahead (right).

```{figure} ../images/map-following.webp
:alt: Following a track on the full-screen map

Following a track
```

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

Offline routing has no fixed distance limit, but it gives up when a route takes about a minute to calculate. How far that is depends on the device, and Offroad reaches less far than Road: on a DMD Nor7 about 550 km in a straight line with Road and 300 km with Offroad. For destinations that are probably too far (more than 500 km with Road, 300 km with Offroad), a yellow note above the buttons says so before you start. It also appears when offline routing has given up. Use the online button (cloud) then.

Off the route Northstar calculates a new one with the same router; while you stop at a fuel station or parking place it waits. The route is saved as “Northstar route.gpx” in the track list, and a running navigation continues after a restart of the app.

```{figure} ../images/route.webp
:alt: Navigating to a destination with the turn card

Navigating to a destination with the turn card
```

### Routing files

Offline routing needs routing files once, one for each area of 5° × 5° (about 20–250 MB). Switch on “Offline routing” under **Settings › System › Functions** and open “Offline routing: settings”:

```{figure} ../images/offline-routing.webp
:alt: Page of the offline routing with the two download buttons

The page “Offline routing”
```

- **Choose a country** lists the files of a country or US state. Files you don't need can be left out.
- **Files for the map area** takes the area the map shows.
- If a route needs a file you don't have, Northstar names it, and the page offers it for download.

```{figure} ../images/routing-files.webp
:alt: The routing files of a country with their sizes

The routing files of a country
```

The files come from brouter.de. An interrupted download continues with the next try. **Update routing files** loads them again with the current roads; the old file works until the new one is complete. An installed BRouter app is no longer needed, and its files can't be taken over.

### Avoid motorways and toll roads

The profile button on the destination card (Road or Offroad) opens a menu with the routing profile and the switches “Avoid motorways” and “Avoid toll roads”. They work with offline and online routing and are remembered. Avoiding is a strong penalty, not a ban: where there is no other way, the route still uses such a road.

```{figure} ../images/route-profile.webp
:alt: Profile menu with “Avoid motorways” and “Avoid toll roads”

Profile menu
```
