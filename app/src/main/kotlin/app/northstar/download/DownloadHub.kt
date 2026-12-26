package app.northstar.download

import app.northstar.core.download.CatalogMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What to download: a map from the catalog, the elevation tiles or the routing files for an area. */
sealed class DownloadRequest {
    abstract val id: String
    abstract val title: String

    /** [companions]: with the files other functions need for its area (routing files). */
    data class OamMap(val map: CatalogMap, val companions: Boolean = true) : DownloadRequest() {
        override val id get() = "map:" + map.url
        override val title get() = map.name
    }

    /** OpenAndroMaps overview map (raster, low zoom levels) – replaces an installed one. */
    data class Overview(val choice: OverviewMaps.Choice) : DownloadRequest() {
        override val id get() = "overview:" + choice.file
        override val title get() = "World map · " + choice.title
    }

    /** [usgs]: US tiles from USGS 3DEP (Settings "usgsElevation"), the rest from SRTM. */
    data class Terrain(val forMap: String, val tiles: List<String>, val usgs: Boolean = false) : DownloadRequest() {
        override val id get() = "dem:$forMap"
        override val title get() = "Elevation data $forMap"
    }

    /** Files of a module for the area of a map or a route ([app.northstar.module.MapCompanion]); [what]: its title. */
    data class Companion(val what: String, val forMap: String, val names: List<String>) : DownloadRequest() {
        /** Two routes need different files: the second download must not count as the first one. */
        override val id get() = "companion:$forMap" + if (forMap == FOR_ROUTE) names.joinToString(",", ":") else ""
        override val title get() = "$what $forMap"

        companion object {
            /** [forMap] of the files a route needs. */
            const val FOR_ROUTE = "for this route"
        }
    }
}

enum class Phase { QUEUED, DOWNLOADING, UNPACKING, DONE, FAILED }

data class DownloadJob(
    val request: DownloadRequest,
    val phase: Phase,
    /** Bytes (maps) or tiles (elevation) done / total; total 0 = unknown. */
    val done: Long = 0,
    val total: Long = 0,
    val error: String? = null,
) {
    val id get() = request.id
    val active get() = phase == Phase.QUEUED || phase == Phase.DOWNLOADING || phase == Phase.UNPACKING
}

/** The download that brings all module files [names] (a map or another route may need more of them): the running one, else the latest. */
fun List<DownloadJob>.bringing(names: List<String>): DownloadJob? =
    filter { j -> (j.request as? DownloadRequest.Companion)?.names?.containsAll(names) == true }.let { all -> all.firstOrNull { it.active } ?: all.lastOrNull() }

/** Download state for the UI (published by [DownloadService]). */
object DownloadHub {
    private val _jobs = MutableStateFlow<List<DownloadJob>>(emptyList())
    val jobs: StateFlow<List<DownloadJob>> = _jobs.asStateFlow()

    private val _installed = MutableStateFlow(0)
    /** Increases whenever a map or elevation data was installed – the map screen reloads. */
    val installed: StateFlow<Int> = _installed.asStateFlow()

    internal fun put(job: DownloadJob) = _jobs.update { list -> list.filterNot { it.id == job.id } + job }
    internal fun installedOne() = _installed.update { it + 1 }

    /** Removes finished/failed entries from the list (the user saw them). */
    fun clearFinished() = _jobs.update { list -> list.filter { it.active } }
}
