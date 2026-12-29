package app.northstar.remote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import app.northstar.core.units
import app.northstar.ui.Button
import app.northstar.ui.FilledTonalButton
import app.northstar.ui.Hint
import androidx.compose.ui.unit.dp

/**
 * What the remote sends, newest on top. "Test the buttons": they only appear here meanwhile – otherwise a push of the
 * joystick moves the frame, and with it the page away from these lines.
 */
@Composable
internal fun KeyMonitor(lines: List<Pair<Long, String>>) {
    val testing by RemoteModule.testing.collectAsState()
    val view = remember { BringIntoViewRequester() }
    DisposableEffect(Unit) { onDispose { RemoteModule.test(false) } }
    LaunchedEffect(testing, lines) { if (testing) { withFrameNanos { }; view.bringIntoView() } }
    Hint("Every input of the remote appears here while this page is open (newest on top). “not used” = a button without a function – assign one on this page.")
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(view), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (testing) Button(onClick = { RemoteModule.test(false) }) { Text("Stop the test") }
        else FilledTonalButton(onClick = { RemoteModule.test(true) }) { Text("Test the buttons") }
        if (testing) Hint("The buttons only appear here now. Ends 15 s after the last one.")
        if (lines.isEmpty()) Text("Nothing received yet.", style = MaterialTheme.typography.bodyMedium)
        for ((time, l) in lines.take(16)) Text("${units.clock(time, seconds = true)}  $l", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }
}
