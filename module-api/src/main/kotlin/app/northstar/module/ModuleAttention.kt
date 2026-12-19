package app.northstar.module

/** What a module still needs from the rider ([NorthstarModule.attention]): a short [text] and one button. */
class ModuleAttention(val text: String, val action: String, val onAction: () -> Unit)

/**
 * Implemented by Northstar's Application: its start work (settings, modules, trip meters …) waits until the device
 * is unlocked, because the settings live in storage that is locked until then. A module that runs before that
 * (the start receiver of "Start with the device") calls [ensureStarted] once the device is unlocked. Main thread.
 */
interface AppStarter {
    fun ensureStarted()
}
