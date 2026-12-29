package app.northstar.core.crash

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Locale

/** What was running when Northstar crashed. Nothing about the ride: no position, no track, no destination. */
class CrashInfo(
    val version: String,
    val device: String,
    val android: String,
    val timeMs: Long,
    /** How long the app had been running. */
    val runningMs: Long,
    val memoryUsedMb: Long,
    val memoryMaxMb: Long,
    val thread: String,
    /** Ids of the switched-on modules. */
    val functions: List<String>,
)

/**
 * The text of a crash report. Testers share it in public places, so it must not tell where somebody rode: a stack
 * trace only holds names from the source code, but an exception's message can hold anything the app was working on
 * ("lat out of range: 48.1…", a track's name, a file path). Therefore only messages that the Java runtime itself writes
 * ([SAFE_MESSAGES]) get into the report – no attempt to recognize and black out private parts of others.
 */
object CrashReport {
    fun text(info: CrashInfo, error: Throwable, zone: ZoneId = ZoneId.systemDefault()): String = buildString {
        appendLine("Northstar crash report")
        appendLine("Version: ${info.version}")
        appendLine("Device: ${info.device}, ${info.android}")
        appendLine("Time: ${TIME.format(Instant.ofEpochMilli(info.timeMs).atZone(zone))}, running for ${info.runningMs / 60_000} min")
        appendLine("Memory: ${info.memoryUsedMb} of ${info.memoryMaxMb} MB")
        appendLine("Functions on: ${info.functions.joinToString().ifEmpty { "none" }}")
        appendLine("Thread: ${info.thread}")
        appendLine()
        trace(error, "", Collections.newSetFromMap(IdentityHashMap()))
    }

    private fun StringBuilder.trace(t: Throwable, prefix: String, seen: MutableSet<Throwable>) {
        // A cause can point back to its own exception; a long chain says nothing new
        if (!seen.add(t) || seen.size > MAX_ERRORS) return
        appendLine(prefix + t.javaClass.name + message(t))
        val frames = t.stackTrace
        // Endless recursion fills the stack with the same frames: the start and the end are enough
        val cut = frames.size > MAX_FRAMES
        for (f in if (cut) frames.take(MAX_FRAMES - LAST_FRAMES) else frames.asList()) frame(f)
        if (cut) {
            appendLine("    … ${frames.size - MAX_FRAMES} more …")
            for (f in frames.takeLast(LAST_FRAMES)) frame(f)
        }
        t.cause?.let { trace(it, "Caused by: ", seen) }
        for (s in t.suppressed) trace(s, "Suppressed: ", seen)
    }

    /** Release builds name a 74-character id of their mapping file instead of the source file; retrace takes any name. */
    private fun StringBuilder.frame(f: StackTraceElement) { appendLine("    at " + f.toString().replace(MAP_ID, "SourceFile")) }

    private fun message(t: Throwable): String {
        val m = t.message
        return when {
            m.isNullOrBlank() -> ""
            t.javaClass.name in SAFE_MESSAGES -> ": " + m.replace('\n', ' ').take(MAX_MESSAGE)
            else -> " (message left out)"
        }
    }

    private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
    private val MAP_ID = Regex("r8-map-id-[0-9a-f]+")
    private const val MAX_ERRORS = 8
    private const val MAX_FRAMES = 60
    private const val LAST_FRAMES = 15
    private const val MAX_MESSAGE = 300

    /**
     * Exact classes whose messages come from the runtime: names from the code, indexes and sizes. Not in here on purpose:
     * IllegalArgumentException, IllegalStateException, NoSuchElementException ("Key Home.gpx is missing in the map"),
     * NumberFormatException, everything about files, network and permissions.
     */
    private val SAFE_MESSAGES = setOf(
        "java.lang.NullPointerException", "java.lang.ClassCastException", "java.lang.ArithmeticException",
        "java.lang.IndexOutOfBoundsException", "java.lang.ArrayIndexOutOfBoundsException", "java.lang.StringIndexOutOfBoundsException",
        "java.lang.NegativeArraySizeException", "java.lang.ArrayStoreException",
        "java.lang.OutOfMemoryError", "java.lang.StackOverflowError",
        "java.lang.NoClassDefFoundError", "java.lang.ClassNotFoundException", "java.lang.NoSuchMethodError", "java.lang.NoSuchFieldError",
        "java.lang.AbstractMethodError", "java.lang.IncompatibleClassChangeError", "java.lang.IllegalAccessError", "java.lang.VerifyError",
        "kotlin.UninitializedPropertyAccessException", "kotlin.NoWhenBranchMatchedException",
    )
}
