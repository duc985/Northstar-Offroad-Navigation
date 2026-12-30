package app.northstar.cameratest

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** Everything that happened, for the report the tester sends back. Written to a file at once, so a crash is in it too. */
object Report {
    private const val MAX_BYTES = 3_000_000L
    private lateinit var file: File

    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.filesDir, "log.txt")
        if (file.length() > MAX_BYTES) file.delete()
        add("==== app started, version ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { add("CRASH in ${t.name}\n${Log.getStackTraceString(e)}") }
            before?.uncaughtException(t, e)
        }
    }

    @Synchronized
    fun add(line: String) {
        if (file.length() > MAX_BYTES) return
        runCatching { file.appendText("${LocalTime.now().truncatedTo(ChronoUnit.MILLIS)}  $line\n") }
        if (BuildConfig.DEBUG) Log.d("CameraTest", line)
    }

    @Synchronized
    fun clear() { file.delete() }

    /** Opens Android's share sheet; the tester decides where it goes. [summary] is on top of the log. */
    fun share(context: Context, summary: String) {
        val out = File(context.cacheDir, "report").apply { mkdirs() }.resolve("northstar-camera-test.txt")
        synchronized(this) { out.writeText(summary + "\n\n---- log ----\n" + (if (file.exists()) file.readText() else "")) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", out)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "Northstar camera test")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri("report", uri)
        context.startActivity(Intent.createChooser(send, "Send the report"))
    }
}
