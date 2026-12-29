package app.northstar.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Id of the module "Camera control": its page is shown as a section of the settings. */
internal const val CAMERA_MODULE = "camera"

/** Settings › Camera: the switch of the module and, while on, its page (paired cameras, tile on the map, button of the remote). */
@Composable
internal fun CameraSection(modules: ModulesUi) {
    val m = modules.all.firstOrNull { it.id == CAMERA_MODULE } ?: return
    val on = m in modules.enabled
    val toggle = rememberModuleToggle(m, modules)
    ToggleTile(m.icon, m.title, m.description, on, Modifier.fillMaxWidth(), onChange = toggle)
    if (on) m.Page(modules.host)
}
