package app.northstar.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.northstar.core.gpx.Waypoint
import java.util.Locale

/** Full waypoint text (TET waypoints carry phone numbers and notes in name/description). */
@Composable
fun WaypointDialog(w: Waypoint, distanceText: String?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text(w.name?.replace('_', ' ') ?: "Waypoint") },
        text = {
            Column {
                w.description?.let { Text(it, Modifier.padding(bottom = 8.dp)) }
                distanceText?.let { Text(it) }
                Text(coords(w.lat, w.lon))
            }
        },
    )
}

fun coords(lat: Double, lon: Double) = String.format(Locale.US, "%.5f, %.5f", lat, lon)
