package app.northstar.group

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import app.northstar.ui.Button
import app.northstar.ui.RaisedChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import app.northstar.ui.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.northstar.core.mesh.GroupMember
import app.northstar.core.mesh.GroupMembers
import app.northstar.core.mesh.MeshProtocol
import app.northstar.core.mesh.RiderView
import app.northstar.core.mesh.RiderViews
import app.northstar.core.units
import app.northstar.module.ModuleHost
import app.northstar.ui.Card
import app.northstar.ui.Divider
import app.northstar.ui.Hint
import app.northstar.ui.SectionTitle
import app.northstar.ui.ToggleRow
import kotlinx.coroutines.delay

/** Module page: own node, quick messages, settings, the riders heard (save as member with name and color). */
@Composable
internal fun GroupPage(host: ModuleHost) {
    val context = host.context
    var permitted by remember { mutableStateOf(MeshLink.hasPermission(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permitted = MeshLink.hasPermission(context)
        if (permitted) GroupHub.connect(context)
    }
    LaunchedEffect(Unit) {
        // Once per run: the page is part of Settings, which the rider opens for other things too
        if (!permitted && MeshLink.permissions.isNotEmpty() && !GroupHub.permissionAsked) {
            GroupHub.permissionAsked = true
            ask.launch(MeshLink.permissions)
        }
        while (true) { delay(1000); permitted = MeshLink.hasPermission(context) }
    }
    val link by MeshLink.state.collectAsState()
    val found by MeshLink.found.collectAsState()
    val scanning by MeshLink.scanning.collectAsState()
    val all by GroupHub.all.collectAsState()
    val members by GroupHub.members.collectAsState()
    val onlyGroup by GroupHub.onlyGroup.collectAsState()
    val hidden by GroupHub.hidden.collectAsState()
    val interval by GroupHub.intervalS.collectAsState()
    val demo by GroupHub.demo.collectAsState()
    var editing by remember { mutableStateOf<RiderView?>(null) }
    var scanFailed by remember { mutableStateOf(false) }

    // Shown inside the scrolling settings page (Settings › LoRa): no scrolling of its own
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Own node
        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Your node", style = MaterialTheme.typography.titleMedium)
                val (text, color) = when {
                    !permitted -> "Northstar may not use Bluetooth yet" to MaterialTheme.colorScheme.error
                    link.status == LinkStatus.CONNECTED -> "Connected · ${link.device}" to GroupGreen
                    link.status == LinkStatus.PAIRING -> "Pairing – enter the PIN shown on the node" to Color(0xFFFFB74D)
                    link.status == LinkStatus.CONNECTING -> "Connecting to ${link.device} …" to MaterialTheme.colorScheme.onSurfaceVariant
                    link.status == LinkStatus.BLUETOOTH_OFF -> "Bluetooth is off" to MaterialTheme.colorScheme.error
                    link.status == LinkStatus.NO_NODE -> "No node chosen yet – search for it" to MaterialTheme.colorScheme.onSurfaceVariant
                    else -> "Waiting for ${GroupHub.nodeName ?: "the node"} …" to MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(text, color = color, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!permitted) {
                        Button(onClick = { ask.launch(MeshLink.permissions) }) { Text("Allow Bluetooth") }
                    } else {
                        Button(onClick = { scanFailed = !MeshLink.scan(context) }, enabled = !scanning) { Text(if (scanning) "Searching …" else "Search for node") }
                        if (GroupHub.nodeMac != null) TextButton(onClick = { GroupHub.forgetOwnNode(context) }) { Text("Forget node") }
                    }
                }
                for (n in found) {
                    Row(
                        Modifier.fillMaxWidth().clickable { GroupHub.chooseNode(context, n) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(n.name, style = MaterialTheme.typography.bodyLarge)
                            Text("${n.mac} · ${n.rssi} dBm", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(if (n.mac == GroupHub.nodeMac) "in use" else "Use", color = MaterialTheme.colorScheme.primary)
                    }
                }
                if (scanFailed && !scanning) Text("The search can't start – is Bluetooth on?", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                if (scanning && found.isEmpty()) Hint("Switch the node on and keep it close. Nodes paired with a phone app may have to be disconnected there first.")
            }
        }

        // The group: create, share as QR code, join, leave
        SectionTitle("Group")
        GroupSetupCard(host)

        // LoRa users nearby: search, then add them to the group with a name
        SectionTitle(if (all.isEmpty()) "LoRa users nearby" else "LoRa users nearby · ${all.size}")
        val searchingUntil by GroupHub.searchingUntil.collectAsState()
        val canSearch = link.status == LinkStatus.CONNECTED || demo
        Card {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        when {
                            searchingUntil > 0 -> "Searching … answers come within a minute"
                            !canSearch -> "Connect your node first"
                            else -> "Asks every LoRa node in range to answer with its position and name"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (searchingUntil > 0) GroupGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(onClick = { GroupHub.searchNearby() }, enabled = canSearch && searchingUntil == 0L) { Text("Search nearby") }
            }
            if (all.isNotEmpty()) {
                all.forEach { v -> Divider(); RiderRow(v) { editing = v } }
            }
        }
        if (all.isEmpty()) Hint("Nobody heard yet. Riders in the same group hear each other – create or join one above. A node also appears here by itself with its first packet.")
        Hint("“Add to group” gives a node a name and a color – stored on this tablet only (part of the settings backup), no account, no server.")

        SectionTitle("Settings")
        Card {
            ToggleRow("Show riders on the map", "Hide them when you ride alone or read a tricky passage", !hidden) { GroupHub.setHidden(!it) }
            Divider()
            ToggleRow("Only group members", "Nodes not saved as members are not shown on the map, their messages don't pop up", onlyGroup) { GroupHub.setOnlyGroup(it) }
            Divider()
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Send my position every", style = MaterialTheme.typography.bodyLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (s in listOf(30, 60, 120, 300)) {
                        RaisedChip(if (s < 60) "$s s" else "${s / 60} min", interval == s) { GroupHub.setInterval(s) }
                    }
                }
                Text(
                    "Sooner after a move of ${units.shortDistance(500.0)}. 868 MHz allows little airtime – 60 s suits a small group.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (host.debugBuild) {
                Divider()
                ToggleRow("Demo riders (test)", "Simulated riders and messages around your position – no radio needed", demo) { GroupHub.setDemo(it) }
            }
        }

        SectionTitle("Quick messages")
        QuickMessages(onMap = false)
        Hint("On the map: the group button in the button bar opens these. A breakdown from another rider stays on the map until you close it.")
    }

    editing?.let { v ->
        MemberDialog(v, members, onDismiss = { editing = null }, onSave = { GroupHub.saveMember(it); editing = null },
            onRemove = { GroupHub.removeMember(v.rider.num); editing = null })
    }
}

@Composable
private fun RiderRow(v: RiderView, onEdit: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(18.dp).background(Color(v.member?.color ?: 0xFFB0BEC5.toInt()), CircleShape).border(2.dp, Color.White, CircleShape))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(v.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val r = v.rider
            Text(
                listOfNotNull(
                    MeshProtocol.nodeId(r.num),
                    v.distanceM?.let { units.shortDistance(it) },
                    v.ageMs?.let { RiderViews.ageText(it) } ?: "no position",
                    r.battery?.let { if (it > 100) "external power" else "battery $it %" },
                    r.status?.text,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onEdit) { Text(if (v.member != null) "Edit" else "Add to group") }
    }
}

/** Save a node as group member, or change name and color. */
@Composable
private fun MemberDialog(v: RiderView, members: List<GroupMember>, onDismiss: () -> Unit, onSave: (GroupMember) -> Unit, onRemove: () -> Unit) {
    var name by remember { mutableStateOf(v.member?.name ?: v.rider.nodeName.ifBlank { v.rider.shortName }) }
    var color by remember { androidx.compose.runtime.mutableIntStateOf(v.member?.color ?: GroupMembers.nextColor(members)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (v.member != null) "Group member" else "Add to group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(MeshProtocol.nodeId(v.rider.num), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(name, { name = it.take(20) }, label = { Text("Name") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in GroupMembers.COLORS) {
                        Box(
                            Modifier.size(36.dp).background(Color(c), CircleShape)
                                .border(if (c == color) 3.dp else 1.dp, if (c == color) Color.White else Color.Black.copy(alpha = 0.3f), CircleShape)
                                .clickable { color = c },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(GroupMember(v.rider.num, name.ifBlank { RiderViews.label(v.rider, null) }, color)) }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (v.member != null) TextButton(onClick = onRemove) { Text("Remove from group") }
                Spacer(Modifier.size(4.dp))
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
