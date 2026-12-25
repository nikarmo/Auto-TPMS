package io.github.nikarmo.autotpms.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.VisibleForTesting
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

data class AppUpdateInfo(val versionCode: Long, val versionName: String, val apkUrl: String)

enum class UpdateStep { IDLE, CHECKING, UP_TO_DATE, OFFLINE, CHECK_FAILED, DOWNLOADING, NEEDS_PERMISSION, CONFIRM, FAILED }

/** The project page answered, but not with a usable update, so the phone's connection is not to blame. */
internal class BadResponseException(message: String) : IOException(message)

data class AppUpdateState(
    val available: AppUpdateInfo? = null,
    val step: UpdateStep = UpdateStep.IDLE,
    val percent: Int = 0,
    /** "Later" hides the notice for this version; the Settings tab still offers it. */
    val dismissedCode: Long = 0,
    /** Android Auto hides apps that were not installed as if from Google Play, and an update resets that. */
    val mayLeaveAndroidAuto: Boolean = false,
) {
    val busy get() = step == UpdateStep.CHECKING || step == UpdateStep.DOWNLOADING
    val showNotice get() = available != null && available.versionCode != dismissedCode
}

/**
 * Finds a newer APK on the project page, downloads it and opens the Android installer.
 * Android itself refuses an APK signed with a different key than the installed app.
 */
object AppUpdater {
    // Published from main by .github/workflows/build-android-apk.yml
    private const val PAGE_URL = "https://nikarmo.github.io/Auto-TPMS/"
    private const val CHECK_GAP_MS = 60_000L
    private const val PREFS = "updates"
    private const val KEY_DISMISSED = "dismissed_version_code"
    private const val PLAY_STORE = "com.android.vending"
    private val APK_NAME = Regex("""AutoTPMS-\d+\.apk""")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @VisibleForTesting
    internal val _state = MutableStateFlow(AppUpdateState())
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private var lastCheckMs: Long? = null

    @Volatile
    private var visible = false

    /** Downloaded, but waiting for the install permission or for the app to be on screen again. */
    @Volatile
    private var waitingApk: File? = null

    /** Checks whenever the app is opened, at most once a minute. */
    fun onAppVisible(context: Context) {
        val app = context.applicationContext
        visible = true
        waitingApk?.let { apk ->
            if (app.packageManager.canRequestPackageInstalls()) openInstaller(app, apk)
            return
        }
        val last = lastCheckMs
        if (last == null || SystemClock.elapsedRealtime() - last > CHECK_GAP_MS) check(app)
    }

    fun onAppHidden() {
        visible = false
    }

    fun dismiss(context: Context) {
        val code = _state.value.available?.versionCode ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_DISMISSED, code).apply()
        _state.update { it.copy(dismissedCode = code) }
    }

    fun check(context: Context) {
        val app = context.applicationContext
        if (!start(UpdateStep.CHECKING)) return
        lastCheckMs = SystemClock.elapsedRealtime()
        scope.launch {
            try {
                val found = fetchNewer(app)
                val dismissed = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_DISMISSED, 0)
                _state.value = AppUpdateState(
                    available = found,
                    step = if (found == null) UpdateStep.UP_TO_DATE else UpdateStep.IDLE,
                    dismissedCode = dismissed,
                    mayLeaveAndroidAuto = installerOf(app) == PLAY_STORE,
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.update { it.copy(step = failedStep(e)) }
            }
        }
    }

    fun install(context: Context) {
        val app = context.applicationContext
        if (!start(UpdateStep.DOWNLOADING)) return
        scope.launch {
            try {
                // Asked again: a newer build replaces the previous file on the page
                val info = fetchNewer(app)
                if (info == null) {
                    _state.update { it.copy(available = null, step = UpdateStep.UP_TO_DATE) }
                    return@launch
                }
                _state.update { it.copy(available = info) }
                val dir = File(app.cacheDir, "updates")
                val apk = File(dir, "AutoTPMS-${info.versionCode}.apk")
                // A file under its final name is complete, e.g. from before the permission was granted
                if (!apk.exists()) {
                    dir.listFiles()?.forEach { it.delete() }
                    download(info.apkUrl, apk) { percent -> _state.update { it.copy(percent = percent) } }
                }
                if (!isExpected(app, apk, info)) {
                    apk.delete()
                    throw IOException("Unexpected APK")
                }
                when {
                    !app.packageManager.canRequestPackageInstalls() -> {
                        waitingApk = apk
                        _state.update { it.copy(step = UpdateStep.NEEDS_PERMISSION) }
                        if (visible) {
                            app.startActivity(
                                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                    // Android blocks opening the installer from the background
                    visible -> openInstaller(app, apk)
                    else -> {
                        waitingApk = apk
                        _state.update { it.copy(step = UpdateStep.CONFIRM) }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.update { it.copy(step = UpdateStep.FAILED) }
            }
        }
    }

    internal fun failedStep(e: Exception): UpdateStep =
        if (e is IOException && e !is BadResponseException) UpdateStep.OFFLINE else UpdateStep.CHECK_FAILED

    /** False when a check or download is already running. */
    @Synchronized
    private fun start(step: UpdateStep): Boolean {
        if (_state.value.busy) return false
        _state.update { it.copy(step = step, percent = 0) }
        return true
    }

    private fun openInstaller(app: Context, apk: File) {
        waitingApk = null
        try {
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.updates", apk)
            app.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            _state.update { it.copy(step = UpdateStep.CONFIRM) }
        } catch (_: Exception) {
            _state.update { it.copy(step = UpdateStep.FAILED) }
        }
    }

    private fun fetchNewer(app: Context): AppUpdateInfo? {
        val conn = open("${PAGE_URL}version.json")
        val json = try {
            JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
        val installed = PackageInfoCompat.getLongVersionCode(app.packageManager.getPackageInfo(app.packageName, 0))
        return newerThan(installed, json.getLong("versionCode"), json.getString("versionName"), json.getString("apk"))
    }

    /** The published build when it is newer, null when up to date. */
    internal fun newerThan(installedCode: Long, code: Long, name: String, apk: String): AppUpdateInfo? {
        if (!APK_NAME.matches(apk)) throw BadResponseException("Unexpected file name")
        return if (code > installedCode) AppUpdateInfo(code, name, PAGE_URL + apk) else null
    }

    internal fun download(url: String, target: File, onPercent: (Int) -> Unit) {
        val dir = target.parentFile ?: throw IOException("No folder")
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create folder")
        val part = File(dir, "download.part")
        val conn = open(url)
        try {
            val total = conn.contentLengthLong
            var done = 0L
            var lastPercent = 0
            conn.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        val percent = if (total > 0) (done * 100 / total).toInt() else 0
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onPercent(percent)
                        }
                    }
                }
            }
            if (total > 0 && done != total) throw IOException("Incomplete file: $done of $total")
            if (!part.renameTo(target)) throw IOException("Cannot save the file")
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 20_000
        conn.useCaches = false
        val status = conn.responseCode
        if (status != 200) {
            conn.disconnect()
            throw BadResponseException("HTTP $status")
        }
        return conn
    }

    private fun isExpected(app: Context, apk: File, info: AppUpdateInfo): Boolean {
        val found = app.packageManager.getPackageArchiveInfo(apk.path, 0) ?: return false
        return found.packageName == app.packageName && PackageInfoCompat.getLongVersionCode(found) == info.versionCode
    }

    private fun installerOf(app: Context): String? =
        runCatching { app.packageManager.getInstallSourceInfo(app.packageName).installingPackageName }.getOrNull()
}
