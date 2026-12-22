package app.northstar.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Id of the module "Group ride" (LoRa, Meshtastic): its page is shown as a section of the settings. */
internal const val GROUP_MODULE = "group"

/**
 * Settings › LoRa: on/off (the module's switch) and, while on, its page – own node, search for LoRa users nearby,
 * add them to the group with a name, quick messages.
 */
@Composable
internal fun LoraSection(modules: ModulesUi) {
    val m = modules.all.firstOrNull { it.id == GROUP_MODULE } ?: return
    val on = m in modules.enabled
    val toggle = rememberModuleToggle(m, modules)
    ToggleTile(m.icon, "LoRa group ride", m.description, on, Modifier.fillMaxWidth(), onChange = toggle)
    RailModuleAttention(m, modules)
    if (on) m.Page(modules.host)
}
