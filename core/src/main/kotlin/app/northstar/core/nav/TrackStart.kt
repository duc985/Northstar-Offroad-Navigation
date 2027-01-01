package app.northstar.core.nav

/** How the rider gets onto a track after "Start". */
enum class StartWay {
    /** Navigation to the track's start, then the track is followed. */
    TO_START,
    /** Navigation to the track's point nearest to the rider, then the track is followed. */
    TO_NEAREST,
    /** The track is followed right away, without a route to it. */
    FOLLOW,
}

/** Which ways onto a track make sense from here: navigation only to what is far enough away. */
object TrackStart {
    /** Closer than this counts as being at the track (or its start): a router finds no route over a few metres, and none is needed. */
    const val AT_TRACK_M = 150.0

    /** [startM], [nearestM]: how far away the start and the nearest point are; null = no GPS. Following always works. */
    fun isOffered(way: StartWay, startM: Double?, nearestM: Double?): Boolean = when (way) {
        StartWay.TO_START -> startM != null && startM >= AT_TRACK_M
        StartWay.TO_NEAREST -> nearestM != null && nearestM >= AT_TRACK_M
        StartWay.FOLLOW -> true
    }

    /**
     * The way to go: the rider's own choice ([chosen]) as long as it is offered. Else the navigation to the start – but
     * already on the track it is followed from here, its start may be far behind.
     */
    fun way(chosen: StartWay?, startM: Double?, nearestM: Double?): StartWay {
        if (chosen != null && isOffered(chosen, startM, nearestM)) return chosen
        val away = StartWay.entries.filter { it != StartWay.FOLLOW }.all { isOffered(it, startM, nearestM) }
        return if (away) StartWay.TO_START else StartWay.FOLLOW
    }
}
