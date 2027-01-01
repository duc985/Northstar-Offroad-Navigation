package app.northstar.goprotest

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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.camera.Step

private val NIGHT = Color(0xFF0C1A1F)
private val TILE = Color(0xFF16282F)
private val RAISED = Color(0xFF24404A)
private val INK = Color(0xFFEAF2F4)
private val SOFT = Color(0xFFA9BEC5)
private val ICE = Color(0xFF8EC9FF)
private val GREEN = Color(0xFF6FDC8C)
private val RED = Color(0xFFFF7A6E)
private val YELLOW = Color(0xFFFFD54A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Report.init(applicationContext)
        // Always dark, also on a device in light mode
        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT).let { enableEdgeToEdge(it, it) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(darkColorScheme(primary = ICE, onPrimary = NIGHT, background = NIGHT, surface = NIGHT, onSurface = INK, onBackground = INK, secondaryContainer = RAISED, onSecondaryContainer = INK)) {
                Surface(Modifier.fillMaxSize()) { Screen() }
            }
        }
    }
}

@Composable
private fun Screen() {
    val context = LocalContext.current
    var then by remember { mutableStateOf<(() -> Unit)?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Cameras.allowed(context)) then?.invoke()
        else Cameras.message = "Without this permission the app cannot find a camera. Allow it in Android's settings for this app."
        then = null
    }
    val withPermission: (() -> Unit) -> Unit = { go -> if (Cameras.allowed(context)) go() else { then = go; ask.launch(Cameras.permissions) } }

    Column(Modifier.fillMaxWidth().safeDrawingPadding().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 720.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column {
                Text("Northstar GoPro Test", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text("Can Northstar start and stop your GoPro?  ·  ${BuildConfig.VERSION_NAME}", color = SOFT)
            }
            val c = Cameras.camera
            if (c == null) Search(withPermission) else CameraTile(c)
            RecordOnce(withPermission)
            ReportTile(context)
        }
    }
}

@Composable
private fun Search(withPermission: (() -> Unit) -> Unit) = Tile("Connect the GoPro") {
    val context = LocalContext.current
    Text("1.  Close the GoPro Quik app on all phones.")
    Text("2.  The first time only: on the camera, swipe down, then sideways to Pair Device, and leave that page open.")
    Text("3.  Search here and tap your camera. Confirm if Android asks to pair.")
    Big(if (Cameras.scanning) "Searching …" else "Search for GoPro", enabled = !Cameras.scanning) { withPermission { Cameras.scan(context) } }
    Cameras.message?.let { Text(it, color = YELLOW) }
    for (f in Cameras.choice) Big("Connect  ${f.name}", primary = false) { Cameras.connect(context, f) }
    if (BuildConfig.DEBUG) TextButton({ Cameras.connect(context, Cameras.demo) }) { Text("Demo GoPro") }
}

@Composable
private fun CameraTile(c: Camera) = Tile(null) {
    val recording = c.state.recording == true && c.phase == Phase.READY
    val free = c.busy == null
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(c.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                c.phase.text + (c.problem?.let { ": $it" } ?: ""),
                color = when (c.phase) { Phase.READY, Phase.RELEASED -> GREEN; Phase.FAILED -> RED; else -> YELLOW },
            )
            c.state.info?.let { Text("${it.model}, firmware ${it.firmware}", color = SOFT, fontSize = 14.sp) }
        }
        TextButton({ Cameras.remove() }, Modifier.heightIn(min = 56.dp)) { Text(if (c.phase.open) "Disconnect" else "Close") }
    }
    if (c.phase == Phase.READY) {
        Row(
            Modifier.fillMaxWidth().background(NIGHT, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(16.dp).background(if (recording) RED else SOFT, CircleShape))
            Text(
                when (c.state.recording) { null -> "Status unknown"; true -> "Recording  ${clock(c.state.seconds ?: 0)}"; false -> "Not recording" },
                Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold,
            )
            Text("Battery ${c.state.battery?.let { "$it %" } ?: "--"}", color = SOFT)
        }
        for (w in c.state.warnings) Text(w.replaceFirstChar { it.uppercase() }, color = YELLOW, fontWeight = FontWeight.Bold)
        c.state.prompt?.let {
            Text(
                it, Modifier.fillMaxWidth().border(2.dp, YELLOW, RoundedCornerShape(12.dp)).padding(16.dp),
                color = YELLOW, fontSize = 20.sp, fontWeight = FontWeight.Bold,
            )
        }
        when (c.busy) {
            "Test", "Recording" -> Big("Cancel", primary = false) { c.cancel() }
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Big("Start", Modifier.weight(1f), free && !recording) { c.start() }
                    Big("Stop", Modifier.weight(1f), free) { c.stop() }
                }
                Big("Run the full test (about 1 minute)", enabled = free) { c.test() }
            }
        }
    }
    c.last?.let { StepLine(it) }
    for (s in c.steps) StepLine(s)
    if (c.busy == null && (c.steps.any { it.name == "Start" })) {
        Text("Look at the camera: is there a new video of about 10 seconds?", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((text, value) in listOf("Yes" to true, "No" to false)) Choice(text, c.reallyRecorded == value, Modifier.weight(1f)) { c.reallyRecorded = value }
        }
    }
    if (c.phase == Phase.READY && c.busy != "Test" && c.busy != "Recording") {
        Row(
            Modifier.fillMaxWidth().toggleable(c.keepAwake, role = Role.Switch) { c.keepAwake(it) }.heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Keep the camera awake")
                if (c.state.keepAliveOk == false) Text("This camera refuses the signal. It may still stay awake while connected: leave it alone for 10 minutes to find out.", color = YELLOW, fontSize = 14.sp)
                else Text("Sends a signal every 3 seconds. Switch it off to find out when the camera falls asleep without it.", color = SOFT, fontSize = 14.sp)
            }
            Switch(c.keepAwake, null, Modifier.padding(start = 12.dp))
        }
        Big("Put the camera to sleep", primary = false, enabled = free && !recording) { c.sleep() }
    }
}

/** For a camera that is paired already: connect (which wakes it), record 10 seconds, stop and let it go. */
@Composable
private fun RecordOnce(withPermission: (() -> Unit) -> Unit) {
    val context = LocalContext.current
    var before by rememberSaveable { mutableStateOf(BEFORE[0]) }
    // Read again whenever the camera changes
    val phase = Cameras.camera?.phase
    val known = remember(phase, Cameras.finished.size) { Cameras.known(context) }
    Tile("Wake and record") {
        if (known.isEmpty()) { Text("Connect the camera once first. After that it can be started from here, even asleep.", color = SOFT); return@Tile }
        Text("Connects, wakes the camera if it sleeps, records 10 seconds and lets it go. The time is measured.", color = SOFT)
        Text("What is the camera doing now?")
        for (row in BEFORE.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (v in row) Choice(v, before == v, Modifier.weight(1f)) { before = v }
        }
        val open = phase?.open == true
        for (f in known) Big(if (open) "Disconnect the camera first" else "Record with  ${f.name}", enabled = !open) { withPermission { Cameras.recordOnce(context, f, before) } }
        if (Cameras.camera == null) Cameras.message?.let { Text(it, color = YELLOW) }
    }
}

private val BEFORE = listOf("It is on", "It fell asleep by itself", "This app put it to sleep", "I switched it off", "The Quik app is using it")

@Composable
private fun ReportTile(context: Context) = Tile("Report") {
    OutlinedTextField(Cameras.notes, { Cameras.notes = it }, Modifier.fillMaxWidth(), label = { Text("Anything you noticed") }, minLines = 2)
    Big("Send report") {
        Report.share(context, buildString {
            appendLine("Northstar GoPro Test ${BuildConfig.VERSION_NAME}, Android ${android.os.Build.VERSION.RELEASE}, ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            appendLine("Notes: ${Cameras.notes.ifBlank { "–" }}")
            for (s in Cameras.finished) append(s)
            Cameras.camera?.let { append(it.summary()) }
        })
    }
    Text(
        "The report holds the test results, your notes, the camera's name (it may contain the last digits of the serial number), model and firmware, your phone model and the Bluetooth messages. No pictures, no location. " +
            "You choose who gets it; the app itself has no internet access.", color = SOFT, fontSize = 14.sp,
    )
    TextButton({ Report.clear(); KnownCameras.clear(context); Cameras.finished.clear() }, enabled = Cameras.camera == null) { Text("Delete the log and earlier results") }
}

private fun clock(s: Long) = "%d:%02d".format(s / 60, s % 60)

@Composable
private fun Tile(title: String?, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().background(TILE, RoundedCornerShape(16.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (title != null) Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        content()
    }

@Composable
private fun StepLine(s: Step) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(if (s.ok) "✓" else "✗", color = if (s.ok) GREEN else RED, fontWeight = FontWeight.Bold)
    Column {
        Text(s.name, fontWeight = FontWeight.Bold)
        Text(s.detail, color = if (s.ok) SOFT else RED, fontSize = 14.sp)
    }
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
