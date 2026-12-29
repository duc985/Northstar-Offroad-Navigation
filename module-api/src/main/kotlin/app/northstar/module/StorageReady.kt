package app.northstar.module

import android.content.Context

/** Longest wait for the shared storage after the device's start. */
const val STORAGE_WAIT_MS = 20_000L

/**
 * The app's folder on the shared storage (maps, elevation data, overlays) can be used. Right after the device's start it
 * can't: Android makes this storage available some time after the unlock, seconds later on a slow tablet.
 */
fun Context.storageReady(): Boolean = getExternalFilesDir(null) != null

/** Waits until [ready], at most [maxMs]; returns whether it is. Not on the main thread. */
fun awaitReady(maxMs: Long = STORAGE_WAIT_MS, stepMs: Long = 100, ready: () -> Boolean): Boolean {
    val end = System.nanoTime() + maxMs * 1_000_000
    while (!ready()) {
        if (System.nanoTime() >= end) return false
        Thread.sleep(stepMs)
    }
    return true
}
