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
import io.github.nikarmo.autotpms.core.Vehicle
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
    fun alert(entry: AlertEntry, vehicle: Vehicle, demo: Boolean) {
        val config = vehicle.config
        val fmt = Formatter(context, config)
        val prefix = if (demo) context.getString(R.string.demo_prefix) + " " else ""
        val name = if (Repo.state.value.others.isNotEmpty()) "${fmt.vehicle(config)} · " else ""
        val title = "$prefix$name${fmt.wheel(entry.wheel)}: ${fmt.code(entry.code)}"
        val text = "${fmt.pressure(entry.kpa)} · ${fmt.temperature(entry.tempC)}"
        val carIntent = CarPendingIntent.getCarApp(
            context, vehicle.id,
            Intent(Intent.ACTION_VIEW).setComponent(ComponentName(context, TpmsCarAppService::class.java)).putExtra(VEHICLE, vehicle.id),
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
            .setContentIntent(openApp(context, vehicle.id))
            .extend(
                CarAppExtender.Builder()
                    .setContentTitle(title)
                    .setContentText(text)
                    .setImportance(NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setContentIntent(carIntent)
                    .build()
            )
        manager.notify(100 * vehicle.id + entry.wheel.ordinal, builder)
    }

    companion object {
        private const val ALERTS = "alerts"
        private const val MONITOR = "monitor"
        const val MONITOR_ID = 1

        /** Id of the vehicle to show. */
        private const val VEHICLE = "vehicle"

        /** Shows the vehicle that the tapped alert was about. */
        fun follow(intent: Intent?) {
            val id = intent?.getIntExtra(VEHICLE, 0) ?: return
            if (id != 0) Repo.selectVehicle(id)
        }

        private fun openApp(context: Context, vehicle: Int = 0): PendingIntent = PendingIntent.getActivity(
            context, vehicle,
            Intent(context, MainActivity::class.java).putExtra(VEHICLE, vehicle).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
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
