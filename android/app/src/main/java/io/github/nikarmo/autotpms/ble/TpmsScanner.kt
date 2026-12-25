package io.github.nikarmo.autotpms.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import io.github.nikarmo.autotpms.core.Decoder
import io.github.nikarmo.autotpms.data.Repo
import io.github.nikarmo.autotpms.data.ScanStatus

/**
 * One shared BLE scan. The phone UI, the car session and the background service each hold it open
 * independently; it runs while anybody needs it.
 */
@SuppressLint("MissingPermission") // checked in restart()
object TpmsScanner {
    enum class Client { PHONE, CAR, SERVICE }

    val PERMISSIONS = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

    private val BR_SERVICE = ParcelUuid.fromString("000027a5-0000-1000-8000-00805f9b34fb")

    // Filters are required for scanning to continue with the screen off.
    private val filters = listOf(
        ScanFilter.Builder().setManufacturerData(Decoder.COMPANY_TPMS, byteArrayOf()).build(),
        ScanFilter.Builder().setManufacturerData(Decoder.COMPANY_LY, byteArrayOf()).build(),
        ScanFilter.Builder().setServiceUuid(BR_SERVICE).build(),
        ScanFilter.Builder().setDeviceName("BR").build(),
    )

    // Android quietly downgrades scans older than 30 minutes.
    private const val RENEW_MS = 20 * 60_000L

    private val handler = Handler(Looper.getMainLooper())
    private val renew = Runnable { restart() }
    private val clients = mutableSetOf<Client>()
    private lateinit var app: Context
    private var active: BluetoothLeScanner? = null
    private var activeMode = -1

    fun hasPermission(context: Context) =
        PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun init(context: Context) {
        app = context.applicationContext
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                active = null // the stack drops scans when it goes down
                if (clients.isNotEmpty()) restart()
            }
        }, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
    }

    fun acquire(client: Client) {
        clients += client
        // Unconditional while broken so that a freshly granted permission is picked up.
        if (active == null || wantedMode() != activeMode) restart()
    }

    fun release(client: Client) {
        if (!clients.remove(client)) return
        if (clients.isEmpty()) {
            stop()
            Repo.setScan(ScanStatus.IDLE)
        } else if (wantedMode() != activeMode) restart()
    }

    private fun wantedMode() =
        if (clients.any { it != Client.SERVICE }) ScanSettings.SCAN_MODE_LOW_LATENCY else ScanSettings.SCAN_MODE_BALANCED

    private fun stop() {
        handler.removeCallbacks(renew)
        try {
            active?.stopScan(callback)
        } catch (e: RuntimeException) { // Bluetooth turned off or permission revoked in the meantime
            Log.w("TpmsScanner", "stopScan", e)
        }
        active = null
    }

    private fun restart() {
        stop()
        val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter
        Repo.setScan(
            when {
                adapter == null -> ScanStatus.UNSUPPORTED
                !hasPermission(app) -> ScanStatus.NO_PERMISSION
                !adapter.isEnabled -> ScanStatus.BLUETOOTH_OFF
                else -> start(adapter)
            }
        )
    }

    private fun start(adapter: BluetoothAdapter): ScanStatus {
        val scanner = adapter.bluetoothLeScanner ?: return ScanStatus.BLUETOOTH_OFF
        activeMode = wantedMode()
        return try {
            scanner.startScan(filters, ScanSettings.Builder().setScanMode(activeMode).build(), callback)
            active = scanner
            handler.postDelayed(renew, RENEW_MS)
            ScanStatus.SCANNING
        } catch (e: RuntimeException) {
            Log.e("TpmsScanner", "startScan", e)
            ScanStatus.FAILED
        }
    }

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val record = result.scanRecord ?: return
            val data = record.manufacturerSpecificData ?: return
            for (i in 0 until data.size()) {
                val packet = Decoder.decode(
                    companyId = data.keyAt(i),
                    data = data.valueAt(i),
                    address = result.device.address,
                    name = record.deviceName,
                    hasBrService = record.serviceUuids?.contains(BR_SERVICE) == true,
                    rssi = result.rssi,
                ) ?: continue
                Repo.onPacket(packet)
                return
            }
        }

        override fun onScanFailed(errorCode: Int) {
            if (errorCode == SCAN_FAILED_ALREADY_STARTED) return
            Log.e("TpmsScanner", "Scan failed: $errorCode")
            active = null
            Repo.setScan(ScanStatus.FAILED)
            handler.removeCallbacks(renew)
            handler.postDelayed(renew, 60_000)
        }
    }
}
