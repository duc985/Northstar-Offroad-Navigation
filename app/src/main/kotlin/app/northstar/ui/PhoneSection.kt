package app.northstar.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Id of the module "iPhone messages": its page is shown as a section of the settings. */
internal const val PHONE_MODULE = "phone"

/** Settings › iPhone: the switch of the module and, while on, its page (pairing, what is shown). */
@Composable
internal fun PhoneSection(modules: ModulesUi) {
    val m = modules.all.firstOrNull { it.id == PHONE_MODULE } ?: return
    val on = m in modules.enabled
    val toggle = rememberModuleToggle(m, modules)
    ToggleTile(m.icon, m.title, m.description, on, Modifier.fillMaxWidth(), onChange = toggle)
    if (on) m.Page(modules.host)
}
