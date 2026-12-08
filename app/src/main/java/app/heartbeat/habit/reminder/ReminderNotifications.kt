package app.heartbeat.habit.reminder

import app.heartbeat.habit.data.AppClock
import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.heartbeat.core.Journey
import app.heartbeat.habit.MainActivity
import app.heartbeat.habit.R
import app.heartbeat.habit.data.DataChangeListener
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.ui.theme.Accent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicBoolean

/** The daily-reminder notification: channel, post, cancel. */
object ReminderNotifications {
    const val CHANNEL_ID = "daily_reminder"
    const val NOTIFICATION_ID = 1001
    private const val REQUEST_OPEN = 10
    private const val REQUEST_LOG = 11

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(CHANNEL_ID, "Daily reminder", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "A gentle nudge when today's beat isn't logged yet"
        }
        nm.createNotificationChannel(channel)
    }

    /** Intent that brings the app forward like the launcher does (no duplicate activity). */
    fun openAppIntent(context: Context): Intent =
        Intent.makeMainActivity(ComponentName(context, MainActivity::class.java))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    @SuppressLint("MissingPermission") // checked just below
    fun show(context: Context, habitName: String, title: String = "Today's beat is waiting", text: String = habitName) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        ensureChannel(context)

        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(context, REQUEST_OPEN, openAppIntent(context), flags)
        val log = PendingIntent.getBroadcast(
            context,
            REQUEST_LOG,
            Intent(context, LogTodayReceiver::class.java).setAction(LogTodayReceiver.ACTION_LOG_TODAY),
            flags,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_heartbeat)
            .setColor(Accent.accent.toArgb())
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .addAction(R.drawable.ic_stat_heartbeat, "Log it", log)
            .setAutoCancel(true)
            // "Today's beat" means nothing tomorrow: let it disappear at local midnight.
            .setTimeoutAfter(Journey.millisUntilNextMidnight(ZonedDateTime.now(), slackMillis = 0L))
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            nm.notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            // Permission revoked between the check and the post: stay silent.
        }
    }

    fun cancel(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    private val installed = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Call once from Application.onCreate: creates the channel and clears a showing reminder as soon as
     * today gets logged anywhere (app, widget, notification).
     */
    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        ensureChannel(context.applicationContext)
        ServiceLocator.listeners += DataChangeListener { ctx ->
            scope.launch {
                try {
                    ServiceLocator.prefs(ctx).current() // loads "Day ends at" before asking what today is
                    if (ServiceLocator.repository(ctx).isLogged(AppClock.today())) cancel(ctx)
                } catch (e: Exception) {
                    Log.w(TAG, "Reminder check failed", e)
                }
            }
        }
    }

    private const val TAG = "ReminderNotifications"
}
