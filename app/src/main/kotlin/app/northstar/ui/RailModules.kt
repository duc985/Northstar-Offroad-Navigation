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
 * Modules that have their own place in the settings rail (Remote, Camera, iPhone, LoRa, Map › US public lands): switched on and set
 * up there only, so the "Functions" page leaves them out (they were listed twice).
 */
internal val RAIL_MODULES = setOf(REMOTE_MODULE, CAMERA_MODULE, PHONE_MODULE, GROUP_MODULE, PUBLIC_LANDS_MODULE, OVERLAYS_MODULE)

/** The modules the "Functions" page lists. */
internal val ModulesUi.listed: List<NorthstarModule> get() = all.filter { it.id !in RAIL_MODULES && !it.alwaysOn }

/**
 * The switch of a rail module: asks before switching off when the module warns ([NorthstarModule.disableWarning], e.g.
 * a running download). What a module still needs (e.g. LoRa's Bluetooth permission) is asked by its own page, shown
 * right below the switch – no second dialog here.
 */
@Composable
internal fun rememberModuleToggle(m: NorthstarModule, modules: ModulesUi): (Boolean) -> Unit {
    var confirm by remember(m) { mutableStateOf<String?>(null) }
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
        if (warning != null) confirm = warning else modules.onToggle(m, want)
    }
}
