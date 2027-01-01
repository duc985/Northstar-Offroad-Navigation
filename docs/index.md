# Northstar user guide

**Northstar** is a lightweight, offline off-road motorcycle dashboard and navigator for Android 10 or newer. It is a free, open-source community project: no account, no subscription, no ads, no tracking and no cost.

**New here? The [quick start](start/first-steps.md)** takes you from the download to your first track. Something does not work? See [](more/troubleshooting.md) or ask in the support forum, [www.koveforum.de](https://www.koveforum.de/f36281-Support-Anregungen.html).

It is designed for handlebar tablets and rugged phones. Instead of a cluttered map app it offers a high-contrast, puristic cockpit with large buttons that work with gloves. Whether you ride multi-day TET or ACT routes or explore remote trails without mobile reception, everything stays on your device.

## Features at a glance

::::{container} feature-pictures
```{figure} images/dashboard.webp
:alt: Dashboard in landscape with map, speed panel and fuel panel

On a tablet in landscape
```

```{figure} images/portrait-phone.webp
:alt: Dashboard on a phone, held upright: map on top, speed, fuel and the rest of the track below

On a phone in portrait
```
::::

{.legend}
- ✅ **Ready:** works from the start; most of it needs a [downloaded map](guide/maps.md#download-maps)
- ⚙️ **Switch on:** off or set differently at first, change it in the settings

### Dashboard and map

| Feature | What it does for you | Start |
|---|---|---|
| [Dashboard](guide/riding-screens.md#dashboard-home) | Map, speed, the next two hints, fuel and range on one screen, with large buttons for gloves | ✅ |
| [Dashboard in portrait](guide/riding-screens.md#dashboard-in-portrait) | Map on top, values below; on phones too. Turn the screen under **Settings › Dashboard** | ⚙️ |
| [Apps dashboard](guide/riding-screens.md#apps-dashboard) | Your favourite apps and one widget next to the map | ✅ |
| [Offline maps](guide/maps.md) | Maps of whole countries or regions on the device, five looks from off-road to road | ✅ |
| [Night mode](guide/settings.md#map) | Dark map, always or from sunset to sunrise | ⚙️ |
| [Auto-zoom](guide/settings.md#map) | Shows more of the way ahead the faster you ride | ⚙️ |

### Tracks and navigation

| Feature | What it does for you | Start |
|---|---|---|
| [Follow a track](guide/navigation.md#following-a-track) | Ride a GPX track forward or in reverse, from its start or from where you are | ✅ |
| [Next two hints](guide/navigation.md#the-next-two-hints) | The next curve, turn or roundabout with its exit, and the one after it | ✅ |
| [Off-track warning](guide/navigation.md#off-the-track) | Red frame when you leave the track, one tap leads back | ✅ |
| [Trip box](guide/navigation.md#the-trip-box) | When you arrive, what is still to ride and how much of it is unpaved | ✅ |
| [Track information](guide/tracks-and-pois.md#track-information) | Surface, climb, fuel stations and riding time before you set off | ✅ |
| [Track by surface](guide/settings.md#tracks) | Colors on the track where it leaves the asphalt | ⚙️ |
| [Search](guide/search.md) | Finds towns, streets, fuel, food, hotels and workshops without internet | ✅ |
| [Navigate to a place](guide/navigation.md#navigating-to-a-destination) | Turn instructions without internet, from Road to Offroad hard, avoids motorways, tolls or bad ways if you like | ✅ |
| [Road blocked](guide/navigation.md#road-blocked) | Finds a way round a closed road and shows the detour first | ✅ |
| [Other route](guide/navigation.md#other-route) | Shows a second way to choose from | ✅ |
| [Share tracks](guide/tracks-and-pois.md#send-and-receive-tracks) | Send and receive GPX files, for example with Quick Share | ✅ |
| [Online routing](guide/functions.md#modules) | Long routes and addresses through GraphHopper; needs internet and your own key | ⚙️ |

### On the ride

| Feature | What it does for you | Start |
|---|---|---|
| [Fuel](guide/riding-screens.md#fuel-nearby) | The next fuel station on the track, the nearest one around you, and whether your range reaches it | ✅ |
| [To the fuel station and back](guide/navigation.md#to-the-fuel-station-and-back) | Leads you to the station and then back to your track | ✅ |
| [SOS](guide/sos.md) | Your position in large type for the rescue service, also to share as text | ✅ |
| [Settings are kept](guide/settings.md#your-settings-are-kept) | A file in your sync folder brings them back after a new installation | ✅ |
| [Ride recording](guide/functions.md#ride-recording) | Saves your ride as a GPX file, with pause and waypoints | ⚙️ |

### Devices

Northstar needs none of these. Switch on what you have in the settings.

| Device | Connection | What it does in Northstar |
|---|---|---|
| [Remote Controller](guide/devices.md#remote-controller) | Bluetooth, or the DMD cable | Zooms the map, presses the buttons, works the menus, saves waypoints. The joystick of the DMD Remote 2 also moves the full-screen map; without a joystick you do that by touch. Remotes other than the DMD Remote 2 you teach which button does what |
| [BMW Wonder Wheel](guide/devices.md#wonder-wheel) | Bluetooth, through a WunderLINQ X | Turn to zoom, push to work buttons and menus; other remotes are off meanwhile. *Tried at a standstill only* |
| [Action camera](guide/camera.md) | Bluetooth; Insta360 or GoPro MAX | Shows the battery, wakes the camera, starts and stops recording from a tile on the map or with the Remote Controller (not with the Wonder Wheel). *Tried with the Insta360 Ace Pro 2 and the GoPro MAX only* |
| [iPhone](guide/iphone.md) | Bluetooth | Shows new messages and calls on the map for a moment. *Tried with one iPhone only* |
| [OBD2 adapter](guide/devices.md#obd2-adapter) | Classic Bluetooth, ELM327-compatible; not Wi-Fi or Bluetooth LE | Engine speed, coolant temperature, battery voltage, reads and clears fault codes |
| [WunderLINQ X](guide/devices.md#wunderlinq-values) (BMW) | WunderLINQ app on the same device | Engine speed, engine temperature, voltage and the range the bike reports, in place of an OBD2 adapter; no fault codes. *Not yet checked on a motorcycle* |
| [Meshtastic node](guide/group-ride.md) | Bluetooth LE | Shows your group on the map without mobile network, sends quick messages; one node per rider. *Not yet tested on a ride* |

### Regional maps

| Feature | What it does for you | Start |
|---|---|---|
| [UK byways](guide/overlays.md#uk-byways) | Byways open to all traffic in Wales and seven areas of England as green lines | ⚙️ |
| [US public lands](guide/overlays.md#us-public-lands) | Forest Service roads open to motor vehicles, and who manages the land | ⚙️ |

Some functions have not been tested on a real ride yet, see [](more/limitations.md).

## Northstar in one minute

```{raw} html
<figure>
  <video class="features" controls muted playsinline preload="none" width="1280" height="864" poster="_static/features-poster.jpg"
    aria-label="Video: the functions of Northstar with short captions">
    <source src="_static/features.mp4" type="video/mp4">
    <a href="_static/features.mp4">Watch the video (MP4)</a>
  </video>
</figure>
```

{.video-caption}
Northstar 0.7.4 in 68 seconds: a simulated ride, no sound. The app has gained functions since then and looks a little different.

## About this guide

This guide describes version {{ version }}. The screenshots are taken automatically from the app, on an emulator with a demo track in Wales; the few that are not are marked in their captions.

```{toctree}
:hidden:
:caption: Getting started

start/first-steps
start/installation
start/moving-from-0-7-3
start/overview
```

```{toctree}
:hidden:
:caption: User guide

guide/riding-screens
guide/map-view
guide/sos
guide/navigation
guide/tracks-and-pois
guide/search
guide/maps
guide/overlays
guide/settings
guide/functions
guide/devices
guide/remote-buttons
guide/camera
guide/iphone
guide/engine-data
guide/group-ride
```

```{toctree}
:hidden:
:caption: Additional information

more/troubleshooting
more/limitations
more/crash-reports
more/about
more/release-notes
```
