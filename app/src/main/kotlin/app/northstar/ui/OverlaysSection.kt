package app.northstar.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

/** Id of the module "Region overlays" (UK byways): its page is shown in Settings › Map. */
internal const val OVERLAYS_MODULE = "overlays"

/** Settings › Map, below "US public lands": only in builds that bring overlay packs (the test build). */
@Composable
internal fun OverlaysSection(modules: ModulesUi) {
    val m = modules.all.firstOrNull { it.id == OVERLAYS_MODULE } ?: return
    val assets = LocalContext.current.assets
    val hasPacks = remember { runCatching { assets.list("overlays")?.contains("manifest.json") == true }.getOrDefault(false) }
    if (!hasPacks) return
    val on = m in modules.enabled
    val toggle = rememberModuleToggle(m, modules)
    SectionTitle("Region overlays (offline, test)")
    ToggleTile(m.icon, m.title, m.description, on, Modifier.fillMaxWidth(), onChange = toggle)
    if (on) m.Page(modules.host)
}
