package app.northstar.screen

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.northstar.location.NavService
import app.northstar.ui.Button
import app.northstar.ui.OutlinedButton

/**
 * What "Exit" does: it asks first, by touch and with the handlebar remote – one wrong tap with a glove beside "Settings"
 * must not end the navigation while riding.
 */
@Composable
internal fun rememberExit(): () -> Unit {
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    val exit = {
        NavService.stop(context)
        (context as? Activity)?.finishAndRemoveTask()
        Unit
    }
    if (asking) ToolDialog("Exit Northstar?", { asking = false }, maxWidth = 460.dp) {
        ToolHint("Navigation and GPS stop.")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ asking = false }, Modifier.weight(1f).heightIn(min = 56.dp)) { Text("Cancel") }
            Button({ asking = false; exit() }, Modifier.weight(1f).heightIn(min = 56.dp)) { Text("Exit") }
        }
    }
    return { asking = true }
}
