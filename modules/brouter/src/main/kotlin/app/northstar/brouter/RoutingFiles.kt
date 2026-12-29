package app.northstar.brouter

import android.content.Context
import app.northstar.core.route.RoutingRegions
import app.northstar.module.CompanionFile
import app.northstar.module.MapCompanion

/** The routing files that belong to the maps: which ones a map needs ([regions]) and the ones on the device ([store]). */
internal class RoutingFiles(private val store: SegmentStore, readRegions: () -> RoutingRegions) : MapCompanion {
    constructor(c: Context) : this(
        SegmentStore(SegmentStore.dir(c), verify = { RoutingClient.check(c, it) }),
        { RoutingRegions.parse(c.assets.open("brouter/regions.txt").bufferedReader().use { it.readText() }) },
    )

    private val regions by lazy(readRegions)

    fun exists(name: String) = regions.exists(name)

    override val title = "Routing files"
    override fun filesFor(mapName: String, bounds: DoubleArray) = regions.forMap(mapName, bounds)
    override fun stored() = store.list().associate { it.name to CompanionFile(it.bytes, it.downloadedMs) }
    override fun estimateBytes(name: String) = regions.mb(name) * 1_000_000L
    override fun download(name: String, check: () -> Unit, progress: (done: Long, total: Long) -> Unit) = store.download(name, check, progress)
    override fun discardPartial(name: String) = store.discardPartial(name)
    override fun delete(name: String) = store.delete(name)
}
