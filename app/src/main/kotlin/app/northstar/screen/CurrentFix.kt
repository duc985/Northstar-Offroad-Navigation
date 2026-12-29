package app.northstar.screen

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.LastFix
import app.northstar.core.nav.NavState
import app.northstar.core.nav.isCurrent
import kotlinx.coroutines.delay

/** The rider's position, null as soon as the GPS is lost: nothing new comes then, so the last one would stay for ever. */
@Composable
internal fun currentFix(nav: NavState?): GpsFix? {
    val fix = nav?.fix
    var current by remember(fix) { mutableStateOf(fix?.isCurrent(SystemClock.elapsedRealtime()) == true) }
    LaunchedEffect(fix) {
        if (fix == null) return@LaunchedEffect
        delay((LastFix.CURRENT_MS - (SystemClock.elapsedRealtime() - fix.receivedAtMs)).coerceAtLeast(0))
        current = false
    }
    return fix.takeIf { current }
}
