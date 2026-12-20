package app.northstar.publiclands

import app.northstar.core.publiclands.LatLonBox
import app.northstar.core.publiclands.PublicLandLayer
import app.northstar.core.publiclands.PublicLandTiles
import app.northstar.core.publiclands.TileKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

/** Progress of a running download. */
data class DownloadProgress(val done: Int, val total: Int, val failed: Int)

/**
 * Fetches the tiles of an area from the USFS and BLM services into the [TileStore] – only when the rider started it.
 * Tiles already on the device are skipped, so a cut download continues where it stopped.
 */
class TileDownload(private val store: TileStore, private val onTiles: () -> Unit) {
    private val _progress = MutableStateFlow<DownloadProgress?>(null)
    /** Null = no download running. */
    val progress: StateFlow<DownloadProgress?> = _progress.asStateFlow()

    /** Downloads [layers] for [box]; returns the number of tiles that failed. Cancel the coroutine to stop. */
    suspend fun run(layers: List<PublicLandLayer>, box: LatLonBox): Int = withContext(Dispatchers.IO) {
        val total = layers.sumOf { PublicLandTiles.count(it, box) }.toInt()
        val done = AtomicInteger(0); val failed = AtomicInteger(0)
        _progress.value = DownloadProgress(0, total, 0)
        try {
            for (layer in layers) {
                // One zoom level after the other: the coarse overview is there (and drawn) first
                for (z in layer.minZoom..layer.maxZoom) {
                    val level = PublicLandTiles.tiles(layer, box).filter { it.z == z }.toList()
                    fetchAll(layer, level, done, failed, total)
                    onTiles()
                }
            }
            failed.get()
        } finally {
            _progress.value = null
            onTiles()
        }
    }

    private suspend fun fetchAll(layer: PublicLandLayer, tiles: List<TileKey>, done: AtomicInteger, failed: AtomicInteger, total: Int) =
        coroutineScope {
            val gate = Semaphore(PARALLEL)
            for (t in tiles) launch {
                gate.withPermit {
                    ensureActive()
                    if (!store.has(layer, t)) {
                        val bytes = runCatching { fetch(layer.url(t.z, t.x, t.y)) }.getOrNull()
                        if (bytes != null) runCatching { store.put(layer, t, bytes) }.onFailure { failed.incrementAndGet() }
                        else failed.incrementAndGet()
                    }
                    _progress.value = DownloadProgress(done.incrementAndGet(), total, failed.get())
                }
            }
        }

    /** One tile image; null = the service has none here (or answered with an error). */
    private fun fetch(url: String): ByteArray? {
        val con = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("User-Agent", "Northstar-Navigator")
        }
        try {
            if (con.responseCode !in 200..299) return null
            // An ArcGIS error comes as JSON or HTML with status 200: only images count
            if (con.contentType?.startsWith("image/") != true) return null
            val out = ByteArrayOutputStream()
            con.inputStream.use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_TILE_BYTES) throw IOException("tile too large")
                }
            }
            return out.toByteArray()
        } finally {
            con.disconnect()
        }
    }

    private companion object {
        const val PARALLEL = 4
        const val MAX_TILE_BYTES = 2_000_000
    }
}

