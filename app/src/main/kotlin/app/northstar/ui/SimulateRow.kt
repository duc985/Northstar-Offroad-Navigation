package app.northstar.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** In the track's ⓘ, test builds only: far from "Start", and it says what it does – on the road it was taken for "Start" before. */
@Composable
internal fun SimulateRow(onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 60.dp), shape = RoundedCornerShape(16.dp)) {
        Icon(NorthstarIcons.Play, null)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text("Simulate ride (test)", style = MaterialTheme.typography.titleSmall)
            Text("Moves the arrow along this track instead of your real GPS position", style = MaterialTheme.typography.bodySmall)
        }
    }
}
