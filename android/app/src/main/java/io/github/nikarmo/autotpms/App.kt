package io.github.nikarmo.autotpms

import android.app.Application
import io.github.nikarmo.autotpms.ble.TpmsScanner
import io.github.nikarmo.autotpms.data.Repo

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
        TpmsScanner.init(this)
        val notifier = Notifier(this)
        Repo.onAlert = notifier::alert
    }
}
