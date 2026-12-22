package app.northstar.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Id of the module "US public lands" (USFS MVUM, BLM surface management): its page is shown in Settings › Map. */
internal const val PUBLIC_LANDS_MODULE = "publiclands"

/**
 * Settings › Map, at the end: the module's switch at the top and, while on, its page below (one switch per
 * overlay, opacity, offline tiles).
 */
@Composable
internal fun PublicLandsSection(modules: ModulesUi) {
    val m = modules.all.firstOrNull { it.id == PUBLIC_LANDS_MODULE } ?: return
    val on = m in modules.enabled
    val toggle = rememberModuleToggle(m, modules)
    SectionTitle("US public lands overlays (offline)")
    ToggleTile(m.icon, m.title, m.description, on, Modifier.fillMaxWidth(), onChange = toggle)
    if (on) m.Page(modules.host)
}
