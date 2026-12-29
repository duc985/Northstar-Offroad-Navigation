package app.northstar.screen

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.northstar.apps.DashApps
import app.northstar.apps.DashWidget
import app.northstar.apps.LaunchableApp
import app.northstar.ui.Button
import app.northstar.ui.GearButton
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.OutlinedButton
import app.northstar.ui.depth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val APPS_PANEL_SHAPE = RoundedCornerShape(16.dp)
// Two columns fit in the ~210 dp wide middle panel of a 7" tablet
private val APP_TILE = 84.dp
private val APP_ICON = 52.dp

/**
 * Second dashboard ("Home" toggles between the two): the map stays on the left; instead of speed, fuel and the
 * rev bar there are favorite apps in the middle and one widget of the rider's choice on the right.
 */
@Composable
internal fun AppsPanels(modifier: Modifier, /** Phone in portrait: the widget below the apps. */ narrow: Boolean = false) {
    // A group of its own: to the right of an app is the widget, not a button of the bar below
    if (narrow) Column(modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FavoritesPanel(Modifier.weight(0.45f).fillMaxWidth(), title = false)
        WidgetPanel(Modifier.weight(0.55f).fillMaxWidth(), low = true)
    } else Row(modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FavoritesPanel(Modifier.weight(0.42f).fillMaxHeight())
        WidgetPanel(Modifier.weight(0.58f).fillMaxHeight())
    }
}

// ---------------------------------------------------------------- favorite apps

@Composable
private fun FavoritesPanel(modifier: Modifier, title: Boolean = true) {
    val context = LocalContext.current
    DashApps.load(context)
    val favorites by DashApps.favorites.collectAsState()
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ComponentName?>(null) }
    if (picking) AppPickerDialog(favorites) { picking = false }
    editing?.let { app -> AppEditDialog(app, favorites) { editing = null } }

    Column(modifier.depth(APPS_PANEL_SHAPE, NorthstarColors.Tile).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title) Text("APPS", color = NorthstarColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        LazyVerticalGrid(
            GridCells.Adaptive(APP_TILE), Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(favorites, key = { it.flattenToString() }) { app ->
                val described = rememberApp(app)
                AppTile(described?.first ?: "…", described?.second, onLongClick = { editing = app }) {
                    // Uninstalled meanwhile: offer to remove it instead of doing nothing
                    if (!DashApps.launch(context, app)) editing = app
                }
            }
            if (favorites.size < DashApps.MAX) item(key = "add") {
                AppTile(if (favorites.isEmpty()) "Add app" else "Add", null, icon = { AddIcon(it) }, onLongClick = null) { picking = true }
            }
        }
    }
}

@Composable
private fun AppTile(
    label: String, image: ImageBitmap?, icon: (@Composable (Dp) -> Unit)? = null, onLongClick: (() -> Unit)?, onClick: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = APP_TILE).clip(RoundedCornerShape(14.dp)).background(NorthstarColors.Raised)
            .combinedClickable(role = Role.Button, onClickLabel = label, onLongClickLabel = if (onLongClick != null) "Edit" else null, onLongClick = onLongClick, onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        when {
            icon != null -> icon(APP_ICON)
            image != null -> Image(image, label, Modifier.size(APP_ICON))
            else -> Spacer(Modifier.size(APP_ICON))
        }
        Text(
            label, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun AddIcon(size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
        Icon(NorthstarIcons.Add, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(size * 0.6f))
    }
}

/** Name and icon of an app, loaded off the main thread; null while loading or when it is gone. */
@Composable
private fun rememberApp(app: ComponentName): Pair<String, ImageBitmap>? {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { APP_ICON.roundToPx() }
    return produceState<Pair<String, ImageBitmap>?>(null, app) {
        value = withContext(Dispatchers.IO) {
            DashApps.describe(context, app)?.let { (label, d) -> label to d.toBitmap(px, px).asImageBitmap() }
        }
    }.value
}

/** All launchable apps; a tap adds one to the favorites. */
@Composable
private fun AppPickerDialog(favorites: List<ComponentName>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val apps by produceState<List<LaunchableApp>?>(null) { value = withContext(Dispatchers.IO) { DashApps.installed(context) } }
    ToolDialog("Add app", onDismiss, scroll = false) {
        val list = apps
        if (list == null) ToolHint("Loading apps …")
        else LazyColumn(Modifier.heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(list.filter { it.component !in favorites }, key = { it.component.flattenToString() }) { a ->
                val described = rememberApp(a.component)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(role = Role.Button, onClickLabel = "Add ${a.label}") { DashApps.add(context, a.component); onDismiss() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    described?.second?.let { Image(it, null, Modifier.size(44.dp)) } ?: Spacer(Modifier.size(44.dp))
                    Text(a.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 14.dp))
                }
            }
        }
    }
}

/** Long press on a favorite: move it left/right or take it off the dashboard. */
@Composable
private fun AppEditDialog(app: ComponentName, favorites: List<ComponentName>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val name = rememberApp(app)?.first ?: app.packageName
    val i = favorites.indexOf(app)
    ToolDialog(name, onDismiss) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ DashApps.move(context, app, -1) }, Modifier.weight(1f).heightIn(min = 56.dp), enabled = i > 0) { Text("‹ Move left") }
            OutlinedButton({ DashApps.move(context, app, 1) }, Modifier.weight(1f).heightIn(min = 56.dp), enabled = i in 0 until favorites.size - 1) { Text("Move right ›") }
        }
        Button({ DashApps.remove(context, app); onDismiss() }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Remove from dashboard") }
    }
}

// ---------------------------------------------------------------- widget

@Composable
private fun WidgetPanel(modifier: Modifier, /** No height for the symbol. */ low: Boolean = false) {
    val context = LocalContext.current
    DashWidget.load(context)
    val id by DashWidget.id.collectAsState()
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }

    // The widget host only listens (gets updates from the widget's app) while this panel is shown and the app is in front
    val lifecycle = (context as? androidx.activity.ComponentActivity)?.lifecycle
    DisposableEffect(lifecycle) {
        if (lifecycle == null) return@DisposableEffect onDispose { }
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> DashWidget.startListening(context)
                Lifecycle.Event.ON_STOP -> DashWidget.stopListening(context)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); DashWidget.stopListening(context) }
    }

    val choose = rememberWidgetChooser()
    if (picking) WidgetPickerDialog({ picking = false }) { picking = false; choose(it) }
    if (editing) ToolDialog("Widget", { editing = false }) {
        Button({ editing = false; picking = true }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Choose another widget") }
        OutlinedButton({ editing = false; DashWidget.clear(context) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Remove widget") }
    }

    Box(modifier.depth(APPS_PANEL_SHAPE, NorthstarColors.Tile).clip(APPS_PANEL_SHAPE)) {
        val info = if (id != AppWidgetManager.INVALID_APPWIDGET_ID) remember(id) { DashWidget.info(context, id) } else null
        if (info == null) {
            Column(Modifier.fillMaxSize().padding(if (low) 8.dp else 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (!low) Icon(NorthstarIcons.Apps, null, tint = NorthstarColors.Muted, modifier = Modifier.size(56.dp))
                Text(
                    "A widget of your choice: weather, music player, messenger …", color = NorthstarColors.Muted, fontSize = 16.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = if (low) 6.dp else 14.dp),
                )
                Button({ picking = true }, Modifier.heightIn(min = 56.dp)) { Text("Choose widget", fontSize = 18.sp) }
            }
        } else {
            val density = LocalDensity.current
            androidx.compose.runtime.key(id) {
                AndroidView(
                    factory = { ctx ->
                        DashWidget.host(ctx).createView(ctx, id, info).apply {
                            setPadding(0, 0, 0, 0)
                            // Touch only: the remote's frame would vanish in the widget, which shows none
                            isFocusable = false
                            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                            // Tell the widget its room on every size change, so it picks a fitting layout
                            addOnLayoutChangeListener { _, l, t, r, b, ol, ot, oR, oB ->
                                if (r - l != oR - ol || b - t != oB - ot) with(density) {
                                    DashWidget.resize(this@apply, (r - l).toDp().value, (b - t).toDp().value)
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                )
            }
            GearButton("Widget settings", Modifier.align(Alignment.TopEnd).padding(4.dp)) { editing = true }
        }
    }
}

/**
 * Binds the chosen widget: right away when Northstar may (the system asks once, "always allow"), then the widget's
 * own setup screen if it has one. Cancelled anywhere: the id is freed and the old widget stays.
 */
@Composable
private fun rememberWidgetChooser(): (AppWidgetProviderInfo) -> Unit {
    val context = LocalContext.current
    var pending by rememberSaveable { mutableIntStateOf(AppWidgetManager.INVALID_APPWIDGET_ID) }
    val configure = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) DashWidget.use(context, pending) else DashWidget.discard(context, pending)
        pending = AppWidgetManager.INVALID_APPWIDGET_ID
    }
    fun finish(id: Int) {
        val info = DashWidget.info(context, id)
        when {
            info == null -> { DashWidget.discard(context, id); pending = AppWidgetManager.INVALID_APPWIDGET_ID }
            DashWidget.needsConfigure(info) -> try {
                configure.launch(Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).setComponent(info.configure).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
            } catch (_: Exception) {
                // Setup screen not open to other apps: the host starts it; the widget is shown meanwhile
                DashWidget.use(context, id)
                pending = AppWidgetManager.INVALID_APPWIDGET_ID
                (context as? Activity)?.let { a -> runCatching { DashWidget.host(context).startAppWidgetConfigureActivityForResult(a, id, 0, 0x4E53, null) } }
            }
            else -> { DashWidget.use(context, id); pending = AppWidgetManager.INVALID_APPWIDGET_ID }
        }
    }
    val bind = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) finish(pending)
        else { DashWidget.discard(context, pending); pending = AppWidgetManager.INVALID_APPWIDGET_ID }
    }
    return { provider ->
        val id = DashWidget.allocate(context)
        pending = id
        if (DashWidget.bindIfAllowed(context, id, provider.provider)) finish(id)
        else runCatching {
            bind.launch(
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider),
            )
        }.onFailure { DashWidget.discard(context, id); pending = AppWidgetManager.INVALID_APPWIDGET_ID }
    }
}

/** The home screen widgets of all installed apps, grouped by app. */
@Composable
private fun WidgetPickerDialog(onDismiss: () -> Unit, onPick: (AppWidgetProviderInfo) -> Unit) {
    val context = LocalContext.current
    val providers by produceState<List<AppWidgetProviderInfo>?>(null) { value = withContext(Dispatchers.IO) { DashWidget.providers(context) } }
    ToolDialog("Choose widget", onDismiss, scroll = false) {
        val list = providers
        when {
            list == null -> ToolHint("Loading widgets …")
            list.isEmpty() -> ToolHint("No app on this device offers a widget.")
            else -> LazyColumn(Modifier.heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(list, key = { it.provider.flattenToString() }) { p -> WidgetRow(context, p) { onPick(p) } }
            }
        }
    }
}

@Composable
private fun WidgetRow(context: Context, p: AppWidgetProviderInfo, onClick: () -> Unit) {
    val px = with(LocalDensity.current) { 44.dp.roundToPx() }
    val density = LocalDensity.current.density
    val loaded by produceState<Triple<String, String, ImageBitmap?>?>(null, p.provider) {
        value = withContext(Dispatchers.IO) {
            val icon = runCatching { p.loadIcon(context, (density * 160).toInt())?.toBitmap(px, px)?.asImageBitmap() }.getOrNull()
            Triple(DashWidget.appLabel(context, p.provider), p.loadLabel(context.packageManager), icon)
        }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        loaded?.third?.let { Image(it, null, Modifier.size(44.dp)) } ?: Spacer(Modifier.size(44.dp))
        Column(Modifier.padding(start = 14.dp)) {
            Text(loaded?.first ?: "…", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(loaded?.second.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
