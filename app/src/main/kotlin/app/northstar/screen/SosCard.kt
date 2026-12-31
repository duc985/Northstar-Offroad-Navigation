package app.northstar.screen

import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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
import app.northstar.core.units
import app.northstar.core.nav.LastFix
import app.northstar.location.LastPosition
import app.northstar.ui.Button
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.delay

/**
 * Emergency card: the own position huge and readable – decimal degrees, degrees/minutes/seconds and Plus Code – to
 * guide a rescue service. Works offline. Without a current GPS fix it shows the last position the GPS measured
 * ([LastPosition]), marked as such and with its age; if there is none, it says so. "Share position" sends it as text ([EmergencyMessage]) with any app. Only "Close" (or Back)
 * closes the card: a tap beside a button, by a glove or a drop of rain, must not take the position away while it is read out.
 */
@Composable
internal fun SosCard(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val at by produceState(SosPosition.now()) { while (true) { delay(500); value = SosPosition.now() } }
    val fix = at.fix
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(20.dp)) {
            val wide = maxWidth >= 600.dp
            // A Plus Code must not break on a phone held upright, nor hide below the edge of one held across
            val scale = if (wide && maxHeight >= 440.dp) 1f else 0.75f
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                ) {
                    Text("EMERGENCY · MY POSITION", color = Color(0xFFFF5252), fontSize = (26 * scale).sp, fontWeight = FontWeight.Bold)
                    if (fix == null) {
                        Text("NO POSITION KNOWN", color = Color(0xFFFFB300), fontSize = (40 * scale).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text("GPS has not measured a position yet.", color = Color.White, fontSize = (26 * scale).sp, textAlign = TextAlign.Center)
                        Text(noFixHint(context), color = Color.White, fontSize = (26 * scale).sp, textAlign = TextAlign.Center)
                    } else {
                        // On top: a warning about an old position must not hide below the edge of a small screen
                        if (!at.current) Text(
                            "NO GPS NOW" + (if (wide) " · last" else "\nLast") + " position, ${EmergencyMessage.ageText(at.ageMs)}",
                            color = Color(0xFFFFB300), fontSize = (30 * scale).sp, lineHeight = (36 * scale).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                        )
                        if (fix.settling) Text(
                            if (at.current) "GPS just started – may be far off" else "Measured at the GPS start – may be far off",
                            color = Color(0xFFFFB300), fontSize = (22 * scale).sp, textAlign = TextAlign.Center,
                        )
                        val clock = units.clock(fix.timeMillis, seconds = true)
                        Text(
                            listOfNotNull(
                                if (at.current) "GPS $clock" else "Measured ${EmergencyMessage.day(fix.timeMillis)}, $clock",
                                fix.accuracyM?.let { "±${units.heightText(it)}" },
                                fix.altitudeM?.let { "${units.heightText(it)} altitude" },
                            ).let { if (wide || at.current) it.joinToString(" · ") else it.first() + "\n" + it.drop(1).joinToString(" · ") }.trim(),
                            color = Color.LightGray, fontSize = (22 * scale).sp, textAlign = TextAlign.Center,
                        )
                        Big(Coordinates.decimal(fix.lat, fix.lon), 52 * scale)
                        Small("Decimal degrees (WGS84)")
                        Big(Coordinates.dms(fix.lat, fix.lon), 40 * scale)
                        Small("Degrees, minutes, seconds")
                        Big(Coordinates.plusCode(fix.lat, fix.lon), 52 * scale)
                        Small("Plus Code (Google Maps, ~14 m)")
                    }
                }
                // Below the scrolling part: always in view, also on a phone in landscape
                val share: @Composable () -> Unit = {
                    if (fix != null) ShareButton { shareText(context, SosPosition.now().message() ?: return@ShareButton, "Share position") }
                }
                if (wide) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    share()
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Numbers() }
                    CloseButton(onDismiss)
                } else {
                    Numbers()
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        share()
                        CloseButton(onDismiss, short = fix != null)
                    }
                }
            }
        }
    }
}

@Composable
private fun Numbers() = Text(EmergencyMessage.NUMBERS, color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center)

/** [short]: only the symbol, beside "Share position" on a phone held upright. */
@Composable
private fun CloseButton(onClick: () -> Unit, short: Boolean = false) = Button(
    onClick = onClick,
    modifier = Modifier.heightIn(min = 72.dp),
    colors = ButtonDefaults.buttonColors(containerColor = NorthstarColors.Raised, contentColor = Color.White),
) {
    Icon(NorthstarIcons.Close, "Close".takeIf { short }, Modifier.size(32.dp))
    if (!short) {
        Spacer(Modifier.width(12.dp))
        Text("Close", fontSize = 24.sp, fontWeight = FontWeight.Bold)
    }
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

/** What the card shows at one moment: position, whether it is current, and its age belong together. */
private class SosPosition(val fix: LastFix?, val current: Boolean, val ageMs: Long?) {
    fun message(): String? = fix?.let { EmergencyMessage.text(it, current, ageMs) }

    companion object {
        fun now(): SosPosition {
            val fix = LastPosition.last
            val elapsed = SystemClock.elapsedRealtime()
            return SosPosition(fix, fix?.current(elapsed) == true, fix?.ageMs(System.currentTimeMillis(), elapsed))
        }
    }
}

/** Why there is no position, and what the rider can do. */
private fun noFixHint(context: Context): String {
    val manager = context.getSystemService(LocationManager::class.java)
    return when {
        !locationGranted(context) -> "Northstar may not use the location: allow it in the Android settings."
        manager?.isLocationEnabled == false -> "Location is switched off: switch it on in the Android settings."
        !hasGps(manager) -> "This device has no GPS receiver."
        else -> "Waiting for GPS: go where you see the sky."
    }
}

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
