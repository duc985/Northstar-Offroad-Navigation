package app.northstar.group

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import app.northstar.ui.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.mesh.Freshness
import app.northstar.core.mesh.QuickStatus
import app.northstar.core.mesh.RiderViews
import app.northstar.core.units
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.delay

/** Quick messages stay open this long untouched. */
private const val QUICK_OPEN_MS = 15_000L
private const val REFUSED_MS = 5_000L
/** Long enough to read which position went out. */
private const val SENT_HELP_MS = 6_000L

/**
 * Over the map, above the button bar: an alert from another rider ("Tom: Breakdown / help! · 1.4 km") and – after the
 * group button in the bar – the quick messages as large buttons for gloves.
 */
@Composable
internal fun GroupMapPanel() {
    val alert by GroupHub.alert.collectAsState()
    val open by GroupHub.quickOpen.collectAsState()
    val sent by GroupHub.sent.collectAsState()
    val riders by GroupHub.all.collectAsState()
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        alert?.let { a ->
            val v = riders.firstOrNull { it.rider.num == a.fromNum }
            // An old or doubtful place must not look like the current one
            val doubt = listOfNotNull(
                v?.ageMs?.takeIf { v.freshness != Freshness.FRESH }?.let { "from " + RiderViews.ageText(it) },
                if (a.uncertain) "may be far off" else null,
            )
            val distance = v?.distanceM?.let { " · " + units.shortDistance(it) }.orEmpty() +
                if (v?.rider?.position == null || doubt.isEmpty()) "" else doubt.joinToString(", ", " · position ")
            Row(
                Modifier.widthIn(max = 560.dp)
                    .background(if (a.sticky) AlertRed else NorthstarColors.Night.copy(alpha = 0.94f), RoundedCornerShape(16.dp))
                    .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(NorthstarIcons.Group, null, tint = Color.White, modifier = Modifier.size(22.dp))
                Text(
                    "${v?.takeIf { it.member != null || it.rider.nodeName.isNotBlank() || it.rider.shortName.isNotBlank() }?.label ?: "Unknown rider"}: ${a.text}$distance",
                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 3,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Hide") { GroupHub.dismissAlert() },
                    contentAlignment = Alignment.Center,
                ) { Icon(NorthstarIcons.Close, "Hide", tint = Color.White) }
            }
        }
        if (open) {
            LaunchedEffect(sent) { delay(if (sent != null && System.currentTimeMillis() - sent!!.second < 3_000) (if (sent!!.first.urgent) SENT_HELP_MS else 2_000) else QUICK_OPEN_MS); GroupHub.quickOpen.value = false }
            QuickMessages(onMap = true)
        }
    }
}

/** The four quick messages (+ on the map: show/hide riders and close). */
@Composable
internal fun QuickMessages(onMap: Boolean) {
    val link by MeshLink.state.collectAsState()
    val demo by GroupHub.demo.collectAsState()
    val hidden by GroupHub.hidden.collectAsState()
    val sent by GroupHub.sent.collectAsState()
    val connected = link.status == LinkStatus.CONNECTED || demo
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth()
            .then(if (onMap) Modifier.background(NorthstarColors.Night.copy(alpha = 0.94f), RoundedCornerShape(20.dp)).padding(10.dp) else Modifier),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val s = sent
        val showSent by androidx.compose.runtime.produceState(false, s) {
            val shownMs = if (s?.first?.urgent == true) SENT_HELP_MS else 3_000
            value = s != null && System.currentTimeMillis() - s.second < shownMs
            if (value) { delay(shownMs); value = false }
        }
        val sentPlace by GroupHub.sentPlace.collectAsState()
        val refused by GroupHub.meetingWithoutGps.collectAsState()
        val showRefused by androidx.compose.runtime.produceState(false, refused) {
            value = System.currentTimeMillis() - refused < REFUSED_MS
            if (value) { delay(REFUSED_MS); value = false }
        }
        val info = when {
            !connected -> "Not connected to your node – messages can't go out"
            showRefused -> "No GPS right now – meeting point not sent"
            showSent && s != null -> "Sent: ${s.first.text}" + sentPlace?.takeIf { s.first.urgent }?.let { " – $it" }.orEmpty()
            else -> null
        }
        if (info != null) Text(info, color = if (connected && !showRefused) GroupGreen else Color(0xFFFFB74D), fontSize = 15.sp, modifier = Modifier.padding(horizontal = 6.dp))
        // Four in a row need ~520 dp; on a phone that breaks words mid-letter, so two rows of two there.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val perRow = if (maxWidth < 520.dp) 2 else QuickStatus.entries.size
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in QuickStatus.entries.chunked(perRow)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (q in row) {
                        Button(
                            onClick = { GroupHub.sendQuick(q) },
                            enabled = connected,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (q.urgent) Color(0xFFD50000) else if (q == QuickStatus.MEET) Color(0xFFFFA726) else Color(0xFF37474F),
                                contentColor = if (q == QuickStatus.MEET) NorthstarColors.Night else Color.White,
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f).height(if (perRow == 2) 60.dp else 72.dp),
                        ) { Text(q.text, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 17.sp, maxLines = 3) }
                    }
                }
            }
        }
        if (onMap) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { GroupHub.setHidden(!hidden) }, shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF263238), contentColor = Color.White),
                modifier = Modifier.weight(1f).height(56.dp),
            ) {
                Icon(if (hidden) NorthstarIcons.Visible else NorthstarIcons.Hidden, null, Modifier.size(20.dp))
                Text(if (hidden) "  Show riders" else "  Hide riders", fontSize = 15.sp)
            }
            Button(
                onClick = { GroupHub.quickOpen.value = false }, shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF263238), contentColor = Color.White),
                modifier = Modifier.weight(1f).height(56.dp),
            ) { Icon(NorthstarIcons.Close, null, Modifier.size(20.dp)); Text("  Close", fontSize = 15.sp) }
        }
    }
}
