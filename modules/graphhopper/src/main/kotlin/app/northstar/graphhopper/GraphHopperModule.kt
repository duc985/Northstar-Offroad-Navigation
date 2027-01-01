package app.northstar.graphhopper

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import app.northstar.module.settingsPrefs
import app.northstar.ui.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.northstar.core.GeoPoint
import app.northstar.core.route.GraphHopperFormat
import app.northstar.core.route.GraphHopperRequest
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteProfile
import app.northstar.core.route.RoutingException
import app.northstar.core.search.NamedPlace
import app.northstar.module.NorthstarModule
import app.northstar.module.ModuleHost
import app.northstar.module.PlaceSearchProvider
import app.northstar.module.RouteProvider
import app.northstar.ui.Hint
import app.northstar.ui.NorthstarIcons
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Module "Online routing": routes and address search from the GraphHopper Directions API with the rider's own API
 * key (free plan: non-commercial, limited requests per day). Only asks graphhopper.com when the rider asks for it.
 */
@SuppressLint("StaticFieldLeak") // application context only
object GraphHopperModule : NorthstarModule() {
    override val id = "graphhopper"
    override val title = "Online routing"
    override val description = "Navigate and search addresses online (GraphHopper, own API key)"
    override val icon = NorthstarIcons.Route

    private var context: Context? = null
    private fun prefs(c: Context) = c.settingsPrefs("graphhopper")
    private fun key(): String {
        val c = context ?: throw RoutingException("Online routing is switched off")
        return prefs(c).getString(KEY_API, null)?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw RoutingException("No GraphHopper API key – enter it in Settings → Functions → Online routing")
    }

    override fun onEnable(host: ModuleHost) { context = host.context }
    override fun onDisable() { context = null }

    override val routeProvider: RouteProvider = object : RouteProvider {
        override val label = "Online"
        override val online = true
        override fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Route = GraphHopperFormat.parseRoute(ask(from, to, profile, avoid, others = false))

        /** One request for all of them. */
        override fun routes(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Sequence<Route> =
            sequence { yieldAll(GraphHopperFormat.parseRoutes(ask(from, to, profile, avoid, others = true))) }

        private fun ask(from: GeoPoint, to: GeoPoint, profile: RouteProfile, avoid: RouteAvoid, others: Boolean): String {
            // Avoiding needs a custom model, which only the POST request takes (flexible mode: paid plans only)
            if (avoid.any) return post("route", GraphHopperRequest.routeBody(from, to, profile, avoid, others))
            val q = buildString {
                append("point=").append(pt(from)).append("&point=").append(pt(to))
                append("&profile=").append(GraphHopperFormat.profile(profile))
                append("&locale=en&instructions=true&calc_points=true&points_encoded=false&elevation=false")
                if (others) for ((k, v) in GraphHopperRequest.OTHERS) append("&").append(k).append("=").append(v)
            }
            return get("route", q)
        }
    }

    override val placeSearch: PlaceSearchProvider = object : PlaceSearchProvider {
        override val label = "Online"
        override fun search(query: String, near: GeoPoint, limit: Int): List<NamedPlace> {
            val q = "q=${enc(query.take(100))}&locale=${Locale.getDefault().language.take(2).ifEmpty { "en" }}" +
                "&limit=${limit.coerceIn(1, 10)}&point=${pt(near)}"
            return GraphHopperFormat.parseGeocode(get("geocode", q))
        }
    }

    private fun pt(p: GeoPoint) = String.format(Locale.US, "%.6f,%.6f", p.lat, p.lon)
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** GET https://graphhopper.com/api/1/[path]?[query]&key=… – the answer text; errors as [RoutingException]. */
    private fun get(path: String, query: String): String = request(URL("https://graphhopper.com/api/1/$path?$query&key=${enc(key())}"), null)

    /** POST [json] to https://graphhopper.com/api/1/[path]?key=… – the answer text; errors as [RoutingException]. */
    private fun post(path: String, json: String): String = request(URL("https://graphhopper.com/api/1/$path?key=${enc(key())}"), json)

    private fun request(url: URL, json: String?): String {
        val con = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (json != null) {
                con.requestMethod = "POST"
                con.doOutput = true
                con.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                try { con.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) } } catch (e: IOException) { throw RoutingException("No internet connection to GraphHopper", e) }
            }
            val code = try { con.responseCode } catch (e: IOException) { throw RoutingException("No internet connection to GraphHopper", e) }
            val stream = (if (code in 200..299) con.inputStream else con.errorStream)
            val text = stream?.use { readLimited(it) }.orEmpty()
            if (code in 200..299) return text
            val msg = GraphHopperFormat.errorMessage(text)
            throw RoutingException(
                when {
                    GraphHopperFormat.needsPaidPlan(msg) -> "GraphHopper: “Avoid” and “Road blocked” need a paid plan – switch it off or route offline"
                    code == 401 -> "GraphHopper: API key not accepted"
                    code == 429 -> "GraphHopper: request limit reached (free plan: per day / per minute)"
                    else -> "GraphHopper: ${msg ?: "error $code"}"
                },
            )
        } catch (e: IOException) {
            throw RoutingException("GraphHopper: connection failed (${e.javaClass.simpleName})", e)
        } finally {
            con.disconnect()
        }
    }

    private fun readLimited(input: java.io.InputStream): String {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(32 * 1024)
        while (true) {
            val n = input.read(buf); if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > MAX_ANSWER_BYTES) throw RoutingException("GraphHopper: answer too large")
        }
        return out.toString("UTF-8")
    }

    @Composable
    override fun Page(host: ModuleHost) {
        val ctx = LocalContext.current
        var apiKey by remember { mutableStateOf(prefs(ctx).getString(KEY_API, "").orEmpty()) }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Hint("Routes and address search from GraphHopper (graphhopper.com) – needs internet and your own API key. Northstar asks GraphHopper only when you tap \"Online\" at Navigate or in the search.")
            OutlinedTextField(
                apiKey,
                { v -> apiKey = v.filter { !it.isWhitespace() }.take(100); prefs(ctx).edit().putString(KEY_API, apiKey).apply() },
                label = { Text("GraphHopper API key") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(onClick = {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://graphhopper.com/dashboard/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) { Text("Get a free key (graphhopper.com)") }
            Hint("\"Avoid motorways\" and \"Avoid toll roads\" (in the profile menu at Navigate) need a paid GraphHopper plan online: with a free key GraphHopper refuses such routes. Offline they work without a plan.")
            Hint("Free plan: non-commercial use, a limited number of requests per day. Every route, every recalculation after leaving the route and every online search counts.")
            Hint("Profiles: the free plan has no motorcycle profile – \"Road\" uses the car profile, \"Offroad\" the bike profile (may use cycle paths that are closed to motorcycles: watch the signs).")
            Hint("Routing and search: powered by GraphHopper API (graphhopper.com), map data © OpenStreetMap contributors (ODbL).")
        }
    }

    private const val KEY_API = "api_key"
    private const val MAX_ANSWER_BYTES = 20_000_000
}
