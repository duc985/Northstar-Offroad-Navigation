package app.northstar.core.remote

/**
 * The first arrow key after a touch never arrives: Android uses its "down" to leave touch mode and only delivers the "up".
 * On the bike that would be a click of the wheel (or a push of a Bluetooth joystick) without effect after every tap on the
 * screen. So an "up" without its "down" stands for the whole press – if the key went down while Northstar was in front:
 * the release of a key pressed in another app doesn't count.
 */
class SwallowedPress {
    private val down = mutableSetOf<Int>()
    private var inFrontSince = 0L

    fun inFront(nowMs: Long) { inFrontSince = nowMs }

    fun onDown(keyCode: Int) { down += keyCode }

    /** True = the press was swallowed. [downTime]: when the key went down, on the same clock as [inFront]. */
    fun onUp(keyCode: Int, downTime: Long): Boolean = !down.remove(keyCode) && keyCode in NAVIGATION && downTime >= inFrontSince

    private companion object {
        /** The keys that end touch mode (Android's ViewRootImpl.isNavigationKey): arrows, center, page up/down, tab, space, Enter, home, end. */
        val NAVIGATION = setOf(19, 20, 21, 22, 23, 61, 62, 66, 92, 93, 122, 123)
    }
}
