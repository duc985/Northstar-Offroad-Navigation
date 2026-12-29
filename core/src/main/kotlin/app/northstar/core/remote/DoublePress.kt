package app.northstar.core.remote

/** The same button twice in a row, with gloves: the second release within [withinMs] of the first. A third one starts anew. */
class DoublePress(private val withinMs: Long = 600) {
    private var last: Long? = null

    /** A press at [nowMs]; true = it was the second one. */
    fun press(nowMs: Long): Boolean {
        val twice = last?.let { nowMs - it <= withinMs } == true
        last = if (twice) null else nowMs
        return twice
    }

    /** Something else was pressed in between. */
    fun forget() { last = null }
}
