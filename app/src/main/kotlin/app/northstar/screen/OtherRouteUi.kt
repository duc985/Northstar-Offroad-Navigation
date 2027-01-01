package app.northstar.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.northstar.core.gpx.Track
import app.northstar.core.nav.SurfaceProgress
import app.northstar.core.nav.SurfaceSplit
import app.northstar.core.nav.timeLeftText
import app.northstar.core.units
import app.northstar.data.TrackDataLoader
import app.northstar.location.LocationHub
import app.northstar.location.RidePace
import app.northstar.map.MapStorage
import app.northstar.map.NorthstarMap
import app.northstar.map.OverviewMap
import app.northstar.map.ThemeLoader
import app.northstar.map.TracksLayer
import app.northstar.routing.OtherRoute
import app.northstar.routing.RouteNavigator
import app.northstar.settings.Settings
import app.northstar.ui.NorthstarColors
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.mapsforge.core.model.BoundingBox

/** Far from the blue of the route under way and from the signals, by day and through the night filter. */
private const val OTHER_COLOR = 0xFFC2189B.toInt()

/**
 * "Other route" behind the three dots of the trip box: both ways on a small map of their own, with length, time and what is
 * unpaved. A window of its own, so the remote's frame moves inside and B closes it; only "Take other" changes the navigation.
 */
@Composable
internal fun OtherRouteDialog(tracks: TrackController, map: NorthstarMap, settings: Settings, onDismiss: () -> Unit) {
    // Arrived, stopped or another track meanwhile: nothing to choose any more
    val stale = tracks.activeKey != RouteNavigator.KEY
    LaunchedEffect(stale) { if (stale) onDismiss() }
    DisposableEffect(Unit) { onDispose { OtherRoute.drop() } }
    if (stale) return
    val state by OtherRoute.state.collectAsState()
    val active by RouteNavigator.active.collectAsState()
    var rodeOn by remember { mutableStateOf(false) }
    // Also when the route is computed again while the window is open
    LaunchedEffect(active, tracks.activeTrack) { OtherRoute.search() }
    val current = state?.current
    val found = state as? OtherRoute.State.Found
    ToolDialog("Other route", onDismiss, scroll = false, maxWidth = 920.dp) {
        BoxWithConstraints {
            val side = SIDE_WIDTH * LocalDensity.current.fontScale.coerceIn(1f, 1.3f)
            val wide = maxWidth >= side + 260.dp
            val choice = @Composable { m: Modifier ->
                Column(m, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val own = rememberFigures(current, map)
                    val second = rememberFigures(found?.other, map)
                    if (own != null) RouteFigures("Your route", TracksLayer.FOLLOWED, own, null)
                    when (val s = state) {
                        is OtherRoute.State.Found -> second?.let { RouteFigures("Other route", OTHER_COLOR, it, it.lengthM - s.current.lengthMeters) }
                        is OtherRoute.State.None -> ToolHint(s.reason)
                        else -> ToolHint(if (rodeOn) "You rode on. Looking again from here …" else "Looking for another route …")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val half = Modifier.weight(1f).heightIn(min = 60.dp)
                        PanelButton("Keep route", MaterialTheme.colorScheme.surfaceContainerHighest, Color.White, half, onClick = onDismiss)
                        if (found != null) PanelButton("Take other", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, half) {
                            if (OtherRoute.take()) onDismiss() else rodeOn = true
                        }
                    }
                }
            }
            when {
                current == null -> choice(Modifier.fillMaxWidth())
                wide -> Row(Modifier.height(minOf(maxHeight, 440.dp)), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    BothOnMap(current, found?.other, map, settings, Modifier.weight(1f).fillMaxHeight())
                    choice(Modifier.width(side).verticalScroll(rememberScrollState()))
                }
                else -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    BothOnMap(current, found?.other, map, settings, Modifier.fillMaxWidth().height((this@BoxWithConstraints.maxHeight * 0.5f).coerceIn(180.dp, 420.dp)))
                    choice(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

private val SIDE_WIDTH = 270.dp

/** [surface]: null while it is read, or where the map knows nothing about it. */
private class Figures(val lengthM: Double, val surface: SurfaceSplit?) {
    /** The rider's own pace, as in the trip box. */
    val seconds: Double get() = RidePace.secondsFor(surface ?: SurfaceSplit(0.0, 0.0, lengthM))
}

@Composable
private fun rememberFigures(track: Track?, map: NorthstarMap): Figures? {
    val surface by produceState<Pair<Track, SurfaceProgress?>?>(null, track) {
        if (track != null) value = track to withContext(Dispatchers.IO) { TrackDataLoader.loadSurface(track, map.dataStore) { ensureActive() }?.progress }
    }
    return track?.let { Figures(it.lengthMeters, surface?.takeIf { s -> s.first === it }?.second?.takeIf { s -> s.known }?.total) }
}

/** Name, length, time and the unpaved part, beside a strip in the color of its line. [longerM]: than the route under way. */
@Composable
private fun RouteFigures(name: String, color: Int, f: Figures, longerM: Double?) = Row(
    Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(14.dp)).background(NorthstarColors.Inset),
) {
    Box(Modifier.width(10.dp).fillMaxHeight().background(Color(color)))
    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        val more = when {
            longerM == null -> ""
            abs(longerM) < 50 -> " · same length"
            else -> " · ${units.shortDistance(abs(longerM))} ${if (longerM > 0) "longer" else "shorter"}"
        }
        Text(name + more, color = NorthstarColors.Muted, fontSize = 14.sp)
        Text("${units.longDistance(f.lengthM)} · ${timeLeftText(f.seconds)}", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        // Its place is kept while the map is read: the buttons must not move under the glove
        val s = f.surface
        Text(
            when {
                s == null -> " "
                !s.muchUnknown && s.unpavedM < 50 -> "all paved"
                s.muchUnknown -> "${units.longDistance(s.unpavedM)} unpaved, ${units.longDistance(s.unknownM)} unknown"
                else -> "${units.longDistance(s.unpavedM)} unpaved"
            },
            color = Color.White, fontSize = 15.sp,
        )
    }
}

/** Both ways as a whole, north up, with the rider's position; not to be moved. */
@Composable
private fun BothOnMap(current: Track, other: Track?, map: NorthstarMap, settings: Settings, modifier: Modifier) {
    val context = LocalContext.current
    var small by remember { mutableStateOf<OverviewMap?>(null) }
    LaunchedEffect(Unit) {
        val storage = MapStorage(context)
        storage.openInBackground { maps ->
            small = OverviewMap(context, maps.stores, ThemeLoader.load(context, settings.mapTheme), storage.overviewFile(), cacheName = "choicecache").also {
                it.view.tag = maps
                it.tracks.setStyle(1.3f, null, 1f, settings.poiColor, 1f)
                it.setLook(map.tracks.night, settings.highContrast)
            }
        }
    }
    DisposableEffect(Unit) { onDispose { small?.let { it.destroy(); (it.view.tag as? MapStorage.OpenMaps)?.close() } } }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val s = small
    LaunchedEffect(s, size, current, other) {
        if (s == null || size == IntSize.Zero) return@LaunchedEffect
        // Both as wide, none as the followed one. The route under way last: where both are the same road, it is the one to see
        s.tracks.setTracks(
            listOfNotNull(other?.let { TracksLayer.Item("other", it, OTHER_COLOR, ends = false, ownColor = OTHER_COLOR) }, TracksLayer.Item("current", current, TracksLayer.FOLLOWED)),
            null, false, emptyList(),
        )
        val here = LocationHub.state.value?.display ?: return@LaunchedEffect
        val boxes = listOfNotNull(current, other).map { it.boundingBox }
        val box = BoundingBox(boxes.minOf { it.minLat }, boxes.minOf { it.minLon }, boxes.maxOf { it.maxLat }, boxes.maxOf { it.maxLon })
        s.update(here.lat, here.lon, here.headingDeg, box.extendMargin(1.06f))
    }
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(NorthstarColors.Inset).onSizeChanged { size = it }) {
        if (s != null) AndroidView({ s.view.apply { isFocusable = false } }, Modifier.fillMaxSize().notFramed())
    }
}
