# Tracks and POIs

## GPX page

All tracks and POIs are managed here.

```{figure} ../images/gpx.webp
:alt: GPX page with tracks and POIs

GPX page
```

- **+ Track:** adds GPX or ZIP files. You can also open or share a file from another app, see [Send and receive tracks](#send-and-receive-tracks).
- **Sync folder:** keeps tracks, POIs and recordings in step with a folder on the device, for example one that a sync app such as Autosync connects to Google Drive. The round button with the two arrows at the top right syncs now; the first time it asks for the folder. The line below “GPX” shows the folder and the time of the last sync; tap it to choose another folder. Your tracks then stay in the list, and all recordings are copied to the new folder. A file with your settings is kept there too, see [Your settings are kept](settings.md#your-settings-are-kept). If something went wrong, a red line says what; tap it to choose the folder again.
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
- **Share:** the button “Share GPX file” at the top hands the whole GPX file to another app or device, see [Send and receive tracks](#send-and-receive-tracks).
- **Show on map:** moves the map to the whole track, see [](map-view.md#tap-a-track-or-a-poi). A hidden track is made visible.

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
- **Share:** “Share recording” hands the recording to another app or device.

**Add to tracks** takes a recording into the track list, so you can follow it.

## Starting a track

Start asks how you want to ride the track.

```{figure} ../images/start-dialog.webp
:alt: Choices before a track is started

Choices before a track is started
```

- **Forward or Reverse:** the riding direction.
- **Navigate to the start:** a route to the beginning of the track.
- **Navigate to the nearest point:** a route to the nearest place on the track. It says how much of the track you skip.
- **Follow without navigation:** no route and no turns. A red line shows the way to the track.

Below are only the buttons for the way you chose:

- **Navigating:** the [profile](navigation.md#profile) and **Offline** or **Online**. Northstar leads you to the track and follows it from there. Offline routing needs the [routing files](navigation.md#routing-files) of the area, online routing the “Online routing” function with your API key.
- **Following:** **Follow track now**.

The start is chosen for you. If you are within 150 m of the track, “Follow from here” is chosen instead: no navigation is needed there. Without a GPS position you can only follow.

With the handlebar remote, button A on a way moves the yellow frame to the button that starts it. Press A again to start.

## Send and receive tracks

With **Quick Share** or a messenger, tracks go from one device to another, without internet if you use Quick Share.

**Send:** open the info of a track and tap the share button, or the info of a recording and **Share recording**. Choose Quick Share and the other device. Northstar always sends the whole GPX file.

**Receive:** accept the file, tap it and open it with Northstar. The track is then on your GPX page. If Android offers only “Share” for the file, share it with Northstar.

A GPX file contains the places you rode. Send it only to people who may know them.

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
- Quick waypoint: tap the pin in the trip box, or hold button B on the handlebar remote, to save your position into “My POIs”. This needs a current GPS position.
