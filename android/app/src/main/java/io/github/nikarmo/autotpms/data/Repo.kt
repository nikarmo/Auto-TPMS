package io.github.nikarmo.autotpms.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
import androidx.annotation.VisibleForTesting
import io.github.nikarmo.autotpms.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.Executors

enum class ScanStatus { IDLE, SCANNING, NO_PERMISSION, BLUETOOTH_OFF, UNSUPPORTED, FAILED }

data class AppState(
    val config: Config = Config(),
    val realTires: Map<Wheel, TireState> = emptyTires(),
    val realAlerts: List<AlertEntry> = emptyList(),
    val demo: DemoScenario? = null,
    /** Whether the demo goes wrong on the front axle or on the rear one. */
    val demoFront: Boolean = true,
    val demoTires: Map<Wheel, TireState> = emptyTires(),
    val demoAlerts: List<AlertEntry> = emptyList(),
    /** Nearby sensors by address, including ones not assigned to a wheel. */
    val discovered: Map<String, Packet> = emptyMap(),
    val scan: ScanStatus = ScanStatus.IDLE,
    /** The vehicle on screen: [config], [realTires] and [realAlerts] are its own. */
    val vehicleId: Int = 1,
    /** The rest, monitored just the same. */
    val others: List<Vehicle> = emptyList(),
) {
    /** All of them in the order they were added, each with the settings that apply to it. */
    val vehicles: List<Vehicle>
        get() = (others.map { it.copy(config = config.forVehicle(it.config)) } + Vehicle(vehicleId, config, realTires, realAlerts)).sortedBy { it.id }

    fun with(v: Vehicle) =
        if (v.id == vehicleId) copy(config = config.forVehicle(v.config), realTires = v.tires, realAlerts = v.alerts)
        else copy(others = others.map { if (it.id == v.id) v else it })

    /** Another vehicle whose sensors come in while the one on screen is silent: most likely the one being driven. */
    fun heardInstead(now: Long = Repo.clock()): Vehicle? {
        if (demo != null || !hasSensors) return null
        val here = activeTires.maxOf { it.lastSeen }
        return vehicles.maxBy { it.lastSeen }.takeIf { it.id != vehicleId && now - it.lastSeen < SILENCE_MS && it.lastSeen - here >= SILENCE_MS }
    }

    val tires get() = if (demo != null) demoTires else realTires
    val alerts get() = if (demo != null) demoAlerts else realAlerts
    val activeTires get() = config.wheels.map { tires.getValue(it) }
    val hasSensors get() = config.wheels.any { realTires.getValue(it).sensorId != null }

    fun code(wheel: Wheel, now: Long = Repo.clock()) = evaluate(tires.getValue(wheel), config, now)

    /** Most severe fault first; empty when nothing needs attention. */
    fun faults(now: Long = Repo.clock()): List<Pair<Wheel, Code>> =
        config.wheels.map { it to code(it, now) }.filter { it.second.severity >= Severity.WARNING }
            .sortedByDescending { it.second }
}

private const val SILENCE_MS = 5 * 60_000L

/** Single source of truth shared by the phone UI, the car UI and the background service. Main thread only. */
object Repo {
    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state

    /** Called when a wheel develops a new fault. */
    var onAlert: (AlertEntry, Vehicle, demo: Boolean) -> Unit = { _, _, _ -> }
    /** Replaceable in tests. */
    var clock: () -> Long = System::currentTimeMillis

    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var store: Store? = null
    private val gates = mutableMapOf<Int, AlertGate>()
    private val demoGate = AlertGate()
    private var demoStart = 0L

    fun init(context: Context) {
        if (store != null) return
        val s = Store(File(context.filesDir, "state.json"))
        store = s
        val saved = s.load()
        _state.value = AppState(saved.config, saved.tires, saved.alerts, vehicleId = saved.vehicleId, others = saved.others)
    }

    @VisibleForTesting
    fun reset() {
        handler.removeCallbacks(demoTick)
        gates.clear()
        _state.value = AppState()
    }

    // region sensors

    @MainThread
    fun onPacket(p: Packet) {
        val now = clock()
        _state.update { it.copy(discovered = it.discovered + (p.sensorId to p)) }
        val known = _state.value.vehicles.find { it.tireWith(p.sensorId) != null } ?: return
        val tire = known.tireWith(p.sensorId)!!.ingest(p, now)
        val vehicle = known.copy(tires = known.tires + (tire.wheel to tire))
        _state.update { it.with(vehicle) }
        if (tire.wheel in vehicle.config.wheels) check(tire, vehicle, now, gates.getOrPut(vehicle.id, ::AlertGate), demo = false)
        saveSoon()
    }

    /** Puts the sensor on a wheel of the vehicle on screen, and takes it off wherever it was. */
    @MainThread
    fun assign(sensorId: String, wheel: Wheel) {
        val now = clock()
        _state.update { s ->
            val previous = s.realTires.values.find { it.sensorId == sensorId }
            if (previous?.wheel == wheel) return
            var tires = s.realTires
            if (previous != null) tires = tires + (previous.wheel to TireState(previous.wheel))
            var tire = TireState(wheel, sensorId)
            s.discovered[sensorId]?.let { tire = tire.ingest(it, now) }
            s.copy(
                realTires = tires + (wheel to tire),
                others = s.others.map { v -> v.tireWith(sensorId)?.let { v.copy(tires = v.tires + (it.wheel to TireState(it.wheel))) } ?: v },
            )
        }
        gates.clear()
        saveNow()
    }

    @MainThread
    fun unassign(wheel: Wheel) {
        _state.update { it.copy(realTires = it.realTires + (wheel to TireState(wheel))) }
        saveNow()
    }

    @MainThread
    fun move(moves: Map<Wheel, Wheel>) {
        _state.update { it.copy(realTires = it.realTires.moved(moves)) }
        gates.clear()
        saveNow()
    }

    fun setScan(status: ScanStatus) = _state.update { it.copy(scan = status) }

    // endregion

    // region vehicles

    const val MAX_VEHICLES = 6

    /** Adds a vehicle and shows it, ready to be set up. */
    @MainThread
    fun addVehicle(name: String) {
        val id = _state.value.vehicles.maxOf { it.id } + 1
        _state.update { it.copy(others = it.others + Vehicle(id, Config(vehicleName = name))) }
        selectVehicle(id)
    }

    @MainThread
    fun selectVehicle(id: Int) {
        _state.update { s ->
            val v = s.others.find { it.id == id } ?: return
            s.copy(vehicleId = id, others = s.vehicles.filter { it.id != id }).with(v)
        }
        // The demo plays with the pressures and wheels of the vehicle on screen.
        _state.value.demo?.let { setDemo(it) }
        saveNow()
    }

    /** Removes the vehicle on screen for good, unless it is the only one. */
    @MainThread
    fun removeVehicle() {
        val gone = _state.value.vehicleId
        selectVehicle((_state.value.others.firstOrNull() ?: return).id)
        _state.update { s -> s.copy(others = s.others.filter { it.id != gone }) }
        gates.remove(gone)
        saveNow()
    }

    // endregion

    fun updateConfig(change: (Config) -> Config) {
        _state.update { it.copy(config = change(it.config)) }
        saveSoon()
    }

    fun clearAlerts() {
        _state.update { if (it.demo != null) it.copy(demoAlerts = emptyList()) else it.copy(realAlerts = emptyList()) }
        saveSoon()
    }

    // region demo

    private val demoTick = object : Runnable {
        override fun run() {
            val s = _state.value
            val scenario = s.demo ?: return
            val now = clock()
            val tires = s.config.wheels.associateWith {
                s.demoTires.getValue(it).ingest(demoPacket(scenario, s.config, it, (now - demoStart) / 1000.0, s.demoFront), now)
            }
            _state.update { it.copy(demoTires = it.demoTires + tires) }
            tires.values.forEach { check(it, Vehicle(s.vehicleId, s.config), now, demoGate, demo = true) }
            handler.postDelayed(this, 2000)
        }
    }

    @MainThread
    fun setDemo(scenario: DemoScenario?, front: Boolean = _state.value.demoFront) {
        handler.removeCallbacks(demoTick)
        demoGate.reset()
        demoStart = clock()
        _state.update { s ->
            s.copy(
                demo = scenario,
                demoFront = front,
                demoAlerts = emptyList(),
                demoTires = if (scenario == null) emptyTires() else Wheel.entries.associateWith { w ->
                    (-1200..-20 step 20).fold(TireState(w, "DEMO-$w")) { tire, sec ->
                        // History predates the fault; only the live part of the run contains it.
                        tire.ingest(demoPacket(DemoScenario.NORMAL, s.config, w, sec.toDouble(), front), demoStart + sec * 1000L)
                    }.copy(recent = emptyList())
                },
            )
        }
        demoTick.run()
    }

    // endregion

    private fun check(tire: TireState, vehicle: Vehicle, now: Long, gate: AlertGate, demo: Boolean) {
        val code = evaluate(tire, vehicle.config, now)
        if (!gate.shouldRaise(tire.wheel, code, now)) return
        val p = tire.packet ?: return
        val entry = AlertEntry(now, tire.wheel, code, p.pressureKpa, p.temperatureC)
        _state.update {
            if (demo) it.copy(demoAlerts = (listOf(entry) + it.demoAlerts).take(100))
            else it.with(vehicle.copy(alerts = (listOf(entry) + vehicle.alerts).take(100)))
        }
        onAlert(entry, vehicle, demo)
    }

    private val saveTask = Runnable { saveNow() }

    private fun saveSoon() {
        if (!handler.hasCallbacks(saveTask)) handler.postDelayed(saveTask, 2000)
    }

    private fun saveNow() {
        handler.removeCallbacks(saveTask)
        val target = store ?: return
        val s = _state.value
        io.execute { target.save(Saved(s.config, s.realTires, s.realAlerts, s.vehicleId, s.others)) }
    }
}
