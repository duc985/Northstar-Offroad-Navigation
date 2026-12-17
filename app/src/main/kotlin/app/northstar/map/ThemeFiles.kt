package app.northstar.map

import android.content.Context
import android.net.Uri
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.model.DisplayModel
import org.mapsforge.map.rendertheme.rule.RenderThemeHandler
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Map themes the rider imported as .zip (e.g. Gravelate, Voluntary – not bundled, see licenses), stored in
 * files/themes. The files are untrusted: size limits against zip bombs, and the theme must parse.
 */
object ThemeFiles {
    private const val MAX_ZIP_BYTES = 30L shl 20
    private const val MAX_UNPACKED_BYTES = 120L shl 20
    private const val MAX_ENTRIES = 5000

    /** Imported theme ids (newest first). */
    fun imported(context: Context): List<String> =
        dir(context).listFiles { f -> f.isFile && f.name.endsWith(".zip") }.orEmpty()
            .sortedByDescending { it.lastModified() }.map { ThemeId.FILE_PREFIX + it.name }

    fun file(context: Context, id: String): File = File(dir(context), id.removePrefix(ThemeId.FILE_PREFIX))

    fun delete(context: Context, id: String) {
        if (ThemeId.isImported(id)) file(context, id).takeIf { it.parentFile == dir(context) }?.delete()
    }

    /**
     * Copies a theme .zip (e.g. Gravelate, Voluntary) into the app after checking it: size limits, and it must
     * contain a render theme (.xml) that loads. Returns the new theme id or an error text.
     */
    fun import(context: Context, uri: Uri, displayName: String?): Result<String> = runCatching {
        val base = (displayName ?: "theme").substringAfterLast('/').removeSuffix(".zip").replace(Regex("[^A-Za-z0-9 ._-]+"), "_").trim().take(60).ifEmpty { "theme" }
        val tmp = File(context.cacheDir, "theme-import.zip")
        context.contentResolver.openInputStream(uri)!!.use { input ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024); var total = 0L
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    total += n
                    require(total <= MAX_ZIP_BYTES) { "File too large for a map theme" }
                    out.write(buf, 0, n)
                }
            }
        }
        try {
            // Unpacked size and entry count, before mapsforge reads it into memory
            var unpacked = 0L; var count = 0; var hasXml = false
            ZipInputStream(tmp.inputStream()).use { zip ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val e = zip.nextEntry ?: break
                    require(++count <= MAX_ENTRIES) { "Too many files in the zip" }
                    if (e.name.endsWith(".xml", ignoreCase = true)) hasXml = true
                    while (true) {
                        val n = zip.read(buf); if (n < 0) break
                        unpacked += n
                        require(unpacked <= MAX_UNPACKED_BYTES) { "Zip unpacks too large" }
                    }
                }
            }
            require(hasXml) { "No map theme (.xml) in this zip" }
            // Must parse as a render theme
            runCatching {
                RenderThemeHandler.getRenderTheme(AndroidGraphicFactory.INSTANCE, DisplayModel(), ThemeLoader.loadZip(tmp.inputStream(), null)).destroy()
            }.getOrElse { throw IllegalArgumentException("Not a valid map theme: ${it.message}", it) }
            val target = File(dir(context), "$base.zip")
            tmp.copyTo(target, overwrite = true)
            ThemeId.FILE_PREFIX + target.name
        } finally {
            tmp.delete()
        }
    }

    private fun dir(context: Context) = File(context.filesDir, "themes").apply { mkdirs() }
}