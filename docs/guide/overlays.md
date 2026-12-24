# Overlays: UK byways and US public lands

Both overlays are optional and off by default. They sit at the end of **Settings › Map**.

## UK byways

For riding in Wales and England Northstar can show the **byways open to all traffic (BOATs)** as green lines on the map. The lines lie below your tracks, so a track stays visible.

```{figure} ../images/byways-map.webp
:alt: Byways open to all traffic as green lines

Byways open to all traffic (green)
```

**Setting up:** **Settings › Map**, at the very end: switch on **UK byways**, then the regions you want. Northstar shows what the data of the region cover and what is missing, and downloads the region (0.5–4.3 MB) once you confirm.

```{figure} ../images/settings-byways.webp
:alt: UK byways with one switch per region

One switch per region
```

```{figure} ../images/byways-dialog.webp
:alt: What to know about a region before it is downloaded

What to know about a region before it is downloaded
```

- **Regions:** eight regions – Wales and seven areas of England (Hampshire, Wiltshire, Devon, Peak District, North Yorkshire, Lake District and Westmorland, Northumberland).
- **Check for updates:** loads the current list of regions and new data for the regions on the device. New regions appear without an update of the app.
- **Delete unused:** removes the files of the regions that are switched off.
- **Overlay opacity:** 40, 60, 80 (default) or 100 %.
- **Offline:** after the download everything comes from the device. Northstar only goes online when you download a region or check for updates.

**Dots on tracks:** green dots mark the parts of your tracks that run on a byway of a region that is on, also while you follow the track. Crossing a byway gives no dots. The switch is on by default.

```{figure} ../images/byways-dots.webp
:alt: Green dots on a followed track

Green dots where the followed track runs on a byway
```

```{warning}
Lines and dots are no permission to ride and no legal advice. Routes known or reported to be closed to motorcycles are left out, but that list is not complete, and closures can be new, seasonal or temporary. Signs on site and the Definitive Map take precedence.

The other way round, no line does not mean closed: ordinary roads and unclassified roads (most green lanes in Devon) are not in the data. On Salisbury Plain red flags mean closed.
```

**Quality of the data:** the lines are not as exact and complete as the Ordnance Survey maps and do not replace them. They come from the open data of the local authorities – the only way we found to offer byways free of charge and offline in Northstar. For planning, compare with an Ordnance Survey map (Explorer or Landranger).

## US public lands

For riding in the USA Northstar can lay two official maps over the map, semi-transparent:

- **Motor Vehicle Use Map (MVUM):** the U.S. Forest Service map of the forest roads and trails that are open to motor vehicles, with their numbers.
- **BLM Surface Management:** who manages the land – yellow BLM, green Forest Service, purple National Park, blue state, orange tribal, pink military land. Private land stays clear.

```{figure} ../images/fixed/us-blm.webp
:alt: BLM land around Moab

BLM land around Moab: yellow BLM, green Forest Service, blue state land (picture from version 0.7.2)
```

```{figure} ../images/fixed/us-mvum.webp
:alt: Forest Service roads in the La Sal Mountains

Forest Service roads in the La Sal Mountains, MVUM at 40 % opacity (picture from version 0.7.2)
```

**Setting up:** **Settings › Map**, near the end: switch on **US public lands**, then the overlays you want – both are off until you switch them on. While a download runs, switching US public lands off asks first.

```{figure} ../images/settings-us-lands.webp
:alt: US public lands in the map settings

US public lands in the map settings
```

- **Opacity:** 30, 40 (default), 50 or 60 %.
- **Download visible area:** loads the tiles for the area the map shows: BLM for zoom 6–12, MVUM for zoom 11–14; closer zoom levels enlarge them. The page shows the size of the area and the number of tiles. Large areas ask first, very large ones must be zoomed in first. Tiles already on the device are skipped, so a stopped download continues where it ended.
- **Offline:** after the download the overlays come from the device. Northstar only goes online while a download runs – load the area at home over Wi-Fi.
- **Delete:** removes the tiles of one overlay from the device.

```{note}
The printed Motor Vehicle Use Map of the ranger district is the legal reference. Its line styles show which vehicle classes may use a road or trail and in which season. Temporary closures and fire restrictions are not in the overlay.
```
