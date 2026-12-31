package app.northstar.gpx

/** Which of the files other apps hand over are imported. */
internal object IncomingFile {
    /**
     * Android starts a closed screen again with its first intent: that file must not come in a second time. The rider may
     * well open the same file again, e.g. after deleting the track. [last] = the file handed over before, [running] = the
     * screen was already there, so the file is new; [mayRead] = we may read it (gone once the task of the first time is).
     */
    fun isWanted(uri: String, last: String?, running: Boolean, mayRead: () -> Boolean): Boolean = running || uri != last || mayRead()
}
