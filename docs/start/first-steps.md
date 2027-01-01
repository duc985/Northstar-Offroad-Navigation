# Quick start

From the APK to your first track. Do steps 1 to 4 at home: the maps are large, so use Wi-Fi.

## 1. Install Northstar

Follow [Installing and updating](installation.md). Android asks once whether your browser or Obtainium may install apps; allow it.

At the first start Northstar asks for two permissions:

- **Location:** choose the precise location. Without it there is no position, no track following and no navigation.
- **Notifications:** Northstar shows there that it is running, and how far a download is.

Then it asks for a **sync folder**. Your settings and recordings are kept there, and Northstar reads tracks and POIs from it. Tap **Choose folder**, create a folder named `northstar`, for example in “Documents”, open it and tap **Use this folder**. If a sync app connects a folder to Google Drive, choose that one. With **Later** you can do it at any time on the GPX page.

## 2. Download a map

Without a map Northstar opens with “Welcome to Northstar”. Tap **Download maps**, search for your country or region and tap **Download**. Later you find the same page under **Settings › Map › Download maps**.

```{figure} ../images/map-download.webp
:alt: Sizes of a map and its routing files before the download

Northstar shows the size first. Leave the routing files on: they are needed for navigation without internet
```

You can use the map as soon as it is there, even while the routing files are still loading.

## 3. Enter your motorcycle

Under **Settings › GPS & Fuel** set the tank size and the consumption. The range on the dashboard and the colors of the fuel stations are calculated from them.

```{figure} ../images/settings-gps-fuel.webp
:alt: GPS options, tank size and consumption

Tank size and consumption
```

Riding with a phone or a tablet held upright? Change **Settings › Dashboard › Screen orientation** to **Portrait** or **Auto**. Landscape is the standard, and the screen does not turn by itself.

## 4. Add a track

Tap **GPX**, then **+ Track**, and choose a GPX or ZIP file. You can also open a GPX file from another app or one you received with Quick Share, and choose Northstar.

```{figure} ../images/gpx.webp
:alt: GPX page with tracks and POIs

The GPX page with your tracks
```

## 5. Ride

Go outside, where the device sees the sky, and tap **Start** next to the track.

```{figure} ../images/start-dialog.webp
:alt: Choices before a track is started

“Start” asks how you want to ride the track
```

- **You are at the track:** “Follow from here” is already chosen. Tap **Follow track now**.
- **The track is somewhere else:** choose **Navigate to the start** or **Navigate to the nearest point** and tap **Offline**. At the track Northstar goes on with the track by itself.

```{figure} ../images/dashboard.webp
:alt: Dashboard with map, speed panel and fuel panel

On the way: map, speed, the next two hints and fuel
```

After filling up, tap **Filled up** in the fuel panel, otherwise the range is wrong.

## Where to go next

| You want to … | Read |
|---|---|
| understand the dashboard | [](../guide/riding-screens.md) |
| use the full-screen map | [](../guide/map-view.md) |
| connect a remote, an OBD2 adapter, a camera or an iPhone | [](../guide/devices.md) |
| ride to a place without a track | [Navigating to a destination](../guide/navigation.md#navigating-to-a-destination) |
| know why something does not work | [](../more/troubleshooting.md) |

```{note}
Northstar goes online only for something you start yourself: map and elevation downloads, overlay downloads (US public lands, UK byways), routing files for offline routing (brouter.de, with a map or for a route), and – only with the “Online routing” function switched on – routes and address search at graphhopper.com.
```
