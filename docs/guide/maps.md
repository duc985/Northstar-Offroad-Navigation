# Maps

## Map theme

The theme decides how the map is drawn. Open the list with the Layers button on the map or with **Settings › Map › More …**.

```{figure} ../images/map-themes.webp
:alt: Available map themes

Available map themes
```

- **Elevate Offroad:** track grades, surfaces, gates and contour lines.
- **Elevate Gravel:** surfaces and tracks for gravel riding.
- **Elevate City:** streets, buildings and shops.
- **Motorider:** main roads stand out, little clutter.
- **Road:** classic road map.
- **Import theme:** adds another Mapsforge theme from a ZIP file.

## Download maps

```{figure} ../images/download-maps.webp
:alt: World maps and map regions

World maps and map regions
```

- **Search region:** finds a country or region. Downloads continue in the background.
- **Download:** shows the size first: the map, the routing files for offline routing and both together. Switch the routing files off if you don't need them.
- **World map:** pre-rendered world map for fast zooming out. A larger one covers more zoom levels and needs more storage.
- **Check for updates:** looks for newer versions of the installed maps.

```{tip}
Maps can be larger than 1 GB, so use Wi-Fi.
```

```{figure} ../images/map-download.webp
:alt: Sizes of a map and its routing files before the download

Before the download: map and routing files with their sizes
```

The map can be used as soon as it is there, while the routing files are still loading.

## Installed maps and terrain

```{figure} ../images/installed-maps.webp
:alt: Installed maps with “Download terrain”

Installed maps and elevation data
```

- **Add map:** adds a map file that is already on the device.
- **Download terrain:** downloads the elevation data for this map and shows its size; “Terrain ✓” when it is on the device.
- **Bin:** removes a map.
- **Elevation data:** needed for hillshading and the elevation profile. One button loads it for all maps.
- **Own elevation folder:** for users who have their own .hgt files.

### Routing files of the maps

The section **Offline routing** lists the routing files of each map:

- **Download routing files for all maps:** loads what is missing, for example for maps you added as a file.
- **Update:** loads the files again with the current roads; the old ones work until the new ones are complete. Updating a map does this too when its routing files are older.
- **Not used by any map:** files left over from a removed map. Maps next to each other share files, so removing a map never deletes them; the bin here does.

### USGS 3DEP elevation data for the USA

When one of your maps reaches into the USA, the elevation card offers the switch **USGS 3DEP for the USA**. With it on, the US tiles come from the 3D Elevation Program of the U.S. Geological Survey instead of SRTM:

- **More exact:** bare earth from lidar where available, no tree canopy and no gaps – better hillshading and elevation profiles that no longer overstate the climb.
- **Alaska:** more detail north of 60° N, where SRTM ends and the standard data is often coarser.
- **Size:** about 20–60 MB per 1° tile instead of 9 MB for SRTM; the buttons show the size. Northstar converts each tile on the device.
- **Off by default:** tiles without 3DEP data (sea, Canada, Mexico) keep SRTM.
