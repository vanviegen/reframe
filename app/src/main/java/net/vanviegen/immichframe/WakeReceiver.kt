package net.vanviegen.immichframe

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.app.AlarmManagerCompat
import java.time.LocalDateTime
import java.time.ZoneId

/** Turns the screen back on when the schedule's window starts; the slideshow, still on top, takes it from there. */
class WakeReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "immichframe:wake")
            .acquire(60_000)
    }

    companion object {
        fun schedule(context: Context, at: LocalDateTime) {
            val intent = PendingIntent.getBroadcast(context, 0, Intent(context, WakeReceiver::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            AlarmManagerCompat.setAndAllowWhileIdle(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager,
                AlarmManager.RTC_WAKEUP, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), intent)
        }
    }
}
