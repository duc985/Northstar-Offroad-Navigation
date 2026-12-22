package app.northstar.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.northstar.module.NorthstarModule

/**
 * Modules that have their own place in the settings rail (Remote, LoRa, Map › US public lands): switched on and set
 * up there only, so the "Functions" page leaves them out (they were listed twice).
 */
internal val RAIL_MODULES = setOf(REMOTE_MODULE, GROUP_MODULE, PUBLIC_LANDS_MODULE)

/** The modules the "Functions" page lists. */
internal val ModulesUi.listed: List<NorthstarModule> get() = all.filter { it.id !in RAIL_MODULES }

/**
 * The switch of a rail module, as on the "Functions" page: asks before switching off when the module warns
 * ([NorthstarModule.disableWarning], e.g. a running download), and right after switching on shows what it still
 * needs ([NorthstarModule.attention], e.g. a permission).
 */
@Composable
internal fun rememberModuleToggle(m: NorthstarModule, modules: ModulesUi): (Boolean) -> Unit {
    val on = m in modules.enabled
    var confirm by remember(m) { mutableStateOf<String?>(null) }
    var justOn by remember(m) { mutableStateOf(false) }
    if (justOn && on) {
        val a = runCatching { m.attention() }.getOrNull()
        if (a != null) ModuleAttentionDialog(m, a) { justOn = false } else justOn = false
    }
    confirm?.let { text ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Switch off “${m.title}”?") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { confirm = null; modules.onToggle(m, false) }) { Text("Switch off") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
    return { want ->
        val warning = if (!want) runCatching { m.disableWarning() }.getOrNull() else null
        if (warning != null) confirm = warning else { modules.onToggle(m, want); justOn = want }
    }
}

/** While a rail module is on and still needs something: the red line with its button, in a card. */
@Composable
internal fun RailModuleAttention(m: NorthstarModule, modules: ModulesUi) {
    val on = m in modules.enabled
    val a = rememberAttention(m, on)
    if (on && a != null) Card { ModuleAttentionRow(a) }
}
