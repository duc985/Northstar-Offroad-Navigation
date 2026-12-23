package app.northstar.ui

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.northstar.module.ModuleCredits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** "About": a card for every module that names the sources of its data, switched on or not. */
@Composable
internal fun ModuleCreditCards(modules: ModulesUi) {
    val context = LocalContext.current.applicationContext
    val credits by produceState(emptyList<ModuleCredits>(), modules.all) {
        value = withContext(Dispatchers.IO) {
            modules.all.mapNotNull { m -> runCatching { m.credits(context) }.onFailure { Log.w("About", "credits of ${m.id}", it) }.getOrNull() }
        }
    }
    for (c in credits) Card {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(c.title, style = MaterialTheme.typography.titleSmall)
            for (p in c.paragraphs) Text(p, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
