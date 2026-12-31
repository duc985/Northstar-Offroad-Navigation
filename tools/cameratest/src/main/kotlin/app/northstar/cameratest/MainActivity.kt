package app.northstar.cameratest

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.northstar.core.camera.Step

private val GREEN = Color(0xFF6FDC8C)
private val RED = Color(0xFFFF6B5E)
private val YELLOW = Color(0xFFFFD54A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Report.init(applicationContext)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(darkColorScheme(primary = Color(0xFF8EC9FF))) {
                Surface(Modifier.fillMaxSize()) { Screen() }
            }
        }
    }
}

@Composable
private fun Screen() {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Cameras.allowed(context)) Cameras.scan(context) else Cameras.message = "Without this permission the app cannot find a camera. Allow it in Android's settings for this app."
    }
    Column(
        Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp).widthIn(max = 700.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Northstar Camera Test", style = MaterialTheme.typography.headlineSmall)
        Text("Tests whether Northstar can control your Insta360 X5 or Ace Pro 2. Close the Insta360 app first, switch the camera on, insert a memory card and select video mode.")

        for (c in Cameras.cameras) CameraCard(c)

        Big(if (Cameras.scanning) "Searching …" else "Search for cameras", enabled = !Cameras.scanning) {
            if (Cameras.allowed(context)) Cameras.scan(context) else ask.launch(Cameras.permissions)
        }
        Cameras.message?.let { Text(it, color = YELLOW) }
        val list = Cameras.found.filter { Cameras.showAll || Cameras.looksLikeInsta360(it.name) }.sortedByDescending { it.rssi }
        for (f in list) OutlinedButton({ Cameras.connect(context, f) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Connect  ${f.name}") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton({ Cameras.showAll = !Cameras.showAll }) { Text(if (Cameras.showAll) "Show cameras only" else "Camera missing? Show all devices") }
            if (BuildConfig.DEBUG) TextButton({ Cameras.demo(context) }) { Text("Demo camera") }
        }

        WakeSection()

        Text("Report", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            Cameras.notes, { Cameras.notes = it }, Modifier.fillMaxWidth(),
            label = { Text("Camera firmware version, and anything you noticed") }, minLines = 2,
        )
        Big("Send report") {
            Report.share(context, buildString {
                appendLine("Northstar Camera Test ${BuildConfig.VERSION_NAME}, Android ${android.os.Build.VERSION.RELEASE}, ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
                appendLine("Notes: ${Cameras.notes.ifBlank { "–" }}")
                appendLine("This device can send the wake signal: ${Waker.ability(context)}")
                for (s in Cameras.finished) append(s)
                for (c in Cameras.cameras) append(c.summary())
            })
        }
        Text("The report holds the test results, your notes, the name of the camera (with part of its serial number), your phone model, names of recorded files and the Bluetooth messages. No pictures, no location. You choose who gets it; the app itself has no internet access.", style = MaterialTheme.typography.bodySmall)
        TextButton({ Report.clear(); KnownCameras.clear(context); Cameras.finished.clear() }) { Text("Delete the log and remembered cameras") }
    }
}

/** For a camera that was connected before: connect (after waking it if needed), record 10 seconds, stop and let it go. */
@Composable
private fun WakeSection() {
    val context = LocalContext.current
    var before by remember { mutableStateOf(BEFORE[0]) }
    var go by remember { mutableStateOf<Known?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val k = go
        if (k != null && Cameras.allowed(context)) Cameras.wake(context, k, before)
        else Cameras.message = "Without this permission the app cannot wake a camera."
    }
    // Read again whenever a camera comes, goes or changes
    val phases = Cameras.cameras.map { it.name to it.phase }
    val known = remember(phases, Cameras.finished.size) { KnownCameras.all(context) } +
        if (BuildConfig.DEBUG) listOf(Known("Demo camera", Camera.DEMO, 0)) else emptyList()
    Text("Record and release", style = MaterialTheme.typography.titleLarge)
    if (known.isEmpty()) { Text("Connect the camera once first. After that it can be started from here, even asleep."); return }
    Text("Switch on \"Bluetooth Wakeup\" in the camera's settings. Disconnect the camera above. The button then connects, wakes the camera if it sleeps, records 10 seconds and lets it go again. The time is measured.")
    Text("What is the camera doing now?")
    for (row in BEFORE.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (v in row) Button(
            { before = v }, Modifier.weight(1f).heightIn(min = 56.dp),
            colors = if (before == v) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
        ) { Text(v) }
    }
    for (k in known) {
        val working = Cameras.cameras.any { it.name == k.name && (it.phase == Phase.WAKING || it.phase == Phase.CONNECTING || it.phase == Phase.READY || it.phase == Phase.SILENT) }
        Big(if (working) "${k.name}: disconnect it first" else "Record with  ${k.name}", enabled = !working) {
            if (Cameras.allowed(context)) Cameras.wake(context, k, before) else { go = k; ask.launch(Cameras.permissions) }
        }
    }
}

private val BEFORE = listOf("It is on", "It fell asleep by itself", "I switched it off", "The Insta360 app is using it")

@Composable
private fun CameraCard(c: Camera) {
    val recording = c.state.status?.recording == true
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton({ Cameras.remove(c) }) { Text(if (c.phase == Phase.FAILED || c.phase == Phase.RELEASED) "Remove" else "Disconnect") }
            }
            Text(c.phase.text + (c.problem?.let { ": $it" } ?: ""), color = when (c.phase) { Phase.READY, Phase.RELEASED -> GREEN; Phase.CONNECTING, Phase.WAKING -> YELLOW; else -> RED })
            if (c.phase == Phase.READY) Text(
                when { c.state.status == null -> "Status unknown"; recording -> "● RECORDING  ${c.state.status?.seconds} s"; else -> "Idle" } +
                    "   ·   Battery ${c.state.battery?.let { "$it %" } ?: "--"}",
                color = if (recording) RED else Color.Unspecified, fontWeight = FontWeight.Bold,
            )
            c.state.prompt?.let { Text(it, color = YELLOW, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            if (c.phase == Phase.READY || c.phase == Phase.SILENT) {
                val free = c.busy == null
                if (c.busy == "Test") Big("Cancel test") { c.cancel() } else Big("Run the test (about 1 minute)", enabled = free) { c.test() }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Big("Start", Modifier.weight(1f), free) { c.start() }
                    Big("Stop", Modifier.weight(1f), free) { c.stop() }
                }
                if (c.phase == Phase.SILENT) OutlinedButton({ c.askPermission() }, enabled = free) { Text("Ask the camera for permission again") }
            }
            c.last?.let { StepLine(it) }
            for (s in c.steps) StepLine(s)
            if (c.steps.any { it.name == "Start" } && c.busy == null) {
                Text("Look at the camera: is there a new video of about 10 seconds?")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((text, value) in listOf("Yes" to true, "No" to false)) Button(
                        { c.reallyRecorded = value }, Modifier.weight(1f).heightIn(min = 56.dp),
                        colors = if (c.reallyRecorded == value) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
                    ) { Text(text) }
                }
            }
        }
    }
}

@Composable
private fun StepLine(s: Step) = Text((if (s.ok) "✓ " else "✗ ") + s.name + ": " + s.detail, color = if (s.ok) GREEN else RED)

@Composable
private fun Big(text: String, modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, modifier.heightIn(min = 56.dp), enabled) { Text(text) }
