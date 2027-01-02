# Third-party components and data

Northstar itself is licensed under the GNU General Public License v3.0 (see `LICENSE`). The components below keep their own
licenses.

## Bundled in the app

| Component | Use | License |
|-----------|-----|---------|
| [Mapsforge](https://github.com/mapsforge/mapsforge) 0.30.0 | Map engine (rendering of `*.map` files) | LGPL-3.0 |
| [Elevate](https://www.openandromaps.org/en/legend/elevate-mountain-hike-theme) map theme by Tobias Kühn | Map style, `app/src/main/assets/Elevate.zip`, unmodified. Its full license text is in `read_me_elevate.txt` inside the archive. | [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/) for non-commercial use; [CC BY-ND 4.0](https://creativecommons.org/licenses/by-nd/4.0/) for commercial use of the unmodified theme ([licenses.txt](https://www.openandromaps.org/wp-content/users/tobias/licenses.txt)). OpenAndroMaps lists it under [CC BY-NC-ND 4.0](https://www.openandromaps.org/en/license). |
| [Inter](https://rsms.me/inter/) font by The Inter Project Authors | UI font, `module-api/src/main/res/font/inter.ttf` (subset to Latin) | SIL Open Font License 1.1 (`module-api/licenses/Inter-OFL.txt`) |
| [AndroidSVG](https://github.com/BigBadaboom/androidsvg) 1.4 | SVG symbols of the map theme | Apache-2.0 |
| AndroidX / Jetpack Compose, Kotlin, kotlinx.coroutines | App framework | Apache-2.0 |
| [ZXing](https://github.com/zxing/zxing) core 3.5.3 | QR code of a LoRa group (module "Group ride") | Apache-2.0 |
| [ZXing Android Embedded](https://github.com/journeyapps/zxing-android-embedded) 4.3.0 | Camera scan of a group's QR code (module "Group ride") | Apache-2.0 |
| Geoid grid `core/src/main/resources/app/northstar/core/geoid-1deg.bin` | Sea-level heights before Android 14; sampled from Android's `AltitudeConverter` (EGM2008) | Apache-2.0 (Android Open Source Project) |
| [BRouter](https://github.com/abrensch/brouter) engine 1.7.11 (`brouter-core` and its modules from JitPack), its tag table `lookups.dat` and parts of its `car-vario.brf` profile (access/oneway logic, voice-hint classifiers in `modules/brouter/src/main/assets/brouter/*.brf`) and of its `StdPath` (`CurvyModel.kt`) | Offline routing module: computes the routes on the device | MIT, Copyright (c) 2019 BRouter contributors |

Northstar is free and never sold. If you pass on Northstar or a fork of it, keep these licenses: Elevate stays unmodified and
complete (the whole ZIP), and nothing may be charged for the OpenAndroMaps maps.

## Data downloaded at runtime (on the user's request)

| Data | Source | License / terms |
|------|--------|-----------------|
| Maps (`*.map`) | [OpenAndroMaps](https://www.openandromaps.org) via the GWDG mirror | Maps by OpenAndroMaps: [CC BY-NC-ND 4.0](https://creativecommons.org/licenses/by-nc-nd/4.0/) ([license page](https://www.openandromaps.org/en/license)). Map data © OpenStreetMap contributors, [ODbL](https://opendatacommons.org/licenses/odbl/). OpenAndroMaps is free and financed by donations. |
| Overview maps (`*.mbtiles`, raster, low zoom levels) | [OpenAndroMaps overview maps](https://www.openandromaps.org/downloads/ubersichts-karten) via the GWDG mirror | By Michael Bechtold / OpenAndroMaps, CC BY-SA as stated on the download page (OpenAndroMaps' general license page: CC BY-NC-ND 4.0 – nothing may be charged for them either way). Contains Natural Earth, OpenTopoMap, OpenStreetMap (openstreetmap.de), GIScience Heidelberg and GEBCO data; ZL 8+ rendered from OpenAndroMaps with Elevate. |
| Elevation tiles (`*.hgt`) | [Mapzen Terrain Tiles](https://registry.opendata.aws/terrain-tiles/) on AWS Open Data | Attribution as listed by the [data sources](https://github.com/tilezen/joerd/blob/master/docs/attribution.md) (SRTM, EU-DEM, GMTED and others) |
| US elevation tiles (optional, Settings › Maps & terrain "USGS 3DEP for the USA"; converted to `*.hgt` on the device) | [USGS 3D Elevation Program (3DEP)](https://www.usgs.gov/3d-elevation-program), 1 arc-second DEM from the USGS National Map bucket on AWS (`prd-tnm.s3.amazonaws.com`) | U.S. Geological Survey data: public domain. Credit requested as "U.S. Geological Survey, 3D Elevation Program". |

## Services and apps used by optional modules (only when switched on)

| Module | Service / app | Terms |
|--------|---------------|-------|
| Offline routing | Routing files (`*.rd5`) from [brouter.de](https://brouter.de/brouter/segments4/), downloaded when the rider asks | Made by BRouter from OpenStreetMap, © OpenStreetMap contributors, ODbL |
| Online routing | [GraphHopper Directions API](https://www.graphhopper.com) (route, geocode) with the user's own API key | GraphHopper's terms; the free plan is for non-commercial use. Data © OpenStreetMap contributors, ODbL |
| UK byways | Tile packs with the byways open to all traffic of a region, downloaded from [northstar-overlays](https://github.com/duc985/northstar-overlays) (`raw.githubusercontent.com`) when the rider asks | Rights-of-way data of the local authorities, partly via [rowmaps.com](https://www.rowmaps.com): Open Government Licence v3.0, contains Ordnance Survey data © Crown copyright and database right. Closures partly from OpenStreetMap contributors, ODbL. The credits of every region are in "About" |
| US public lands | [USFS Motor Vehicle Use Map](https://apps.fs.usda.gov/arcx/rest/services/EDW/EDW_MVUM_02/MapServer) (map export per tile) and [BLM Surface Management Agency](https://gis.blm.gov/arcgis/rest/services/lands/BLM_Natl_SMA_Cached_without_PriUnk/MapServer) (cached tiles), downloaded per area when the rider asks | U.S. government works, public domain. Credited as U.S. Forest Service and Bureau of Land Management |

Northstar names all of these in the app ("About", the download pages and the module pages).
