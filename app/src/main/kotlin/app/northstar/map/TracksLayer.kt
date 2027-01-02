package app.northstar.map

import app.northstar.core.distanceMeters
import app.northstar.core.GeoPoint
import app.northstar.core.units
import android.util.Log
import app.northstar.module.MapFrame
import app.northstar.module.MapOverlay
import app.northstar.module.TrackOverlay
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.PoiKind
import app.northstar.core.gpx.PoiSymbols
import app.northstar.core.gpx.Waypoint
import app.northstar.core.nav.Obstacle
import app.northstar.core.nav.ObstacleKind
import app.northstar.core.nav.SurfaceClass
import app.northstar.core.nav.SurfaceRun
import app.northstar.core.nav.poseAt
import app.northstar.core.nav.simplifyIndices
import app.northstar.core.overlay.SurfaceBlocks
import app.northstar.core.overlay.TrackLook
import app.northstar.core.overlay.TrackTap
import org.mapsforge.core.graphics.Align
import org.mapsforge.core.graphics.Canvas
import org.mapsforge.core.graphics.Cap
import org.mapsforge.core.graphics.FontFamily
import org.mapsforge.core.graphics.FontStyle
import org.mapsforge.core.graphics.Join
import org.mapsforge.core.graphics.Paint
import org.mapsforge.core.graphics.Path
import org.mapsforge.core.graphics.Style
import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.model.Point
import org.mapsforge.core.model.Rotation
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.layer.Layer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * Draws all GPX content: lines below the map labels, own symbols above them ([symbols], added behind the label layer):
 * - visible tracks, simplified per zoom level and clipped to the screen, with direction arrows and
 *   start/finish symbols (see TrackEnds.kt), optionally with blocks in the color of the surface off the asphalt
 * - the active track: ridden part dimmed, direction arrows,
 *   distance markers every 10 km (10 mi), obstacle markers (gate/barrier/ford)
 * - waypoints with names at higher zoom (tap for details)
 * - while off track: red dashed line from the own position to the nearest track point
 * Texts are drawn upright even when the map is rotated (track-up).
 * Allocation-free per frame (paints and coordinate buffers are reused) – important on weak tablets.
 */
class TracksLayer(private val density: Float) : Layer() {

    /**
     * A track on the map. [reversed]: it will be ridden against its direction (arrows, start and finish swap; the
     * active track has its own flag in [setTracks]). [ends]: start/finish symbols (not for a computed route).
     * [ownColor]: chosen for this track, comes before the one color for all tracks ([setStyle]); [color]: automatic.
     */
    class Item(val key: String, val track: Track, val color: Int, val reversed: Boolean = false, val ends: Boolean = true, val ownColor: Int? = null) {
        /** Color to draw, [forAll] = the one color for all tracks, if set. */
        fun shownColor(forAll: Int?): Int = ownColor ?: forAll ?: color

        /** While it is followed: a color the rider chose stays, every other track turns [FOLLOWED]. */
        fun followedColor(forAll: Int?): Int = ownColor ?: forAll ?: FOLLOWED
    }

    /** Points of a track ready to draw. Kept while the track is the same: a new [item] only changes how it looks. */
    internal class Prepared(@Volatile var item: Item) : TrackTap.Line {
        val n = item.track.points.size
        override val mx = DoubleArray(n) { mercX(item.track.points[it].lon) }
        override val my = DoubleArray(n) { mercY(item.track.points[it].lat) }
        // Bounding box in Mercator units – tracks completely off screen are skipped per frame
        override val minX = mx.min(); override val maxX = mx.max(); override val minY = my.min(); override val maxY = my.max()
        fun visible(size: Double, ox: Double, oy: Double, w: Float, h: Float) =
            maxX * size - ox >= -MARGIN && minX * size - ox <= w + MARGIN && maxY * size - oy >= -MARGIN && minY * size - oy <= h + MARGIN
        private val simplified = HashMap<Int, IntArray>()
        fun indices(zoom: Int): IntArray {
            val tol = when {
                zoom <= 8 -> 300.0
                zoom <= 10 -> 80.0
                zoom <= 12 -> 20.0
                zoom <= 14 -> 5.0
                else -> 0.0
            }
            return simplified.getOrPut(tol.toInt()) { simplifyIndices(item.track.points, tol) }
        }
    }

    private class Mark(
        val mx: Double, val my: Double, val label: String, val waypoint: Waypoint? = null, val kind: ObstacleKind? = null,
        val poiKind: PoiKind = PoiKind.DEFAULT, val poiColor: Int? = null, val obstacle: Obstacle? = null,
    )

    @Volatile private var tracks: List<Prepared> = emptyList()
    @Volatile private var active: Prepared? = null
    @Volatile private var activeReversed = false
    @Volatile internal var activeAlong: Double? = null // internal for tests
        private set
    @Volatile private var kmMarks: List<Mark> = emptyList()
    @Volatile private var waypoints: List<Mark> = emptyList()
    @Volatile private var obstacles: List<Mark> = emptyList()
    @Volatile private var surfaces: Map<Track, List<SurfaceRun>> = emptyMap()
    internal val obstacleCount: Int get() = obstacles.size
    @Volatile private var offTrackLine: DoubleArray? = null // mx0, my0, mx1, my1
    @Volatile private var pin: DoubleArray? = null // long-press marker
    @Volatile private var overlays: List<MapOverlay> = emptyList() // drawn by modules
    @Volatile private var trackOverlays: List<TrackOverlay> = emptyList() // the same, on the tracks
    @Volatile private var shownTracks: List<Track> = emptyList() // of [tracks], for the track overlays

    /**
     * What a short tap hits, in this order: an own waypoint → [onWaypointTap]; a gate, barrier or ford on the followed track →
     * [onObstacleTap]; a symbol of the map → [onSymbolTap] with its
     * place, which calls `pass` if nothing is known about it; a track → [onTrackTap] with its key; nothing → [onMapTap].
     * Long press anywhere → location info.
     */
    var onWaypointTap: ((Waypoint) -> Unit)? = null
    var onObstacleTap: ((Obstacle) -> Unit)? = null
    var onSymbolTap: ((LatLong, pass: () -> Unit) -> Unit)? = null
    var onTrackTap: ((key: String) -> Unit)? = null
    var onLongPressAt: ((LatLong) -> Unit)? = null
    var onMapTap: (() -> Unit)? = null

    /** Place of the map's own symbol near a point (within a radius in px), from the layer that draws them. */
    internal var symbolAt: ((LatLong, Float) -> LatLong?)? = null

    private val gf = AndroidGraphicFactory.INSTANCE
    private val frame = MapFrame(gf, density)
    /** The map is shown through the night filter: overlays may pick other colors. */
    @Volatile var night = false
        set(value) { if (field != value) { field = value; requestRedraw() } }

    // Reused paints (draw runs on one thread)
    private val casing = stroke(CASING, 9f)
    private val line = stroke(0, 5f)
    private val casingActive = stroke(CASING, 15f)
    private val lineActive = stroke(0, 11f)
    // Flat ends: a round one would run into the track's color beside the block
    private val block = stroke(0, 5f).apply { setStrokeCap(Cap.BUTT) }
    private val blockActive = stroke(0, 11f).apply { setStrokeCap(Cap.BUTT) }
    private val done = stroke(DONE, 6f)
    private val arrowOutline = stroke(0xFF4A0072.toInt(), 5.5f)
    private val arrow = stroke(CASING, 3f)
    private val offTrack = stroke(OFF_TRACK, 4f).apply { setDashPathEffect(floatArrayOf(dp(10f), dp(7f))) }
    private val markFill = fill(CASING)
    private val markStroke = stroke(0, 2.5f)
    private val halo = textPaint(CASING, 12f, halo = true, align = Align.LEFT)
    private val label = textPaint(TEXT, 12f, halo = false, align = Align.LEFT)
    private val kmText = textPaint(TEXT, 11f, halo = false, align = Align.CENTER)
    private val obsText = textPaint(CASING, 11f, halo = false, align = Align.CENTER)
    private val gateFill = fill(0xFFEF6C00.toInt())
    private val ends = TrackEnds(gf, density)
    private val fordFill = fill(0xFF1565C0.toInt())
    private val barrierFill = fill(OFF_TRACK)

    // Reused coordinate buffers (screen space) for the active track
    private var bx = FloatArray(1024)
    private var by = FloatArray(1024)
    private var bn = 0
    // Reused paths: drawn one after the other on a software canvas, so one object per purpose suffices
    private val trackPath = gf.createPath()
    private val blockPaths = Array(SurfaceClass.entries.size) { gf.createPath() }
    private val blockEdges = gf.createPath()
    private val part = DoubleArray(2)
    private val shapePath = gf.createPath()

    private var currentRotation: Rotation = Rotation.NULL_ROTATION
    @Volatile internal var lastZoom = 12 // set by draw(); internal for tests

    // ---------- updates from the UI ----------

    fun setTracks(items: List<Item>, activeKey: String?, reversed: Boolean, waypoints: List<Waypoint>) {
        tracks = prepare(tracks, items)
        shownTracks = tracks.map { it.item.track }
        val newActive = tracks.firstOrNull { it.item.key == activeKey }
        // Obstacles belong to the track, not to the direction: turning it round keeps them
        if (newActive !== active) obstacles = emptyList()
        // The same way as before (a waypoint saved, a color chosen): what is ridden stays gray, a rider standing still gets no new progress
        if (newActive?.item?.track !== active?.item?.track || reversed != activeReversed) activeAlong = null
        active = newActive
        activeReversed = reversed
        kmMarks = active?.let { buildKmMarks(it.item.track, reversed) }.orEmpty()
        this.waypoints = waypoints.map {
            Mark(mercX(it.lon), mercY(it.lat), cleanName(it.name), waypoint = it, poiKind = PoiSymbols.kind(it.sym), poiColor = PoiSymbols.namedColor(it.sym))
        }
        requestRedraw()
    }

    /** Surface along the tracks, as far as known ("Track by surface"; empty = don't show it). */
    fun setSurfaces(runs: Map<Track, List<SurfaceRun>>) {
        surfaces = runs
        requestRedraw()
    }

    /** Obstacles of the active track. */
    fun setObstacles(obs: List<Obstacle>) {
        obstacles = obs.map { o ->
            Mark(mercX(o.lon), mercY(o.lat), when (o.kind) { ObstacleKind.GATE -> "G"; ObstacleKind.BARRIER -> "B"; ObstacleKind.FORD -> "F" }, kind = o.kind, obstacle = o)
        }
        requestRedraw()
    }

    /** Position along the active track (for dimming the ridden part); redraws only on noticeable change. */
    fun setProgress(alongM: Double?) {
        val old = activeAlong
        if (old == null && alongM == null) return
        if (old != null && alongM != null && kotlin.math.abs(old - alongM) < 15.0) return
        activeAlong = alongM
        requestRedraw()
    }

    fun setOffTrackLine(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double) {
        offTrackLine = doubleArrayOf(mercX(fromLon), mercY(fromLat), mercX(toLon), mercY(toLat))
        requestRedraw()
    }

    /** Map overlays of the switched-on modules. */
    fun setOverlays(list: List<MapOverlay>, onTracks: List<TrackOverlay> = emptyList()) {
        overlays = list
        trackOverlays = onTracks
        requestRedraw()
    }

    fun clearOffTrackLine() {
        if (offTrackLine != null) { offTrackLine = null; requestRedraw() }
    }

    fun setPin(at: LatLong?) {
        pin = at?.let { doubleArrayOf(mercX(it.longitude), mercY(it.latitude)) }
        requestRedraw()
    }

    /**
     * Look of GPX content: track line width factor, one color for all tracks (null = a color per file),
     * track opacity (0..1), POI symbol color and size factor.
     */
    fun setStyle(widthScale: Float, color: Int?, opacity: Float, poiColor: Int, poiScale: Float) {
        trackColor = color
        alpha = (opacity.coerceIn(0.1f, 1f) * 255).toInt()
        this.widthScale = widthScale
        done.setColor(withAlpha(DONE))
        this.poiColor = poiColor
        poiSizePx = dp(22f * poiScale.coerceIn(0.5f, 2.5f)).toInt()
        poiIcons.clear()
        requestRedraw()
    }

    /** Zoom shown while the map glides between two levels: the lines keep their width. Null at rest. */
    @Volatile var gliding: Double? = null
    @Volatile private var widthScale = 1f
    /** Factors the paints have now: the rider's line width, and [glideScale] of the picture being drawn. */
    private var width = 1f
    private var glide = 1f

    private fun setWidths(width: Float, glide: Float) {
        if (width == this.width && glide == this.glide) return
        this.width = width; this.glide = glide
        val f = width * glide
        casing.setStrokeWidth(dp(9f * f)); line.setStrokeWidth(dp(5f * f))
        casingActive.setStrokeWidth(dp(15f * f)); lineActive.setStrokeWidth(dp(11f * f))
        block.setStrokeWidth(dp(5f * f)); blockActive.setStrokeWidth(dp(11f * f))
        done.setStrokeWidth(dp(6f * f))
        arrowOutline.setStrokeWidth(dp(5.5f * glide)); arrow.setStrokeWidth(dp(3f * glide))
    }

    @Volatile private var trackColor: Int? = null
    @Volatile private var alpha = 255
    @Volatile private var poiColor = WAYPOINT
    @Volatile private var poiSizePx = 0
    private val poiIcons = PoiIcons()

    private fun withAlpha(c: Int): Int = (c and 0x00FFFFFF) or (((c ushr 24) * alpha / 255) shl 24)
    private fun colorOf(item: Item): Int = TrackLook.line(item.shownColor(trackColor), night, alpha)
    private fun edgeOf(item: Item): Int = TrackLook.edge(item.shownColor(trackColor), night, alpha)

    // ---------- input ----------

    // Mapsforge may pass null for the points (e.g. layerXY on long press)
    override fun onTap(tapLatLong: LatLong?, layerXY: Point?, tapXY: Point?): Boolean {
        if (tapLatLong == null) return false
        val poi = waypointAt(tapLatLong, TAP_RADIUS)
        if (poi != null) { onWaypointTap?.invoke(poi); return true }
        val obstacle = obstacleAt(tapLatLong, TAP_RADIUS)
        if (obstacle != null && onObstacleTap != null) { onObstacleTap?.invoke(obstacle); return true }
        val symbol = mapSymbolAt(tapLatLong, SYMBOL_RADIUS)
        val cb = onSymbolTap
        if (symbol != null && cb != null) cb(symbol) { tapTrackOrMap(tapLatLong) } else tapTrackOrMap(tapLatLong)
        return true
    }

    private fun tapTrackOrMap(at: LatLong) {
        val track = trackAt(at)
        if (track != null) onTrackTap?.invoke(track) else onMapTap?.invoke() // anywhere else: shows the map buttons
    }

    /** Place of the map's own symbol (fuel station, café …) drawn nearest to [at], at most [radiusDp] away on the screen. */
    fun mapSymbolAt(at: LatLong, radiusDp: Float): LatLong? = symbolAt?.invoke(at, dp(radiusDp))

    /** The waypoint drawn nearest to [at], at most [radiusDp] away on the screen. */
    fun waypointAt(at: LatLong, radiusDp: Float): Waypoint? {
        if (lastZoom < POIS_FROM_ZOOM) return null
        val tol = dp(radiusDp) * metersPerPixel(at.latitude, lastZoom)
        return waypoints.minByOrNull { distM(at, it) }?.takeIf { distM(at, it) <= tol }?.waypoint
    }

    /** The gate, barrier or ford drawn nearest to [at], at most [radiusDp] away on the screen. */
    private fun obstacleAt(at: LatLong, radiusDp: Float): Obstacle? {
        if (lastZoom < OBSTACLES_FROM_ZOOM) return null
        val tol = dp(radiusDp) * metersPerPixel(at.latitude, lastZoom)
        fun far(o: Obstacle) = distanceMeters(GeoPoint(at.latitude, at.longitude), GeoPoint(o.lat, o.lon))
        return obstacles.mapNotNull { it.obstacle }.minByOrNull(::far)?.takeIf { far(it) <= tol }
    }

    /** Key of the track under a finger at [at]; a computed route (no [Item.ends]) doesn't count. */
    private fun trackAt(at: LatLong): String? {
        val shown = tracks.filter { it.item.ends }
        val size = MercatorProjection.getMapSize(lastZoom.toByte(), displayModel.tileSize).toDouble()
        return TrackTap.nearest(shown, mercX(at.longitude), mercY(at.latitude), dp(TAP_RADIUS) / size)?.let { shown[it].item.key }
    }

    override fun onLongPress(tapLatLong: LatLong?, layerXY: Point?, tapXY: Point?): Boolean {
        if (tapLatLong == null) return false
        val cb = onLongPressAt ?: return false
        cb(tapLatLong)
        return true
    }

    // ---------- drawing ----------

    override fun draw(boundingBox: BoundingBox, zoomLevel: Byte, canvas: Canvas, topLeftPoint: Point, rotation: Rotation) {
        currentRotation = rotation
        val zoom = zoomLevel.toInt()
        lastZoom = zoom
        setWidths(widthScale, glideScale(zoomLevel, gliding))
        val size = MercatorProjection.getMapSize(zoomLevel, displayModel.tileSize).toDouble()
        val ox = topLeftPoint.x; val oy = topLeftPoint.y
        val w = canvas.width.toFloat(); val h = canvas.height.toFloat()

        val ovl = overlays; val marks = trackOverlays
        if (ovl.isNotEmpty() || marks.isNotEmpty()) {
            frame.set(zoom, size, ox, oy, w, h)
            frame.night = night
            frame.rotationDegrees = currentRotation.let { if (Rotation.noRotation(it)) 0f else it.degrees }
        }
        for (o in ovl) if (o.belowTracks) drawOverlay(o, canvas)

        val act = active
        for (t in tracks) {
            if (t === act || !t.visible(size, ox, oy, w, h)) continue
            val idx = t.indices(zoom)
            bn = 0
            // In travel direction (for the arrows)
            for (j in idx.indices) {
                val i = idx[if (t.item.reversed) idx.size - 1 - j else j]
                push((t.mx[i] * size - ox).toFloat(), (t.my[i] * size - oy).toFloat())
            }
            val path = clippedPath(w, h) ?: continue
            line.setColor(colorOf(t.item)); casing.setColor(edgeOf(t.item))
            canvas.drawPath(path, casing)
            canvas.drawPath(path, line)
            drawSurface(t, idx, 0.0, t.item.track.lengthMeters, block, zoom, canvas, size, ox, oy, w, h)
            if (zoom >= ARROWS_FROM_ZOOM) drawArrows(canvas, bn, w, h, spacing = dp(110f * glide), s = dp(5.5f * glide))
        }

        // Module overlays (e.g. the recorded ride): above the other tracks, below the active one
        for (o in ovl) if (!o.belowTracks) drawOverlay(o, canvas)

        if (act != null) drawActive(act, zoom, canvas, size, ox, oy, w, h)
        for (o in marks) runCatching { o.draw(canvas, frame, shownTracks) }.onFailure { Log.e("TracksLayer", "track overlay failed", it) }

        offTrackLine?.let { l ->
            val path = shapePath
            path.clear()
            path.moveTo((l[0] * size - ox).toFloat(), (l[1] * size - oy).toFloat())
            path.lineTo((l[2] * size - ox).toFloat(), (l[3] * size - oy).toFloat())
            canvas.drawPath(path, offTrack)
        }
    }

    /**
     * The rider's POIs, start/finish and the long-press marker: a layer of its own above the map's names and symbols,
     * which would cover them otherwise.
     */
    val symbols: Layer = object : Layer() {
        override fun draw(boundingBox: BoundingBox, zoomLevel: Byte, canvas: Canvas, topLeftPoint: Point, rotation: Rotation) =
            drawSymbols(zoomLevel, canvas, topLeftPoint, rotation)
    }

    private fun drawSymbols(zoomLevel: Byte, canvas: Canvas, topLeftPoint: Point, rotation: Rotation) {
        currentRotation = rotation
        val zoom = zoomLevel.toInt()
        val size = MercatorProjection.getMapSize(zoomLevel, displayModel.tileSize).toDouble()
        val ox = topLeftPoint.x; val oy = topLeftPoint.y
        val w = canvas.width.toFloat(); val h = canvas.height.toFloat()
        val act = active

        if (zoom >= POIS_FROM_ZOOM) for (m in waypoints) {
            val x = (m.mx * size - ox).toFloat(); val y = (m.my * size - oy).toFloat()
            if (!onScreen(x, y, w, h)) continue
            // Symbol by the GPX <sym> name, upright on a rotated map; smaller while zoomed out
            val s = (if (poiSizePx > 0) poiSizePx else dp(22f).toInt()).let { if (zoom < 13) it * 3 / 4 else it }
            upright(canvas, x, y) {
                canvas.drawBitmap(poiIcons.get(m.poiKind, m.poiColor ?: poiColor, s), (x - s / 2f).toInt(), (y - s / 2f).toInt())
                if (zoom >= 13 && m.label.isNotEmpty()) {
                    canvas.drawText(m.label, (x + s / 2f + dp(4f)).toInt(), (y + dp(4f)).toInt(), halo)
                    canvas.drawText(m.label, (x + s / 2f + dp(4f)).toInt(), (y + dp(4f)).toInt(), label)
                }
            }
        }

        // Start and finish last: a POI at the start of a track must not hide them
        for (t in tracks) if (t !== act && t.item.ends) drawEnds(t, t.item.reversed, size, ox, oy, w, h, canvas)
        if (act != null && act.item.ends) drawEnds(act, activeReversed, size, ox, oy, w, h, canvas)

        pin?.let { p ->
            val x = (p[0] * size - ox).toInt(); val y = (p[1] * size - oy).toInt()
            markStroke.setColor(OFF_TRACK)
            canvas.drawCircle(x, y, dp(9f).toInt(), markStroke)
            canvas.drawCircle(x, y, dp(2.5f).toInt(), barrierFill)
        }
    }

    private fun drawOverlay(o: MapOverlay, canvas: Canvas) {
        runCatching { o.draw(canvas, frame) }.onFailure { Log.e("TracksLayer", "overlay failed", it) }
    }

    /** Start/finish symbols of [t]; left out for other tracks that are only a speck at this zoom. */
    private fun drawEnds(t: Prepared, reversed: Boolean, size: Double, ox: Double, oy: Double, w: Float, h: Float, canvas: Canvas) {
        if (t.n < 2 || !t.visible(size, ox, oy, w, h)) return
        if (t !== active && max(t.maxX - t.minX, t.maxY - t.minY) * size < dp(48f)) return
        val a = if (reversed) t.n - 1 else 0
        val b = t.n - 1 - a
        val p = TrackEnds.place(
            (t.mx[a] * size - ox).toFloat(), (t.my[a] * size - oy).toFloat(),
            (t.mx[b] * size - ox).toFloat(), (t.my[b] * size - oy).toFloat(),
            ends.diameter, currentRotation.degrees,
        )
        if (onScreen(p[2], p[3], w, h)) upright(canvas, p[2], p[3]) { ends.drawFinish(canvas, p[2], p[3]) }
        if (onScreen(p[0], p[1], w, h)) upright(canvas, p[0], p[1]) { ends.drawStart(canvas, p[0], p[1]) }
    }

    private fun drawActive(t: Prepared, zoom: Int, canvas: Canvas, size: Double, ox: Double, oy: Double, w: Float, h: Float) {
        val track = t.item.track
        val cum = track.cumulativeMeters
        val idx = t.indices(zoom)
        val along = activeAlong
        fun sx(i: Int) = (t.mx[i] * size - ox).toFloat()
        fun sy(i: Int) = (t.my[i] * size - oy).toFloat()

        // Split point at the current position
        var k = -1; var splitX = 0f; var splitY = 0f
        if (along != null) {
            k = segmentAt(cum, along)
            val f = if (cum[k + 1] > cum[k]) (along - cum[k]) / (cum[k + 1] - cum[k]) else 0.0
            splitX = ((t.mx[k] + (t.mx[k + 1] - t.mx[k]) * f) * size - ox).toFloat()
            splitY = ((t.my[k] + (t.my[k + 1] - t.my[k]) * f) * size - oy).toFloat()
        }
        val splitPos = if (k < 0) -1 else lastIndexAtMost(idx, k)
        val rev = activeReversed

        // Ridden part (dimmed)
        if (splitPos >= 0) {
            bn = 0
            if (!rev) { for (j in 0..splitPos) push(sx(idx[j]), sy(idx[j])); push(splitX, splitY) }
            else { push(splitX, splitY); for (j in splitPos + 1 until idx.size) push(sx(idx[j]), sy(idx[j])) }
            clippedPath(w, h)?.let { canvas.drawPath(it, done) }
        }

        // Remaining part in travel direction (buffer kept for the arrows)
        bn = 0
        if (splitPos < 0) {
            if (!rev) for (j in idx.indices) push(sx(idx[j]), sy(idx[j])) else for (j in idx.indices.reversed()) push(sx(idx[j]), sy(idx[j]))
        } else {
            push(splitX, splitY)
            if (!rev) for (j in splitPos + 1 until idx.size) push(sx(idx[j]), sy(idx[j])) else for (j in splitPos downTo 0) push(sx(idx[j]), sy(idx[j]))
        }
        clippedPath(w, h)?.let { path ->
            val color = t.item.followedColor(trackColor)
            lineActive.setColor(TrackLook.line(color, night, alpha)); casingActive.setColor(TrackLook.edge(color, night, alpha))
            canvas.drawPath(path, casingActive)
            canvas.drawPath(path, lineActive)
        }
        val aheadN = bn

        // Surface on the part still ahead
        val from = if (along == null || rev) 0.0 else along
        val to = if (along == null || !rev) track.lengthMeters else along
        drawSurface(t, idx, from, to, blockActive, zoom, canvas, size, ox, oy, w, h)

        if (zoom >= ARROWS_FROM_ZOOM) drawArrows(canvas, aheadN, w, h, spacing = dp(80f * glide), s = dp(7f * glide))

        if (zoom >= OBSTACLES_FROM_ZOOM) for (m in obstacles) {
            val x = (m.mx * size - ox).toFloat(); val y = (m.my * size - oy).toFloat()
            if (!onScreen(x, y, w, h)) continue
            val f = when (m.kind) { ObstacleKind.GATE -> gateFill; ObstacleKind.FORD -> fordFill; else -> barrierFill }
            canvas.drawCircle(x.toInt(), y.toInt(), dp(9f).toInt(), f)
            markStroke.setColor(CASING)
            canvas.drawCircle(x.toInt(), y.toInt(), dp(9f).toInt(), markStroke)
            upright(canvas, x, y) { canvas.drawText(m.label, x.toInt(), (y + dp(4f)).toInt(), obsText) }
        }

        if (zoom >= 10) for (m in kmMarks) {
            val x = (m.mx * size - ox).toFloat(); val y = (m.my * size - oy).toFloat()
            if (!onScreen(x, y, w, h)) continue
            canvas.drawCircle(x.toInt(), y.toInt(), dp(12f).toInt(), markFill)
            markStroke.setColor(TrackLook.line(t.item.followedColor(trackColor), night))
            canvas.drawCircle(x.toInt(), y.toInt(), dp(12f).toInt(), markStroke)
            upright(canvas, x, y) { canvas.drawText(m.label, x.toInt(), (y + dp(4f)).toInt(), kmText) }
        }
    }

    /**
     * Blocks in the color of the surface on the stretch [from]..[to] (m along the track) where it leaves the asphalt,
     * see [SurfaceBlocks]. They follow the simplified line of this zoom level ([idx]), so they lie exactly on it.
     */
    private fun drawSurface(
        t: Prepared, idx: IntArray, from: Double, to: Double, paint: Paint, zoom: Int,
        canvas: Canvas, size: Double, ox: Double, oy: Double, w: Float, h: Float,
    ) {
        val runs = surfaces[t.item.track] ?: return
        if (zoom < SURFACE_FROM_ZOOM) return
        val cum = t.item.track.cumulativeMeters
        val box = t.item.track.boundingBox
        val meters = dp(1f) * metersPerPixel((box.minLat + box.maxLat) / 2, zoom) // one dp along the track
        val step = BLOCK_STEP * meters
        for (p in blockPaths) p.clear()
        blockEdges.clear()
        var any = false
        var known = -1L; var surface: SurfaceClass? = null // of block [known]
        var openEdge = -1L; var openFill = -1L; var openAt = -1 // blocks that go on beyond the last point
        for (j in 1 until idx.size) {
            val a = idx[j - 1]; val b = idx[j]
            val d0 = cum[a]; val d1 = cum[b]
            if (d1 <= d0 || d1 <= from || d0 >= to) continue
            val x0 = t.mx[a] * size - ox; val y0 = t.my[a] * size - oy
            val x1 = t.mx[b] * size - ox; val y1 = t.my[b] * size - oy
            if (!SurfaceBlocks.visiblePart(x0, y0, x1, y1, w.toDouble(), h.toDouble(), MARGIN.toDouble(), part)) continue
            val low = max(from, d0 + (d1 - d0) * part[0]); val high = min(to, d0 + (d1 - d0) * part[1])
            val joined = openAt == a
            /** Adds the part of a block that lies on this segment; true if it reaches the segment's end. */
            fun add(path: Path, start: Double, end: Double, goesOn: Boolean): Boolean {
                val s = max(start, low); val e = min(end, high)
                if (s >= e) return false
                val f0 = (s - d0) / (d1 - d0); val f1 = (e - d0) / (d1 - d0)
                if (!goesOn) path.moveTo((x0 + (x1 - x0) * f0).toFloat(), (y0 + (y1 - y0) * f0).toFloat())
                path.lineTo((x0 + (x1 - x0) * f1).toFloat(), (y0 + (y1 - y0) * f1).toFloat())
                return e >= d1
            }
            var k = (low / step).toLong()
            var nextEdge = -1L; var nextFill = -1L
            while (k * step < high) {
                val start = k * step
                if (k != known) { known = k; surface = SurfaceBlocks.surfaceOf(runs, start, start + step) }
                val s = surface
                if (s != null) {
                    any = true
                    // A thin edge at both ends keeps the block apart from a track of a similar color
                    if (add(blockEdges, start, start + BLOCK_LENGTH * meters, joined && openEdge == k)) nextEdge = k
                    if (add(blockPaths[s.ordinal], start + BLOCK_EDGE * meters, start + (BLOCK_LENGTH - BLOCK_EDGE) * meters, joined && openFill == k)) nextFill = k
                }
                k++
            }
            openEdge = nextEdge; openFill = nextFill; openAt = b
        }
        if (!any) return
        val own = if (paint === blockActive) t.item.followedColor(trackColor) else t.item.shownColor(trackColor)
        paint.setColor(TrackLook.edge(own, night, alpha))
        canvas.drawPath(blockEdges, paint)
        // Covers more than the see-through line below it, else the two colors would mix
        val opacity = 255 - (255 - alpha) * (255 - alpha) / 255
        for (s in SurfaceClass.entries) if (s != SurfaceClass.PAVED && s != SurfaceClass.UNKNOWN) {
            paint.setColor(TrackLook.line(SurfaceBlocks.color(SURFACE_COLORS[s.ordinal], own), night, opacity))
            canvas.drawPath(blockPaths[s.ordinal], paint)
        }
    }

    /** Chevrons of size [s] every [spacing] px along the first [n] buffered points, pointing in travel direction. */
    private fun drawArrows(canvas: Canvas, n: Int, w: Float, h: Float, spacing: Float, s: Float) {
        var next = spacing / 2
        var walked = 0f
        val half = PI.toFloat() / 2
        for (i in 1 until n) {
            val x0 = bx[i - 1]; val y0 = by[i - 1]; val x1 = bx[i]; val y1 = by[i]
            val len = hypot(x1 - x0, y1 - y0)
            if (len == 0f) continue
            // Skip segments far outside the screen quickly
            if (!segmentVisible(x0, y0, x1, y1, w, h)) { walked += len; while (next <= walked) next += spacing; continue }
            while (next <= walked + len) {
                val f = (next - walked) / len
                val x = x0 + (x1 - x0) * f; val y = y0 + (y1 - y0) * f
                if (onScreen(x, y, w, h)) {
                    val a = atan2(y1 - y0, x1 - x0)
                    val path = shapePath
                    path.clear()
                    path.moveTo(x - s * cos(a) + s * cos(a + half), y - s * sin(a) + s * sin(a + half))
                    path.lineTo(x + s * cos(a), y + s * sin(a))
                    path.lineTo(x - s * cos(a) - s * cos(a + half), y - s * sin(a) - s * sin(a + half))
                    canvas.drawPath(path, arrowOutline)
                    canvas.drawPath(path, arrow)
                }
                next += spacing
            }
            walked += len
        }
    }

    // ---------- helpers ----------

    private fun push(x: Float, y: Float) {
        if (bn == bx.size) { bx = bx.copyOf(bn * 2); by = by.copyOf(bn * 2) }
        bx[bn] = x; by[bn] = y; bn++
    }

    /** Path of the buffered points, leaving out segments completely outside the screen; null if nothing visible. */
    private fun clippedPath(w: Float, h: Float): Path? {
        if (bn < 2) return null
        val path = trackPath
        path.clear()
        var pen = false; var any = false
        for (i in 1 until bn) {
            if (segmentVisible(bx[i - 1], by[i - 1], bx[i], by[i], w, h)) {
                if (!pen) { path.moveTo(bx[i - 1], by[i - 1]); pen = true }
                path.lineTo(bx[i], by[i]); any = true
            } else pen = false
        }
        return if (any) path else null
    }

    private fun segmentVisible(x0: Float, y0: Float, x1: Float, y1: Float, w: Float, h: Float): Boolean =
        !(max(x0, x1) < -MARGIN || min(x0, x1) > w + MARGIN || max(y0, y1) < -MARGIN || min(y0, y1) > h + MARGIN)

    private fun onScreen(x: Float, y: Float, w: Float, h: Float) = x > -MARGIN && y > -MARGIN && x < w + MARGIN && y < h + MARGIN

    /** Runs [block] with the canvas rotated back so text stays upright on a rotated map. */
    private inline fun upright(canvas: Canvas, x: Float, y: Float, block: () -> Unit) {
        val r = currentRotation
        if (Rotation.noRotation(r)) { block(); return }
        canvas.rotate(Rotation(-r.degrees, x, y))
        block()
        canvas.rotate(Rotation(r.degrees, x, y))
    }

    private fun metersPerPixel(lat: Double, zoom: Int) =
        MercatorProjection.calculateGroundResolution(lat, MercatorProjection.getMapSize(zoom.toByte(), displayModel.tileSize))

    private fun distM(a: LatLong, m: Mark): Double {
        val lat = Math.toDegrees(2 * kotlin.math.atan(kotlin.math.exp((0.5 - m.my) * 2 * PI)) - PI / 2)
        val lon = m.mx * 360.0 - 180.0
        return hypot((lat - a.latitude) * 111_320.0, (lon - a.longitude) * 111_320.0 * cos(Math.toRadians(a.latitude)))
    }

    private fun dp(v: Float) = v * density

    private fun stroke(color: Int, widthDp: Float): Paint = gf.createPaint().apply {
        setColor(color); setStyle(Style.STROKE); setStrokeWidth(dp(widthDp))
        setStrokeCap(Cap.ROUND); setStrokeJoin(Join.ROUND)
    }

    private fun fill(color: Int): Paint = gf.createPaint().apply { setColor(color); setStyle(Style.FILL) }

    private fun textPaint(color: Int, sizeSp: Float, halo: Boolean, align: Align): Paint = gf.createPaint().apply {
        setColor(color); setStyle(if (halo) Style.STROKE else Style.FILL); if (halo) setStrokeWidth(dp(3f))
        setTextSize(dp(sizeSp)); setTypeface(FontFamily.SANS_SERIF, FontStyle.BOLD); setTextAlign(align)
    }

    companion object {
        /** The followed track and route: a strong blue, and wider than the others. */
        const val FOLLOWED = TrackLook.FOLLOWED
        private const val CASING = 0xFFFFFFFF.toInt()
        private const val DONE = 0xA0808080.toInt()
        private const val WAYPOINT = 0xFFFF6D00.toInt()
        private const val OFF_TRACK = 0xFFD50000.toInt()
        private const val TEXT = 0xFF212121.toInt()
        private const val MARGIN = 60f
        private const val ARROWS_FROM_ZOOM = 11
        private const val POIS_FROM_ZOOM = 11
        private const val OBSTACLES_FROM_ZOOM = 13
        /** How far (dp) a tap may miss a POI or a track: gloves. */
        private const val TAP_RADIUS = 24f
        /** The same for the map's symbols: there are many, they must not take the taps for a track beside them. */
        private const val SYMBOL_RADIUS = 16f
        private const val SURFACE_FROM_ZOOM = 9
        /** Surface blocks in dp: from one to the next, the length of one and the thin edge at its ends. */
        private const val BLOCK_STEP = 17.0
        private const val BLOCK_LENGTH = 11.0
        private const val BLOCK_EDGE = 0.8

        /** Colors for "Track by surface" (paved only in the track info): paved, gravel, unpaved, trail, unknown (unused). */
        val SURFACE_COLORS = intArrayOf(0xFF455A64.toInt(), 0xFFFFB300.toInt(), 0xFF8D6E63.toInt(), 0xFFD50000.toInt(), 0)

        /**
         * Strong colors that stand out from the Elevate road network (yellow/orange/red).
         * Magenta first (common for TET). A file keeps its slot (core TrackColors).
         */
        val COLORS = intArrayOf(
            0xFFD500F9.toInt(), 0xFF2962FF.toInt(), 0xFF00B8D4.toInt(),
            0xFF6200EA.toInt(), 0xFF00C853.toInt(), 0xFFC51162.toInt(),
        )

        /** Automatic color of a track: the one its GPX file gives it, else one by its place in the list. */
        fun autoColor(track: Track, fileSlot: Int, trackIndex: Int) = track.color ?: colorFor(fileSlot, trackIndex)

        /** [items] ready to draw; tracks already in [old] keep their points and take over the new look (color, direction). */
        internal fun prepare(old: List<Prepared>, items: List<Item>): List<Prepared> {
            val byKey = old.associateBy { it.item.key }
            return items.map { i -> byKey[i.key]?.takeIf { it.item.track === i.track }?.also { it.item = i } ?: Prepared(i) }
        }

        fun colorFor(fileSlot: Int, trackIndex: Int) = COLORS[(fileSlot * 2 + trackIndex) % COLORS.size]

        private fun mercX(lon: Double) = (lon + 180.0) / 360.0
        private fun mercY(lat: Double): Double {
            val r = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
            return 0.5 - ln(tan(PI / 4 + r / 2)) / (2 * PI)
        }

        private fun segmentAt(cum: DoubleArray, d: Double): Int {
            var lo = 0; var hi = cum.size - 1
            while (hi - lo > 1) { val mid = (lo + hi) ushr 1; if (cum[mid] <= d) lo = mid else hi = mid }
            return lo.coerceAtMost(cum.size - 2)
        }

        /** Last position j in the sorted index array with idx[j] <= k (−1 if none). */
        private fun lastIndexAtMost(idx: IntArray, k: Int): Int {
            var lo = 0; var hi = idx.size - 1; var res = -1
            while (lo <= hi) { val mid = (lo + hi) ushr 1; if (idx[mid] <= k) { res = mid; lo = mid + 1 } else hi = mid - 1 }
            return res
        }

        private fun buildKmMarks(track: Track, reversed: Boolean): List<Mark> {
            val len = track.lengthMeters
            val step = 10 * units.distanceUnitM
            return (1..(len / step).toInt()).map { k ->
                val d = if (reversed) len - k * step else k * step
                val p = track.poseAt(d)
                Mark(mercX(p.lon), mercY(p.lat), "${k * 10}")
            }
        }

        /** "CAMPING_Mirjam +386 40 262 040." → "CAMPING Mirjam" */
        fun cleanName(name: String?): String =
            name.orEmpty().replace('_', ' ').replace(Regex("""\s*[+(]?\d[\d\s/()-]{5,}.*$"""), "").trim().take(28)
    }
}
