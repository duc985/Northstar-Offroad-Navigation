package app.northstar.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.GeoPoint
import app.northstar.core.nav.FuelArea
import app.northstar.core.nav.FuelLevel
import app.northstar.core.nav.FuelStation
import app.northstar.core.nav.NavState
import app.northstar.core.nav.NearestFuel
import app.northstar.core.search.NamedPlace
import app.northstar.core.search.SearchCategory
import app.northstar.core.units
import app.northstar.fuel.FuelStations
import app.northstar.fuel.FuelTrip
import app.northstar.map.NorthstarMap
import app.northstar.routing.RouteNavigator
import app.northstar.ui.DirectionArrow
import app.northstar.ui.MapNumber
import app.northstar.ui.NorthstarColors
import app.northstar.ui.StationSign
import app.northstar.ui.mapCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext

// "Fuel nearby" (riding aid): on the map as a card and on the dashboard in the fuel panel. With a followed track
// or route the next station along it is shown (NavState.nextFuel), and this one in its place where it is clearly nearer:
// never both, two stations side by side only raise the question which one counts.

/** The nearest station from the installed maps while [on]; null = none within reach, not read yet or no position. */
@Composable
internal fun rememberNearestFuel(map: NorthstarMap, nav: NavState?, on: Boolean): NearestFuel? {
    var area by remember(map) { mutableStateOf<FuelArea?>(null) }
    val here = if (on) nav?.fix?.let { GeoPoint(it.lat, it.lon) } else null
    val position by rememberUpdatedState(here)
    LaunchedEffect(map, on) {
        if (!on) return@LaunchedEffect
        snapshotFlow { position }.filterNotNull().collect { p ->
            if (area?.isGoodFor(p) != true) area = withContext(Dispatchers.IO) { FuelStations.around(p, map.dataStore) { ensureActive() } }
        }
    }
    return remember(area, here) { here?.let { area?.nearest(it) } }
}

/** With a followed track only a station clearly nearer than the next one along it (core [NearestFuel.isNearerThan]). */
@Composable
internal fun besideTrack(nearest: NearestFuel?, nav: NavState?, followsTrack: Boolean): NearestFuel? {
    val shown = remember { booleanArrayOf(false) } // no state: read for the next fix only
    val match = nav?.match
    if (!followsTrack || match == null) return nearest
    return nearest?.takeIf { it.isNearerThan(nav.nextFuel, if (match.offTrack) match.distanceToTrackM else 0.0, shown[0]) }
        .also { shown[0] = it != null }
}

/** The fuel station the followed route leads to; null = no route, or to another kind of place. */
@Composable
internal fun rememberFuelGoal(tracks: TrackController): FuelStation? {
    val route by RouteNavigator.active.collectAsState()
    val goal = route?.destination?.takeIf { tracks.activeKey == RouteNavigator.KEY && it.kind == SearchCategory.FUEL.kind }
    return remember(goal) { goal?.let { FuelStation(it.lat, it.lon, it.name) } }
}

/** For the info dialog with "Navigate here", as for a tap on the station's symbol. */
internal fun FuelStation.asPlace() = NamedPlace(name ?: SearchCategory.FUEL.label, SearchCategory.FUEL.kind, lat, lon)

internal fun fuelColor(level: FuelLevel?): Color = when (level) {
    FuelLevel.SHORT -> NorthstarColors.Danger
    FuelLevel.TIGHT -> NorthstarColors.Warn
    FuelLevel.OK -> NorthstarColors.Trail
    null -> Color.White
}

/**
 * On the map at the top right, below the card of a followed track: arrow, straight distance (green/amber/red = range), the
 * sign of a station and its name. The arrow tells it from the next station on the track, which has none.
 */
@Composable
internal fun NearestFuelCard(fuel: NearestFuel, screenUpDeg: () -> Float, modifier: Modifier, onClick: () -> Unit) {
    val trip by FuelTrip.state.collectAsState()
    Column(
        modifier.mapCard().clickable(role = Role.Button, onClickLabel = "Fuel nearby", onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.End,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            DirectionArrow({ (fuel.bearingDeg - screenUpDeg()).toFloat() }, Color.White, Modifier.size(28.dp))
            Text(units.shortDistance(fuel.distanceM), color = fuelColor(fuel.level(trip.gauge.rangeKm)), fontSize = 26.sp, style = MapNumber, maxLines = 1)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val color = fuelColor(fuel.level(trip.gauge.rangeKm))
            StationSign(if (color == Color.White) NorthstarColors.Trail else color)
            fuel.station.name?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, lineHeight = 17.sp, textAlign = TextAlign.End, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        }
    }
}
