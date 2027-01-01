package app.northstar.camera

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.northstar.core.camera.CameraButton
import app.northstar.core.camera.CameraPhase
import app.northstar.core.nav.GpsFix
import app.northstar.module.MapNote
import app.northstar.module.ModuleAttention
import app.northstar.module.ModuleHost
import app.northstar.module.NorthstarModule
import app.northstar.module.RemotePress
import app.northstar.module.StatusChip
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

internal val RecordRed = Color(0xFFD5281F)

/**
 * Module "Camera control": starts and stops Insta360 and GoPro cameras over Bluetooth LE, by a tile on the map or a button of
 * the handlebar remote. Insta360 does not publish its protocol (core camera/CameraProtocol), GoPro does (core
 * gopro/GoProProtocol). Each camera has a thread of its own, so one that doesn't answer never holds up the navigation.
 */
object CameraModule : NorthstarModule() {
    override val id = "camera"
    override val title = "Camera control"
    override val description = "Insta360 and GoPro MAX over Bluetooth: start and stop from the map or the remote"
    override val icon = NorthstarIcons.Camera

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var host: ModuleHost? = null

    override fun onEnable(host: ModuleHost) { this.host = host; CameraHub.start(host.context) }
    override fun onDisable() { CameraHub.stop(); host = null }

    override fun disableWarning(): String? =
        if (CameraHub.views.value.values.none { it.phase.recording }) null
        else "A camera is still recording. It goes on until you stop it on the camera."

    override fun attention(): ModuleAttention? {
        val c = host?.context ?: return null
        if (CameraHub.allowed(c)) return null
        return ModuleAttention("Not working yet: Northstar needs “Nearby devices” (Bluetooth) to reach your cameras.", "Allow") {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { c.startActivity(intent) }
        }
    }

    override fun onFix(fix: GpsFix) = CameraHub.onSpeed(fix.speedMps)

    /** Only without the tiles on the map: they say it better. */
    override val statusChip: StateFlow<StatusChip?> = combine(CameraHub.views, CameraHub.onMap) { views, onMap ->
        val phases = views.values.map { it.phase }
        when {
            onMap -> null
            CameraPhase.UNKNOWN in phases -> StatusChip("? CAM", Color(0xFFFFB93C))
            phases.any { it.recording } -> StatusChip("● CAM", Color(0xFFFF5B4D))
            else -> null
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    override val mapNote: StateFlow<MapNote?> get() = CameraHub.note

    override fun onRemotePress(press: RemotePress): Boolean {
        val wanted = when (press) { RemotePress.A_TWICE -> CameraButton.A_TWICE; RemotePress.B_HELD -> CameraButton.B_HELD }
        if (CameraHub.button.value != wanted || CameraHub.cameras.value.isEmpty()) return false
        CameraHub.remote()
        return true
    }

    @Composable
    override fun MapTiles(host: ModuleHost, sideBySide: Boolean, modifier: Modifier) = CameraTiles(sideBySide, modifier)

    @Composable
    override fun Page(host: ModuleHost) = CameraPage(host)
}
