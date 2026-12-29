package app.northstar.guide

import android.app.Instrumentation
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import java.io.File
import java.util.Locale

/**
 * Finds and taps what a rider sees, by its text or by the description of an icon, and takes the pictures.
 *
 * Reads Compose's own description of the screen inside the app. UiAutomator's way from outside asks for every element one by
 * one: on the long settings page a single look took minutes.
 */
internal class Screen(private val instrumentation: Instrumentation, private val folder: File) {
    val device: UiDevice = UiDevice.getInstance(instrumentation)

    init {
        // The map moves all the time: the screen never gets "idle", waiting for that only costs time
        Configurator.getInstance().waitForIdleTimeout = 0
        folder.mkdirs()
    }

    /** An element with its place on the screen: [seen] = the part in sight (empty if scrolled away), [top] and [left] also outside. */
    private class Item(val node: SemanticsNode, val left: Float, val top: Float, val seen: RectF) {
        val visible get() = seen.width() > 1 && seen.height() > 1
    }

    fun pause(ms: Long) = SystemClock.sleep(ms)

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    /** All elements, one list per window, the top window first (menus and dialogs are windows of their own). */
    private fun windows(): List<List<Item>> = WindowInspector.getGlobalWindowViews().reversed().map { w -> composeViews(w).flatMap(::items) }

    private fun composeViews(v: View): List<View> = when {
        !v.isShown -> emptyList()
        v is RootForTest -> listOf(v)
        v is ViewGroup -> (0 until v.childCount).flatMap { composeViews(v.getChildAt(it)) }
        else -> emptyList()
    }

    private fun items(v: View): List<Item> {
        val at = IntArray(2).also(v::getLocationOnScreen)
        return (v as RootForTest).semanticsOwner.getAllSemanticsNodes(mergingEnabled = false).map { n ->
            val b = n.boundsInRoot
            Item(
                n, at[0] + n.positionInRoot.x, at[1] + n.positionInRoot.y,
                RectF(at[0] + b.left, at[1] + b.top, at[0] + b.right, at[1] + b.bottom),
            )
        }
    }

    private fun SemanticsNode.says(label: String, start: Boolean): Boolean {
        val words = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        return words.any { if (start) it.startsWith(label) else it == label }
    }

    /** Elements that say [label] (with [start] the beginning is enough) in the top window that has one, from left to right. */
    private fun find(label: String, start: Boolean, hidden: Boolean = false): List<Item> =
        windows().map { w -> w.filter { (hidden || it.visible) && it.node.says(label, start) } }.firstOrNull { it.isNotEmpty() }.orEmpty()
            .sortedWith(compareBy({ it.left }, { it.top }))

    fun shows(label: String, start: Boolean = false) = onMain { find(label, start).isNotEmpty() }

    fun waitUntil(what: String, timeoutMs: Long = 30_000, ok: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (!ok()) { check(SystemClock.elapsedRealtime() < end) { "waited too long: $what" }; pause(200) }
    }

    fun waitFor(label: String, timeoutMs: Long = 15_000, start: Boolean = false) = waitUntil("“$label” on the screen", timeoutMs) { shows(label, start) }

    /** Taps [label]: the leftmost one, or the rightmost with [last]. */
    fun tap(label: String, start: Boolean = false, last: Boolean = false, timeoutMs: Long = 15_000) {
        waitFor(label, timeoutMs, start)
        val r = checkNotNull(onMain { find(label, start).let { if (last) it.lastOrNull() else it.firstOrNull() }?.seen }) { "“$label” is gone" }
        device.click(r.centerX().toInt(), r.centerY().toInt())
        pause(700)
    }

    /** Presses the button [label] without touching the screen: for a row in a list that can still be moving. */
    fun press(label: String) {
        waitFor(label)
        onMain {
            val button = generateSequence(find(label, start = false).first().node) { it.parent }.first { it.config.getOrNull(SemanticsActions.OnClick) != null }
            button.config[SemanticsActions.OnClick].action?.invoke()
        }
        pause(700)
    }

    fun tapAt(x: Double, y: Double) { device.click((device.displayWidth * x).toInt(), (device.displayHeight * y).toInt()); pause(600) }

    private fun scroller(n: SemanticsNode?): SemanticsNode? =
        generateSequence(n) { it.parent }.firstOrNull { it.config.getOrNull(SemanticsActions.ScrollBy) != null }

    private fun SemanticsNode.scrollBy(dy: Float) = config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, dy)

    /** Scrolls until [label] stands at [toY] of the screen's height (or as far as the page goes); [left]: the leftmost one, e.g. in the settings' rail. */
    fun scrollTo(label: String, start: Boolean = false, toY: Double = 0.2, left: Boolean = false) {
        repeat(40) {
            val found = onMain {
                val all = find(label, start, hidden = true)
                val item = (if (left) all.firstOrNull() else all.lastOrNull { i -> scroller(i.node) != null } ?: all.lastOrNull())
                if (item != null) { scroller(item.node)?.scrollBy(item.top - (device.displayHeight * toY).toFloat()); true }
                else {
                    // A list only knows the rows near the screen: one page further
                    windows().firstOrNull { it.isNotEmpty() }.orEmpty().filter { it.node.config.getOrNull(SemanticsActions.ScrollBy) != null }
                        .maxByOrNull { it.seen.width() * it.seen.height() }?.let { it.node.scrollBy(it.seen.height() * 0.6f) }
                    false
                }
            }
            pause(500)
            if (found && shows(label, start)) return
        }
        error("“$label” is not in the list")
    }

    /** [scrollTo] for the title of a section, which the app writes in capitals. */
    fun scrollToSection(title: String, start: Boolean = false) = scrollTo(title.uppercase(Locale.US), start)

    /** To the end of the page under [label]. */
    fun scrollToEnd(label: String) { onMain { scroller(find(label, start = false, hidden = true).lastOrNull()?.node)?.scrollBy(100_000f) }; pause(700) }

    /** Writes into the only text field of the top window. */
    fun type(text: String) {
        onMain {
            val field = windows().firstNotNullOf { w -> w.firstOrNull { it.node.config.getOrNull(SemanticsActions.SetText) != null } }
            field.node.config[SemanticsActions.SetText].action?.invoke(AnnotatedString(text))
        }
        pause(500)
    }

    /** Closes menus and dialogs until only the map or dashboard is there. */
    fun closeAll() = repeat(5) { if (shows("Back") || onMain { windows().count { it.isNotEmpty() } } > 1) back() }

    /** What the top window says, for the log of a failed scene. */
    fun words() = onMain {
        windows().firstOrNull { it.isNotEmpty() }.orEmpty().filter { it.visible }
            .flatMap { it.node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text.take(40) } }.joinToString(" | ").take(1_500)
    }

    fun back() { device.pressBack(); pause(700) }

    fun picture(name: String) {
        folder.mkdirs()
        // Right after the emulator's start the first try can come back empty
        repeat(5) { if (device.takeScreenshot(File(folder, "$name.png"))) return; pause(1_000) }
        error("no picture")
    }
}
