package app.northstar.map

import app.northstar.core.units
import org.mapsforge.map.scalebar.DefaultMapScaleBar
import org.mapsforge.map.scalebar.ImperialUnitAdapter
import org.mapsforge.map.scalebar.MapScaleBar
import org.mapsforge.map.scalebar.MetricUnitAdapter
import android.content.Context
import android.util.Log
import app.northstar.core.angleDiff
import app.northstar.core.nav.DisplayPose
import app.northstar.core.nav.LookAhead
import app.northstar.core.nav.StartZoom
import app.northstar.core.nav.ZoomGlide
import app.northstar.core.search.MapPoiCategory
import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.model.MapPosition
import org.mapsforge.core.model.Rotation
import org.mapsforge.core.util.Parameters
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.layer.hills.DemFolder
import org.mapsforge.map.android.input.TouchGestureHandler
import org.mapsforge.map.android.util.AndroidUtil
import org.mapsforge.map.android.view.MapView
import org.mapsforge.map.datastore.MapDataStore
import org.mapsforge.map.layer.hills.AdaptiveClasyHillShading
import org.mapsforge.map.layer.hills.HillsRenderConfig
import org.mapsforge.map.layer.hills.MemoryCachingHgtReaderTileSource
import org.mapsforge.map.layer.renderer.TileRendererLayer
import org.mapsforge.map.model.DisplayModel
import org.mapsforge.map.rendertheme.XmlRenderTheme
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private const val AREA_MARGIN_DP = 24

/** Factor for lines and symbols that keep their size while the map drawn at [level] is shown enlarged to zoom [shown]. */
internal fun glideScale(level: Byte, shown: Double?): Float =
    if (shown == null) 1f else 2.0.pow(level - shown).toFloat().coerceIn(0.5f, 1f)

/** Appearance options that need a map reload when changed. */
data class MapLook(
    val mapScale: Float, val labelScale: Float, val dem: DemFolder?, val hiddenPois: Set<MapPoiCategory> = emptySet(), val theme: String? = null,
    /** Raster overview map for the low zoom levels (MBTiles), null without one. */
    val overview: java.io.File? = null,
    /** Size of the POI symbols (the same setting as for the own POIs). */
    val poiSize: Float = 1f,
)

/**
 * Wraps the Mapsforge map view: several map files at once, labels on their own layer
 * (required for track-up rotation), optional hillshading, GPX layer, position arrow,
 * night/high-contrast color filters.
 */
class NorthstarMap(context: Context, stores: List<MapDataStore>, theme: XmlRenderTheme, look: MapLook) {
    /** Without a map the view stays at its smallest zoom: nothing to remember for the first start with one. */
    val hasMaps = stores.isNotEmpty()


    init {
        // Read by Mapsforge when it draws the theme's symbols, so set before the theme is loaded. The themes draw POIs
        // 16 dp high, Northstar's own ones are 22 dp: with the factor both have the same size at the same setting
        DisplayModel.symbolScale = MAP_SYMBOL_FACTOR * look.poiSize.coerceIn(0.5f, 2.5f)
    }

    val view: MapView = MapView(context).apply {
        isClickable = true
        isFocusable = false // clickable makes it so; the frame of a remote would vanish on the map
        mapScaleBar.isVisible = true
        // One scale in the chosen units (the default shows metric and imperial together)
        (mapScaleBar as? DefaultMapScaleBar)?.scaleBarMode = DefaultMapScaleBar.ScaleBarMode.SINGLE
        mapScaleBar.distanceUnitAdapter = if (units.miles) ImperialUnitAdapter.INSTANCE else MetricUnitAdapter.INSTANCE
        // Bottom right: the left edge holds the elevation profile and overview map
        mapScaleBar.setScaleBarPosition(MapScaleBar.ScaleBarPosition.BOTTOM_RIGHT)
        setBuiltInZoomControls(false)
        keepScreenOn = true
        model.displayModel.setUserScaleFactor(look.mapScale)
        model.mapViewPosition.zoomLevelMin = 5
        model.mapViewPosition.zoomLevelMax = 20
        // The buffer edge is the screen diagonal times this: corners are covered at any rotation, 1.2 leaves room for
        // panning. Every map frame draws all of it, a larger one costs CPU and graphics memory while riding
        model.frameBufferModel.overdrawFactor = 1.2
        // Two-finger twist rotates the map (off by default in Mapsforge)
        touchGestureHandler.isRotationEnabled = true
        // Mapsforge drops the turn of every touch event less than this (25 ms) after the last one – at 60 events a second
        // about every other, so the map turned less far than the fingers. Below 0: every event counts
        TouchGestureHandler.DELTA_TIME = -1
    }

    /** Moves the scale (bottom right) up by [px], e.g. above the menu bar; 0 puts it back at the bottom. */
    fun liftScaleBar(px: Int) {
        if (view.mapScaleBar.marginVertical == px) return
        view.mapScaleBar.marginVertical = px
        view.repaint()
    }

    /** All map files as one data store (also used to read fuel stations/surfaces along tracks). */
    // Overlapping maps (e.g. Balkan contains Slovenia) are de-duplicated, not rendered twice
    val dataStore = OverlapAwareDataStore()
    /** Elevation data folder (also used to analyse tracks), null without terrain data. */
    val dem: DemFolder? = look.dem
    private val positionLayer = PositionLayer()
    private val destinationLayer = DestinationLayer()
    val tracks: TracksLayer = TracksLayer(context.resources.displayMetrics.density * look.mapScale)
    private val hills: HillsRenderConfig?
    private val overview: OverviewSwitch?

    init {
        stores.forEach { dataStore.addMapDataStore(it, false, false) }

        hills = look.dem?.let { dem ->
            runCatching {
                HillsRenderConfig(MemoryCachingHgtReaderTileSource(dem, AdaptiveClasyHillShading(), AndroidGraphicFactory.INSTANCE))
                    .also { it.indexOnThread() }
            }.onFailure { Log.w("NorthstarMap", "hillshading unavailable", it) }.getOrNull()
        }

        val tileCache = AndroidUtil.createTileCache(
            // Own cache per set of hidden POIs and per theme, so switching doesn't show stale tiles
            context, poiCacheName(look.hiddenPois) + ThemeId.cacheSuffix(look.theme),
            view.model.displayModel.tileSize, 2f, // larger tile cache because of rotation
            view.model.frameBufferModel.overdrawFactor,
        )
        val tileLayer = TileRendererLayer(
            tileCache, if (look.hiddenPois.isEmpty()) dataStore else PoiHidingDataStore(dataStore, look.hiddenPois), view.model.mapViewPosition,
            false, false, true, // opaque, labels NOT in tiles, cache labels
            AndroidGraphicFactory.INSTANCE, hills,
        )
        tileLayer.setTextScale(look.labelScale)
        tileLayer.setXmlRenderTheme(theme)
        val labelLayer = SymbolLayer(AndroidGraphicFactory.INSTANCE, tileLayer.labelStore)

        tracks.symbolAt = labelLayer::symbolAt

        // Low zoom levels from the overview map: rendering all vector maps there is what makes zooming out slow
        overview = look.overview?.let { f ->
            runCatching { OverviewSwitch(MbTiles.open(f), view.model.mapViewPosition, listOf(tileLayer, labelLayer)) }
                .onFailure { Log.w("NorthstarMap", "overview map ${f.name} unusable", it) }.getOrNull()
        }
        overview?.let { view.model.mapViewPosition.zoomLevelMin = it.minZoomLevel }

        view.layerManager.layers.apply {
            overview?.let { add(it.layer) }
            add(tileLayer)
            add(tracks)      // GPX below the labels so names stay readable
            add(labelLayer)
            add(tracks.symbols) // own POIs above the map's names and symbols
            add(destinationLayer)
            add(positionLayer)
        }

        if (stores.isNotEmpty()) {
            view.setCenter(dataStore.boundingBox().centerPoint)
            view.setZoomLevel(StartZoom.OVERVIEW.toByte())
        }
    }

    /**
     * Draws the own position and – in follow mode – moves the camera: center, rotation, zoom.
     * Track-up: the map is rotated so the travel direction points up; own position in the lower third
     * so more of the way ahead is visible. Called for every animation frame.
     */
    fun update(pose: DisplayPose, follow: Boolean, trackUp: Boolean, zoom: Int?) {
        positionLayer.update(pose.lat, pose.lon, pose.headingDeg)
        if (!follow) { endGlide(); return }

        val position = view.model.mapViewPosition
        val now = System.nanoTime()
        val wanted = zoom?.coerceIn(position.zoomLevelMin.toInt(), position.zoomLevelMax.toInt())
        if (wanted != null && wanted != targetZoom && !position.animationInProgress()) glide.start(position.zoom, wanted, now)

        val heading = pose.headingDeg
        val rotationDeg = if (trackUp && heading != null) -heading else 0.0
        val w = view.width; val h = view.height
        if (w > 0 && h > 0 && abs(angleDiff(view.mapRotation.degrees.toDouble(), rotationDeg)) > 0.3) {
            view.rotate(Rotation(rotationDeg.toFloat(), w / 2f, h / 2f))
        }

        followedPose = pose; followedTrackUp = trackUp
        val z = glide.at(now)
        if (z == null) { showGlide(null); position.setCenter(centerFor(pose, trackUp, position.zoomLevel.toDouble())); return }
        // Center and zoom in one step, or the position would leave its place on the screen on the way
        Parameters.FRACTIONAL_ZOOM = true
        showGlide(z)
        position.setMapPosition(MapPosition(centerFor(pose, trackUp, z), z, position.rotation), false)
        // Arrived. The sizes stay until the next frame: a picture of the level before may still be under way
        if (!zooming) Parameters.FRACTIONAL_ZOOM = false
    }

    /**
     * Auto-zoom glides through the sizes between two levels. Mapsforge's own zoom animation shows the old picture scaled
     * until it ends: zooming out leaves empty edges, and the position jumps. With fractional zoom it goes on drawing. It is
     * on only during the glide – at rest the map always is at a whole level, where it is sharp, and touch works in levels.
     */
    private val glide = ZoomGlide()
    val zooming: Boolean get() = glide.target != null
    /** Zoom level the map has or is on its way to. */
    val targetZoom: Int get() = glide.target ?: zoomLevel

    private fun showGlide(z: Double?) { positionLayer.gliding = z; tracks.gliding = z }

    /** The rider takes over (touch, zoom button, "show on the map"): on to the nearest whole level. */
    fun endGlide() {
        showGlide(null)
        if (!zooming) return
        val z = view.model.mapViewPosition.zoom
        glide.stop()
        Parameters.FRACTIONAL_ZOOM = false
        view.model.mapViewPosition.setZoomLevel(z.roundToInt().toByte(), true)
    }

    /** Map center for the followed position: [LookAhead] says where on the screen the position sits. */
    private fun centerFor(pose: DisplayPose, trackUp: Boolean, zoom: Double): LatLong {
        val heading = pose.headingDeg.takeIf { trackUp }
        val h = view.height
        val lookAhead = LookAhead.fraction(heading != null, h, coveredBottomPx, (POSITION_ROOM_DP * view.resources.displayMetrics.density).toInt())
        return followCenter(pose.lat, pose.lon, heading ?: 0.0, h * lookAhead, zoom, view.model.displayModel.tileSize)
    }

    private var coveredBottomPx = 0
    private var followedPose: DisplayPose? = null
    private var followedTrackUp = false

    /** Panels cover the map's bottom edge up to this height: the followed position stays above them ([LookAhead]), standing too. */
    fun coverBottom(px: Int, following: Boolean) {
        if (px == coveredBottomPx) return
        coveredBottomPx = px
        if (following) recenter()
    }

    /** Puts the followed position back in its place, also without a new fix (standing, GPS lost). While the map glides every frame does. */
    fun recenter() { if (!zooming) followedPose?.let { update(it, true, followedTrackUp, null) } }

    /** Pin at the chosen destination (search result); null removes it. */
    fun setDestination(p: app.northstar.core.search.NamedPlace?) = destinationLayer.set(p)

    fun setGpsState(accuracyM: Double?, lost: Boolean) = positionLayer.setGpsState(accuracyM, lost)

    fun resetRotation() = rotateTo(0f)

    /** Rotates the map around the screen center (degrees, clockwise; -heading = heading points up). */
    fun rotateTo(degrees: Float) {
        if (view.width > 0) view.rotate(Rotation(degrees, view.width / 2f, view.height / 2f))
    }

    /** Current map rotation in degrees (0 = north up). */
    val currentRotation: Float get() = view.mapRotation.degrees

    fun centerOn(lat: Double, lon: Double, zoom: Int? = null) {
        endGlide()
        view.setCenter(LatLong(lat, lon))
        zoom?.let { view.setZoomLevel(it.toByte()) }
    }

    val center: LatLong get() = view.model.mapViewPosition.center
    val zoomLevel: Int get() = view.model.mapViewPosition.zoomLevel.toInt()

    /** Shows the whole area (e.g. a track); [bottomDp] stay free at the lower edge for a button. */
    fun zoomTo(minLat: Double, minLon: Double, maxLat: Double, maxLon: Double, bottomDp: Int = 0) {
        val dim = view.dimension ?: return
        endGlide()
        val density = view.resources.displayMetrics.density
        val p = fitArea(
            BoundingBox(minLat, minLon, maxLat, maxLon), dim.width, dim.height,
            margin = (AREA_MARGIN_DP * density).toInt(), bottom = (bottomDp * density).toInt(), tileSize = view.model.displayModel.tileSize,
        )
        view.setCenter(p.latLong)
        view.setZoomLevel(p.zoomLevel)
    }

    fun setZoom(level: Int) { endGlide(); view.setZoomLevel(level.toByte()) }

    /**
     * Moves the view towards a screen direction (dx/dy −1..1, y down) by [fraction] of the screen –
     * also on a rotated map (remote joystick).
     */
    fun panBy(dx: Int, dy: Int, fraction: Double = 0.12) {
        val step = minOf(view.width, view.height) * fraction
        val r = Math.toRadians(-currentRotation.toDouble())
        val mx = (dx * cos(r) - dy * sin(r)) * step
        val my = (dx * sin(r) + dy * cos(r)) * step
        view.model.mapViewPosition.moveCenter(-mx, -my)
    }

    /**
     * One zoom step ([step] +1 or -1). While [following] around the own position, which stays in its place on the screen –
     * Mapsforge zooms around the middle, and the position sits below it. Else around the middle (crosshair).
     */
    fun zoomBy(step: Int, following: Boolean) {
        val position = view.model.mapViewPosition
        val from = targetZoom
        endGlide()
        val pose = followedPose.takeIf { following } ?: return position.zoom(step.toByte())
        val zoom = (from + step).coerceIn(position.zoomLevelMin.toInt(), position.zoomLevelMax.toInt()).toByte()
        position.setPivot(LatLong(pose.lat, pose.lon))
        position.setMapPosition(MapPosition(centerFor(pose, followedTrackUp, zoom.toDouble()), zoom.toDouble(), position.rotation))
    }

    /** Height of the map on the screen: the place of the followed position depends on it. */
    val height: Int get() = view.height

    /** Night and high-contrast color filters ([applyMapLook]). */
    fun setLook(night: Boolean, highContrast: Boolean) {
        tracks.night = night
        positionLayer.night = night
        view.applyMapLook(night, highContrast)
    }

    companion object {
        /** Room for the position arrow above the panels at the bottom edge. */
        private const val POSITION_ROOM_DP = 24
        private const val MAP_SYMBOL_FACTOR = 22f / 16f

        private fun poiCacheName(hidden: Set<MapPoiCategory>) =
            if (hidden.isEmpty()) "mapcache" else "mapcache-nopoi" + hidden.fold(0) { bits, c -> bits or (1 shl c.ordinal) }.toString(16)
    }

    /** Map files are closed by the caller (MapStorage.OpenMaps). */
    fun destroy() {
        if (zooming) Parameters.FRACTIONAL_ZOOM = false
        hills?.interruptAndDestroy()
        overview?.destroy()
        view.destroyAll()
    }
}
