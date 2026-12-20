package app.northstar.brouter

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import app.northstar.ui.Button
import app.northstar.ui.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.northstar.core.GeoPoint
import app.northstar.core.route.BRouterFormat
import app.northstar.core.route.BRouterProfiles
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteProfile
import app.northstar.core.route.RoutingException
import app.northstar.module.NorthstarModule
import app.northstar.module.ModuleHost
import app.northstar.module.RouteProvider
import app.northstar.ui.Hint
import app.northstar.ui.NorthstarIcons
import btools.routingapp.IBRouterService
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Module "Offline routing": routes to the destination computed on the device by the BRouter app (installed
 * separately, it also downloads the routing data). Northstar sends its own motorcycle profiles (assets/brouter).
 */
@SuppressLint("StaticFieldLeak") // application context only
object BRouterModule : NorthstarModule() {
    override val id = "brouter"
    override val title = "Offline routing"
    override val description = "Navigate to the destination without internet (BRouter app)"
    override val icon = NorthstarIcons.Route

    private var context: Context? = null

    override fun onEnable(host: ModuleHost) { context = host.context }
    override fun onDisable() { context = null }

    override val routeProvider: RouteProvider = object : RouteProvider {
        override val label = "Offline"
        override val online = false
        override fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Route {
            val c = context ?: throw RoutingException("Offline routing is switched off")
            val text = BRouterClient.route(c, from, to, BRouterProfiles.apply(profileText(c, profile), avoid), headingDeg)
            return BRouterFormat.parse(text)
        }
    }

    private fun profileText(c: Context, p: RouteProfile): String {
        val file = when (p) { RouteProfile.ROAD -> "northstar-road.brf"; RouteProfile.OFFROAD -> "northstar-offroad.brf" }
        return c.assets.open("brouter/$file").bufferedReader().use { it.readText() }
    }

    @Composable
    override fun Page(host: ModuleHost) {
        val ctx = LocalContext.current
        var installed by remember { mutableStateOf(BRouterClient.installed(ctx)) }
        LaunchedEffect(Unit) { installed = BRouterClient.installed(ctx) }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Hint("Routes are computed on this device by the free BRouter app – no internet needed while riding.")
            if (!installed) {
                Hint("BRouter is not installed. Install it from F-Droid or Google Play, then come back here.")
                Button(onClick = { open(ctx, "market://details?id=${BRouterClient.PACKAGE}", "https://f-droid.org/packages/${BRouterClient.PACKAGE}") }) {
                    Text("Install BRouter")
                }
            } else {
                Hint("BRouter is installed.")
                OutlinedButton(onClick = { ctx.packageManager.getLaunchIntentForPackage(BRouterClient.PACKAGE)?.let { runCatching { ctx.startActivity(it) } } }) {
                    Text("Open BRouter (download routing data)")
                }
            }
            Hint("Routing data: in the BRouter app choose \"Download Manager\" and select the 5°×5° tiles of your area – for the Netherlands E0_N50 and E5_N50.")
            Hint("Profiles: \"Road\" prefers small paved roads and avoids motorways; \"Offroad\" prefers tracks and unpaved roads where motor vehicles may go (tracks without signs count as open – check local rules).")
            Hint("\"Avoid motorways\" and \"Avoid toll roads\" (in the profile menu at Navigate) keep the route off them unless there is no sensible other way. Toll roads are known from OpenStreetMap (toll=yes); vignette motorways count as motorways.")
            Hint("Routing: BRouter (MIT License, BRouter contributors), map data © OpenStreetMap contributors (ODbL).")
        }
    }

    private fun open(ctx: Context, vararg uris: String) {
        for (u in uris) {
            val ok = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            if (ok) return
        }
    }
}

/** Talks to the BRouter app's service (btools.routingapp.BRouterService) – bound per request. */
internal object BRouterClient {
    const val PACKAGE = "btools.routingapp"
    private const val SERVICE = "btools.routingapp.BRouterService"
    /** Turn instructions in the "OsmAnd" style – the JSON voice hints use BRouter's plain command numbers then. */
    private const val TURN_INSTRUCTION_MODE = "3"

    fun installed(c: Context): Boolean = runCatching { c.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess

    /** Blocking: binds the service, asks for a GeoJSON route, unbinds. Returns the answer text (or BRouter's error text). */
    fun route(c: Context, from: GeoPoint, to: GeoPoint, profile: String, headingDeg: Double?): String {
        if (!installed(c)) throw RoutingException("BRouter app is not installed (Settings → Functions → Offline routing)")
        val latch = CountDownLatch(1)
        var service: IBRouterService? = null
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                service = IBRouterService.Stub.asInterface(binder); latch.countDown()
            }
            override fun onServiceDisconnected(name: ComponentName?) { service = null }
        }
        val intent = Intent().setClassName(PACKAGE, SERVICE)
        val bound = runCatching { c.bindService(intent, conn, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        if (!bound) throw RoutingException("BRouter app does not answer – open it once, then try again")
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) throw RoutingException("BRouter app does not answer")
            val s = service ?: throw RoutingException("BRouter app closed the connection")
            val params = Bundle().apply {
                putDoubleArray("lats", doubleArrayOf(from.lat, to.lat))
                putDoubleArray("lons", doubleArrayOf(from.lon, to.lon))
                putString("remoteProfile", profile)
                putString("trackFormat", "json")
                putString("timode", TURN_INSTRUCTION_MODE)
                putString("maxRunningTime", "60")
                headingDeg?.takeIf { it.isFinite() }?.let { putString("direction", it.roundToInt().mod(360).toString()) }
            }
            return try {
                s.getTrackFromParams(params) ?: throw RoutingException("BRouter: no answer")
            } catch (e: android.os.RemoteException) {
                throw RoutingException("BRouter app stopped while routing", e)
            }
        } finally {
            runCatching { c.unbindService(conn) }
        }
    }
}
