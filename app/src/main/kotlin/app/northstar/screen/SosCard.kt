package app.northstar.screen

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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
import app.northstar.core.EmergencyMessage
import app.northstar.core.PositionTrust
import app.northstar.core.units
import app.northstar.location.LocationHub
import app.northstar.settings.Settings
import app.northstar.ui.Button
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.delay

/**
 * Emergency card: the own position huge and readable – decimal degrees, degrees/minutes/seconds and Plus Code – to
 * guide a rescue service. Works offline. Without a current GPS fix it shows the last fix or the last known map
 * position, marked as such. "Share position" sends it as text ([EmergencyMessage]) with any app; a tap anywhere else
 * closes the card.
 */
@Composable
internal fun SosCard(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val nav by LocationHub.state.collectAsState()
    val last = remember { Settings(context).lastPosition() }
    val gpsNow by produceState(gpsDelivers()) { while (true) { value = gpsDelivers(); delay(1000) } }
    val fix = nav?.fix?.takeIf { !it.simulated }
    val lat = fix?.lat ?: last?.first
    val lon = fix?.lon ?: last?.second
    val trust = when {
        fix == null -> PositionTrust.MAP_ONLY
        gpsNow -> PositionTrust.CURRENT
        else -> PositionTrust.LAST_FIX
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onDismiss).safeDrawingPadding().padding(20.dp)) {
            val wide = maxWidth >= 600.dp
            val scale = if (wide) 1f else 0.75f // a Plus Code must not break on a phone held upright
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                ) {
                    Text("EMERGENCY · MY POSITION", color = Color(0xFFFF5252), fontSize = (26 * scale).sp, fontWeight = FontWeight.Bold)
                    if (lat == null || lon == null) {
                        Text("No position yet – waiting for GPS", color = Color.White, fontSize = 32.sp, textAlign = TextAlign.Center)
                    } else {
                        // On top: a warning about an old position must not hide below the edge of a small screen
                        val info = if (fix != null) listOfNotNull(
                            "NO GPS NOW – last fix".takeIf { trust == PositionTrust.LAST_FIX },
                            "GPS " + units.clock(fix.timeMillis, seconds = true),
                            fix.accuracyM?.let { "±${units.heightText(it)}" },
                            nav?.altitudeM?.let { "${units.heightText(it)} altitude" },
                        ).joinToString(" · ") else "NO GPS FIX – last known map position"
                        Text(
                            info, color = if (trust == PositionTrust.CURRENT) Color.LightGray else Color(0xFFFFB300),
                            fontSize = (22 * scale).sp, textAlign = TextAlign.Center,
                        )
                        Big(Coordinates.decimal(lat, lon), 52 * scale)
                        Small("Decimal degrees (WGS84)")
                        Big(Coordinates.dms(lat, lon), 40 * scale)
                        Small("Degrees, minutes, seconds")
                        Big(Coordinates.plusCode(lat, lon), 52 * scale)
                        Small("Plus Code (Google Maps, ~14 m)")
                    }
                }
                // Below the scrolling part: always in view, also on a phone in landscape
                val share: @Composable () -> Unit = {
                    if (lat != null && lon != null) ShareButton {
                        shareText(context, EmergencyMessage.text(lat, lon, trust, fix?.timeMillis, fix?.accuracyM), "Share position")
                    }
                }
                if (wide) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    share()
                    Column(Modifier.weight(1f, fill = false)) { Numbers() }
                } else {
                    Numbers()
                    share()
                }
            }
        }
    }
}

@Composable
private fun Numbers() {
    Text(EmergencyMessage.NUMBERS, color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center)
    Small("Tap to close")
}

@Composable
private fun ShareButton(onClick: () -> Unit) = Button(
    onClick = onClick,
    modifier = Modifier.heightIn(min = 72.dp),
    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828), contentColor = Color.White),
) {
    Icon(NorthstarIcons.Share, null, Modifier.size(32.dp))
    Spacer(Modifier.width(12.dp))
    Text("Share position", fontSize = 24.sp, fontWeight = FontWeight.Bold)
}

/** The GPS delivered within the last seconds (else the newest fix is an old one). */
private fun gpsDelivers() = SystemClock.elapsedRealtime() - LocationHub.publishedAtMs < GPS_TIMEOUT_MS

/** Android's share menu with [text]: messages, messengers, Bluetooth, devices nearby … */
internal fun shareText(context: Context, text: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, title)) }
        .onFailure { Toast.makeText(context, "No app to share with", Toast.LENGTH_LONG).show() }
}

@Composable
private fun Big(text: String, size: Float) =
    Text(text, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = (size * 1.1f).sp)

@Composable
private fun Small(text: String) = Text(text, color = Color.Gray, fontSize = 18.sp, textAlign = TextAlign.Center)
