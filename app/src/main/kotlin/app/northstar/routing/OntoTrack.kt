package app.northstar.routing

import android.util.Log
import app.northstar.core.GeoPoint
import app.northstar.core.gpx.GpxParser
import app.northstar.core.gpx.Track
import app.northstar.core.nav.poseAt
import app.northstar.core.route.RoundaboutJoin
import app.northstar.core.route.Route
import app.northstar.data.TrackDataLoader
import app.northstar.routing.RouteNavigator.TrackRef
import java.io.File

/**
 * Routes that lead to a track whose joining place lies on a roundabout leave it with the track ([RoundaboutJoin]). Reads the
 * track from its [folder] and the roundabouts from the open maps: not on the main thread.
 */
internal class OntoTrack(private val folder: File) {
    /** [route] as it is where there is no roundabout, and whenever something can't be read: it leads to the track all the same. */
    fun join(route: Route, then: TrackRef?): Route {
        val alongM = then?.alongM ?: return route
        val store = StopFinder.store ?: return route
        return try {
            val track = read(then.key) ?: return route
            val at = track.poseAt(alongM)
            RoundaboutJoin.join(route, track, then.reversed, alongM, TrackDataLoader.roundaboutsAt(GeoPoint(at.lat, at.lon), store))
        } catch (e: Exception) {
            Log.w("OntoTrack", "route left as it is: ${e.javaClass.simpleName}")
            route
        }
    }

    private fun read(key: String): Track? {
        val name = key.substringBeforeLast('#')
        val file = File(folder, name).takeIf { it.isFile } ?: return null
        return file.inputStream().buffered().use { GpxParser.parse(it, file.nameWithoutExtension) }.tracks.getOrNull(key.substringAfterLast('#').toIntOrNull() ?: return null)
    }
}
