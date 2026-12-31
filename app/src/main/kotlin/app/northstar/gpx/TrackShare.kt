package app.northstar.gpx

import android.content.Context
import androidx.core.content.FileProvider
import app.northstar.module.shareFile
import java.io.File

/** Own provider class – one FileProvider class can only be declared once in the app. */
class TrackFileProvider : FileProvider()

/** "Share" of a track: hands its whole GPX file to another app or device (Quick Share, messenger, email). */
internal fun shareTrack(context: Context, file: File) =
    shareFile(context, file, "${context.packageName}.tracks", "application/gpx+xml", "Share GPX file")
