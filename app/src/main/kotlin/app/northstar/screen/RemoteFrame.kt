package app.northstar.screen

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp

/** How long the frame stays on the dashboard without a key of the remote. */
internal const val FRAME_VISIBLE_MS = 10_000L

/** A part of the main window the remote's frame moves in and doesn't leave. */
@Stable
internal class FrameArea {
    /** Where the frame appears: one button of the dashboard, the first one of the menu. */
    val start = FocusRequester()
    /** The frame is on one of its buttons. */
    var framed by mutableStateOf(false)
    /** "Next button" went past the last button (or "Previous" past the first one). */
    var pastEnd = false
}

/**
 * Where the joystick of the handlebar remote moves the yellow frame instead of the map: on the dashboards and in the
 * menu beside them. Dialogs and the portrait menu are windows of their own, there the frame moves anyway (RemoteSync).
 */
@Stable
internal class RemoteFrame {
    val dashboard = FrameArea()
    val menu = FrameArea()
    /** One of the dashboards is on the screen (not the map alone). */
    var dashboardShown by mutableStateOf(false)
    /** The landscape menu is open. */
    var menuShown by mutableStateOf(false)

    /** The part the frame moves in now; null = the joystick moves the map. */
    val area get() = when { menuShown -> menu; dashboardShown -> dashboard; else -> null }

    internal val parking = FocusRequester()
    internal var parked by mutableStateOf(false)

    /** Menu mode on the map alone: the frame appears on the trip box's pin, without a trip on the first button there is. */
    val pin = FocusRequester()
    val mapButtons = FocusRequester()

    /** Puts the frame on its first button. */
    fun show() { runCatching { area?.start?.requestFocus() } }

    /** The same on the map alone. Has to be asked for: from [FrameParking] the arrow keys find no button. */
    fun showOnMap() { if (!request(pin)) request(mapButtons) }

    private fun request(at: FocusRequester) = runCatching { at.requestFocus() }.getOrDefault(false)

    /**
     * Takes the frame away. Only clearing the focus isn't enough: without touch Android gives it to the first button
     * again. So it goes to an invisible place, [FrameParking].
     */
    fun hide() { parked = true; if (runCatching { parking.requestFocus() }.getOrDefault(false) != true) parked = false }
}

internal val LocalRemoteFrame = staticCompositionLocalOf { RemoteFrame() }

/** The invisible place of the focus while no button is framed; it can only be reached by [RemoteFrame.hide]. */
@Composable
internal fun FrameParking(frame: RemoteFrame) {
    Box(
        Modifier.size(1.dp).focusRequester(frame.parking).onFocusChanged { if (!it.isFocused) frame.parked = false }
            .focusProperties { canFocus = frame.parked }.focusTarget(),
    )
}

/** Keeps the frame inside this part: behind the open menu the dashboard's buttons are still there, but not to be pressed. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.frameArea(frame: RemoteFrame, area: FrameArea): Modifier = this
    .onFocusChanged { area.framed = it.hasFocus }
    .focusProperties {
        onExit = {
            when (requestedFocusDirection) {
                FocusDirection.Up, FocusDirection.Down, FocusDirection.Left, FocusDirection.Right -> cancelFocusChange()
                FocusDirection.Next, FocusDirection.Previous -> if (frame.area === area) { area.pastEnd = true; cancelFocusChange() }
            }
        }
    }
    .focusGroup()

/** The remote's frame leaves this out (its page is in the settings too, or the remote can't use it). Touch works as always. */
internal fun Modifier.notFramed(): Modifier = focusProperties { canFocus = false }

/** A text field the remote's frame passes by: it can't type, and the field would keep the joystick to itself. */
internal fun Modifier.typedByTouch(): Modifier = composed {
    val input = LocalInputModeManager.current
    focusProperties { canFocus = input.inputMode == InputMode.Touch }
}
