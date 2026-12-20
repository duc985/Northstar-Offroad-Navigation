package app.northstar.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Id of the module "US public lands" (USFS MVUM, BLM surface management): its page is shown in Settings › Map. */
internal const val PUBLIC_LANDS_MODULE = "publiclands"

/** Settings › Map, at the end: the module's switch and, while on, its page (overlays, opacity, offline tiles). */
@Composable
internal fun PublicLandsSection(modules: ModulesUi) {
    val m = modules.all.firstOrNull { it.id == PUBLIC_LANDS_MODULE } ?: return
    val on = m in modules.enabled
    ToggleTile(m.icon, m.title, m.description, on, Modifier.fillMaxWidth()) { modules.onToggle(m, it) }
    if (on) m.Page(modules.host)
}
