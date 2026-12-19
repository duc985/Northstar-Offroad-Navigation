package app.northstar.settings

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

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

/** Applies [orientation] (turned by 180° if [flipped]) to [activity] whenever it changes. */
@Composable
fun ApplyScreenOrientation(activity: Activity, orientation: ScreenOrientation, flipped: Boolean) {
    LaunchedEffect(orientation, flipped) { activity.requestedOrientation = orientation.android(flipped) }
}
