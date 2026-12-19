package app.northstar.settings

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

/**
 * Screen orientation (Settings › Dashboard): Auto follows the device, Landscape / Portrait hold it – on a bike mount
 * the vibration otherwise turns the screen now and then. Fixed, not "sensor landscape": no flip by 180° either.
 */
enum class ScreenOrientation(val label: String, val android: Int) {
    AUTO("Auto", ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED),
    LANDSCAPE("Landscape", ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE),
    PORTRAIT("Portrait", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT),
}

/** Applies [orientation] to [activity] whenever it changes. */
@Composable
fun ApplyScreenOrientation(activity: Activity, orientation: ScreenOrientation) {
    LaunchedEffect(orientation) { activity.requestedOrientation = orientation.android }
}
