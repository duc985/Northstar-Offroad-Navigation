package app.northstar.screen

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.route.OfflineReach
import app.northstar.modules.Modules
import app.northstar.routing.RouteNavigator

/**
 * Above the router buttons: [failed] = offline routing just gave up on this destination, otherwise a warning before the
 * start when it is probably too far away ([distanceM], straight line). Both only point to Online, the rider chooses.
 */
@Composable
internal fun OfflineReachHint(distanceM: Double?, failed: Boolean) {
    val profile by RouteNavigator.profile.collectAsState()
    val enabled by Modules.enabled.collectAsState()
    if (enabled.none { it.routeProvider?.online == false }) return
    val text = when {
        failed -> "Too far for offline routing. Use Online (cloud button)."
        distanceM != null && OfflineReach.probablyTooFar(distanceM, profile) -> "Probably too far for offline routing (${profile.label}). Better use Online (cloud button)."
        else -> return
    }
    Text(text, color = Color(0xFFFFB300), fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp))
}
