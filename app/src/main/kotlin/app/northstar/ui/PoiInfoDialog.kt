package app.northstar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.northstar.core.gpx.Waypoint
import app.northstar.core.search.PlaceHit
import app.northstar.core.search.SpotInfo
import app.northstar.core.units
import kotlinx.coroutines.CancellationException

/** What the ⓘ of a POI shows: the spot in the offline map ([spot], null = no map there) and the distance from the rider. */
class PoiFacts(val spot: SpotInfo?, val distanceM: Double?)

/**
 * ⓘ of a POI, also a tap on it on the map: address (nearest street and town), what stands there, distance and coordinates –
 * all from the installed maps. [buttons] stay in sight below.
 */
@Composable
internal fun PoiInfoDialog(w: Waypoint, load: suspend (Waypoint) -> PoiFacts, buttons: (@Composable () -> Unit)? = null, onDismiss: () -> Unit) {
    val facts by produceState<PoiFacts?>(null, w) {
        value = try { load(w) } catch (e: CancellationException) { throw e } catch (_: Exception) { PoiFacts(null, null) }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(20.dp).widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // The distance right here: further down it is out of sight on a low screen
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(w.name?.replace('_', ' ') ?: "POI", style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        facts?.distanceM?.let {
                            Text(
                                if (it < 20) "You are here" else "${units.shortDistance(it)} away in a straight line",
                                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    RoundButton(NorthstarIcons.Close, "Close", onDismiss)
                }
                Column(Modifier.weight(1f, fill = false).heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    w.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    val f = facts
                    when {
                        f == null -> Hint("Looking it up in the map …")
                        f.spot == null -> Hint("No address found: no installed map covers this place.")
                        else -> Address(f.spot)
                    }
                    Fact(NorthstarIcons.MyLocation, "Coordinates", coords(w.lat, w.lon), null)
                }
                buttons?.invoke()
            }
        }
    }
}

@Composable
private fun Address(s: SpotInfo) {
    val place = s.place?.let { p -> if (p.distanceM > 3_000) "near ${p.place.name} (${units.shortDistance(p.distanceM)})" else p.place.name }
    val lines = listOfNotNull(
        s.street?.let { if (s.streetM > NEXT_TO_M) "${units.shortDistance(s.streetM)} from $it" else it },
        listOfNotNull(place, s.town?.let { "near ${it.place.name} (${units.shortDistance(it.distanceM)})" }).joinToString(", ").takeIf { it.isNotEmpty() },
    )
    if (lines.isNotEmpty()) Fact(NorthstarIcons.Map, "Address", lines.first(), lines.drop(1).firstOrNull())
    if (s.here.isNotEmpty()) Fact(NorthstarIcons.Info, "Right there", s.here.joinToString("\n", transform = ::label), null)
}

/** "Bar Soča · cafe · 40 m"; the kind only where the name doesn't say it. */
private fun label(h: PlaceHit) = listOfNotNull(
    h.place.name, h.place.kind.takeIf { !h.place.name.contains(it, ignoreCase = true) }, units.shortDistance(h.distanceM).takeIf { h.distanceM >= 10 },
).joinToString(" · ")

@Composable
private fun Fact(icon: ImageVector, label: String, value: String, note: String?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Icon(icon, null, Modifier.padding(top = 2.dp).size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.padding(start = 14.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium)
            note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** A street this close counts as the address itself; further away its distance is told. */
private const val NEXT_TO_M = 100.0
