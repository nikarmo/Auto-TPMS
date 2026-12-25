package io.github.nikarmo.autotpms

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nikarmo.autotpms.ble.TpmsScanner
import io.github.nikarmo.autotpms.data.AppUpdater
import io.github.nikarmo.autotpms.data.Repo
import io.github.nikarmo.autotpms.ui.Root
import io.github.nikarmo.autotpms.ui.isDark
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val denied = TpmsScanner.PERMISSIONS.any { result[it] == false }
        if (denied && TpmsScanner.PERMISSIONS.none(::shouldShowRequestPermissionRationale)) {
            // The system no longer shows the dialog; settings are the only way left.
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
        TpmsScanner.acquire(TpmsScanner.Client.PHONE)
        MonitorService.sync(this)
    }

    fun askPermissions() {
        val notifications = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray()
        permissions.launch(TpmsScanner.PERMISSIONS + notifications)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) Notifier.follow(intent)
        enableEdgeToEdge()
        setContent {
            val state by Repo.state.collectAsStateWithLifecycle()
            val now by produceState(Repo.clock()) {
                while (true) {
                    delay(5000)
                    value = Repo.clock()
                }
            }
            val dark = isDark(state.config)
            LaunchedEffect(dark) {
                val clear = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(style, style)
            }
            Root(state, now)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Notifier.follow(intent)
    }

    override fun onStart() {
        super.onStart()
        TpmsScanner.acquire(TpmsScanner.Client.PHONE)
        MonitorService.sync(this)
        AppUpdater.onAppVisible(this)
    }

    override fun onStop() {
        AppUpdater.onAppHidden()
        TpmsScanner.release(TpmsScanner.Client.PHONE)
        super.onStop()
    }
}
