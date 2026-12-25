package io.github.nikarmo.autotpms

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import io.github.nikarmo.autotpms.ble.TpmsScanner
import io.github.nikarmo.autotpms.data.Repo

/** Keeps the scan alive while another app (or the map in the car) is on screen. */
class MonitorService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(
                this, Notifier.MONITOR_ID, Notifier.monitorNotification(this),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } catch (e: RuntimeException) { // permission revoked, or a sticky restart Android does not allow
            Log.w("MonitorService", "Cannot run in foreground", e)
            stopSelf()
            return START_NOT_STICKY
        }
        TpmsScanner.acquire(TpmsScanner.Client.SERVICE)
        return START_STICKY
    }

    override fun onDestroy() {
        TpmsScanner.release(TpmsScanner.Client.SERVICE)
        super.onDestroy()
    }

    companion object {
        const val STOP = "stop"

        /** Starts or stops the service to match settings. Safe to call at any time. */
        fun sync(context: Context) {
            val s = Repo.state.value
            val intent = Intent(context, MonitorService::class.java)
            if (s.config.backgroundMonitoring && s.vehicles.any { it.hasSensors } && TpmsScanner.hasPermission(context)) {
                try {
                    context.startForegroundService(intent)
                } catch (e: ForegroundServiceStartNotAllowedException) {
                    // From the car with the phone app closed. The car session keeps scanning on its own.
                    Log.i("MonitorService", "Background start not allowed", e)
                }
            } else {
                context.stopService(intent)
            }
        }
    }
}
