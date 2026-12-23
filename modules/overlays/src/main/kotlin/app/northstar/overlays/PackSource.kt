package app.northstar.overlays

import android.content.Context
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Where the packs come from: the public repository with the packs, and the list this version of the app brings. */
internal object PackSource {
    private const val BASE = "https://raw.githubusercontent.com/duc985/northstar-overlays/main/"

    fun store(context: Context) = PackStore(
        File(context.getExternalFilesDir(null) ?: context.filesDir, "overlays"),
        bundled = { context.assets.open("overlays/manifest.json").use { it.readBytes() }.decodeToString() },
        open = ::open,
    )

    private fun open(path: String): InputStream {
        val con = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000
            instanceFollowRedirects = false // the files are right there; nothing may lead to another server
            setRequestProperty("User-Agent", "Northstar-Navigator")
        }
        try {
            if (con.responseCode != 200) throw IOException("the server answered ${con.responseCode}")
            return object : FilterInputStream(con.inputStream) {
                override fun close() { runCatching { super.close() }; con.disconnect() }
            }
        } catch (e: Exception) {
            con.disconnect(); throw e
        }
    }
}
