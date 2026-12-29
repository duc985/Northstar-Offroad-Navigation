package app.northstar.location

import app.northstar.core.gpx.Track
import app.northstar.core.gpx.Waypoint
import app.northstar.core.nav.ElevationProfile
import app.northstar.core.nav.FuelStation
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.NavigationEngine
import app.northstar.core.nav.TrackExtras
import app.northstar.core.nav.TrackSurface
import app.northstar.modules.Modules
import java.util.concurrent.atomic.AtomicLong

/**
 * Process-wide navigation: NavService feeds every fix into the engine, so matching keeps running
 * while the app is not visible; the UI only sets the active track and observes [LocationHub].
 *
 * The expensive part of a track change is prepared on the caller's (background) thread; only the
 * swap happens under the lock that the GPS fixes (main thread) also take – no UI stalls.
 */
object Navigation {
    private val engine = NavigationEngine()
    /** Newest track request; an older preparation that finishes late is dropped. */
    private val generation = AtomicLong()
    /** Map data of the current track – applied again if it arrived before the track was swapped in. */
    @Volatile private var extras: TrackExtras? = null

    /** The track the engine follows now (null = none) and its direction. */
    @Volatile var followed: Pair<Track?, Boolean> = null to false
        private set

    /** [resumeAtM]: followed again from there on (along the track) after a break. */
    fun setTrack(track: Track?, reversed: Boolean, waypoints: List<Waypoint>, resumeAtM: Double? = null) {
        val gen = generation.incrementAndGet()
        val setup = NavigationEngine.prepareTrack(track, reversed, waypoints, resumeAtM)
        synchronized(this) {
            if (gen != generation.get()) return
            engine.setTrack(setup)
            extras?.takeIf { it.track === track }?.let(engine::setTrackData)
            followed = track to reversed
            Modules.onTrack(track, reversed)
        }
    }

    fun setTrackData(track: Track, fuel: List<FuelStation>?, surface: TrackSurface?, elevation: ElevationProfile?) {
        val prepared = NavigationEngine.prepareExtras(track, fuel, surface, elevation)
        synchronized(this) {
            extras = prepared
            engine.setTrackData(prepared)
        }
    }

    /** Navigation starts afresh from the next fix (same track) – a replayed ride starts or ends elsewhere. */
    @Synchronized
    fun reset() = engine.reset()

    @Synchronized
    fun onFix(fix: GpsFix) {
        val state = engine.update(fix)
        // Modules (recording, group) get the plausible altitude only; the ride log takes the raw one from the state
        Modules.onFix(if (state.altitudeM == fix.altitudeM) fix else fix.copy(altitudeM = state.altitudeM))
        LastPosition.onFix(fix, state.altitudeM)
        LocationHub.publish(state)
        Modules.onNavigation(state)
    }
}
