package app.northstar.brouter

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import app.northstar.core.GeoPoint
import app.northstar.core.route.BRouterFormat
import app.northstar.core.route.BRouterProfiles
import app.northstar.core.route.RoadBlock
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteProfile
import app.northstar.core.route.RoutingException
import app.northstar.core.route.RoutingTiles
import app.northstar.module.MapCompanion
import app.northstar.module.ModuleHost
import app.northstar.module.NorthstarModule
import app.northstar.module.RouteProvider
import app.northstar.ui.NorthstarIcons

/**
 * Module "Offline routing": routes to the destination computed on the device by the built-in BRouter engine
 * ([BRouterEngine], in a process of its own) with Northstar's motorcycle profiles (assets/brouter). Always on and
 * without settings: its routing files come with the maps ([RoutingFiles]), and nothing runs until a route is asked for.
 */
@SuppressLint("StaticFieldLeak") // application context only
object BRouterModule : NorthstarModule() {
    override val id = "brouter"
    override val title = "Offline routing"
    override val description = "Navigate to the destination without internet"
    override val icon = NorthstarIcons.Route
    override val alwaysOn = true

    @Volatile private var context: Context? = null
    @Volatile private var files: RoutingFiles? = null

    override fun onEnable(host: ModuleHost) {
        context = host.context
        files = RoutingFiles(host.context)
    }

    override val mapCompanion: MapCompanion? get() = files

    override val routeProvider: RouteProvider = object : RouteProvider {
        override val label = "Offline"
        override val online = false
        override fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Route = compute(from, to, profile, headingDeg, avoid, 0)

        override fun routes(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Sequence<Route> = sequence {
            yield(route(from, to, profile, headingDeg, avoid))
            // Out of time or memory for the second one: the best one is still good
            val other = try { compute(from, to, profile, headingDeg, avoid, 1) } catch (e: RoutingException) { Log.i("Routing", "no other route", e); null }
            if (other != null) yield(other)
        }

        private fun compute(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid, alternative: Int): Route {
            val c = context; val f = files
            if (c == null || f == null) throw RoutingException("Offline routing is not ready – try again")
            val answer = RoutingClient.route(c, from, to, BRouterProfiles.apply(profileText(c, profile), profile, avoid), headingDeg, RoadBlock.nogos(avoid.blocked), alternative)
            answer.error?.let { error ->
                val missing = BRouterFormat.missingTile(error) ?: throw BRouterFormat.error(error)
                // BRouter names only the first one it misses: the others on the way are needed in any case
                val all = (listOf(missing) + RoutingTiles.along(from, to)).distinct().filter { it !in f.stored() && f.exists(it) }
                throw RoutingException(BRouterFormat.errorText(error), missingFiles = all)
            }
            return BRouterFormat.parse(answer.text)
        }
        override fun cancel() = RoutingClient.cancel()
    }

    private fun profileText(c: Context, p: RouteProfile): String = c.assets.open("brouter/${BRouterProfiles.file(p)}").bufferedReader().use { it.readText() }

    /** Never shown: always on, nothing to set up. */
    @Composable
    override fun Page(host: ModuleHost) = Unit
}
