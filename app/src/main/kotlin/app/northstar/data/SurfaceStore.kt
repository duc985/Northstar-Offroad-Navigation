package app.northstar.data

import android.util.Log
import app.northstar.core.gpx.Track
import app.northstar.core.nav.SurfaceRun
import app.northstar.core.nav.SurfaceRunsFormat
import app.northstar.core.ridelog.RideLogFormat
import java.io.File

/**
 * Keeps what the maps say about the surface of a track: reading it takes seconds for a long one, and all tracks on the
 * map need it. Files in [dir] (cache, Android may delete them) by the track's points and [maps], which changes with the
 * installed maps.
 */
class SurfaceStore(private val dir: File, private val maps: String) {
    private fun file(track: Track) = File(dir, "${RideLogFormat.fingerprint(track)}-${Integer.toHexString(maps.hashCode())}.txt")

    fun load(track: Track): List<SurfaceRun>? = runCatching {
        val f = file(track)
        if (!f.isFile) return null
        SurfaceRunsFormat.read(f.readText())?.also { f.setLastModified(System.currentTimeMillis()) }
    }.onFailure { Log.w(TAG, "surface not readable", it) }.getOrNull()

    fun save(track: Track, runs: List<SurfaceRun>) {
        runCatching {
            dir.mkdirs()
            file(track).writeText(SurfaceRunsFormat.write(runs))
            dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(MAX_FILES).forEach { it.delete() }
        }.onFailure { Log.w(TAG, "surface not saved", it) }
    }

    private companion object {
        const val TAG = "SurfaceStore"
        const val MAX_FILES = 300
    }
}
