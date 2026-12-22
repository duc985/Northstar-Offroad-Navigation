package app.northstar.ui

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Inside a bottom sheet (its own window): hide Android's status and navigation bars there too, as the main window
 * does – else in portrait Android's status bar was drawn over Northstar's own and neither could be read.
 */
@Composable
internal fun HideSystemBarsInSheet() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = generateSequence(view) { it.parent as? View }.firstNotNullOfOrNull { (it as? DialogWindowProvider)?.window }
        if (window != null) WindowCompat.getInsetsController(window, view).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        onDispose { }
    }
}
