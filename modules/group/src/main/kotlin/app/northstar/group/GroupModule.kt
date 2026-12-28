package app.northstar.group

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.northstar.core.mesh.Freshness
import app.northstar.core.mesh.RiderViews
import app.northstar.core.nav.GpsFix
import app.northstar.core.units
import app.northstar.module.MapButton
import app.northstar.module.MapFrame
import app.northstar.module.MapOverlay
import app.northstar.module.ModuleAttention
import app.northstar.module.ModuleHost
import app.northstar.module.NorthstarModule
import app.northstar.module.StatusChip
import app.northstar.module.DeviceLink
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.mapsforge.core.graphics.Canvas
import org.mapsforge.core.graphics.FontFamily
import org.mapsforge.core.graphics.FontStyle
import org.mapsforge.core.graphics.Paint
import org.mapsforge.core.graphics.Style

internal val GroupGreen = Color(0xFF7CD992)
internal val AlertRed = Color(0xF0D50000)

/**
 * Module "Group ride": the other riders of a group over LoRa – each with a Meshtastic node, the tablet connected to its
 * own node over Bluetooth LE. Shows them on the map with name, distance and age of the last position (which stays when
 * the radio is quiet), sends the tablet's position, four quick messages and a shared meeting point. No account, no
 * server: names and colors of the members are stored on the tablet.
 */
object GroupModule : NorthstarModule() {
    override val id = "group"
    override val title = "LoRa group ride"
    override val description = "Your group on the map over LoRa (Meshtastic node via Bluetooth) – quick messages, meeting point"
    override val icon = NorthstarIcons.Group

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var host: ModuleHost? = null

    override fun onEnable(host: ModuleHost) {
        this.host = host
        GroupHub.redraw = { host.redrawMap() }
        GroupHub.lastFix = host::lastFix
        GroupHub.start(host.context)
    }

    override fun onDisable() {
        GroupHub.stop()
        GroupHub.redraw = {}
        GroupHub.lastFix = { null }
        host?.redrawMap()
    }

    override fun attention(): ModuleAttention? {
        val h = host ?: return null
        if (MeshLink.hasPermission(h.context)) return null
        // The module page asks for it directly; from the switch it goes to Android's app settings
        return ModuleAttention("Not working yet: Northstar needs “Nearby devices” (Bluetooth) to reach your Meshtastic node.", "Allow") {
            val intent = android.content.Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.fromParts("package", h.context.packageName, null),
            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { h.context.startActivity(intent) }
        }
    }

    override fun onFix(fix: GpsFix) = GroupHub.onFix(fix)

    override val statusChip: StateFlow<StatusChip?> = combine(MeshLink.state, GroupHub.riders, GroupHub.demo) { link, riders, demo ->
        val near = riders.count { it.freshness != Freshness.OLD }
        when {
            demo -> StatusChip("◉ $near DEMO", GroupGreen)
            link.status == LinkStatus.CONNECTED -> StatusChip("◉ $near", GroupGreen)
            // Not connected: the gray "LoRa" device at the right of the status line says it
            else -> null
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** The own Meshtastic node: "LoRa" in the status line, blue while connected. */
    override val device: StateFlow<DeviceLink?> = MeshLink.state
        .map { DeviceLink("LoRa", it.status == LinkStatus.CONNECTED) }
        .stateIn(scope, SharingStarted.Eagerly, DeviceLink("LoRa", false))

    /**
     * Opens the quick messages over the map (red while a breakdown is open). Only with a node chosen (or the demo):
     * LoRa off or no node yet = no button. Switched off, the module shows nothing anyway.
     */
    override val mapButton: StateFlow<MapButton?> = combine(GroupHub.alert, GroupHub.quickOpen, MeshLink.state, GroupHub.demo) { a, open, link, demo ->
        val noNode = link.status == LinkStatus.OFF || link.status == LinkStatus.NO_NODE
        if (noNode && !demo && a == null) null
        else MapButton(NorthstarIcons.Group, "Group ride", if (a?.sticky == true) AlertRed else if (open) GroupGreen else null)
    }.stateIn(scope, SharingStarted.Eagerly, null)

    override fun onMapButton() { GroupHub.quickOpen.value = !GroupHub.quickOpen.value }

    override val mapOverlay: MapOverlay = RidersOverlay()

    @Composable
    override fun MapPanel(host: ModuleHost) = GroupMapPanel()

    @Composable
    override fun Page(host: ModuleHost) = GroupPage(host)
}

/** Riders as colored dots with name, distance and age; older positions fainter, very old ones gray. Meeting points as diamonds. */
private class RidersOverlay : MapOverlay {
    private var fill: Paint? = null
    private var ring: Paint? = null
    private var text: Paint? = null
    private var halo: Paint? = null

    override fun draw(canvas: Canvas, frame: MapFrame) {
        if (GroupHub.hidden.value) return
        val riders = GroupHub.riders.value
        val meetings = GroupHub.meetings.value
        if (riders.isEmpty() && meetings.isEmpty()) return
        val g = frame.graphics
        val d = frame.density
        val fill = fill ?: g.createPaint().apply { setStyle(Style.FILL) }.also { fill = it }
        val ring = ring ?: g.createPaint().apply { setStyle(Style.STROKE); setStrokeWidth(2.5f * d) }.also { ring = it }
        val text = text ?: g.createPaint().apply {
            setStyle(Style.FILL); setColor(0xFFFFFFFF.toInt()); setTextSize(13f * d); setTypeface(FontFamily.SANS_SERIF, FontStyle.BOLD)
        }.also { text = it }
        val halo = halo ?: g.createPaint().apply {
            setStyle(Style.STROKE); setColor(0xE0101418.toInt()); setStrokeWidth(4f * d); setTextSize(13f * d); setTypeface(FontFamily.SANS_SERIF, FontStyle.BOLD)
        }.also { halo = it }
        val margin = 40f * d

        for (m in meetings) {
            val x = frame.x(MapFrame.mercatorX(m.point.lon)); val y = frame.y(MapFrame.mercatorY(m.point.lat))
            if (x < -margin || y < -margin || x > frame.width + margin || y > frame.height + margin) continue
            // A pin: the diamond head sits above the point, so it stays visible when the own position (drawn above
            // module layers) or a POI stands on the point – e.g. a meeting point set where one stands
            val r = 11f * d
            val hy = y - 30f * d
            frame.upright(canvas, x, y) {
                ring.setColor(0xFF101418.toInt()); canvas.drawLine(x.toInt(), y.toInt(), x.toInt(), (hy + r).toInt(), ring)
                val path = g.createPath()
                path.moveTo(x, hy - r); path.lineTo(x + r, hy); path.lineTo(x, hy + r); path.lineTo(x - r, hy); path.close()
                fill.setColor(0xFFFFA726.toInt()); canvas.drawPath(path, fill)
                ring.setColor(0xFFFFFFFF.toInt()); canvas.drawPath(path, ring)
                canvas.drawText(m.name, (x + r + 4 * d).toInt(), (hy + 5 * d).toInt(), halo)
                canvas.drawText(m.name, (x + r + 4 * d).toInt(), (hy + 5 * d).toInt(), text)
            }
        }

        // Far ones first, so the nearest is on top
        for (v in riders.asReversed()) {
            val p = v.rider.position ?: continue
            val x = frame.x(MapFrame.mercatorX(p.lon)); val y = frame.y(MapFrame.mercatorY(p.lat))
            if (x < -margin || y < -margin || x > frame.width + margin || y > frame.height + margin) continue
            val base = v.member?.color ?: UNKNOWN
            val color = when (v.freshness) {
                Freshness.FRESH -> base
                Freshness.STALE -> (base and 0x00FFFFFF) or (0x99 shl 24)
                Freshness.OLD -> OLD
            }
            val r = (if (v.member != null) 10f else 8f) * d
            fill.setColor(color); canvas.drawCircle(x.toInt(), y.toInt(), r.toInt(), fill)
            ring.setColor(if (v.rider.status?.urgent == true) 0xFFD50000.toInt() else 0xFFFFFFFF.toInt())
            canvas.drawCircle(x.toInt(), y.toInt(), r.toInt(), ring)
            // The name only (given name, else the node's own name) – never the node id; a node without any name gets
            // just its distance and age until it is added to the group
            val named = v.member != null || v.rider.nodeName.isNotBlank() || v.rider.shortName.isNotBlank()
            val label = listOfNotNull(
                v.label.takeIf { named },
                v.distanceM?.let { units.shortDistance(it) },
                v.ageMs?.takeIf { v.freshness != Freshness.FRESH || it > 60_000 }?.let { RiderViews.ageText(it) },
            ).joinToString(" · ")
            if (label.isNotEmpty()) frame.upright(canvas, x, y) {
                canvas.drawText(label, (x + r + 4 * d).toInt(), (y + 5 * d).toInt(), halo)
                canvas.drawText(label, (x + r + 4 * d).toInt(), (y + 5 * d).toInt(), text)
            }
        }
    }

    companion object {
        private const val UNKNOWN = 0xFFB0BEC5.toInt()
        private const val OLD = 0x998A8F94.toInt()
    }
}
