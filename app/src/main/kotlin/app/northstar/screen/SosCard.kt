package app.northstar.screen

import app.northstar.core.units
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.northstar.core.Coordinates
import app.northstar.location.LocationHub
import app.northstar.settings.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Emergency card: the own position huge and readable – decimal degrees, degrees/minutes/seconds and Plus Code – to
 * guide a rescue service. Works offline. Without a current GPS fix it shows the last known map position, marked as such.
 * A tap anywhere closes it.
 */
@Composable
internal fun SosCard(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val nav by LocationHub.state.collectAsState()
    val last = remember { Settings(context).lastPosition() }
    val fix = nav?.fix?.takeIf { !it.simulated }
    val lat = fix?.lat ?: last?.first
    val lon = fix?.lon ?: last?.second
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onDismiss).safeDrawingPadding().padding(24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            Text("EMERGENCY · MY POSITION", color = Color(0xFFFF5252), fontSize = 26.sp, fontWeight = FontWeight.Bold)
            if (lat == null || lon == null) {
                Text("No position yet – waiting for GPS", color = Color.White, fontSize = 32.sp, textAlign = TextAlign.Center)
            } else {
                Big(Coordinates.decimal(lat, lon), 52)
                Small("Decimal degrees (WGS84)")
                Big(Coordinates.dms(lat, lon), 40)
                Small("Degrees, minutes, seconds")
                Big(Coordinates.plusCode(lat, lon), 52)
                Small("Plus Code (Google Maps, ~14 m)")
                val info = if (fix != null) listOfNotNull(
                    fix.accuracyM?.let { "±${units.heightText(it)}" },
                    fix.altitudeM?.let { "${units.heightText(it)} altitude" },
                    "GPS " + SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(fix.timeMillis)),
                ).joinToString(" · ") else "NO GPS FIX – last known map position"
                Text(info, color = if (fix != null) Color.LightGray else Color(0xFFFFB300), fontSize = 22.sp, textAlign = TextAlign.Center)
            }
            Small("Emergency number: 112 · tap to close")
        }
    }
}

@Composable
private fun Big(text: String, size: Int) =
    Text(text, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = (size * 1.1f).sp)

@Composable
private fun Small(text: String) = Text(text, color = Color.Gray, fontSize = 18.sp, textAlign = TextAlign.Center)
