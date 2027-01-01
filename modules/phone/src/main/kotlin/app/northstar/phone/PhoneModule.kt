package app.northstar.phone

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.northstar.module.DeviceLink
import app.northstar.module.ModuleAttention
import app.northstar.module.ModuleHost
import app.northstar.module.NorthstarModule
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Module "iPhone messages": new messages and calls of the rider's iPhone for a few seconds on the map, over Bluetooth LE. Uses
 * Apple's notification service for accessories (ANCS, core phone/Ancs): no app on the iPhone, no account, no server. Only shows –
 * answering and reading on stay on the iPhone.
 */
object PhoneModule : NorthstarModule() {
    override val id = "phone"
    override val title = "iPhone messages"
    override val description = "New messages and calls of your iPhone on the map for a few seconds, over Bluetooth"
    override val icon = NorthstarIcons.Message

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var host: ModuleHost? = null

    override fun onEnable(host: ModuleHost) { this.host = host; PhoneHub.start(host.context) }
    override fun onDisable() { PhoneHub.stop(); host = null }

    override fun attention(): ModuleAttention? {
        val c = host?.context ?: return null
        if (PhonePairing.allowed(c)) return null
        return ModuleAttention("Not working yet: Northstar needs “Nearby devices” (Bluetooth) to reach your iPhone.", "Allow") {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { c.startActivity(intent) }
        }
    }

    /** "iPhone" in the status line, blue only while its messages really arrive. */
    override val device: StateFlow<DeviceLink?> = combine(PhoneHub.address, PhoneHub.state) { address, state ->
        address?.let { DeviceLink("iPhone", state == LinkState.LISTENING) }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    @Composable
    override fun MapPanel(host: ModuleHost) {
        val shown by PhoneHub.banner.collectAsState()
        val hideText by PhoneHub.hideText.collectAsState()
        shown?.let { PhoneBannerCard(it, hideText, onHide = PhoneHub::hide) }
    }

    @Composable
    override fun Page(host: ModuleHost) = PhonePage(host)
}
