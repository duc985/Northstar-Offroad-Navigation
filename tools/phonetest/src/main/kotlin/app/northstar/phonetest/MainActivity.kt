package app.northstar.phonetest

import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.phone.PhoneBanner
import kotlinx.coroutines.delay

private val NIGHT = Color(0xFF0C1A1F)
private val TILE = Color(0xFF16282F)
private val RAISED = Color(0xFF24404A)
private val INK = Color(0xFFEAF2F4)
private val SOFT = Color(0xFFA9BEC5)
private val ICE = Color(0xFF8EC9FF)
private val GREEN = Color(0xFF6FDC8C)
private val YELLOW = Color(0xFFFFD54A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Always dark, also on a device in light mode
        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT).let { enableEdgeToEdge(it, it) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { PhoneTheme { Screen() } }
    }

    override fun onStart() { super.onStart(); Phone.inFront = true; PhoneService.hide(this) }
    override fun onStop() { Phone.inFront = false; super.onStop() }
}

@Composable
internal fun PhoneTheme(content: @Composable () -> Unit) =
    MaterialTheme(darkColorScheme(primary = ICE, onPrimary = NIGHT, background = NIGHT, surface = NIGHT, onSurface = INK, onBackground = INK, secondaryContainer = RAISED, onSecondaryContainer = INK)) {
        Surface(Modifier.fillMaxSize(), content = content)
    }

@Composable
internal fun Screen() {
    val context = LocalContext.current
    var then by remember { mutableStateOf<(() -> Unit)?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Phone.allowed(context)) then?.invoke()
        else Phone.message = "Without this permission the app cannot reach the iPhone. Allow it in Android's settings for this app."
        then = null
    }
    val withPermission: (() -> Unit) -> Unit = { go -> if (Phone.allowed(context)) go() else { then = go; ask.launch(Phone.permissions) } }
    // After an update or a crash: go on where it was
    LaunchedEffect(Unit) { if (Phone.wanted && !Phone.running && Phone.allowed(context)) Phone.begin() }

    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 720.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column {
                    Text("Northstar Phone Test", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("Do the messages of your iPhone reach this tablet?  ·  ${BuildConfig.VERSION_NAME}", color = SOFT)
                }
                if (Phone.running) StateTile() else ConnectTile(withPermission)
                BannerTile(withPermission)
                QuestionsTile()
                ReportTile(context)
            }
        }
        Phone.banner?.let { Banner(it, Modifier.align(Alignment.TopCenter)) }
    }
}

/** As it is meant to look on the map: who, and a short preview. */
@Composable
internal fun Banner(b: PhoneBanner.Shown, modifier: Modifier = Modifier) {
    val n = b.note
    Row(
        modifier.padding(12.dp).widthIn(max = 640.dp).fillMaxWidth().shadow(12.dp, RoundedCornerShape(18.dp)).background(RAISED, RoundedCornerShape(18.dp))
            .border(2.dp, if (n.call) GREEN else ICE, RoundedCornerShape(18.dp)).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp).background(if (n.call) GREEN else ICE, CircleShape), Alignment.Center) {
            Icon(painterResource(if (n.call) R.drawable.ic_call else R.drawable.ic_message), null, Modifier.size(32.dp), NIGHT)
        }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(Phone.titleOf(n), Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (b.more > 0) Text("+${b.more}", color = ICE, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Text(Phone.textOf(n), fontSize = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (n.appName.isNotEmpty() && n.title.isNotEmpty()) Text(n.appName, color = SOFT, fontSize = 15.sp, maxLines = 1)
        }
    }
}

@Composable
private fun ConnectTile(withPermission: (() -> Unit) -> Unit) = Tile("Connect the iPhone") {
    // Read again after each change of the permission or the pairing
    if (Phone.paired) {
        Big("Connect again") { withPermission { Phone.begin() } }
        Text("This iPhone is paired already. To start from the beginning, remove it in Android's Bluetooth settings, and the tablet on the iPhone.", color = SOFT, fontSize = 14.sp)
    }
    Text("The first time, in this order. If one does not work, try the next:")
    for ((i, w) in Way.entries.withIndex()) Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).selectable(Phone.way == w, role = Role.RadioButton) { Phone.choose(w) },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(Phone.way == w, null)
        Text("${i + 1}.  ${w.text}", fontWeight = if (Phone.way == w) FontWeight.Bold else null)
    }
    if (Phone.way == Way.SEARCH) {
        Text("On the iPhone, open Settings > Bluetooth and leave that page open. Then search here.")
        Big(if (Phone.searching) "Searching …" else "Search for the iPhone", enabled = !Phone.searching && !Phone.isPairing) { withPermission { Phone.search() } }
        for (d in Phone.found) Big("Connect  ${name(d)}", primary = false, enabled = !Phone.isPairing) { Phone.pick(d) }
    } else {
        Text("Start here. Then open Settings > Bluetooth on the iPhone and tap the name of this tablet. If it is not in the list, connect with the free iPhone app nRF Connect once.")
        Big("Let the iPhone find this tablet") { withPermission { Phone.begin() } }
    }
    Phone.message?.let { Text(it, color = YELLOW, fontWeight = FontWeight.Bold) }
}

@android.annotation.SuppressLint("MissingPermission") // found only with the permission
private fun name(d: android.bluetooth.BluetoothDevice) = d.name ?: "phone without a name"

@Composable
private fun StateTile() = Tile(null) {
    val s = Phone.state
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(16.dp).background(if (s.good) GREEN else YELLOW, CircleShape))
        Text(s.text, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        TextButton({ Phone.end() }, Modifier.heightIn(min = 56.dp)) { Text("Stop") }
    }
    when (s) {
        LinkState.REFUSED -> Text("On the iPhone: Settings > Bluetooth, tap the ⓘ next to this tablet and switch on \"Share System Notifications\". This app keeps trying.", color = YELLOW)
        LinkState.WAITING -> if (!Phone.paired) Text("On the iPhone: Settings > Bluetooth, tap the name of this tablet and confirm.", color = YELLOW)
        else if (!Phone.everListened) Text("Paired, but not connected yet. If nothing happens within 2 minutes: tap Stop, remove the pairing on both devices and try the next way.", color = YELLOW)
        LinkState.LISTENING -> if (Phone.messages + Phone.calls == 0) Text("Now have someone send you a message. Lock the iPhone: an app that is open shows no notification.", color = SOFT)
        else -> Unit
    }
    val seconds by produceState(Phone.listenedSeconds, s) { while (true) { value = Phone.listenedSeconds; delay(1_000) } }
    // Two rows where four words would not fit
    BoxWithConstraints(Modifier.fillMaxWidth().background(NIGHT, RoundedCornerShape(12.dp)).padding(vertical = 14.dp)) {
        val figures = listOf("Messages" to "${Phone.messages}", "Calls" to "${Phone.calls}", "Listening" to clock(seconds), "Lost" to "${Phone.losses}")
        val columns = if (maxWidth < 400.dp * LocalDensity.current.fontScale) 2 else 4
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (row in figures.chunked(columns)) Row { for ((what, value) in row) Figure(what, value) }
        }
    }
    if (Phone.returns.isNotEmpty()) Text("Back by itself after ${Phone.returns.takeLast(5).joinToString { clock(it) }}", color = SOFT)
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Figure(what: String, value: String) =
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(what, color = SOFT, fontSize = 14.sp, maxLines = 1)
    }

@Composable
private fun BannerTile(withPermission: (() -> Unit) -> Unit) = Tile("Banner") {
    Toggle("Hide the text", "Shows only who wrote.", Phone.hideText) { Phone.hideText(it) }
    Toggle("In front of other apps", "So you can test it while Northstar is open. Without a sound.", Phone.overOthers) { Phone.overOthers(it) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Big("Demo message", Modifier.weight(1f), primary = false) { Phone.demo(call = false) }
        Big("Demo call", Modifier.weight(1f), primary = false) { Phone.demo(call = true) }
    }
    if (Phone.overOthers) Big("Demo in 10 seconds: now switch to Northstar", primary = false) { withPermission { Phone.demo(call = false, afterMs = 10_000) } }
}

@Composable
private fun QuestionsTile() = Tile("What did you see?") {
    for ((i, q) in Phone.QUESTIONS.withIndex()) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(q)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((text, value) in listOf("Yes" to true, "No" to false)) Choice(text, Phone.answers[q] == value, Modifier.weight(1f)) {
                Phone.answer(i, if (Phone.answers[q] == value) null else value)
            }
        }
    }
}

@Composable
private fun ReportTile(context: Context) = Tile("Report") {
    OutlinedTextField(Phone.notes, { Phone.note(it) }, Modifier.fillMaxWidth(), label = { Text("Anything you noticed") }, minLines = 2)
    Big("Send report") { Report.share(context, Phone.summary()) }
    Text(
        "The report holds your answers and notes, how often and how long the iPhone was connected, which apps sent something (their names, not the contents) and your tablet model. " +
            "No senders, no texts, no numbers. You choose who gets it; the app itself has no internet access.", color = SOFT, fontSize = 14.sp,
    )
    TextButton({ Phone.clear() }) { Text("Delete the log and the answers") }
}

private fun clock(s: Long) = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)

@Composable
private fun Tile(title: String?, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().background(TILE, RoundedCornerShape(16.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (title != null) Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        content()
    }

@Composable
private fun Toggle(title: String, detail: String, on: Boolean, change: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = change).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title); Text(detail, color = SOFT, fontSize = 14.sp) }
        Switch(on, null, Modifier.padding(start = 12.dp))
    }

@Composable
private fun Big(text: String, modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true, primary: Boolean = true, onClick: () -> Unit) =
    Button(
        onClick, modifier.heightIn(min = 60.dp), enabled, RoundedCornerShape(12.dp),
        if (primary) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
    ) { Text(text, fontSize = 17.sp, textAlign = TextAlign.Center) }

@Composable
private fun Choice(text: String, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) =
    Button(
        onClick, modifier.heightIn(min = 60.dp), shape = RoundedCornerShape(12.dp),
        colors = if (chosen) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
    ) { Text(text, textAlign = TextAlign.Center) }
