package app.northstar.guide

import android.app.Instrumentation
import android.graphics.Rect
import android.os.SystemClock
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import java.io.File
import java.util.regex.Pattern

/** Finds and taps what a rider sees, by its text or by the description of an icon, and takes the pictures. */
internal class Screen(instrumentation: Instrumentation, private val folder: File) {
    val device: UiDevice = UiDevice.getInstance(instrumentation)
    private val w get() = device.displayWidth
    private val h get() = device.displayHeight

    init {
        // The map moves all the time: the screen never gets "idle", waiting for that only costs time
        Configurator.getInstance().waitForIdleTimeout = 0
        folder.mkdirs()
    }

    fun pause(ms: Long) = SystemClock.sleep(ms)

    /** Where [label] is (exact text or description; with [start] the beginning is enough), sorted from left to right. */
    private fun places(label: String, start: Boolean): List<Rect> {
        val p = Pattern.compile(Pattern.quote(label) + if (start) ".*" else "", Pattern.DOTALL)
        fun of(s: BySelector) = device.findObjects(s).mapNotNull {
            try { it.visibleBounds.takeIf { r -> r.width() > 0 && r.height() > 0 } } catch (_: StaleObjectException) { null }
        }
        return (of(By.text(p)) + of(By.desc(p))).sortedBy { it.left }
    }

    fun shows(label: String, start: Boolean = false) = places(label, start).isNotEmpty()

    fun waitFor(label: String, timeoutMs: Long = 15_000, start: Boolean = false): Rect {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (true) {
            places(label, start).firstOrNull()?.let { return it }
            check(SystemClock.elapsedRealtime() < end) { "“$label” is not on the screen" }
            pause(250)
        }
    }

    fun waitUntil(what: String, timeoutMs: Long = 30_000, ok: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (!ok()) { check(SystemClock.elapsedRealtime() < end) { "waited too long: $what" }; pause(250) }
    }

    /** Taps [label]: the leftmost one, or the rightmost with [last]. */
    fun tap(label: String, start: Boolean = false, last: Boolean = false, timeoutMs: Long = 15_000) {
        val first = waitFor(label, timeoutMs, start)
        val r = if (last) places(label, start).lastOrNull() ?: first else first
        device.click(r.centerX(), r.centerY())
        pause(900)
    }

    fun tapAt(x: Double, y: Double) { device.click((w * x).toInt(), (h * y).toInt()); pause(600) }

    fun swipe(x: Double, fromY: Double, toY: Double) {
        device.swipe((w * x).toInt(), (h * fromY).toInt(), (w * x).toInt(), (h * toY).toInt(), 40)
        pause(700)
    }

    /** Scrolls the list at [x] down until [label] is in sight, then brings it near the top ([toY] of the height). */
    fun scrollTo(label: String, x: Double = 0.6, start: Boolean = false, toY: Double? = 0.2) {
        repeat(25) {
            val r = places(label, start).firstOrNull { it.centerX() > w * (x - 0.45) }
            if (r != null) {
                if (toY != null && r.top > h * (toY + 0.12)) {
                    val by = (r.top.toDouble() / h - toY).coerceAtMost(0.6)
                    swipe(x, 0.85, 0.85 - by)
                }
                return
            }
            swipe(x, 0.8, 0.4)
        }
        error("“$label” is not in the list")
    }

    fun back() { device.pressBack(); pause(700) }

    fun picture(name: String) {
        val file = File(folder, "$name.png")
        check(device.takeScreenshot(file)) { "no picture" }
    }
}
