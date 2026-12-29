package app.northstar.recording

import android.content.Context
import android.os.SystemClock
import android.util.Log
import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.GpxRecording
import app.northstar.core.gpx.GpxRename
import app.northstar.core.gpx.RecordedWaypoints
import app.northstar.core.gpx.RecordingFilter
import app.northstar.core.gpx.RecordingStats
import app.northstar.core.gpx.TrackCleaner
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.LastFix
import app.northstar.core.nav.GpsStart
import app.northstar.core.units
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import androidx.core.content.edit

/**
 * Records the ridden track as GPX into `files/recordings/`. Runs with every fix of the GPS service,
 * so it continues with the screen off and in the background. Every point is written and flushed at
 * once; a recording interrupted by a crash or an empty battery continues in the same file (new
 * segment) at the next start, until the rider stops it. Paused, it takes no points and goes on in a new
 * segment; the pause survives a restart too. Waypoints: core RecordedWaypoints. On a full storage it says so, tries
 * again with every point and goes on in a new segment as soon as there is space.
 *
 * Threads: fixes, start and stop come from the main thread; continuing a recording at app start reads
 * the file in the background. The UI never waits for that: the recording shows as running ("continuing")
 * at once, and the lock is only held for short file writes.
 */
object TrackRecorder {
    private const val TAG = "TrackRecorder"
    private const val PREFS = "recording"
    private const val KEY_FILE = "file"
    private const val KEY_STARTED = "startedAt"
    private const val KEY_PAUSED = "paused"
    /** A waypoint needs a position not older than this. */
    private const val WAYPOINT_FIX_MS = LastFix.CURRENT_MS
    private const val LENGTHS = "recording_lengths"
    const val CLEAN_SUFFIX = " clean"
    private const val CLEAN_TITLE = " (cleaned)"

    /**
     * [resuming]: an interrupted recording is being read back – distance not known yet. [failed]: the last point or
     * waypoint could not be written (storage full); every new point tries again.
     */
    data class Stats(
        val file: File, val startedAtMs: Long, val distanceM: Double, val points: Int,
        val resuming: Boolean = false, val failed: Boolean = false,
    )

    private val _stats = MutableStateFlow<Stats?>(null)
    /** Current recording (null = not recording). Changes with every recorded point. */
    val stats: StateFlow<Stats?> = _stats.asStateFlow()
    private val _recording = MutableStateFlow(false)
    /** Only on/off – for screens that don't need the numbers (no recomposition per point). */
    val recording: StateFlow<Boolean> = _recording.asStateFlow()

    private val _paused = MutableStateFlow(false)
    /** The running recording is paused (never true without one). */
    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    /** Recorded positions for the map (breadcrumb). */
    val path = RecordedPath()
    /** Waypoints of the running recording for the map. */
    @Volatile var waypoints: List<GeoPoint> = emptyList()
        private set

    /** Record simulated rides too (debug builds, for testing). */
    var recordSimulated = false
    private lateinit var appContext: Context
    /** Writes to the recording and its waypoints. Replaced in tests (full storage). */
    internal var append: (File, String) -> Unit = GpxRecording::append
    private var filter = RecordingFilter()
    private val lock = Any()
    private val gpsStart = GpsStart()
    /** Latest position, recorded or not, and when it arrived. */
    private var lastFix: GpsFix? = null
    private var lastFixAtMs = 0L
    internal var clock: () -> Long = SystemClock::elapsedRealtime

    fun dir(context: Context) = File(context.filesDir, "recordings").apply { mkdirs() }

    /** Module switched on (also at every app start): continue a recording that was not stopped (crash, battery, Quit). */
    fun init(context: Context) {
        appContext = context.applicationContext
        if (_recording.value) return
        val name = prefs().getString(KEY_FILE, null) ?: return
        val file = File(dir(appContext), name)
        if (!file.exists()) { prefs().edit { clear() }; return }
        val started = prefs().getLong(KEY_STARTED, file.lastModified())
        // Shown as running right away; reading a long recording back takes a moment – in the background
        _stats.value = Stats(file, started, 0.0, 0, resuming = true)
        _paused.value = prefs().getBoolean(KEY_PAUSED, false)
        _recording.value = true
        thread(name = "recording-resume") {
            val segments = runCatching {
                GpxRecording.repairTail(file)
                file.bufferedReader().useLines { GpxRecording.readSegments(it) }
            }.onFailure { Log.e(TAG, "cannot read recording $file", it) }.getOrDefault(emptyList())
            val marks = runCatching { RecordedWaypoints.fileFor(file).takeIf { it.exists() }?.useLines { RecordedWaypoints.positions(it) } }.getOrNull().orEmpty()
            synchronized(lock) {
                // Stopped while it was being read? Then stop() has finished the file already
                if (_stats.value?.file != file) return@thread
                filter = RecordingFilter().apply { resume(segments) }
                path.reset(segments)
                if (waypoints.isEmpty()) waypoints = marks // else one was set meanwhile: that read the file itself
                _stats.value = Stats(file, started, filter.distanceM, segments.sumOf { it.size })
            }
        }
    }

    /** Returns false if the file can't be written (storage full) – then nothing is recorded. */
    fun start(): Boolean {
        if (_recording.value) return true // also while an interrupted one is being continued
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date(now))
            val file = uniqueFile("Ride_$stamp")
            val title = "Ride " + SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(now))
            try {
                append(file, GpxRecording.header(title))
            } catch (e: Exception) {
                Log.e(TAG, "cannot start recording", e); file.delete(); return false
            }
            filter = RecordingFilter()
            path.reset(emptyList())
            waypoints = emptyList()
            prefs().edit { putString(KEY_FILE, file.name).putLong(KEY_STARTED, now) }
            _stats.value = Stats(file, now, 0.0, 0)
            _paused.value = false
            _recording.value = true
            return true
        }
    }

    /** Pauses the running recording or goes on with it: no points meanwhile, no line and no distance across the gap. */
    fun setPaused(on: Boolean) {
        synchronized(lock) {
            if (!_recording.value || _paused.value == on) return
            if (on) filter.pause()
            prefs().edit { putBoolean(KEY_PAUSED, on) }
            _paused.value = on
        }
    }

    /**
     * Marks the current position in the running recording (also while it is paused), named by the time like the remote's
     * waypoints: "WP 14:32". Returns the name, or null without a current position or space ([Stats.failed]).
     */
    fun addWaypoint(): String? = synchronized(lock) {
        val s = _stats.value ?: return null
        val fix = lastFix?.takeIf { clock() - lastFixAtMs <= WAYPOINT_FIX_MS } ?: return null
        val now = System.currentTimeMillis()
        val name = "WP ${units.clock(now)}"
        val description = "Marked " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(now))
        try {
            val side = RecordedWaypoints.fileFor(s.file)
            if (side.exists()) GpxRecording.repairTail(side)
            append(side, RecordedWaypoints.line(fix.lat, fix.lon, fix.altitudeM, fix.timeMillis, name, description))
            waypoints = side.useLines { RecordedWaypoints.positions(it) }
        } catch (e: Exception) {
            Log.e(TAG, "writing waypoint", e)
            if (e is IOException) _stats.value = s.copy(failed = true)
            return null
        }
        name
    }

    /** Finishes the file (valid GPX). Returns it, or null if nothing was recorded (then it is deleted). */
    fun stop(): File? = synchronized(lock) {
        val s = _stats.value ?: return null
        val marked = RecordedWaypoints.fileFor(s.file).exists()
        runCatching {
            GpxRecording.repairTail(s.file) // still being continued in the background: maybe not repaired yet
            RecordedWaypoints.finish(s.file, makeRoom = true, append)
        }.onFailure { Log.e(TAG, "closing recording – finished later, see finishLeftovers", it) }
        prefs().edit { clear() }
        _stats.value = null
        _recording.value = false
        _paused.value = false
        waypoints = emptyList()
        path.reset(emptyList())
        // Still being continued: count what the file holds (unreadable → keep the file rather than lose a ride)
        val points = if (s.resuming) runCatching { s.file.bufferedReader().useLines { GpxRecording.readPoints(it) }.size }.getOrDefault(2) else s.points
        // A ride without a track but with a waypoint is worth keeping
        if (points < 2 && !marked) { s.file.delete(); null } else s.file.also {
            // Without its end (storage full) it gets the cleaned copy when it is finished, see finishLeftovers
            if (runCatching { GpxRecording.isFinished(it) }.getOrDefault(false)) cleaning = thread(name = "recording-clean") { writeCleaned(it) }
        }
    }

    /** Writes the cleaned copy of the last finished recording (tests wait for it). */
    internal var cleaning: Thread? = null
        private set

    /**
     * Beside the recording as it was received, a copy without GPS jumps (core TrackCleaner): "Ride_… clean.gpx". Takes a
     * moment for a long ride. The recording itself is never changed. Only of a finished recording: finishing moves the
     * waypoints into the file, and must not meet a second writer.
     */
    private fun writeCleaned(raw: File) {
        val target = File(raw.parentFile, raw.nameWithoutExtension + CLEAN_SUFFIX + ".gpx")
        // Named after the copy: "<recording>.gpx.tmp" belongs to RecordedWaypoints.finish
        val tmp = File(raw.parentFile, target.name + ".tmp")
        runCatching {
            val clean = raw.bufferedReader().useLines { TrackCleaner.clean(it, title(raw) + CLEAN_TITLE) } ?: return
            tmp.writeText(clean.gpx)
            check(tmp.renameTo(target)) { "rename failed" }
            Log.i(TAG, "cleaned copy: ${clean.removed} points taken out")
        }.onFailure { Log.e(TAG, "cleaned copy of $raw", it); tmp.delete() }
    }

    /**
     * Every fix of the GPS service (also while not recording: it tells when the GPS started). Simulated rides only with
     * [recordSimulated]. Not in the first seconds after a GPS start ([GpsStart.settling]): the receiver can be kilometers
     * off then – neither points nor waypoints.
     */
    fun onFix(fix: GpsFix) {
        val settling = synchronized(gpsStart) { gpsStart.update(fix.receivedAtMs); gpsStart.settling }
        if (!_recording.value || (fix.simulated && !recordSimulated) || settling) return
        synchronized(lock) {
            lastFix = fix; lastFixAtMs = clock()
            if (_paused.value) return
            val s = _stats.value ?: return
            if (s.resuming) return // still being continued
            val newSegment = filter.startsSegment
            if (!filter.accept(fix.lat, fix.lon, fix.accuracyM, fix.timeMillis)) return
            val point = GpxRecording.point(fix.lat, fix.lon, fix.altitudeM, fix.timeMillis)
            try {
                // After a pause, a restart or a full storage (the very first segment is opened by the header)
                append(s.file, if (newSegment && path.size > 0) GpxRecording.SEGMENT_BREAK + point else point)
            } catch (e: Exception) {
                // Shown to the rider; the next point tries again, in a new segment (no line across the gap)
                if (!s.failed) Log.e(TAG, "writing point", e)
                filter.interrupt(s.distanceM)
                _stats.value = s.copy(failed = true)
                return
            }
            path.add(fix.lat, fix.lon, newSegment)
            _stats.value = s.copy(distanceM = filter.distanceM, points = s.points + 1, failed = false)
        }
    }

    /** Finished recordings, newest first (the running one is not included). Reads and may write files – not on the main thread. */
    fun list(context: Context): List<File> {
        finishLeftovers(context)
        val running = _stats.value?.file
        return dir(context).listFiles { f -> f.isFile && f.name.endsWith(".gpx") && f != running }.orEmpty()
            .sortedByDescending { it.lastModified() }
    }

    /** Recordings left without an end (not even that fitted on the full storage) – tried again whenever they are listed. */
    private fun finishLeftovers(context: Context) {
        val finished = synchronized(lock) {
            val running = _stats.value?.file?.name ?: context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_FILE, null)
            dir(context).listFiles { f -> f.length() > 0 && f.name.startsWith("Ride_") && f.name.endsWith(".gpx") && f.name != running }.orEmpty().filter { f ->
                runCatching {
                    !GpxRecording.isFinished(f) && run { GpxRecording.repairTail(f); RecordedWaypoints.finish(f, makeRoom = false, append); true }
                }.onFailure { Log.w(TAG, "cannot finish ${f.name}", it) }.getOrDefault(false)
            }
        }
        finished.forEach(::writeCleaned) // without the lock: the next fix must not wait for it
    }

    /**
     * Length of a finished recording in meters (within segments). Remembered per file and modification
     * time – reading long recordings again each time the menu opens takes seconds.
     */
    fun lengthM(context: Context, file: File): Double {
        val cache = context.getSharedPreferences(LENGTHS, Context.MODE_PRIVATE)
        val stamp = "${file.lastModified()}:${file.length()}"
        cache.getString(file.name, null)?.split(';')?.takeIf { it.size == 2 && it[0] == stamp }?.let { return it[1].toDouble() }
        val segments = file.bufferedReader().useLines { GpxRecording.readSegments(it) }
        val m = segments.sumOf { s -> s.zipWithNext { a, b -> distanceMeters(a, b) }.sum() }
        cache.edit { putString(file.name, "$stamp;$m") }
        return m
    }

    /** Name of a recording as shown in the lists: the one in the file, else the file's own. */
    fun title(file: File): String = runCatching { file.bufferedReader().useLines { GpxRecording.readName(it) } }.getOrNull()
        ?: file.nameWithoutExtension.replace('_', ' ')

    /** Figures of a finished recording. Reads the whole file – not on the main thread. */
    fun info(file: File): RecordingStats = file.bufferedReader().useLines { RecordingStats.read(it) }

    /** Called after a recording got a new name (old file, new file) – the app renames its copy in the sync folder. */
    var onRenamed: (old: File, new: File) -> Unit = { _, _ -> }

    /**
     * Gives a finished recording the name [title], in the GPX and as file name (unique in the folder); its cleaned copy
     * goes with it. The date stays. Returns the new file; throws if it can't be written (then nothing changed). Not on
     * the main thread.
     */
    fun rename(context: Context, file: File, title: String): File {
        val name = title.trim()
        require(name.isNotEmpty()) { "empty name" }
        cleaning?.join() // its cleaned copy may still be on the way
        check(file != _stats.value?.file && GpxRecording.isFinished(file)) { "recording not finished" }
        val clean = File(file.parentFile, file.nameWithoutExtension + CLEAN_SUFFIX + ".gpx").takeIf { it.exists() }
        val base = name.replace(Regex("[^A-Za-z0-9._ -]"), "_").trimStart('.').ifBlank { "Ride" }
        fun cleanOf(f: File) = File(f.parentFile, f.nameWithoutExtension + CLEAN_SUFFIX + ".gpx")
        fun free(f: File, own: File?) = f == own || !f.exists()
        var target = File(file.parentFile, "$base.gpx"); var n = 2
        while (!free(target, file) || (clean != null && !free(cleanOf(target), clean))) target = File(file.parentFile, "$base (${n++}).gpx")
        renameFile(context, file, target, name)
        if (clean != null) runCatching { renameFile(context, clean, cleanOf(target), name + CLEAN_TITLE) }
            .onFailure { Log.e(TAG, "cannot rename the cleaned copy ${clean.name}", it) }
        return target
    }

    private fun renameFile(context: Context, file: File, target: File, title: String) {
        val date = file.lastModified()
        val tmp = File(file.parentFile, file.name + ".tmp")
        try {
            tmp.writeText(GpxRename.rename(file.readText(), title))
            tmp.setLastModified(date) // the lists show and sort by it
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            tmp.delete(); throw e
        }
        if (target != file) delete(context, file)
        runCatching { onRenamed(file, target) }.onFailure { Log.w(TAG, "after renaming ${file.name}", it) }
    }

    fun delete(context: Context, file: File) {
        file.delete()
        RecordedWaypoints.fileFor(file).delete() // left if it could not be finished
        context.getSharedPreferences(LENGTHS, Context.MODE_PRIVATE).edit { remove(file.name) }
    }

    private fun prefs() = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun uniqueFile(base: String): File {
        val d = dir(appContext)
        var f = File(d, "$base.gpx"); var n = 2
        while (f.exists()) f = File(d, "$base (${n++}).gpx")
        return f
    }
}
