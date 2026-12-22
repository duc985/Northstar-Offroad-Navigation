package app.northstar.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Id of the module "US public lands" (USFS MVUM, BLM surface management): its page is shown in Settings › Map. */
internal const val PUBLIC_LANDS_MODULE = "publiclands"

/**
 * Settings › Map, at the end. Off: the module's switch. On: its page (one switch per overlay, opacity, offline
 * tiles) – no second switch above the overlay switches; the module is switched off by the button at the end.
 */
@Composable
internal fun PublicLandsSection(modules: ModulesUi) {
    val m = modules.all.firstOrNull { it.id == PUBLIC_LANDS_MODULE } ?: return
    val on = m in modules.enabled
    val toggle = rememberModuleToggle(m, modules)
    SectionTitle("US public lands overlays (offline)")
    if (!on) {
        ToggleTile(m.icon, m.title, m.description, false, Modifier.fillMaxWidth(), onChange = toggle)
        return
    }
    RailModuleAttention(m, modules)
    m.Page(modules.host)
    TextButton(onClick = { toggle(false) }) { Text("Switch US public lands off") }
}
