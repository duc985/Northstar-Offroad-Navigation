package app.northstar.autostart

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import app.northstar.module.AppStarter
import app.northstar.module.awaitReady
import app.northstar.module.storageReady
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val TAG = "Autostart"

/** Longest wait for the device to be unlocked after the early start signal (with a screen lock, BOOT_COMPLETED opens it). */
private const val UNLOCK_WAIT_MS = 20_000L

/**
 * Opens Northstar after the device has started. Enabled only while the module is on.
 *
 * Reacts to the early start signal (LOCKED_BOOT_COMPLETED, right after the system is up) instead of waiting for
 * BOOT_COMPLETED, which Android hands to every installed app one after the other – on a tablet with many apps that
 * costs seconds. The settings are locked until the device is unlocked (automatic without a screen lock), so the
 * receiver waits for that, lets the app do its start work and then opens it. BOOT_COMPLETED is the fallback.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action !in START_ACTIONS) return
        if (opened) { Log.i(TAG, "$action: already open (${SystemClock.elapsedRealtime()} ms after boot)"); return }
        val app = context.applicationContext
        val pending = goAsync()
        thread(name = "autostart") {
            try {
                val users = app.getSystemService(UserManager::class.java)
                val from = SystemClock.elapsedRealtime()
                while (users?.isUserUnlocked == false && SystemClock.elapsedRealtime() - from < UNLOCK_WAIT_MS) Thread.sleep(100)
                if (users?.isUserUnlocked == false) { Log.i(TAG, "$action: still locked – opens after unlocking"); return@thread }
                // Maps and overlays are on the shared storage, which comes a moment after the unlock
                if (!awaitReady { app.storageReady() }) Log.w(TAG, "$action: no shared storage yet")
                val done = CountDownLatch(1)
                Handler(Looper.getMainLooper()).post { try { open(app, action) } finally { done.countDown() } }
                done.await(10, TimeUnit.SECONDS)
            } catch (e: Exception) {
                Log.w(TAG, "start after boot failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    /** Main thread, device unlocked. */
    private fun open(context: Context, action: String?) {
        if (opened) return
        // Settings, modules … – they waited for the unlock; this also tells whether the module is still on
        (context as? AppStarter)?.ensureStarted()
        when (decide(action, AutostartModule.active) { Settings.canDrawOverlays(context) }) {
            BootDecision.IGNORE -> Unit
            // Module off but the receiver left on (Northstar's data was cleared): switch it off for good
            BootDecision.SWITCH_OFF -> { Log.i(TAG, "module off – start receiver switched off"); AutostartModule.setReceiver(context, false) }
            BootDecision.NOT_ALLOWED -> Log.i(TAG, "not allowed to open after the start")
            BootDecision.OPEN -> {
                val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
                opened = true
                Log.i(TAG, "$action: opening Northstar ${SystemClock.elapsedRealtime()} ms after boot")
                runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { opened = false; Log.w(TAG, "could not open Northstar after the start", it) }
            }
        }
    }

    internal enum class BootDecision { IGNORE, SWITCH_OFF, NOT_ALLOWED, OPEN }

    internal companion object {
        val START_ACTIONS = setOf(Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED)

        /** Opened in this process already – the later start signal must not pull Northstar to the front again. */
        @Volatile var opened = false

        /** What to do with a broadcast: only the device start counts; [allowed] is asked only when it matters. */
        fun decide(action: String?, moduleOn: Boolean, allowed: () -> Boolean): BootDecision = when {
            action !in START_ACTIONS -> BootDecision.IGNORE
            !moduleOn -> BootDecision.SWITCH_OFF
            !allowed() -> BootDecision.NOT_ALLOWED
            else -> BootDecision.OPEN
        }
    }
}
