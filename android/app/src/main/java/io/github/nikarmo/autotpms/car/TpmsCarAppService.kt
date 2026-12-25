package io.github.nikarmo.autotpms.car

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.Session
import androidx.car.app.model.*
import androidx.car.app.validation.HostValidator
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.nikarmo.autotpms.Formatter
import io.github.nikarmo.autotpms.MonitorService
import io.github.nikarmo.autotpms.R
import io.github.nikarmo.autotpms.ble.TpmsScanner
import io.github.nikarmo.autotpms.core.*
import io.github.nikarmo.autotpms.data.AppState
import io.github.nikarmo.autotpms.data.Repo
import io.github.nikarmo.autotpms.data.ScanStatus
import io.github.nikarmo.autotpms.draw.ArtColors
import io.github.nikarmo.autotpms.draw.TrendArt
import io.github.nikarmo.autotpms.draw.VehicleArt
import io.github.nikarmo.autotpms.draw.WheelLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class TpmsCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        else HostValidator.Builder(this).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()

    override fun onCreateSession(): Session = TpmsSession()
}

class TpmsSession : Session() {
    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                // For the whole session, not just while visible: alerts must work over the map too.
                TpmsScanner.acquire(TpmsScanner.Client.CAR)
                MonitorService.sync(carContext)
            }

            override fun onDestroy(owner: LifecycleOwner) = TpmsScanner.release(TpmsScanner.Client.CAR)
        })
    }

    override fun onCreateScreen(intent: Intent): Screen = DashboardScreen(carContext)

    override fun onNewIntent(intent: Intent) {
        carContext.getCarService(ScreenManager::class.java).popToRoot()
    }

    override fun onCarConfigurationChanged(newConfiguration: Configuration) {
        carContext.getCarService(ScreenManager::class.java).top.invalidate()
    }
}

/**
 * Redraws at most every [REFRESH_MS] and only when something visible changed.
 *
 * Hosts allow a handful of "new" templates per task but unlimited refreshes. A template counts as a refresh
 * only while its title, row count and row titles stay the same, so live values go in row text and images.
 */
abstract class LiveScreen(carContext: CarContext) : Screen(carContext) {
    init {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                var shown: Any? = null
                while (true) {
                    val key = visible(Repo.state.value, Repo.clock())
                    if (shown != null && key != shown) invalidate()
                    shown = key
                    delay(REFRESH_MS)
                }
            }
        }
    }

    /** Everything on screen that can change, already formatted. */
    protected abstract fun visible(s: AppState, now: Long): Any

    /** The pictures have a dark background of their own, by day too. */
    protected val colors = ArtColors.Dark

    protected fun icon(res: Int, tint: CarColor = CarColor.DEFAULT): CarIcon =
        CarIcon.Builder(IconCompat.createWithResource(carContext, res)).setTint(tint).build()

    protected fun text(id: Int, vararg args: Any): String = carContext.getString(id, *args)

    protected fun carColor(s: Severity): CarColor = when (s) {
        Severity.OK -> CarColor.GREEN
        Severity.UNKNOWN -> CarColor.SECONDARY
        Severity.WARNING -> CarColor.YELLOW
        Severity.CRITICAL -> CarColor.RED
    }

    /** "2.41 bar · 31°C · Low pressure", with the fault coloured. */
    protected fun summary(tire: TireState, code: Code, fmt: Formatter, now: Long): CharSequence {
        val p = tire.packet ?: return fmt.code(code)
        val reading = "${fmt.pressure(p.pressureKpa)} · ${fmt.temperature(p.temperatureC)}"
        val note = when {
            code != Code.OK -> fmt.code(code)
            tire.isStale(now) -> fmt.ago(tire.lastSeen, now)
            else -> return reading
        }
        val span = SpannableString("$reading · $note")
        if (code != Code.OK) {
            span.setSpan(ForegroundCarColorSpan.create(carColor(code.severity)), reading.length + 3, span.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return span
    }

    private companion object {
        const val REFRESH_MS = 2000L
    }
}

class DashboardScreen(carContext: CarContext) : LiveScreen(carContext) {
    private enum class Mode { DASHBOARD, NEEDS_PERMISSION, NO_SENSORS }

    private fun mode(s: AppState) = when {
        s.demo != null -> Mode.DASHBOARD
        !s.hasSensors -> Mode.NO_SENSORS
        s.scan == ScanStatus.NO_PERMISSION -> Mode.NEEDS_PERMISSION
        else -> Mode.DASHBOARD
    }

    override fun visible(s: AppState, now: Long): Any {
        val fmt = Formatter(carContext, s.config)
        return listOf(mode(s), s.scan, s.demo) + s.activeTires.map { summary(it, s.code(it.wheel, now), fmt, now).toString() }
    }

    override fun onGetTemplate(): Template {
        val s = Repo.state.value
        return when (mode(s)) {
            Mode.DASHBOARD -> dashboard(s)
            Mode.NEEDS_PERMISSION -> message(R.string.car_permission, R.drawable.ic_bluetooth, action(R.string.allow) {
                carContext.requestPermissions(TpmsScanner.PERMISSIONS.toList()) { _, _ ->
                    TpmsScanner.acquire(TpmsScanner.Client.CAR)
                    invalidate()
                }
            })
            Mode.NO_SENSORS -> message(R.string.car_no_sensors, R.drawable.ic_sensor, action(R.string.try_demo) {
                Repo.setDemo(DemoScenario.NORMAL)
                invalidate()
            })
        }
    }

    private fun action(title: Int, onClick: () -> Unit): Action =
        Action.Builder().setTitle(text(title)).setOnClickListener(ParkedOnlyOnClickListener.create(onClick)).build()

    private fun message(body: Int, icon: Int, action: Action): Template =
        MessageTemplate.Builder(text(body)).setTitle(text(R.string.app_name)).setHeaderAction(Action.APP_ICON)
            .setIcon(icon(icon)).addAction(action).build()

    private fun dashboard(s: AppState): Template {
        val now = Repo.clock()
        val fmt = Formatter(carContext, s.config)
        val labels = s.activeTires.map {
            WheelLabel(
                it.wheel,
                it.packet?.let { p -> fmt.pressureValue(p.pressureKpa) } ?: "–",
                it.packet?.let { p -> fmt.temperature(p.temperatureC) } ?: "",
                s.code(it.wheel, now).severity,
            )
        }
        val pane = Pane.Builder()
            .setImage(CarIcon.Builder(IconCompat.createWithBitmap(VehicleArt.dashboard(IMAGE_PX, s.config.vehicleType, labels, colors))).build())
        // A pane fits four rows; the spare is drawn on the car and has its own tile.
        s.activeTires.filter { it.wheel != Wheel.SPARE }.forEach {
            val code = s.code(it.wheel, now)
            pane.addRow(
                Row.Builder().setTitle(fmt.wheel(it.wheel)).addText(summary(it, code, fmt, now))
                    .setImage(icon(R.drawable.ic_tire, carColor(code.severity)), Row.IMAGE_TYPE_ICON).build()
            )
        }
        pane.addAction(
            Action.Builder().setTitle(text(R.string.car_details)).setIcon(icon(R.drawable.ic_grid))
                .setOnClickListener { screenManager.push(TilesScreen(carContext)) }.build()
        )
        if (s.demo != null) {
            pane.addAction(
                Action.Builder().setTitle(text(R.string.demo_exit)).setOnClickListener { Repo.setDemo(null); invalidate() }.build()
            )
        }
        val title = if (s.demo != null) text(R.string.demo_active) else s.config.vehicleName.ifBlank { text(R.string.app_name) }
        return PaneTemplate.Builder(pane.build()).setTitle(title).setHeaderAction(Action.APP_ICON).build()
    }

    companion object {
        /** Under 1 MB as ARGB, which is what a binder transaction can carry. */
        const val IMAGE_PX = 480
    }
}

class TilesScreen(carContext: CarContext) : LiveScreen(carContext) {
    override fun visible(s: AppState, now: Long): Any {
        val fmt = Formatter(carContext, s.config)
        return s.activeTires.map { summary(it, s.code(it.wheel, now), fmt, now).toString() }
    }

    override fun onGetTemplate(): Template {
        val s = Repo.state.value
        val now = Repo.clock()
        val fmt = Formatter(carContext, s.config)
        val items = ItemList.Builder()
        s.activeTires.forEach { tire ->
            val code = s.code(tire.wheel, now)
            val p = tire.packet
            val image = VehicleArt.gauge(
                192, p?.let { fmt.pressureValue(it.pressureKpa) } ?: "–", fmt.pressureUnit, p?.pressureKpa,
                s.config.targetKpa(tire.wheel), code.severity, colors,
            )
            items.addItem(
                GridItem.Builder().setTitle(fmt.wheel(tire.wheel))
                    .setText(if (code == Code.OK && p != null) fmt.temperature(p.temperatureC) else fmt.code(code))
                    .setImage(CarIcon.Builder(IconCompat.createWithBitmap(image)).build(), GridItem.IMAGE_TYPE_LARGE)
                    .setOnClickListener { screenManager.push(TireScreen(carContext, tire.wheel)) }.build()
            )
        }
        return GridTemplate.Builder().setTitle(text(R.string.car_details)).setHeaderAction(Action.BACK)
            .setSingleList(items.build()).build()
    }
}

class TireScreen(carContext: CarContext, private val wheel: Wheel) : LiveScreen(carContext) {
    private fun rows(s: AppState, now: Long): List<Pair<Int, CharSequence>> {
        val fmt = Formatter(carContext, s.config)
        val tire = s.tires.getValue(wheel)
        val p = tire.packet
        return listOf(
            R.string.pressure to summary(tire, s.code(wheel, now), fmt, now),
            R.string.target to fmt.pressure(s.config.targetKpa(wheel)),
            R.string.battery to (p?.batteryPercent?.let { "$it%" } ?: "–"),
            R.string.last_reading to (if (p != null) fmt.ago(tire.lastSeen, now) else "–"),
        )
    }

    override fun visible(s: AppState, now: Long): Any = rows(s, now).map { it.second.toString() }

    override fun onGetTemplate(): Template {
        val s = Repo.state.value
        val fmt = Formatter(carContext, s.config)
        val pane = Pane.Builder()
        rows(s, Repo.clock()).forEach { (title, value) ->
            pane.addRow(Row.Builder().setTitle(text(title)).addText(value).build())
        }
        TrendArt.bitmap(DashboardScreen.IMAGE_PX, s.tires.getValue(wheel).history, s.config.targetKpa(wheel), colors)?.let {
            pane.setImage(CarIcon.Builder(IconCompat.createWithBitmap(it)).build())
        }
        return PaneTemplate.Builder(pane.build()).setTitle(fmt.wheel(wheel)).setHeaderAction(Action.BACK).build()
    }
}
