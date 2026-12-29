package app.northstar.recording

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import app.northstar.core.GeoPoint
import app.northstar.core.gpx.GpxParser
import app.northstar.core.gpx.GpxRecording
import app.northstar.core.gpx.RecordedWaypoints
import app.northstar.core.nav.GpsFix
import app.northstar.module.MapFrame
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Preferences in memory (strings, longs, doubles as strings – what the recorder uses). */
private class Prefs : SharedPreferences {
    val v = HashMap<String, Any?>()
    override fun getAll(): Map<String, *> = HashMap(v)
    override fun getString(k: String, d: String?) = v[k] as String? ?: d
    override fun getStringSet(k: String, d: Set<String>?) = d
    override fun getInt(k: String, d: Int) = v[k] as Int? ?: d
    override fun getLong(k: String, d: Long) = v[k] as Long? ?: d
    override fun getFloat(k: String, d: Float) = v[k] as Float? ?: d
    override fun getBoolean(k: String, d: Boolean) = v[k] as Boolean? ?: d
    override fun contains(k: String) = k in v
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun edit() = object : SharedPreferences.Editor {
        val ops = mutableListOf<() -> Unit>()
        override fun putString(k: String, x: String?) = apply { ops += { v[k] = x } }
        override fun putStringSet(k: String, x: Set<String>?) = apply { ops += { v[k] = x } }
        override fun putInt(k: String, x: Int) = apply { ops += { v[k] = x } }
        override fun putLong(k: String, x: Long) = apply { ops += { v[k] = x } }
        override fun putFloat(k: String, x: Float) = apply { ops += { v[k] = x } }
        override fun putBoolean(k: String, x: Boolean) = apply { ops += { v[k] = x } }
        override fun remove(k: String) = apply { ops += { v.remove(k) } }
        override fun clear() = apply { ops += { v.clear() } }
        override fun commit(): Boolean { apply(); return true }
        override fun apply() = ops.forEach { it() }
    }
}

private class Ctx(val root: File) : ContextWrapper(null) {
    val prefs = HashMap<String, Prefs>()
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs.getOrPut(name) { Prefs() }
    override fun getFilesDir() = File(root, "files").apply { mkdirs() }
    override fun getApplicationContext(): Context = this
}

class RecordingTest {
    @TempDir lateinit var tmp: File

    /** All background work ends before the folder is removed – also of a recording stopped earlier in the same test. */
    @AfterTest
    fun waitCleaned() {
        TrackRecorder.append = GpxRecording::append
        TrackRecorder.stop()
        Thread.getAllStackTraces().keys.filter { it.name.startsWith("recording-") }.forEach { it.join() }
    }

    private fun fix(i: Int, accuracy: Double = 5.0) = GpsFix(46.0 + i * 0.0002, 14.0, 10.0, 0.0, accuracy, 1_000_000L + i * 2000L, altitudeM = 300.0 + i)

    /** The GPS started 20 s before [fix] number [i] – the fixes of its first 20 s are not recorded. */
    private fun gpsRunning(i: Int = 0) {
        val t = 1_000_000L + i * 2000L
        TrackRecorder.onFix(fix(i).copy(timeMillis = 0, receivedAtMs = 0)) // whatever ran before: a new start follows
        for (s in t - 20_000 until t step 1000) TrackRecorder.onFix(fix(i).copy(timeMillis = s, receivedAtMs = s))
    }

    private fun waitResumed() {
        val t0 = System.currentTimeMillis()
        while (TrackRecorder.stats.value?.resuming == true && System.currentTimeMillis() - t0 < 5000) Thread.sleep(10)
    }

    @Test
    fun `a ride is recorded as valid GPX, bad fixes left out`() {
        val ctx = Ctx(tmp)
        TrackRecorder.init(ctx)
        assertFalse(TrackRecorder.recording.value)
        TrackRecorder.start()
        assertTrue(TrackRecorder.recording.value)
        gpsRunning()
        for (i in 0 until 5) TrackRecorder.onFix(fix(i))
        TrackRecorder.onFix(fix(5, accuracy = 80.0))
        TrackRecorder.onFix(fix(6).copy(simulated = true))
        val s = assertNotNull(TrackRecorder.stats.value)
        assertEquals(5, s.points)
        assertEquals(4 * 22.2, s.distanceM, 1.0)
        assertEquals(5, TrackRecorder.path.size)

        val file = assertNotNull(TrackRecorder.stop())
        assertFalse(TrackRecorder.recording.value)
        val gpx = file.inputStream().use { GpxParser.parse(it, "x") }
        assertEquals(5, gpx.tracks.single().points.size)
        TrackRecorder.cleaning!!.join()
        val clean = File(file.parentFile, file.nameWithoutExtension + " clean.gpx")
        assertEquals(setOf(file, clean), TrackRecorder.list(ctx).toSet(), "the original and the cleaned copy, nothing else")
        assertEquals(5, clean.inputStream().use { GpxParser.parse(it, "x") }.tracks.single().points.size)
        TrackRecorder.delete(ctx, clean)
        assertEquals(88.9, TrackRecorder.lengthM(ctx, file), 1.0)
        assertEquals(88.9, TrackRecorder.lengthM(ctx, file), 1.0) // from the cache
        TrackRecorder.delete(ctx, file)
        assertTrue(TrackRecorder.list(ctx).isEmpty())
    }

    @Test
    fun `a GPS jump stays in the original and is missing in the cleaned copy`() {
        TrackRecorder.init(Ctx(tmp))
        TrackRecorder.start()
        gpsRunning()
        for (i in 0 until 30) TrackRecorder.onFix(fix(i).let { if (i == 12) it.copy(lon = it.lon + 0.0012) else it }) // 93 m
        val file = assertNotNull(TrackRecorder.stop())
        TrackRecorder.cleaning!!.join()
        fun points(f: File) = f.inputStream().use { GpxParser.parse(it, "x") }.tracks.single().points.size
        assertEquals(30, points(file))
        assertEquals(29, points(File(file.parentFile, file.nameWithoutExtension + " clean.gpx")))
    }

    @Test
    fun `a recording without points is not kept`() {
        TrackRecorder.init(Ctx(tmp))
        TrackRecorder.start()
        gpsRunning()
        TrackRecorder.onFix(fix(0))
        assertNull(TrackRecorder.stop())
        assertTrue(File(tmp, "files/recordings").list()!!.isEmpty())
    }

    @Test
    fun `a damaged interrupted recording continues, and stopping it while it is read back does not throw`() {
        val ctx = Ctx(tmp)
        val dir = TrackRecorder.dir(ctx)
        val file = File(dir, "Ride_y.gpx").apply {
            writeText(GpxRecording.header("Ride") + GpxRecording.point(46.0, 14.0, null, 0L) +
                "<trkpt lat=\"46.1.2\" lon=\"14.0\"><time>x</time></trkpt>\n" + GpxRecording.point(46.001, 14.0, null, 1000L))
        }
        val prefs = ctx.getSharedPreferences("recording", 0)
        prefs.edit().putString("file", file.name).putLong("startedAt", 5L).apply()
        TrackRecorder.init(ctx)
        waitResumed()
        assertEquals(2, TrackRecorder.stats.value!!.points, "the damaged line is skipped")
        assertNotNull(TrackRecorder.stop())
        // Stopped right away, while the file is still being read back
        file.writeText(GpxRecording.header("Ride") + GpxRecording.point(46.0, 14.0, null, 0L) +
            "<trkpt lat=\"46.1.2\" lon=\"14.0\">\n" + GpxRecording.point(46.001, 14.0, null, 1000L))
        prefs.edit().putString("file", file.name).putLong("startedAt", 5L).apply()
        TrackRecorder.init(ctx)
        assertEquals(file, TrackRecorder.stop(), "kept, finished with the footer")
        assertTrue(GpxRecording.isFinished(file.readText()))
        assertFalse(TrackRecorder.recording.value)
    }

    @Test
    fun `lengths of finished recordings are remembered per file version and forgotten on delete`() {
        val ctx = Ctx(tmp)
        val file = File(TrackRecorder.dir(ctx), "Ride_z.gpx").apply {
            writeText(GpxRecording.header("Ride") + (0 until 3).joinToString("") { GpxRecording.point(46.0 + it * 0.001, 14.0, null, 1000L * it) } + GpxRecording.FOOTER)
        }
        val m = TrackRecorder.lengthM(ctx, file)
        assertEquals(222.6, m, 1.0)
        val cache = ctx.getSharedPreferences("recording_lengths", 0)
        assertTrue(cache.getString(file.name, null)!!.endsWith(";$m"))
        // The cached value is used while the file is unchanged
        cache.edit().putString(file.name, "${file.lastModified()}:${file.length()};1234.0").apply()
        assertEquals(1234.0, TrackRecorder.lengthM(ctx, file))
        assertTrue(TrackRecorder.list(ctx).contains(file))
        TrackRecorder.delete(ctx, file)
        assertFalse(file.exists()); assertNull(cache.getString(file.name, null))
    }

    @Test
    fun `an interrupted recording continues in a new segment`() {
        val ctx = Ctx(tmp)
        // State after a crash: the file has a header and points, but no footer
        val dir = TrackRecorder.dir(ctx)
        val file = File(dir, "Ride_x.gpx").apply {
            writeText(GpxRecording.header("Ride") + (0 until 3).joinToString("") { GpxRecording.point(46.0 + it * 0.0002, 14.0, null, 1000L * it) })
        }
        ctx.getSharedPreferences("recording", 0).edit().putString("file", file.name).putLong("startedAt", 5L).apply()
        TrackRecorder.init(ctx)
        assertTrue(TrackRecorder.recording.value)
        waitResumed()
        assertEquals(3, TrackRecorder.stats.value!!.points)
        assertEquals(5L, TrackRecorder.stats.value!!.startedAtMs)
        gpsRunning(10)
        for (i in 10 until 13) TrackRecorder.onFix(fix(i))
        val done = assertNotNull(TrackRecorder.stop())
        val segments = done.bufferedReader().useLines { GpxRecording.readSegments(it) }
        assertEquals(listOf(3, 3), segments.map { it.size })
        assertEquals(6, done.inputStream().use { GpxParser.parse(it, "x") }.tracks.flatMap { it.points }.size, "valid GPX")
    }

    @Test
    fun `a pause leaves a gap without distance`() {
        TrackRecorder.init(Ctx(tmp))
        TrackRecorder.setPaused(true)
        assertFalse(TrackRecorder.paused.value, "nothing to pause")
        TrackRecorder.start()
        gpsRunning()
        for (i in 0 until 5) TrackRecorder.onFix(fix(i))
        TrackRecorder.setPaused(true)
        assertTrue(TrackRecorder.paused.value)
        for (i in 5 until 50) TrackRecorder.onFix(fix(i))
        assertEquals(5, TrackRecorder.stats.value!!.points)
        TrackRecorder.setPaused(false)
        for (i in 50 until 55) TrackRecorder.onFix(fix(i))
        assertEquals(8 * 22.2, TrackRecorder.stats.value!!.distanceM, 1.0)
        TrackRecorder.setPaused(true)
        val file = assertNotNull(TrackRecorder.stop())
        assertFalse(TrackRecorder.paused.value)
        assertEquals(listOf(5, 5), file.useLines { GpxRecording.readSegments(it) }.map { it.size })
        assertEquals(2, file.inputStream().use { GpxParser.parse(it, "x") }.tracks.size, "no line across the gap")
    }

    @Test
    fun `waypoints land in the recording and its cleaned copy`() {
        var now = 0L
        TrackRecorder.clock = { now }
        try {
            TrackRecorder.init(Ctx(tmp))
            assertNull(TrackRecorder.addWaypoint(), "no recording")
            TrackRecorder.start()
            now = 100_000L
            gpsRunning()
            for (i in 0 until 5) TrackRecorder.onFix(fix(i))
            assertTrue(assertNotNull(TrackRecorder.addWaypoint()).startsWith("WP "))
            // Also while paused, at the place where the rider is now
            TrackRecorder.setPaused(true)
            TrackRecorder.onFix(fix(8))
            assertNotNull(TrackRecorder.addWaypoint())
            now += 60_000L
            assertNull(TrackRecorder.addWaypoint(), "the last position is a minute old")
            assertEquals(2, TrackRecorder.waypoints.size)
            val file = assertNotNull(TrackRecorder.stop())
            TrackRecorder.cleaning!!.join()
            assertTrue(TrackRecorder.waypoints.isEmpty())
            for (f in listOf(file, File(file.parentFile, file.nameWithoutExtension + " clean.gpx"))) {
                val gpx = f.inputStream().use { GpxParser.parse(it, "x") }
                assertEquals(listOf(46.0008, 46.0016), gpx.waypoints.map { it.lat }, f.name)
                assertEquals(5, gpx.tracks.single().points.size)
            }
            assertEquals(2, file.parentFile!!.list()!!.size, "no other files left")
        } finally { TrackRecorder.clock = { 0L } }
    }

    @Test
    fun `a recording with only a waypoint is kept`() {
        TrackRecorder.init(Ctx(tmp))
        TrackRecorder.start()
        gpsRunning()
        TrackRecorder.onFix(fix(0))
        assertNotNull(TrackRecorder.addWaypoint())
        val file = assertNotNull(TrackRecorder.stop())
        assertEquals(1, file.inputStream().use { GpxParser.parse(it, "x") }.waypoints.size)
    }

    @Test
    fun `a paused recording is still paused after a restart and keeps its waypoints`() {
        val ctx = Ctx(tmp)
        val file = File(TrackRecorder.dir(ctx), "Ride_p.gpx").apply {
            writeText(GpxRecording.header("Ride") + (0 until 3).joinToString("") { GpxRecording.point(46.0 + it * 0.0002, 14.0, null, 1000L * it) })
        }
        RecordedWaypoints.fileFor(file).writeText(RecordedWaypoints.line(46.0, 14.0, null, 0L, "WP 1", "x"))
        ctx.getSharedPreferences("recording", 0).edit().putString("file", file.name).putLong("startedAt", 5L).putBoolean("paused", true).apply()
        TrackRecorder.init(ctx)
        assertTrue(TrackRecorder.paused.value)
        waitResumed()
        assertEquals(1, TrackRecorder.waypoints.size)
        TrackRecorder.onFix(fix(10))
        assertEquals(3, TrackRecorder.stats.value!!.points)
        TrackRecorder.setPaused(false)
        gpsRunning(20)
        for (i in 20 until 23) TrackRecorder.onFix(fix(i))
        val done = assertNotNull(TrackRecorder.stop())
        assertEquals(listOf(3, 3), done.useLines { GpxRecording.readSegments(it) }.map { it.size })
        assertEquals("WP 1", done.inputStream().use { GpxParser.parse(it, "x") }.waypoints.single().name)
    }

    @Test
    fun `the breadcrumb thins points per zoom, skips chunks off screen and never joins segments`() {
        val p = RecordedPath()
        val pts = List(1000) { GeoPoint(46.0 + it * 0.0001, 14.0) }
        p.reset(listOf(pts.take(500), pts.drop(500)))
        assertEquals(1000, p.size)
        fun visit(zoom: Int, minX: Double = 0.0, minY: Double = 0.0, maxX: Double = 1.0, maxY: Double = 1.0): Pair<Int, Int> {
            var moves = 0; var lines = 0
            p.visit(zoom, minX, minY, maxX, maxY, { _, _ -> moves++ }, { _, _ -> lines++ })
            return moves to lines
        }
        val (movesFar, linesFar) = visit(5)
        val (movesNear, linesNear) = visit(17)
        assertTrue(linesFar < 20, "zoom 5: $linesFar lines")
        assertTrue(linesNear > 900, "zoom 17: $linesNear lines")
        assertTrue(movesNear >= 2, "two segments")
        assertTrue(movesFar >= 2)
        // A box far away: nothing
        assertEquals(0 to 0, visit(17, 0.9, 0.9, 1.0, 1.0))
        // Newest point always connected
        p.add(46.1, 14.0, false)
        var last: Pair<Double, Double>? = null
        p.visit(5, 0.0, 0.0, 1.0, 1.0, { x, y -> last = x to y }, { x, y -> last = x to y })
        assertEquals(MapFrame.mercatorX(14.0) to MapFrame.mercatorY(46.1), last)
        p.reset(emptyList())
        assertEquals(0 to 0, visit(10))
    }

    @Test
    fun `the first 20 s after a GPS start are not recorded - the receiver can be far off then`() {
        TrackRecorder.init(Ctx(tmp))
        TrackRecorder.start()
        // 16 s 2 km off with a good claimed accuracy, a minute without fixes, then the right place
        val off = 0.018
        TrackRecorder.onFix(fix(0).copy(timeMillis = 0, receivedAtMs = 0))
        for (s in 0 until 16) TrackRecorder.onFix(fix(s).copy(lat = 46.0 + off + s * 1e-5, timeMillis = 100_000L + s * 1000, receivedAtMs = 100_000L + s * 1000))
        assertEquals(0, TrackRecorder.stats.value!!.points)
        // Back after 60 s: a new start again – recorded from 20 s on
        val t = 176_000L
        for (s in 0 until 30) TrackRecorder.onFix(fix(s).copy(timeMillis = t + s * 1000, receivedAtMs = t + s * 1000))
        val lats = assertNotNull(TrackRecorder.stop()).useLines { GpxRecording.readPoints(it) }.map { it.lat }
        assertEquals(10, lats.size, "20 s settling, then 10 fixes 1 s apart")
        assertTrue(lats.all { it < 46.0 + off / 2 }, "none of the wrong positions")

        // The GPS kept running while not recording: a recording started then records at once
        TrackRecorder.start()
        TrackRecorder.onFix(fix(29).copy(timeMillis = t + 30_000, receivedAtMs = t + 30_000))
        assertEquals(1, TrackRecorder.stats.value!!.points)
    }

    /** A storage with [free] bytes left; writes beyond that fail like a full disk. */
    private class Storage(var free: Int = Int.MAX_VALUE) {
        fun append(f: File, text: String) {
            if (text.length > free) throw IOException("ENOSPC")
            GpxRecording.append(f, text); free -= text.length
        }
    }

    private fun parse(f: File) = f.inputStream().use { GpxParser.parse(it, "x") }
    private fun points(f: File) = parse(f).tracks.flatMap { it.points }.size

    @Test
    fun `a full storage is shown, and the recording goes on in a new segment when there is space`() {
        val storage = Storage()
        TrackRecorder.append = storage::append
        TrackRecorder.init(Ctx(tmp))
        assertTrue(TrackRecorder.start())
        gpsRunning()
        for (i in 0 until 5) TrackRecorder.onFix(fix(i))
        storage.free = 10
        for (i in 5 until 10) TrackRecorder.onFix(fix(i))
        val full = TrackRecorder.stats.value!!
        assertTrue(full.failed); assertTrue(TrackRecorder.recording.value, "still wanted")
        assertEquals(5, full.points); assertEquals(4 * 22.2, full.distanceM, 1.0)
        storage.free = Int.MAX_VALUE
        for (i in 10 until 13) TrackRecorder.onFix(fix(i))
        val s = TrackRecorder.stats.value!!
        assertFalse(s.failed); assertEquals(8, s.points)
        assertEquals(6 * 22.2, s.distanceM, 1.0, "nothing counted across the gap")
        val file = assertNotNull(TrackRecorder.stop())
        assertEquals(listOf(5, 3), file.useLines { GpxRecording.readSegments(it) }.map { it.size })
        assertEquals(8, points(file), "valid GPX")
    }

    @Test
    fun `pausing and resuming on a full storage loses nothing recorded before`() {
        val storage = Storage()
        TrackRecorder.append = storage::append
        TrackRecorder.init(Ctx(tmp)); TrackRecorder.start(); gpsRunning()
        for (i in 0 until 5) TrackRecorder.onFix(fix(i))
        storage.free = 0
        for (i in 5 until 7) TrackRecorder.onFix(fix(i))
        TrackRecorder.setPaused(true); TrackRecorder.onFix(fix(7)); TrackRecorder.setPaused(false)
        TrackRecorder.onFix(fix(8))
        assertTrue(TrackRecorder.stats.value!!.failed)
        storage.free = Int.MAX_VALUE
        for (i in 9 until 12) TrackRecorder.onFix(fix(i))
        assertEquals(listOf(5, 3), TrackRecorder.stop()!!.useLines { GpxRecording.readSegments(it) }.map { it.size })
    }

    @Test
    fun `stopped on a full storage the file is still valid GPX, or is finished later with its waypoints`() {
        val ctx = Ctx(tmp)
        val storage = Storage()
        TrackRecorder.append = storage::append
        TrackRecorder.init(ctx); TrackRecorder.start(); gpsRunning()
        for (i in 0 until 5) TrackRecorder.onFix(fix(i))
        var tries = 0
        TrackRecorder.append = { f, text -> if (tries++ == 0) throw IOException("ENOSPC") else GpxRecording.append(f, text) }
        assertEquals(4, points(assertNotNull(TrackRecorder.stop())), "the last point made room for the footer")

        // Not even that fits: finished when the recordings are listed with space again
        TrackRecorder.append = storage::append
        TrackRecorder.start()
        for (i in 5 until 10) TrackRecorder.onFix(fix(i))
        storage.free = 0
        val file = assertNotNull(TrackRecorder.stop())
        TrackRecorder.cleaning?.join()
        val clean = File(file.parentFile, file.nameWithoutExtension + " clean.gpx")
        assertFalse(clean.exists(), "no cleaned copy of an unfinished recording: both would write at the same time")
        assertFalse(GpxRecording.isFinished(file))
        assertTrue(file in TrackRecorder.list(ctx)); assertFalse(GpxRecording.isFinished(file))
        // A waypoint file that could not be moved in yet
        RecordedWaypoints.fileFor(file).writeText(RecordedWaypoints.line(46.0, 14.0, null, 0L, "WP 1", "x"))
        storage.free = Int.MAX_VALUE
        assertTrue(file in TrackRecorder.list(ctx)); assertTrue(GpxRecording.isFinished(file))
        assertEquals(4, points(file)); assertEquals("WP 1", parse(file).waypoints.single().name)
        assertFalse(RecordedWaypoints.fileFor(file).exists())
        assertEquals(4, points(clean)); assertEquals("WP 1", parse(clean).waypoints.single().name)
    }

    @Test
    fun `a waypoint that does not fit is not added, the ones before stay`() {
        var now = 0L
        TrackRecorder.clock = { now }
        try {
            val storage = Storage()
            TrackRecorder.append = storage::append
            TrackRecorder.init(Ctx(tmp)); TrackRecorder.start(); gpsRunning()
            now = 1000L
            for (i in 0 until 5) TrackRecorder.onFix(fix(i))
            assertNotNull(TrackRecorder.addWaypoint())
            storage.free = 0
            assertNull(TrackRecorder.addWaypoint())
            assertTrue(TrackRecorder.stats.value!!.failed); assertEquals(1, TrackRecorder.waypoints.size)
            storage.free = Int.MAX_VALUE
            TrackRecorder.onFix(fix(6))
            assertFalse(TrackRecorder.stats.value!!.failed)
            assertEquals(1, parse(TrackRecorder.stop()!!).waypoints.size)
        } finally { TrackRecorder.clock = { 0L } }
    }

    @Test
    fun `renaming takes the cleaned copy along and keeps the date`() {
        val ctx = Ctx(tmp)
        TrackRecorder.init(ctx)
        fun record(): File {
            TrackRecorder.start(); gpsRunning()
            for (i in 0 until 5) TrackRecorder.onFix(fix(i))
            return assertNotNull(TrackRecorder.stop()).also { TrackRecorder.cleaning!!.join() }
        }
        val renamed = mutableListOf<Pair<String, String>>()
        TrackRecorder.onRenamed = { old, new -> renamed += old.name to new.name }
        try {
            val file = record()
            file.setLastModified(1_700_000_000_000)
            val new = TrackRecorder.rename(ctx, file, " Süd/Alps & more ")
            assertEquals("S_d_Alps _ more.gpx", new.name)
            assertEquals("Süd/Alps & more", TrackRecorder.title(new))
            assertEquals(1_700_000_000_000, new.lastModified())
            assertEquals(5, new.inputStream().use { GpxParser.parse(it, "x") }.tracks.single().points.size)
            val clean = File(new.parentFile, "S_d_Alps _ more clean.gpx")
            assertEquals("Süd/Alps & more (cleaned)", TrackRecorder.title(clean))
            assertEquals(setOf(new, clean), TrackRecorder.list(ctx).toSet(), "nothing left under the old name")
            assertEquals(listOf(file.name to new.name, file.nameWithoutExtension + " clean.gpx" to clean.name), renamed)
            assertEquals(88.9, TrackRecorder.info(new).lengthM, 1.0)

            // The same name again: a file of its own, nothing overwritten
            val second = TrackRecorder.rename(ctx, record(), "Süd/Alps & more")
            assertEquals("S_d_Alps _ more (2).gpx", second.name)
            assertEquals(4, TrackRecorder.list(ctx).size)
            // Only the cleaned copy: the original keeps its name
            TrackRecorder.rename(ctx, clean, "Short")
            assertTrue(new.exists()); assertFalse(clean.exists())
        } finally {
            TrackRecorder.onRenamed = { _, _ -> }
        }
    }

    @Test
    fun `the running recording is not renamed`() {
        val ctx = Ctx(tmp)
        TrackRecorder.init(ctx)
        TrackRecorder.start()
        val file = assertNotNull(TrackRecorder.stats.value).file
        assertFailsWith<IllegalStateException> { TrackRecorder.rename(ctx, file, "x") }
        assertTrue(file.exists())
    }

    @Test
    fun `listing the recordings leaves the running one alone`() {
        val ctx = Ctx(tmp)
        TrackRecorder.init(ctx); TrackRecorder.start(); gpsRunning()
        for (i in 0 until 3) TrackRecorder.onFix(fix(i))
        assertTrue(TrackRecorder.list(ctx).isEmpty())
        assertFalse(GpxRecording.isFinished(TrackRecorder.stats.value!!.file))
        for (i in 3 until 5) TrackRecorder.onFix(fix(i))
        assertEquals(5, points(TrackRecorder.stop()!!))
    }

    @Test
    fun `without space a recording does not start`() {
        TrackRecorder.append = Storage(10)::append
        val ctx = Ctx(tmp)
        TrackRecorder.init(ctx)
        assertFalse(TrackRecorder.start())
        assertFalse(TrackRecorder.recording.value)
        assertTrue(TrackRecorder.dir(ctx).list()!!.isEmpty(), "no empty file left")
    }
}
