package io.github.nikarmo.autotpms.car

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.RectF
import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.Session
import androidx.car.app.model.*
import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.car.app.validation.HostValidator
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.nikarmo.autotpms.Formatter
import io.github.nikarmo.autotpms.MonitorService
import io.github.nikarmo.autotpms.Notifier
import io.github.nikarmo.autotpms.R
import io.github.nikarmo.autotpms.ble.TpmsScanner
import io.github.nikarmo.autotpms.core.*
import io.github.nikarmo.autotpms.data.AppState
import io.github.nikarmo.autotpms.data.Repo
import io.github.nikarmo.autotpms.data.ScanStatus
import io.github.nikarmo.autotpms.draw.ArtColors
import io.github.nikarmo.autotpms.draw.CarArt
import io.github.nikarmo.autotpms.draw.TrendArt
import io.github.nikarmo.autotpms.draw.VehicleArt
import io.github.nikarmo.autotpms.draw.WheelInfo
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

    override fun onCreateScreen(intent: Intent): Screen {
        val canvas = CarCanvas(carContext)
        canvas.open()
        Notifier.follow(intent)
        return DashboardScreen(carContext, canvas)
    }

    override fun onNewIntent(intent: Intent) {
        Notifier.follow(intent)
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
abstract class LiveScreen(carContext: CarContext, protected val canvas: CarCanvas? = null) : Screen(carContext) {
    /** Drawn by the app itself behind the card, while the host allows it. */
    protected open val scene: Scene? = null

    protected val drawsItself get() = scene != null && canvas?.available == true

    init {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                if (drawsItself) canvas?.scene = scene
                var shown: Any? = null
                while (true) {
                    val key = visible(Repo.state.value, Repo.clock())
                    if (shown != null && key != shown) {
                        canvas?.draw()
                        invalidate()
                    }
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

    protected fun colored(text: String, severity: Severity): CharSequence = SpannableString(text).apply {
        if (severity >= Severity.WARNING) setSpan(ForegroundCarColorSpan.create(carColor(severity)), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    protected fun header(title: String, start: Action): Header = Header.Builder().setTitle(title).setStartHeaderAction(start).build()

    /** Puts [card] over the drawing. The pan action is what makes the host pass on taps. */
    protected fun overScene(card: Template): Template = MapWithContentTemplate.Builder().setContentTemplate(card).setMapController(
        MapController.Builder().setMapActionStrip(
            ActionStrip.Builder().addAction(Action.Builder(Action.PAN).setIcon(icon(R.drawable.ic_pan)).build()).build()
        ).build()
    ).build()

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

/** Start screen: the phone's monitor behind a small card, or a plain list where the host does not lend its surface. */
class DashboardScreen(carContext: CarContext, canvas: CarCanvas? = null) : LiveScreen(carContext, canvas) {
    override val scene = object : Scene {
        override fun draw(canvas: Canvas, area: RectF, dp: Float) {
            val s = Repo.state.value
            CarArt.monitor(
                canvas, area, s.config.vehicleType, name(s), if (mode(s) == Mode.DASHBOARD) labels(s) else emptyList(), dp, s.config.bodyCover,
            )
        }

        override fun tap(area: RectF, x: Float, y: Float) {
            val s = Repo.state.value
            if (mode(s) == Mode.DASHBOARD) CarArt.wheelAt(area, s.config.vehicleType, s.config.includeSpare, x, y)?.let(::openWheels)
        }
    }

    init {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                delay(SURFACE_WAIT_MS)
                if (drawsItself && canvas?.received == false) {
                    canvas.giveUp()
                    invalidate()
                }
            }
        }
    }

    private fun openWheels(wheel: Wheel) {
        if (screenManager.top === this) screenManager.push(WheelsScreen(carContext, canvas!!, wheel))
    }

    private enum class Mode { DASHBOARD, NEEDS_PERMISSION, NO_SENSORS }

    private fun mode(s: AppState) = when {
        s.demo != null -> Mode.DASHBOARD
        !s.hasSensors -> Mode.NO_SENSORS
        s.scan == ScanStatus.NO_PERMISSION -> Mode.NEEDS_PERMISSION
        else -> Mode.DASHBOARD
    }

    override fun visible(s: AppState, now: Long): Any {
        val fmt = Formatter(carContext, s.config)
        return listOf(mode(s), s.scan, s.demo, s.vehicleId, s.config.vehicleName, s.others.size, s.heardInstead(now)?.id) + s.activeTires.map { summary(it, s.code(it.wheel, now), fmt, now).toString() }
    }

    override fun onGetTemplate(): Template {
        val s = Repo.state.value
        return when (mode(s)) {
            Mode.DASHBOARD -> if (drawsItself) overScene(card(s)) else dashboard(s)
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

    private fun message(body: Int, icon: Int, action: Action): Template {
        val message = MessageTemplate.Builder(text(body)).setIcon(icon(icon)).addAction(action)
        if (Repo.state.value.others.isNotEmpty()) message.addAction(chooseVehicle())
        return if (drawsItself) overScene(message.setHeader(header(text(R.string.app_name), Action.APP_ICON)).build())
        else message.setTitle(text(R.string.app_name)).setHeaderAction(Action.APP_ICON).build()
    }

    /** The vehicle's name stands above its picture, so the header does not repeat it. */
    private fun title(s: AppState) = text(if (s.demo != null) R.string.demo_active else R.string.app_name)

    private fun name(s: AppState) = Formatter(carContext, s.config).vehicle(s.config)

    private fun chooseVehicle() = Action.Builder().setTitle(text(R.string.set_vehicle)).setIcon(icon(R.drawable.ic_vehicle))
        .setOnClickListener { screenManager.push(VehiclesScreen(carContext, canvas, scene)) }.build()

    private fun exitDemo() = Action.Builder().setTitle(text(R.string.demo_exit)).setOnClickListener { Repo.setDemo(null); invalidate() }.build()

    /** Only what the drawing does not say. Row titles stay put, so every change counts as a refresh. */
    private fun card(s: AppState): Template {
        val fmt = Formatter(carContext, s.config)
        val lines = fmt.summary(s, Repo.clock())
        val heard = s.heardInstead()
        val worst = lines.first()
        val state = Row.Builder().setTitle(text(R.string.car_state))
            .setImage(icon(if (worst.severity == Severity.OK) R.drawable.ic_check else R.drawable.ic_warning, carColor(worst.severity)), Row.IMAGE_TYPE_ICON)
        state.addText(colored(worst.title, worst.severity))
        if (heard != null) state.addText(text(R.string.heard_other, fmt.vehicle(heard.config)))
        else if (lines.size > 1) state.addText(colored("${lines[1].title} · ${lines[1].detail}", lines[1].severity))
        else if (worst.severity >= Severity.WARNING) state.addText(worst.detail)
        val pane = Pane.Builder().addRow(state.build())
            .addRow(Row.Builder().setTitle(text(R.string.target)).addText(fmt.targets()).setImage(icon(R.drawable.ic_gauge), Row.IMAGE_TYPE_ICON).build())
            .addAction(
                Action.Builder().setTitle(text(R.string.car_wheels)).setIcon(icon(R.drawable.ic_tire))
                    .setOnClickListener { openWheels(s.faults().firstOrNull()?.first ?: Wheel.FL) }.build()
            )
        if (s.demo != null) pane.addAction(exitDemo()) else if (s.others.isNotEmpty()) pane.addAction(chooseVehicle())
        return PaneTemplate.Builder(pane.build()).setHeader(header(title(s), Action.APP_ICON)).build()
    }

    private fun labels(s: AppState): List<WheelLabel> {
        val now = Repo.clock()
        val fmt = Formatter(carContext, s.config)
        return s.activeTires.map {
            val p = it.packet
            val code = s.code(it.wheel, now)
            val stale = it.isStale(now)
            val detail = when {
                p == null -> fmt.code(code)
                stale -> fmt.ago(it.lastSeen, now)
                else -> fmt.temperature(p.temperatureC)
            }
            WheelLabel(it.wheel, fmt.wheel(it.wheel), p?.let { fmt.pressureValue(p.pressureKpa) } ?: "–", detail, code.severity, p == null || stale)
        }
    }

    private fun dashboard(s: AppState): Template {
        val now = Repo.clock()
        val fmt = Formatter(carContext, s.config)
        val pane = Pane.Builder()
            .setImage(CarIcon.Builder(IconCompat.createWithBitmap(VehicleArt.dashboard(IMAGE_PX, s.config.vehicleType, name(s), labels(s), colors.copy(bodyCover = s.config.bodyCover)))).build())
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
        if (s.demo != null) pane.addAction(exitDemo()) else if (s.others.isNotEmpty()) pane.addAction(chooseVehicle())
        return PaneTemplate.Builder(pane.build()).setTitle(title(s)).setHeaderAction(Action.APP_ICON).build()
    }

    companion object {
        /** Under 1 MB as ARGB, which is what a binder transaction can carry. */
        const val IMAGE_PX = 480
        private const val SURFACE_WAIT_MS = 5000L
    }
}

/** Every vehicle with its state. A tap shows it; the drawing behind the list stays as it was. */
class VehiclesScreen(carContext: CarContext, canvas: CarCanvas?, override val scene: Scene?) : LiveScreen(carContext, canvas) {
    override fun visible(s: AppState, now: Long): Any {
        val fmt = Formatter(carContext, s.config)
        return s.vehicles.map { fmt.vehicle(it.config) to fmt.status(it, now).title }
    }

    override fun onGetTemplate(): Template {
        val s = Repo.state.value
        val fmt = Formatter(carContext, s.config)
        val list = ItemList.Builder()
        s.vehicles.forEach { v ->
            val state = fmt.status(v, Repo.clock())
            list.addItem(
                Row.Builder().setTitle(fmt.vehicle(v.config)).addText(colored(state.title, state.severity))
                    .setImage(if (v.id == s.vehicleId) icon(R.drawable.ic_check, CarColor.GREEN) else icon(R.drawable.ic_vehicle), Row.IMAGE_TYPE_ICON)
                    .setOnClickListener {
                        Repo.selectVehicle(v.id)
                        screenManager.pop()
                    }.build()
            )
        }
        val template = ListTemplate.Builder().setSingleList(list.build()).setHeader(header(text(R.string.vehicles), Action.BACK)).build()
        return if (drawsItself) overScene(template) else template
    }
}

/** The wheels in a list, the chosen one drawn beside it like the phone's wheel details. */
class WheelsScreen(carContext: CarContext, canvas: CarCanvas, private var wheel: Wheel) : LiveScreen(carContext, canvas) {
    override val scene = object : Scene {
        override fun draw(canvas: Canvas, area: RectF, dp: Float) = CarArt.wheel(canvas, area, info(Repo.state.value), dp)
    }

    private fun info(s: AppState): WheelInfo {
        val now = Repo.clock()
        val fmt = Formatter(carContext, s.config)
        val tire = s.tires.getValue(wheel)
        val p = tire.packet
        val code = s.code(wheel, now)
        return WheelInfo(
            fmt.wheel(wheel), p?.let { fmt.pressureValue(it.pressureKpa) } ?: "–", if (p != null) fmt.pressureUnit else "",
            fmt.code(code), code.severity, fmt.pressure(s.config.targetKpa(wheel)), s.config.targetKpa(wheel),
            listOf(
                text(R.string.temperature) to (p?.let { fmt.temperature(it.temperatureC) } ?: "–"),
                text(R.string.battery) to (p?.batteryPercent?.let { "$it%" } ?: "–"),
                text(R.string.last_reading) to (if (p != null) fmt.ago(tire.lastSeen, now) else "–"),
            ),
            tire.history,
        )
    }

    override fun visible(s: AppState, now: Long): Any {
        val fmt = Formatter(carContext, s.config)
        return s.activeTires.map { summary(it, s.code(it.wheel, now), fmt, now).toString() to it.history.size }
    }

    override fun onGetTemplate(): Template {
        val s = Repo.state.value
        val now = Repo.clock()
        val fmt = Formatter(carContext, s.config)
        val wheels = s.config.wheels
        if (wheel !in wheels) wheel = wheels.first()
        val list = ItemList.Builder()
        s.activeTires.forEach {
            val code = s.code(it.wheel, now)
            list.addItem(
                Row.Builder().setTitle(fmt.wheel(it.wheel)).addText(summary(it, code, fmt, now))
                    .setImage(icon(R.drawable.ic_tire, carColor(code.severity)), Row.IMAGE_TYPE_ICON).build()
            )
        }
        list.setOnSelectedListener { wheel = wheels[it]; canvas?.draw() }.setSelectedIndex(wheels.indexOf(wheel))
        return overScene(ListTemplate.Builder().setSingleList(list.build()).setHeader(header(text(R.string.car_wheels), Action.BACK)).build())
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
