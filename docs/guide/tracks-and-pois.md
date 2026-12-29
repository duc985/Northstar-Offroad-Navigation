# Tracks and POIs

## GPX page

All tracks and POIs are managed here.

```{figure} ../images/gpx.webp
:alt: GPX page with tracks and POIs

GPX page. The small play symbol (simulated ride) is only in the test build used for the screenshots.
```

- **+ Track:** adds GPX or ZIP files. You can also share a file with Northstar from another app.
- **Sync folder:** keeps tracks, POIs and recordings in step with a folder on the device, for example one that a sync app such as Autosync connects to Google Drive. The round button with the two arrows at the top right syncs now; the first time it asks for the folder. The line below “GPX” shows the folder and the time of the last sync; tap it to choose another folder. If something went wrong, a red line says what; tap it to choose the folder again.
- **Search:** the magnifier at the top right opens a text field for the names of the tracks. “✕” closes it. In landscape only the matching tracks are listed while the keyboard is open. Search and filter appear from six tracks on.
- **All, Shown, Hidden:** lists all tracks, only those shown on the map, or only the hidden ones.
- **Subfolders:** files from subfolders of the sync folder (for example one folder per day of a tour) appear as groups with a folder symbol and the number of files and tracks or POIs. Groups start closed: “+” opens one, “−” closes it. The eye of a group shows or hides all its files on the map at once. Only one level of subfolders is read; folders inside a day folder are ignored. While you search, track groups with a match open by themselves. Files imported by hand are not in a group.
- **Sort:** the button with the two arrows on the right shows the order, by name or newest first; a tap changes it. On narrow phones it shows only the arrows. The name is the one stored in the GPX file, or else the file name; if the only track in a file is called something else, its name is shown below.
- **Bin:** deletes a track, a POI file or a single POI after a confirmation. A GPX file with both tracks and POIs is listed in both sections: the bin at the track deletes only its tracks, the bin at the POI file only its POIs. The question then says what stays. Neither changes the file in the sync folder; what you deleted comes back when that file changes there. Deleting a single POI does remove it from the file in the sync folder.
- **Eye:** shows or hides a track or POI on the map.
- **Info (i):** opens the track information; at a POI it shows the address.
- **Start:** starts the track. For the followed track the button reads “Following”; tap it to reverse the direction or stop. Both ask first.
- **+ POI:** adds a POI from the search.
- **Pencil:** edits the name and symbol of a POI.

```{figure} ../images/gpx-delete.webp
:alt: Question before a track is deleted

Deleting a track asks for a confirmation
```

```{figure} ../images/gpx-long-list.webp
:alt: GPX page with seven tracks, magnifier at the top right and the buttons All, Shown and Hidden

From six tracks on: the magnifier at the top right, below it “All”, “Shown” and “Hidden”
```

```{figure} ../images/gpx-search.webp
:alt: Search field in place of the title, tracks with the word Elan below it

Search: the field takes the place of the title
```

## Track information

The info button analyzes the track using the installed maps and the elevation data.

```{figure} ../images/track-info.webp
:alt: Track information

Surface, climb, fuel stations and riding time of a track
```

- **Progress:** only for the track you are following: kilometers ridden and left, each for unpaved, paved and unknown surface, and the estimated arrival, see [](navigation.md).
- **Surface:** share of paved, gravel, unpaved and trail sections. Off the asphalt the colors are those of [Track by surface](settings.md#tracks) on the map.
- **Climb:** meters (or feet) up and down, and the highest point. For the followed track in your riding direction, also after "Reverse". It needs the elevation data, see [](maps.md).
- **Fuel:** number of fuel stations within 5 km (3 mi) of the track.
- **Riding time:** rough estimate at 50 km/h on roads and 30 km/h off-road, without breaks.
- **Color on the map:** gives this track its own color, which comes before the color in Settings › Tracks. It is kept after a restart and when you rename the track. “Auto” goes back to the color from the settings; if that is “Auto” too, the color stored in the GPX file is used, so tours that mark harder variants in red keep doing so. In a file with several tracks, each track has its own info button and color.
- **Pencil:** renames the track.
- **Show on map:** moves the map to the whole track, see [](riding-screens.md#tap-a-track-or-a-poi). A hidden track is made visible.

## Recordings

Finished ride recordings are listed at the bottom of the GPX page, see [](functions.md). Tap one, or its info button, to see the figures of the ride.

```{figure} ../images/gpx-recordings.webp
:alt: Recordings at the end of the GPX page

Recordings at the end of the GPX page
```

```{figure} ../images/recording-info.webp
:alt: Figures of a recorded ride

Distance, riding time, speed and climb of a recorded ride
```


- **Date and time:** the start and end of the ride.
- **Distance:** the recorded way, and the number of waypoints.
- **Riding time:** the time on the move, with breaks and the total time below it. Stops and pauses count as breaks.
- **Average speed:** without breaks, and the top speed. Both are calculated from the recorded positions, so they can differ a little from the speedometer.
- **Climb:** meters (or feet) up and down, and the highest point, from the GPS heights.
- **Pencil:** renames the recording. Its cleaned copy and the copy in the sync folder get the new name too.

**Add to tracks** takes a recording into the track list, so you can follow it.

## Starting a track

Start asks how you want to ride the track.

```{figure} ../images/start-dialog.webp
:alt: Choices before a track is started

Choices before a track is started
```

- **Forward or Reverse:** the riding direction.
- **From the start or From here:** joins at the beginning or at the nearest point of the track. If you are already at the track, “From here” is chosen for you.
- **Follow track now:** follows the track at once without navigating to it.
- **Road:** the profile for the way to the track. Tap it to change to Offroad.
- **Offline or Online:** navigates to the track with offline or online routing and hands over to the track there. Offline routing needs the [routing files](navigation.md#routing-files) of the area, online routing the “Online routing” function with your API key.

At the track no navigation is needed: “Road”, “Offline” and “Online” are dimmed then.

## POIs

### Address of a POI

The info button next to a POI shows its address and coordinates, read offline from the installed maps, and its distance from you.

```{figure} ../images/poi-info.webp
:alt: Address and coordinates of a POI

Address and coordinates of a POI
```

### Editing a POI

The pencil next to a POI opens this window.

```{figure} ../images/poi-edit.webp
:alt: Name and symbol of a POI

Name and symbol of a POI
```

- Change the name, choose one of the symbols and tap Save.
- Save becomes available as soon as something has changed.
- Quick waypoint: hold button B on the handlebar remote to save your position into “My POIs”.
