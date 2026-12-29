# What Northstar does

- **Dashboard:** map, speed, fuel and engine data at a glance: side by side in landscape on screens of about 7 inches or more, below the map in portrait, on phones too.
- **Offline maps:** OpenAndroMaps vector maps with the Elevate theme. Map size (100–200 %) and label size (85–140 %) can be adjusted for any screen.
- **Track following:** direction arrows, start and finish markers, forward or reverse, joining at the start or at the nearest point, a red off-track warning and “Back to track” routing. Unpaved and paved distance left, and the arrival estimated from your own pace.
- **Navigation to a place:** finds towns, streets, fuel stations, cafés, restaurants, hotels and motorcycle dealers in the installed maps and routes there with offline routing (BRouter) or online routing (GraphHopper), with turn instructions and automatic re-routing.
- **Track analysis:** surface (paved, unpaved, trail), climb, estimated riding time and fuel stations along the track. A tap on a track on the map opens it.
- **Fuel:** tank level and range, the next fuel station on the track, and the nearest one around you.
- **Search and SOS:** offline search for places, and an emergency screen with your position as decimal degrees, degrees/minutes/seconds and Plus Code.
- **Engine data (optional):** rpm, coolant temperature, battery voltage and fault codes from a Bluetooth OBD2 adapter (ELM327); stored fault codes can be cleared.
- **Group ride (optional):** riders of your group on the map, quick messages and a meeting point over LoRa radio with a Meshtastic node – without mobile network.
- **Units:** kilometers or miles, °C or °F, 24-hour or 12-hour clock, liters or US gallons.
- **Overlays (optional):** US public lands, and UK byways as green lines on the map with green dots on a track where it runs on one.

## What Northstar needs

Only the Android device is required, everything else is optional.

| Item | What for |
|---|---|
| **Android device** | Android 10 or newer with GPS. In landscape the dashboard needs a screen of about 7 inches or more; in portrait it also works on phones. Without room for it Northstar shows the map with a button bar. |
| **Routing files** | For offline routing to a destination or to the start of a track. They come with the maps, up to 250 MB per area of 5° × 5°, and can be left out. |
| **GraphHopper API key** | Optional: online routing for long routes and online address search. Register yourself at graphhopper.com and enter your own key. |
| **Sync app** | Optional: any tool you like that keeps a local folder in step with a cloud drive, for tracks and POIs (e.g. Autosync for Google Drive). |
| **Handlebar remote** | Optional: DMD Remote 2 or any compatible remote; other remotes can be taught. |
| **OBD2 adapter** | Optional: any ELM327-compatible classic Bluetooth adapter for engine data. |
| **Meshtastic node** | Optional: a LoRa node with Meshtastic firmware 2.x per rider, needed for the group ride. |

## What Northstar is not

Northstar is not a route planner – plan your routes in any tool you like and import them as GPX. It is not a music player and not a roadbook reader; other apps already do that well. There is no social part and no sound: Northstar is a tool, not a toy, and all instructions are visual.

## How the app is organized

In landscape, the bar at the bottom of the dashboard leads to every part of the app.

| Button | Opens |
|---|---|
| **Home** | Dashboard with map, speed and fuel |
| **Map** | Map on the full screen |
| **GPX** | Tracks and points of interest (POIs) |
| **SOS** | Your position in large type for the rescue service |
| **Apps** | The Android home screen; Northstar keeps running |
| **Settings** | All settings |
| **Exit** | Closes Northstar and stops the GPS |

In portrait the bar on tablets is the same; phones leave out Map and Apps, there a button on the map opens the whole map. On phones in landscape, and wherever the dashboard has no room, the bar has GPX, SOS, Apps, Settings and Exit.
