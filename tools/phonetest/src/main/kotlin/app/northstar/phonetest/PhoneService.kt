package app.northstar.phonetest

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import app.northstar.core.phone.PhoneBanner

/** Keeps the connection while another app is in front, and shows the banner there as a silent Android notification. */
class PhoneService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        channels(this)
        val started = runCatching { startForeground(LINK, statusNote(this, Phone.state), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) }
        // Also restarted by Android after it ended the app: then only if it was on, and the permission is still there
        if (started.isFailure || !Phone.wanted || !Phone.allowed(this)) {
            started.exceptionOrNull()?.let { Report.add("service not started: ${it.javaClass.simpleName}") }
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent == null) Report.add("restarted by Android")
        Phone.run()
        return START_STICKY
    }

    override fun onDestroy() { Phone.halt(); super.onDestroy() }

    companion object {
        private const val LINK = 1
        private const val BANNER = 2

        fun start(c: Context) { c.startForegroundService(Intent(c, PhoneService::class.java)) }
        fun stop(c: Context) { c.stopService(Intent(c, PhoneService::class.java)); hide(c) }

        private fun manager(c: Context) = c.getSystemService(NotificationManager::class.java)

        private fun channels(c: Context) = manager(c).createNotificationChannels(listOf(
            NotificationChannel("link", "Connection", NotificationManager.IMPORTANCE_LOW),
            // High = Android shows it in front of other apps. Northstar makes no sounds, nor does this.
            NotificationChannel("banner", "Messages of the iPhone", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false) },
        ))

        private fun open(c: Context) = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

        private fun statusNote(c: Context, s: LinkState) = Notification.Builder(c, "link").setSmallIcon(R.drawable.ic_message)
            .setContentTitle("Northstar Phone Test").setContentText(s.text).setContentIntent(open(c)).setOngoing(true).build()

        fun status(c: Context, s: LinkState) = post(c, LINK, statusNote(c, s))

        fun show(c: Context, b: PhoneBanner.Shown, text: String) {
            channels(c)
            post(c, BANNER, Notification.Builder(c, "banner").setSmallIcon(if (b.note.call) R.drawable.ic_call else R.drawable.ic_message)
                .setContentTitle(Phone.titleOf(b.note)).setContentText(text).setSubText(b.note.appName.ifEmpty { null })
                .setCategory(if (b.note.call) Notification.CATEGORY_CALL else Notification.CATEGORY_MESSAGE)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setLocalOnly(true).setContentIntent(open(c)).build())
        }

        fun hide(c: Context) = manager(c).cancel(BANNER)

        @SuppressLint("MissingPermission", "NotificationPermission") // without it Android leaves the notification out
        private fun post(c: Context, id: Int, n: Notification) = manager(c).notify(id, n)
    }
}
