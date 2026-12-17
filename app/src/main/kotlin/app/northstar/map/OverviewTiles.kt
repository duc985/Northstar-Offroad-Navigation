package app.northstar.map

import android.database.sqlite.SQLiteDatabase
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.Log
import org.mapsforge.core.graphics.TileBitmap
import org.mapsforge.core.model.Tile
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.layer.Layer
import org.mapsforge.map.layer.cache.TileCache
import org.mapsforge.map.layer.queue.Job
import org.mapsforge.map.layer.tilestore.TileStoreLayer
import org.mapsforge.map.model.MapViewPosition
import org.mapsforge.map.model.common.Observable
import org.mapsforge.map.model.common.Observer
import java.io.Closeable
import java.io.File

/**
 * OpenAndroMaps overview map (raster MBTiles, e.g. "OAM-World-1-9-J80.mbtiles"): pre-rendered tiles for the
 * low zoom levels, where rendering the vector maps is slow (many map files, lots of data per tile).
 * Tiles are read from the SQLite file and kept decoded in a small LRU.
 */
class MbTiles private constructor(private val db: SQLiteDatabase, val minZoom: Int, val maxZoom: Int) : TileCache, Closeable {

    private val observable = Observable()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val missing = HashSet<Tile>()
    private val lru = object : LinkedHashMap<Tile, TileBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Tile, TileBitmap>): Boolean =
            (size > CAPACITY).also { if (it) eldest.value.decrementRefCount() }
    }
    @Volatile private var closed = false

    @Synchronized
    override fun getImmediately(job: Job): TileBitmap? {
        if (closed || job.tile.zoomLevel !in minZoom..maxZoom) return null
        val k = job.tile
        lru[k]?.let { it.incrementRefCount(); return it }
        if (k in missing) return null
        val bmp = runCatching { load(job) }.onFailure { Log.w(TAG, "tile ${job.tile} unreadable", it) }.getOrNull()
        if (bmp == null) { missing += k; return null }
        lru[k] = bmp            // held by the cache (count 0) …
        bmp.incrementRefCount() // … and by the caller, who releases it after drawing
        return bmp
    }

    override fun get(job: Job): TileBitmap? = getImmediately(job)

    private fun load(job: Job): TileBitmap? {
        val t = job.tile
        // MBTiles rows count from the south (TMS)
        val row = (1 shl t.zoomLevel.toInt()) - 1 - t.tileY
        val bytes = db.rawQuery(
            "SELECT tile_data FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=?",
            arrayOf(t.zoomLevel.toString(), t.tileX.toString(), row.toString()),
        ).use { c -> if (c.moveToFirst()) c.getBlob(0) else null } ?: return null
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        try {
            val tile = AndroidGraphicFactory.INSTANCE.createTileBitmap(t.tileSize, false)
            // Overview tiles are 256 px; the map's tiles are scaled with the display density
            Canvas(AndroidGraphicFactory.getBitmap(tile)).drawBitmap(src, null, Rect(0, 0, t.tileSize, t.tileSize), paint)
            tile.timestamp = System.currentTimeMillis()
            return tile
        } finally {
            src.recycle()
        }
    }

    override fun containsKey(job: Job) = true // nothing to compute: everything is in the file
    override fun put(job: Job, bitmap: TileBitmap) = Unit
    override fun setWorkingSet(jobs: MutableSet<Job>) = Unit
    override fun getCapacity() = CAPACITY
    override fun getCapacityFirstLevel() = CAPACITY

    @Synchronized
    override fun purge() {
        lru.values.forEach { it.decrementRefCount() }
        lru.clear(); missing.clear()
    }

    override fun destroy() = close()

    @Synchronized
    override fun close() {
        if (closed) return
        purge(); closed = true
        runCatching { db.close() }
    }

    override fun addObserver(observer: Observer) = observable.addObserver(observer)
    override fun removeObserver(observer: Observer) = observable.removeObserver(observer)

    companion object {
        private const val TAG = "MbTiles"
        private const val CAPACITY = 96

        /** Opens an MBTiles file and reads its zoom range; throws if it isn't one. */
        fun open(file: File): MbTiles {
            val db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
            try {
                fun meta(name: String) = runCatching {
                    db.rawQuery("SELECT value FROM metadata WHERE name=?", arrayOf(name)).use { c -> if (c.moveToFirst()) c.getString(0)?.trim()?.toIntOrNull() else null }
                }.getOrNull()
                fun agg(f: String) = db.rawQuery("SELECT $f(zoom_level) FROM tiles", null).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getInt(0) else null }
                val min = meta("minzoom") ?: agg("MIN") ?: error("no tiles")
                val max = meta("maxzoom") ?: agg("MAX") ?: error("no tiles")
                require(min in 0..22 && max in min..22) { "bad zoom range $min-$max" }
                return MbTiles(db, min, max)
            } catch (e: Exception) {
                db.close(); throw e
            }
        }
    }
}

/**
 * Low zoom from the overview map, higher zoom from the vector maps: above [MbTiles.maxZoom] the overview layer is
 * hidden and the vector layers are shown, below it the other way round – the vector maps then render nothing.
 */
class OverviewSwitch(
    private val tiles: MbTiles,
    private val position: MapViewPosition,
    private val detail: List<Layer>,
) : Observer {
    val layer = TileStoreLayer(tiles, position, AndroidGraphicFactory.INSTANCE, false)
    /** With an overview map one can zoom out further (whole countries / continents) – cheap from raster tiles. */
    val minZoomLevel: Byte = maxOf(tiles.minZoom, 3).toByte()
    private var lastZoom = -1

    init {
        position.addObserver(this)
        onChange()
    }

    override fun onChange() {
        val z = position.zoomLevel.toInt()
        if (z == lastZoom) return
        lastZoom = z
        val overview = z <= tiles.maxZoom
        layer.setVisible(overview, false)
        detail.forEach { it.setVisible(!overview, false) }
        layer.requestRedraw()
    }

    fun destroy() {
        position.removeObserver(this)
        tiles.close()
    }
}
