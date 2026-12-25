package io.github.nikarmo.autotpms.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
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
    val demoTires: Map<Wheel, TireState> = emptyTires(),
    val demoAlerts: List<AlertEntry> = emptyList(),
    /** Nearby sensors by address, including ones not assigned to a wheel. */
    val discovered: Map<String, Packet> = emptyMap(),
    val scan: ScanStatus = ScanStatus.IDLE,
) {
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

/** Single source of truth shared by the phone UI, the car UI and the background service. Main thread only. */
object Repo {
    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state

    /** Called when a wheel develops a new fault. */
    var onAlert: (AlertEntry, demo: Boolean) -> Unit = { _, _ -> }
    /** Replaceable in tests. */
    var clock: () -> Long = System::currentTimeMillis

    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var store: Store? = null
    private val gate = AlertGate()
    private val demoGate = AlertGate()
    private var demoStart = 0L

    fun init(context: Context) {
        if (store != null) return
        val s = Store(File(context.filesDir, "state.json"))
        store = s
        val saved = s.load()
        _state.value = AppState(saved.config, saved.tires, saved.alerts)
    }

    // region sensors

    @MainThread
    fun onPacket(p: Packet) {
        val now = clock()
        _state.update { it.copy(discovered = it.discovered + (p.sensorId to p)) }
        val tire = _state.value.realTires.values.find { it.sensorId == p.sensorId } ?: return
        val updated = tire.ingest(p, now)
        _state.update { it.copy(realTires = it.realTires + (tire.wheel to updated)) }
        if (tire.wheel in _state.value.config.wheels) check(updated, now, gate, demo = false)
        saveSoon()
    }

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
            s.copy(realTires = tires + (wheel to tire))
        }
        gate.reset()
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
        gate.reset()
        saveNow()
    }

    fun setScan(status: ScanStatus) = _state.update { it.copy(scan = status) }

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
                s.demoTires.getValue(it).ingest(demoPacket(scenario, s.config, it, (now - demoStart) / 1000.0), now)
            }
            _state.update { it.copy(demoTires = it.demoTires + tires) }
            tires.values.forEach { check(it, now, demoGate, demo = true) }
            handler.postDelayed(this, 2000)
        }
    }

    @MainThread
    fun setDemo(scenario: DemoScenario?) {
        handler.removeCallbacks(demoTick)
        demoGate.reset()
        demoStart = clock()
        _state.update { s ->
            s.copy(
                demo = scenario,
                demoAlerts = emptyList(),
                demoTires = if (scenario == null) emptyTires() else Wheel.entries.associateWith { w ->
                    (-1200..-20 step 20).fold(TireState(w, "DEMO-$w")) { tire, sec ->
                        // History predates the fault; only the live part of the run contains it.
                        tire.ingest(demoPacket(DemoScenario.NORMAL, s.config, w, sec.toDouble()), demoStart + sec * 1000L)
                    }.copy(recent = emptyList())
                },
            )
        }
        demoTick.run()
    }

    // endregion

    private fun check(tire: TireState, now: Long, gate: AlertGate, demo: Boolean) {
        val code = evaluate(tire, _state.value.config, now)
        if (!gate.shouldRaise(tire.wheel, code, now)) return
        val p = tire.packet ?: return
        val entry = AlertEntry(now, tire.wheel, code, p.pressureKpa, p.temperatureC)
        _state.update {
            if (demo) it.copy(demoAlerts = (listOf(entry) + it.demoAlerts).take(100))
            else it.copy(realAlerts = (listOf(entry) + it.realAlerts).take(100))
        }
        onAlert(entry, demo)
    }

    private val saveTask = Runnable { saveNow() }

    private fun saveSoon() {
        if (!handler.hasCallbacks(saveTask)) handler.postDelayed(saveTask, 2000)
    }

    private fun saveNow() {
        handler.removeCallbacks(saveTask)
        val target = store ?: return
        val s = _state.value
        io.execute { target.save(Saved(s.config, s.realTires, s.realAlerts)) }
    }
}
