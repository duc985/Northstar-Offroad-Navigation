package app.northstar.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Id of the module "Handlebar remote": its page is shown as a section of the settings. */
internal const val REMOTE_MODULE = "remote"

/** Settings › Remote: the switch of the module and, while on, its page (keys, learning, key monitor). */
@Composable
internal fun RemoteSection(modules: ModulesUi) {
    val m = modules.all.firstOrNull { it.id == REMOTE_MODULE } ?: return
    val on = m in modules.enabled
    val toggle = rememberModuleToggle(m, modules)
    ToggleTile(m.icon, m.title, m.description, on, Modifier.fillMaxWidth(), onChange = toggle)
    RailModuleAttention(m, modules)
    if (on) m.Page(modules.host)
}
