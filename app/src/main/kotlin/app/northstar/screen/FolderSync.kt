package app.northstar.screen

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.northstar.gpx.GpxRepository
import app.northstar.gpx.SyncFolder
import app.northstar.recording.TrackRecorder
import app.northstar.ridelog.RideLogModule
import app.northstar.settings.SettingsFile
import app.northstar.settings.SettingsSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The synced folder for the GPX page: syncs when the page opens, and on "Sync". */
@Stable
internal class FolderSyncState(private val context: Context, private val tracks: TrackController) {
    private val folder = SyncFolder(context, GpxRepository(context))
    /** Settings of another device or version in the folder just chosen: the rider is asked once whether to use them. */
    var foundSettings by mutableStateOf<SettingsFile.Found?>(null)
    var label by mutableStateOf(folder.label)
        private set
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf<String?>(null)
        private set
    /** [status] tells of something that didn't work: the folder couldn't be read, or single files. */
    var problem by mutableStateOf(false)
        private set
    /** Subfolder of each synced file that lies in one (local file name → "Day 1"): groups on the GPX page. */
    var folders by mutableStateOf(folder.folders)
        private set

    init {
        // Also when it is renamed on the module's own page
        TrackRecorder.onRenamed = { old, new -> folder.renameRecording(old.name, new) }
    }

    /** Takes the picked folder and syncs it right away. */
    suspend fun choose(uri: Uri) {
        if (busy) return
        busy = true
        val ok = withContext(Dispatchers.IO) { runCatching { folder.choose(uri) } }
            .onFailure { Log.w(TAG, "sync folder not usable: $uri", it); problem = true; status = "This folder can't be used: ${it.message?.take(60) ?: it.javaClass.simpleName}" }
            .isSuccess
        label = folder.label
        busy = false
        if (!ok) return
        sync()
        // After a reinstall the settings from before are here
        when (val c = withContext(Dispatchers.IO) { SettingsSync.folderChosen(context) }) {
            SettingsSync.Chosen.Nothing -> Unit
            SettingsSync.Chosen.Restart -> restartWithSettings(context)
            is SettingsSync.Chosen.Ask -> foundSettings = c.found
        }
    }

    /** Renames a file of the track list (and its copy in the sync folder). Returns a message for the rider. */
    suspend fun rename(entry: GpxRepository.Entry, title: String): String {
        sync() // a newer copy in the folder isn't overwritten
        val r = withContext(Dispatchers.IO) { runCatching { folder.rename(entry, title) } }
        folders = folder.folders
        tracks.reloadAll()
        return r.fold(
            { inFolder -> if (inFolder) "Renamed: ${title.trim()}" else "Renamed here – the sync folder's copy couldn't be changed" },
            { Log.w(TAG, "rename failed", it); "Can't rename: ${it.message?.take(60) ?: it.javaClass.simpleName}" },
        )
    }

    /** Renames a finished recording (its copy in the sync folder follows, see [TrackRecorder.onRenamed]). Returns a message for the rider. */
    suspend fun renameRecording(file: File, title: String): String =
        withContext(Dispatchers.IO) { runCatching { TrackRecorder.rename(context, file, title) } }.fold(
            { "Renamed: ${title.trim()}" },
            { Log.w(TAG, "renaming recording failed", it); "Can't rename: ${it.message?.take(60) ?: it.javaClass.simpleName}" },
        )

    /** Adds a place from the search to "My POIs" (synced first, so a newer folder copy isn't overwritten). */
    suspend fun addPoi(place: app.northstar.core.search.NamedPlace): String {
        sync()
        val r = withContext(Dispatchers.IO) { runCatching { folder.addPoi(place.name, place.lat, place.lon, place.kind) } }
        tracks.reloadAll()
        return r.fold(
            { inFolder -> if (inFolder) "Added to ${app.northstar.core.gpx.PoiFile.NAME}: ${place.name}" else "Added here – the sync folder couldn't be written" },
            { Log.w(TAG, "adding POI failed", it); "Can't add the POI: ${it.message?.take(60) ?: it.javaClass.simpleName}" },
        )
    }

    /** File name of the rider's own POI file ("My POIs") in the track list. */
    val ownPoiFile: String get() = folder.ownPoiFile

    /** Gives one POI of a file a new name and/or symbol. Returns a message for the rider. */
    suspend fun changePoi(entry: GpxRepository.Entry, old: app.northstar.core.gpx.Waypoint, new: app.northstar.core.gpx.Waypoint): String {
        sync() // a newer copy in the folder isn't overwritten
        val r = withContext(Dispatchers.IO) { runCatching { folder.changePoi(entry.file.name, old, new) } }
        tracks.reloadAll()
        return r.fold(
            { inFolder -> if (inFolder) "Saved: ${new.name ?: "POI"}" else "Saved here – the sync folder couldn't be written" },
            { Log.w(TAG, "changing POI failed", it); "Can't change the POI: ${it.message?.take(60) ?: it.javaClass.simpleName}" },
        )
    }

    /** Removes one POI from its file; with the last one a file without tracks goes too. Returns a message for the rider. */
    suspend fun removePoi(listed: GpxRepository.Entry, w: app.northstar.core.gpx.Waypoint): String {
        sync() // a newer copy in the folder isn't overwritten
        val entry = tracks.entries.firstOrNull { it.file.name == listed.file.name } ?: listed
        val name = w.name ?: "POI"
        if (entry.gpx.waypoints.singleOrNull() == w && entry.gpx.tracks.isEmpty()) { tracks.delete(entry); return "Deleted: $name" }
        val r = withContext(Dispatchers.IO) { runCatching { folder.removePoi(entry.file.name, w) } }
        tracks.reloadAll()
        if (r.isSuccess) tracks.forgetPoi(entry.file.name, w)
        return r.fold(
            { inFolder -> if (inFolder) "Deleted: $name" else "Deleted here – the sync folder couldn't be written" },
            { Log.w(TAG, "removing POI failed", it); "Can't delete the POI: ${it.message?.take(60) ?: it.javaClass.simpleName}" },
        )
    }

    suspend fun sync() {
        if (busy || folder.label == null) return
        busy = true
        try {
            val r = withContext(Dispatchers.IO) { runCatching { folder.sync(TrackRecorder.list(context), RideLogModule.logFiles(context)) } }
                .onFailure { Log.w(TAG, "sync failed", it) }.getOrNull()
            status = if (r == null) "Sync failed" else describe(r)
            problem = r == null || r.error != null || r.failed + r.unsaved > 0
            folders = folder.folders
            if (r != null && r.changedTracks) tracks.reloadAll()
        } finally {
            busy = false
        }
    }

    private fun describe(r: SyncFolder.Result): String {
        r.error?.let { return it }
        val parts = listOfNotNull(
            "${r.added} new".takeIf { r.added > 0 },
            "${r.updated} updated".takeIf { r.updated > 0 },
            "${r.removed} removed".takeIf { r.removed > 0 },
            (if (r.uploaded == 1) "1 recording saved" else "${r.uploaded} recordings saved").takeIf { r.uploaded > 0 },
            "debug log saved".takeIf { r.logs > 0 },
            "${r.failed} not readable".takeIf { r.failed > 0 },
            "${r.unsaved} not saved in the folder yet".takeIf { r.unsaved > 0 },
        )
        val time = app.northstar.core.units.clock(System.currentTimeMillis())
        return (parts + time).joinToString(" · ")
    }

    private companion object {
        const val TAG = "FolderSync"
    }
}

@Composable
internal fun rememberFolderSync(tracks: TrackController): FolderSyncState {
    val context = LocalContext.current.applicationContext
    return remember { FolderSyncState(context, tracks) }
}

/** At every start: no half GPX file stays in the sync folder if Northstar was ended while writing it ([SyncFolder.finishWrites]). */
@Composable
internal fun FinishFolderWritesAtStart() {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { SyncFolder(context, GpxRepository(context)).finishWrites() }.onFailure { Log.w("FolderSync", "finishing writes failed", it) } }
    }
}
