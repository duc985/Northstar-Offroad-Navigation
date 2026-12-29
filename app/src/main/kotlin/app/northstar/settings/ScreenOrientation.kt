package app.northstar.settings

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.delay

/**
 * Screen orientation (Settings › Dashboard): Landscape (default) / Portrait hold it – on a bike mount the vibration
 * otherwise turns the screen now and then; Auto follows the device. Fixed, not "sensor landscape": no flip by 180° by
 * itself – the rider turns it by 180° with its own button ([android] with flipped = true).
 */
enum class ScreenOrientation(val label: String, private val normal: Int, private val turned: Int) {
    AUTO("Auto", ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED),
    LANDSCAPE("Landscape", ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE),
    PORTRAIT("Portrait", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT);

    /** The Android value; [flipped] = turned by 180° (no effect on [AUTO]). */
    fun android(flipped: Boolean): Int = if (flipped) turned else normal
}

/** How the device shows the app: the display's turn (Surface.ROTATION_…) and whether the app's window is landscape. */
internal data class ShownScreen(val rotation: Int, val landscape: Boolean) {
    /**
     * True if the device did not turn its display from [before] to this although it was asked to: only the app's window
     * changed its shape (a narrow strip on a display that stayed as it was), or nothing did after a [halfTurn].
     */
    fun ignoredRequest(before: ShownScreen, halfTurn: Boolean) = rotation == before.rotation && (landscape != before.landscape || halfTurn)
}

/**
 * The device decides itself how the screen is turned; the request of the app had no effect (told in the settings, without
 * "Turn by 180°"). Remembered in the prefs "device", which are not in the settings backup: it says nothing about another device.
 */
internal var deviceIgnoresOrientation by mutableStateOf(false)
    private set

/**
 * Applies the chosen orientation to [activity] whenever it changes. Some devices (navigation tablets such as the DMD Nor7)
 * ignore the request: Portrait then is a narrow strip and "Turn by 180°" does nothing. There the choice goes back to
 * [ScreenOrientation.AUTO], which fills the screen however the device turns it.
 */
@Composable
fun ApplyScreenOrientation(activity: ComponentActivity, settings: Settings) {
    val orientation = settings.orientation
    val flipped = settings.orientationFlipped
    // False while a turn may still be under way: what is on the screen then says nothing about the next request
    val settled = remember { booleanArrayOf(true) }
    val device = remember { activity.getSharedPreferences("device", Context.MODE_PRIVATE).also { deviceIgnoresOrientation = it.getBoolean(IGNORES, false) } }
    fun noteDevice(ignores: Boolean) {
        if (ignores == deviceIgnoresOrientation) return
        deviceIgnoresOrientation = ignores
        device.edit { putBoolean(IGNORES, ignores) }
    }
    LaunchedEffect(orientation, flipped) {
        val before = activity.shownScreen()
        val halfTurn = settled[0] && orientation != ScreenOrientation.AUTO && activity.requestedOrientation == orientation.android(!flipped)
        activity.requestedOrientation = orientation.android(flipped)
        if (orientation == ScreenOrientation.AUTO) return@LaunchedEffect
        settled[0] = false
        for (i in 0 until TURN_TIME_MS / STEP_MS) {
            delay(STEP_MS)
            if (activity.shownScreen().rotation != before.rotation) { noteDevice(ignores = false); break }
        }
        settled[0] = true
        // In a split screen the window has its own shape, and a screen that is off doesn't turn
        if (activity.isInMultiWindowMode || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        if (activity.shownScreen().ignoredRequest(before, halfTurn)) {
            noteDevice(ignores = true)
            settings.orientationFlipped = false
            settings.orientation = ScreenOrientation.AUTO
        }
    }
}

private fun Activity.shownScreen() = ShownScreen(
    ContextCompat.getDisplayOrDefault(this).rotation,
    resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
)

/** A device that turns its display has done it within this time, a slow one too. */
private const val TURN_TIME_MS = 4_000L
private const val STEP_MS = 100L
private const val IGNORES = "ignoresOrientation"
