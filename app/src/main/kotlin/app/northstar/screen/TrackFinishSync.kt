package app.northstar.screen

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import app.northstar.core.nav.NavState
import app.northstar.routing.RouteNavigator
import kotlinx.coroutines.delay

/** The next stage is offered this long after the end of the one before. */
private const val OFFER_MS = 5 * 60_000L

/** The followed track was ridden to its end: following ends by itself. A route ends in [RouteNavigator]. */
@Composable
internal fun TrackFinishSync(tracks: TrackController, nav: NavState?) {
    val context = LocalContext.current
    val finished = nav?.finished
    LaunchedEffect(finished) {
        val f = finished ?: return@LaunchedEffect
        // The rider may have chosen another track or direction since that fix
        if (tracks.activeTrack !== f.track || tracks.activeReversed != f.reversed || tracks.activeKey == RouteNavigator.KEY) return@LaunchedEffect
        tracks.finish()
        Toast.makeText(context, "Track finished: ${f.track.name}", Toast.LENGTH_LONG).show()
    }
    val stage = tracks.stageAfter
    LaunchedEffect(stage) {
        if (stage != null) { delay(OFFER_MS); tracks.stageAfter = null }
    }
}
