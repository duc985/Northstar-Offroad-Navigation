package app.northstar.overlays

import android.database.sqlite.SQLiteDatabase
import app.northstar.core.overlay.OverlayPack
import app.northstar.core.overlay.OverlayTile
import app.northstar.core.publiclands.TileKey
import java.io.Closeable
import java.io.File

/** Reads the transparent tiles of an installed pack (MBTiles: a SQLite file). Safe to close while the map draws. */
internal class PackTiles(val pack: OverlayPack, file: File) : Closeable {
    private val db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
    private var closed = false

    /** PNG of the tile, null if the pack has none there (nothing to draw) or it is not a tile image. */
    @Synchronized
    fun read(t: TileKey): ByteArray? {
        if (closed) return null
        val row = (1 shl t.z) - 1 - t.y // MBTiles rows count from the south
        // The length limit is part of the query: an oversized blob is never loaded
        return db.rawQuery(
            "SELECT tile_data FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=? AND length(tile_data)<=${OverlayTile.MAX_BYTES}",
            arrayOf(t.z.toString(), t.x.toString(), row.toString()),
        ).use { c -> if (c.moveToFirst()) c.getBlob(0) else null }?.takeIf { OverlayTile.isValid(it, pack.tilePx) }
    }

    @Synchronized
    override fun close() {
        if (!closed) { closed = true; db.close() }
    }
}
