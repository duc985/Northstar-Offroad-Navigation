package app.northstar.screen

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import app.northstar.core.search.NamedPlace
import app.northstar.location.LocationHub
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

/**
 * Saves a place into "My POIs" – the same file and sync folder as "+ POI" on the GPX page ([FolderSyncState.addPoi]) –
 * and tells the result in a toast. Used by the point menu (crosshair) and the remote's quick waypoint.
 */
@Composable
internal fun rememberPoiSaver(tracks: TrackController): (NamedPlace) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val folder = rememberFolderSync(tracks)
    return remember(folder) {
        { place -> scope.launch { Toast.makeText(context, folder.addPoi(place), Toast.LENGTH_SHORT).show() } }
    }
}

/**
 * Quick waypoint while riding (remote: hold B): the current position with the time into "My POIs". Name "WP 14:32",
 * description with date and time, e.g. for junctions, dangers or nice spots.
 */
@Composable
internal fun rememberWaypointMarker(save: (NamedPlace) -> Unit): () -> Unit {
    val context = LocalContext.current
    return remember(save) {
        {
            val fix = LocationHub.state.value?.fix
            if (fix == null) {
                Toast.makeText(context, "No GPS position yet – waypoint not saved", Toast.LENGTH_SHORT).show()
            } else {
                val at = Instant.ofEpochMilli(System.currentTimeMillis())
                save(NamedPlace("WP ${SHORT.format(at)}", "Marked ${LONG.format(at)}", fix.lat, fix.lon))
            }
        }
    }
}

/** Default name of a point saved from the map: "POI 14:32". */
internal fun poiName(nowMs: Long = System.currentTimeMillis()) = "POI ${SHORT.format(Instant.ofEpochMilli(nowMs))}"

/** Description of a saved point: "Saved 2026-12-14 14:32:05". */
internal fun poiStamp(nowMs: Long = System.currentTimeMillis()) = "Saved ${LONG.format(Instant.ofEpochMilli(nowMs))}"

private val SHORT = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
private val LONG = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
