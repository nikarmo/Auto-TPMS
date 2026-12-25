package io.github.nikarmo.autotpms

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.car.app.CarContext
import androidx.car.app.notification.CarAppExtender
import androidx.car.app.notification.CarNotificationManager
import androidx.car.app.notification.CarPendingIntent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.nikarmo.autotpms.car.TpmsCarAppService
import io.github.nikarmo.autotpms.core.AlertEntry
import io.github.nikarmo.autotpms.core.Severity
import io.github.nikarmo.autotpms.data.Repo

class Notifier(private val context: Context) {
    private val manager = CarNotificationManager.from(context)

    init {
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(ALERTS, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(context.getString(R.string.channel_alerts)).build()
        )
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(MONITOR, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(context.getString(R.string.channel_monitor)).build()
        )
    }

    /** Shows on the phone and as a heads-up banner on the car screen, whatever app is open there. */
    @SuppressLint("MissingPermission") // posting is a no-op without the permission
    fun alert(entry: AlertEntry, demo: Boolean) {
        val config = Repo.state.value.config
        val fmt = Formatter(context, config)
        val prefix = if (demo) context.getString(R.string.demo_prefix) + " " else ""
        val title = "$prefix${fmt.wheel(entry.wheel)}: ${fmt.code(entry.code)}"
        val text = "${fmt.pressure(entry.kpa)} · ${fmt.temperature(entry.tempC)}"
        val carIntent = CarPendingIntent.getCarApp(
            context, 1,
            Intent(Intent.ACTION_VIEW).setComponent(ComponentName(context, TpmsCarAppService::class.java)),
            PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(context, ALERTS)
            .setSmallIcon(R.drawable.ic_tire)
            .setContentTitle(title)
            .setContentText(text)
            .setColor(if (entry.code.severity == Severity.CRITICAL) 0xFFDC3C3D.toInt() else 0xFFFBB315.toInt())
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setSilent(!config.soundAlerts)
            .setContentIntent(openApp(context))
            .extend(
                CarAppExtender.Builder()
                    .setContentTitle(title)
                    .setContentText(text)
                    .setImportance(NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setContentIntent(carIntent)
                    .build()
            )
        manager.notify(100 + entry.wheel.ordinal, builder)
    }

    companion object {
        private const val ALERTS = "alerts"
        private const val MONITOR = "monitor"
        const val MONITOR_ID = 1

        private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )

        fun monitorNotification(context: Context): Notification = NotificationCompat.Builder(context, MONITOR)
            .setSmallIcon(R.drawable.ic_tire)
            .setContentTitle(context.getString(R.string.monitoring_title))
            .setContentText(context.getString(R.string.monitoring_text))
            .setOngoing(true)
            .setContentIntent(openApp(context))
            .addAction(
                0, context.getString(R.string.stop),
                PendingIntent.getService(
                    context, 2, Intent(context, MonitorService::class.java).setAction(MonitorService.STOP),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
    }
}
