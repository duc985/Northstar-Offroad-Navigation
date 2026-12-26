package app.northstar.ridelog

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.core.content.FileProvider
import app.northstar.core.gpx.Track
import app.northstar.core.nav.NavState
import app.northstar.module.FrameStats
import app.northstar.module.NorthstarModule
import app.northstar.module.ModuleHost
import app.northstar.module.StatusChip
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Debug module "Ride log": records what happens during a ride – GPS quality, how Northstar matched the
 * track, how smoothly the screen was drawn, battery and temperature – for analysis after a field test.
 * Logs while it is switched on and GPS runs (also with the screen off).
 */
object RideLogModule : NorthstarModule() {
    override val id = "ridelog"
    override val title = "Debug log"
    override val description = ""
    override val icon = NorthstarIcons.Log
    override val debug = true

    /** The log files written so far (one per day), for the app's sync folder (`northstar/debuglog`). */
    fun logFiles(context: android.content.Context): List<java.io.File> = RideLog.list(context)

    private val chip = MutableStateFlow<StatusChip?>(null)
    // Visible while it logs: it costs a little battery and storage
    override val statusChip: StateFlow<StatusChip?> = chip

    private var host: ModuleHost? = null
    /** A replayed ride is not a ride: nothing of it goes into the log. */
    private val replaying get() = host?.replaying?.value == true

    override fun onEnable(host: ModuleHost) {
        this.host = host
        RideLog.onFailedChange = ::showState
        logging = true
        RideLog.start(host.context)
        showState()
    }

    override fun onDisable() {
        RideLog.stop()
        logging = false
        showState()
    }

    @Volatile private var logging = false

    /** Also called from the log thread: whether the log can be written (storage full). */
    @Synchronized
    private fun showState() {
        chip.value = when {
            !logging -> null
            RideLog.failed -> StatusChip("NOT LOGGING", NorthstarColors.Warn, shortText = "NO LOG")
            else -> StatusChip("LOG", Color(0xFF9FB4BD))
        }
    }

    /** Last fix of a replay (elapsed realtime) – drawing statistics of a period with replay frames are dropped. */
    private var replayFixAt = 0L

    override fun onNavigation(state: NavState) {
        if (replaying) replayFixAt = SystemClock.elapsedRealtime() else RideLog.onNavigation(state)
    }

    override fun onTrack(track: Track?, reversed: Boolean) { if (!replaying) RideLog.onTrack(track, reversed) }

    /** Replay speed chosen on the page (1×, 5×, 20×). */
    internal var replaySpeed = 1

    override val wantsFrameStats = true

    // Drawing a replay (up to 20× faster) says nothing about how smoothly a ride is drawn
    override fun onFrames(stats: FrameStats) {
        val replayInPeriod = SystemClock.elapsedRealtime() - replayFixAt <= stats.periodMs
        if (!replaying && !replayInPeriod) RideLog.onFrames(stats)
    }

    @Composable
    override fun Page(host: ModuleHost) = RideLogPage(host)
}

/** Own provider class – one FileProvider class can only be declared once in the app. */
class RideLogFileProvider : FileProvider()
