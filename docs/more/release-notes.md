# Release notes

What changed in each published version, newest first. The APK files are on [GitHub](https://github.com/duc985/northstar-releases/releases).

Older notes describe the app as it was then: buttons and pages may have moved since. Not every version number was published.

## 0.8.0

**Coming from 0.7.3 or older?** Android installs this version as a second app next to the old one. Please follow the steps in [Installing and updating](../start/installation.md#coming-from-version-0-7-3-or-older) first. From 0.7.5 it is a normal update.

**New: What comes next, at a glance**

- The next two hints stand in one box: curves and roundabouts on a track, turns on a route, each with its distance
- Roundabouts show the exit to take. Where the map and the track do not agree clearly, there is no number
- The trip box shows when you arrive, what is left and how much of it is unpaved. The pin saves this place, "End" stops after a question, the three dots open the route options
- The followed track is a strong blue line, and you are a red arrow

**New: To the fuel station and back**

- Tap a fuel station and let Northstar lead you there. Afterwards "Back to track" offers the nearest point or the place where you turned off
- Yellow fuel warning when you only just reach the next station on the track, red when you don't
- Only one fuel station is shown at a time, the one that matters

**New: Route options**

- Offroad light, medium and hard, and "Bad ways" to avoid
- "Road blocked" finds a way round a closed road and shows how much longer it is before you take it
- "Other route" shows a second way on a small map

**New: Devices** (all off until you switch them on)

- Action cameras: see the battery, start and stop recording from the map or with the remote. Tried with the Insta360 Ace Pro 2 and the GoPro MAX only
- iPhone messages: new messages and calls appear on the map for a moment
- BMW Wonder Wheel through a WunderLINQ as the remote, and engine values from the WunderLINQ app instead of an OBD2 adapter

**New: Share tracks, keep settings**

- Send a track or a recording with Quick Share or any messenger, and open received GPX files with a tap
- Your settings are saved in your sync folder by themselves and come back after a new installation. Northstar asks for the folder once. "Save settings" is gone, it is no longer needed

**Improved**

- "Start" on a track asks how you want to get there: navigate to the start, navigate to the nearest point, or follow without navigation
- Fresher colors, larger hints, and no empty gauges without engine data
- "Exit" always asks first
- Tap Trip 1 or Trip 2 to mark it, then "Reset" sets back only that one. For the tank the button is now called "Filled up"
- The destination goes from the map when you arrive. Tap its pin for the address and "Stop navigation"
- "Elevation" and "Track overview" are at the bottom right of the full-screen map, one of them at a time
- Auto-zoom comes closer after two seconds instead of five
- "Load settings" asks first and leaves the trips and the fuel level alone
- Dark start screen instead of a white one

**Fixes**

- SOS, waypoints and new routes never use an old position without saying so
- The position comes by itself when you switch on location after the start
- Gates and barriers beside the road are no longer announced
- OBD2: old values leave the dashboard when the adapter stops answering
- File names keep their umlauts, and a new sync folder gets all your recordings
- A crash at the start on very slow devices

**Please try**

- Cameras, iPhone messages and the WunderLINQ have been tried with very few devices. The engine values from the WunderLINQ app have not been checked on a motorcycle yet. Tell us what works and what doesn't in the [support forum](https://www.koveforum.de/f36281-Support-Anregungen.html)

## 0.7.6.1

*Published 2026-12-28*

**Coming from 0.7.3 or older?** Android installs this version as a second app next to the old one. Please follow the steps in [Installing and updating](../start/installation.md#coming-from-version-0-7-3-or-older) first. From 0.7.5 it is a normal update.

**New: Dashboard in portrait, on tablets and phones**

- The map stays on top. Below it you always see speed, next curve, coolant, battery and the engine lamp
- "Home" goes through riding data, fuel and apps (the apps page only with the apps dashboard switched on)
- On phones a button on the map opens the whole map. Phones in portrait now start with the dashboard. For the map alone switch it off in Settings > Dashboard
- Very small phones and split screen keep the map with the button bar

**New: Handlebar remote on the dashboards**

- The joystick moves a yellow frame over the buttons, on both dashboards, in menus and in every dialog. Button A presses the framed one, B goes back
- One push, one step: let the joystick go back to the middle, then push again
- The gears on the dashboard are left out, all of them are in Settings
- "Test the buttons" in Settings > Remote shows what your remote sends, without moving anything
- In menus and dialogs the rocker moves the frame five rows. On the map alone the joystick still moves the map
- "Exit" asks first when you press it with the remote

**New: Restaurants and workshops in the search**

- Two more buttons beside fuel station, café and hotel. Motorcycle dealers come first, up to 30 km (19 mi) away. The maps contain only dealers, so a workshop that sells no vehicles can't be found
- The search now finds many cafés it missed before

**New: Following ends by itself**

- When you have ridden a track and passed its last point, following stops. If the file has another stage, "Next: ..." offers it for five minutes

**Improved**

- The map keeps still while you stand. The compass only turns it before you ride off, and no longer at every stop
- Auto-zoom: below 30 km/h (19 mph) as close as standing, one step wider up to 55 km/h (34 mph) and another one up to 75 km/h (47 mph). The map glides between the steps instead of jumping
- "Reverse" on the followed track asks first, and so does "Stop following" on the GPX page. The banner "Wrong direction" still acts at once
- The names are clearer: "Fuel on track" is the next station along your track, "Fuel nearby" the nearest one around you as a straight line
- Long names of fuel stations get two lines, long names of destinations up to three
- The color of "Fuel nearby" allows for winding mountain roads. In flat country it warns earlier than needed
- Back closes an open delete question first, not the whole page
- When routing files are missing, the card with the download stays until you tap "Not now". "Offline" comes back once the files are there
- If you close Northstar during that download, it asks at the next start whether to begin the route

**Fixes**

- A fuel station without a name on the track no longer reads "none"
- With a large system font on a phone, buttons in the settings move to a second row and the lines about the rest of the track get smaller, instead of being cut off
- After a new installation the map no longer stays zoomed far out once the first map is loaded
- On the landscape dashboard the battery voltage and the way back to the track are no longer cut off
- The route now also starts when the download of its routing files ends while the route is still being computed
- "Offline" and "Online" have room for their text in the narrow card on the dashboard. With a long destination name you may have to scroll the card to reach "Online"

**Please try**

- The still map, the new zoom steps and the end of following are tested on a tablet with simulated GPS, not yet on a real ride. If something is off, please tell us, best with a photo of the whole screen

## 0.7.6

*Published 2026-12-26*

**Coming from 0.7.3 or older?** Android installs this version as a second app next to the old one. Please follow the steps in [Installing and updating](../start/installation.md#coming-from-version-0-7-3-or-older) first. From 0.7.5 it is a normal update.

**New: Tap the map**

- Tap a track to see its surface, climb, fuel stations and riding time, and start it from there
- Tap a POI, one of yours or one of the map, to see its address and navigate there
- Tap a ford, gate or barrier of the followed track to see how far away it is and which ones come next
- "Show on map" in the track info shows the whole track. The map stays there while you stand still, "Back to my position" takes you back

**New: What is still ahead**

- While you follow a track you see how much unpaved and paved riding is left, and when you arrive
- The arrival is calculated from your own pace, separately for paved and unpaved. Breaks still to come are not included
- Choose what is shown in Settings > Tracks

**New: Nearest fuel station**

- Without a track, Northstar shows direction and distance to the nearest fuel station within 50 km (31 mi). While you follow a track, it also shows a station that is clearly nearer than the next one on the track, marked "Nearest, direct". The distance is a straight line
- Tap it to navigate there. You can switch it off in Settings > System > Functions

**New: Track by surface on all visible tracks**

- Colored blocks mark where a track leaves the asphalt: yellow for gravel, brown for unpaved, red for trail. In between, the track keeps its own color
- Off by default, switch it on in Settings > Tracks

**Improved**

- The card at the top right of the map has names on the left and distances on the right, also with a large system font
- Start dialog: "From here" is already chosen when you are at the track, and the buttons keep their place when you switch
- The routing buttons now say "Offline" and "Online"
- "Stop following" in the track info asks before it stops
- GPX page: five rows instead of two on a 7-inch screen, and more search results above the keyboard
- Recording panel: smaller, and it stays open until you close it. Your position moves up so that it is never hidden
- "Climb" in the track info of the followed track follows your riding direction

**Fixes**

- Zooming no longer moves your position out of view while you stand still
- A POI or search result shown on the map while riding no longer jumps straight back to your position
- Offline routing starts by itself once missing routing files are loaded. If files are missing, the message says so and where to download them
- "Stop navigation" is there again when a navigation continues after a restart
- Avoiding motorways and toll roads online needs a paid GraphHopper plan. The app now says so. Offline it works without a plan
- Elevation data also for areas north of 60°, for example Norway
- A damaged map download is no longer installed, and a download is kept when the storage is full. Unpacking a map needs a little more free space than before
- Downloads of elevation data and the overview map try again when the server is busy
- GPX import: no formatting codes in names, no double imports, no half tracks when the storage is full, and deleted tracks stay deleted
- The distance to the next fuel station or waypoint is no longer cut off by a long name
- "Reverse" on the followed track keeps the surface colors and the symbols for gates and fords
- Fuel stations beside the track were missing in some cases when the map holds them only as an area
- After a map download the menu no longer slides in again over the dashboard
- "This point" shows the current distance while you move
- "Turn by 180°" is hidden on devices that don't let an app turn the screen, such as the DMD Nor7
- No crash on devices without a GPS receiver (not tested on such a device)

## 0.7.5

*Published 2026-12-25*

**Coming from 0.7.3 or older? Please read this first**

Northstar has a new app ID and its own signing key. Android installs this version as a second app next to the old one. You only have to do this once, all steps are in [Installing and updating](../start/installation.md#coming-from-version-0-7-3-or-older).

**The BRouter app is no longer needed.** You can uninstall it, unless another app such as OsmAnd or Locus Map uses it.

**New: Offline routing built in**

- Works without the BRouter app and without any setup
- The routing files come with each map you download
- A note tells you when a destination is probably too far for offline routing, and a long calculation can be cancelled

**New: Track colors**

- Give every track its own color in the track info (i)
- Colors stored in the GPX file are used, for example those of ACT tours

**New: Figures of your recordings**

- The info button (i) shows distance, riding time, speed and climb. You can also rename a recording there

**New: Crash report**

- After a crash Northstar offers a report. It stays on your device until you share it

**Fixes**

- No more crash when Northstar opens right after the device has started
- The recording marker is no longer cut off on phones
- Deleting the POIs of a GPX file no longer deletes its tracks, and the other way round
- A recording is no longer damaged when the storage is full
- The small overview map follows the night mode, and "Reset" in the fuel panel is no longer cut off
- The GPX page sorts files by their name, so day 1 comes before day 3
- Your own POIs are drawn above the symbols of the map

**New: User guide** with pictures of every screen

## 0.7.3

*Published 2026-12-23*

**New: Recording panel**

- Tap the record button while recording to see the distance, with big buttons for Pause, Finish and Add waypoint. A pause leaves a gap in the track instead of a straight line. Waypoints are saved in the GPX file

**New: Share your position from the SOS screen**

- "Share position" sends your coordinates, Plus Code, time and a map link by SMS, WhatsApp, Bluetooth and more
- Shows 112 (Europe) and 911 (USA, Canada, Mexico), and clearly marks an old position when GPS is lost

**New: LoRa groups by QR code (Settings > LoRa)**

- Create a group, let others join by scanning a QR code, leave it again

Not yet tested with real devices. Testers wanted, ideally with two Meshtastic devices

**Improvements**

- Recording leaves out the first 20 seconds after GPS starts or returns after a gap, to avoid false jumps. Altitude also waits
- Calmer auto-zoom, and less CPU and memory use for the map
- Turning the map with two fingers now follows your fingers
- Coolant warning adjustable: off or 100 to 120 °C (Settings > OBD2)
- Recording warns when storage is full and resumes once there is space

**Fixes**

- Loop tracks now begin at the start instead of sometimes showing "100 % done"
- The map list no longer gets stuck on "Loading"

## 0.7.2

*Published 2026-12-23*

**New: UK byways (Settings > Map, at the end, off by default)**

- Byways open to all traffic (BOATs) as green lines on the map: Wales, Hampshire, Wiltshire, Devon, Peak District, North Yorkshire, Lake District and Westmorland, Northumberland
- Switch on the regions you need. Each one is a small download (up to 4.3 MB) and then works offline. "Check for updates" loads new data and new regions
- Green dots on your tracks show where a track runs on a byway
- Lines and dots are no permission to ride. Known closures are left out, but the list is not complete, and signs on site take precedence. The data does not match the quality of the Ordnance Survey maps

**Map without dashboard**

- Dashboard switched off in landscape: tap the map for "Back to dashboard" and "Settings"

**Fixes**

- US public lands no longer disappear when you zoom out on a rotated map, and the BLM legend is complete
- "Load settings" now also resets options that were still at their default when you saved
- "Save settings" also keeps the sort order of the track list
- Back from About returns to the settings page you came from

## 0.6.6

*Published 2026-12-22*

- Simpler speed panel: heading, speed, next turn, then coolant and battery as plain values, with the engine light below. Coolant is blue below 60 °C and red above 105 °C, battery is red below 12.5 V and above 14.7 V
- Fuel panel with a symbol on each line and "~" before the estimated range. "Next fuel" now shows only the distance and the detour
- New status line: battery and clock on the left, GPS and altitude in the middle, OBD2, Remote and LoRa on the right (Bluetooth symbol blue = connected, gray = not connected)

**Tracks and POIs**

- Subfolders in your sync folder (e.g. one per day) appear as groups you can open, close, show or hide. One folder level is read

**Settings**

- New layout with categories on the left and large buttons instead of sliders, easier to use with gloves
- US public lands, Remote and LoRa are now only in their own category, no longer also under Functions

**Fixes**

- Portrait: Android's status bar no longer covers Northstar's, POI symbols and track colors are no longer cut off, and the map scale is no longer hidden by the buttons
- Search in landscape: more room for results while the keyboard is open
- LoRa: distances follow the miles setting
- Clearer names and labels, e.g. "Download terrain" and "World map"

**Known issue**

- After moving a file to another subfolder, the sync line may show "1 new". The file is not added twice

## 0.6.1

*Published 2026-12-20*

- New function "US public lands" (Settings > Map, at the end): USFS Motor Vehicle Use Map and BLM Surface Management as semi-transparent overlays for riding in the USA – download the visible area at home, then fully offline
- New switch "USGS 3DEP for the USA" (Maps & terrain): more exact US elevation data for hillshading and elevation profiles, also Alaska north of 60° N

## 0.6.0

*Published 2026-12-20*

- New routing option to avoid highways
- Second dashboard for your favorite apps and one widget of your choice. The Home button switches between the two

## 0.5.6

*Published 2026-12-19*

- Fixed a bug with the remote controller: DMD mode is now always the default
- Fixed layout issues on smaller devices. The dashboard now only appears in landscape on 7 inches or more, smaller devices show just the map functions
- Group riding added as a beta
- UI fixes

## 0.5.4

*Published 2026-12-17*

- Track button, address info for waypoints, flatter switch tiles, new accent colors, surface color legend
- Settings > Remote with button learning

## 0.5.2

*Published 2026-12-17*

First test release distributed via Obtainium.
