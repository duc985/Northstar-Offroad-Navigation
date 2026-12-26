package app.northstar.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import app.northstar.routing.RouteGoal
import app.northstar.routing.RouteNavigator

/** In a dialog that starts a route to [goal]: closes it when that route starts by itself (its routing files are loaded). */
@Composable
internal fun CloseWhenNavigating(goal: RouteGoal, onDismiss: () -> Unit) {
    val active by RouteNavigator.active.collectAsState()
    // Opened while already navigating there: a recalculation is no reason to close
    val before = remember { RouteNavigator.active.value }
    LaunchedEffect(active) {
        val a = active ?: return@LaunchedEffect
        if (a.goal.isSame(goal) && before?.goal?.isSame(goal) != true) onDismiss()
    }
}
