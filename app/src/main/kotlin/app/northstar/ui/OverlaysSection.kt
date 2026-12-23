package app.northstar.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Id of the module "UK byways" (region overlays): its page is shown in Settings › Map. */
internal const val OVERLAYS_MODULE = "overlays"

/** Settings › Map, below "US public lands": the module's switch and, while on, its page (regions, dots, opacity). */
@Composable
internal fun OverlaysSection(modules: ModulesUi) {
    val m = modules.all.firstOrNull { it.id == OVERLAYS_MODULE } ?: return
    val on = m in modules.enabled
    val toggle = rememberModuleToggle(m, modules)
    SectionTitle("UK byways overlays (offline)")
    ToggleTile(m.icon, m.title, m.description, on, Modifier.fillMaxWidth(), onChange = toggle)
    if (on) m.Page(modules.host)
}
