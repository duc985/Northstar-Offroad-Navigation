package app.northstar.map

import android.content.Context
import android.net.Uri
import app.northstar.download.Downloader
import org.mapsforge.map.android.hills.DemFolderAndroidContent
import org.mapsforge.map.layer.hills.DemFolder
import org.mapsforge.map.layer.hills.DemFolderFS
import java.io.File

/**
 * Elevation data (*.hgt, also zipped) for hillshading and elevation profiles: a folder the user chose,
 * otherwise the tiles downloaded into the app folder (files/dem: SRTM; files/dem/usgs: USGS 3DEP for the USA,
 * which replaces the SRTM tile of the same name – Mapsforge reads the subfolder too).
 */
object Terrain {
    /** Subfolder of [downloadDir] with the tiles converted from USGS 3DEP, and `<tile>.none` for "3DEP has none". */
    const val USGS_DIR = Downloader.USGS_DIR
    const val NO_USGS = Downloader.NO_USGS

    fun downloadDir(context: Context): File = File(requireNotNull(context.getExternalFilesDir(null)), "dem").apply { mkdirs() }

    fun usgsDir(downloadDir: File) = File(downloadDir, USGS_DIR)

    /** Downloaded tiles (name → file), e.g. "N46E013"; a 3DEP tile wins over an SRTM one. */
    fun downloaded(context: Context): Map<String, File> {
        val dir = downloadDir(context)
        return tiles(dir) + tiles(usgsDir(dir))
    }

    /** Tiles 3DEP is done with: converted, or known to have no 3DEP data (then SRTM is used). */
    fun usgsDone(context: Context): Set<String> =
        usgsDir(downloadDir(context)).listFiles { f -> f.isFile && (f.name.endsWith(".zip") || f.name.endsWith(NO_USGS)) }.orEmpty()
            .mapTo(HashSet()) { it.name.substringBefore('.') }

    /** Tiles converted from 3DEP. */
    fun usgsStored(context: Context): Set<String> = tiles(usgsDir(downloadDir(context))).keys

    private fun tiles(dir: File): Map<String, File> =
        dir.listFiles { f -> f.isFile && (f.name.endsWith(".zip") || f.name.endsWith(".hgt")) }.orEmpty()
            .associateBy { it.name.substringBefore('.') }

    fun folder(context: Context, chosen: Uri?): DemFolder? = when {
        chosen != null -> DemFolderAndroidContent(chosen, context, context.contentResolver)
        downloaded(context).isNotEmpty() -> DemFolderFS(downloadDir(context))
        else -> null
    }
}
