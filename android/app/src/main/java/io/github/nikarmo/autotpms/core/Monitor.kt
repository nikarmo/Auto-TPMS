package io.github.nikarmo.autotpms.core

/**
 * Sensors transmit in bursts triggered by pressure change and can be silent for a long time on a parked
 * car, so silence is not a fault. An old reading is only labelled as old, and an old *fault* stays a fault.
 */
const val STALE_MS = 30 * 60_000L
private const val RATE_WINDOW_MS = 5 * 60_000L
private const val RATE_MIN_SPAN_MS = 60_000L
private const val RATE_VALID_MS = 10 * 60_000L
private const val HISTORY_STEP_MS = 20_000L
private const val HISTORY_JUMP_KPA = 3.0
private const val HISTORY_MAX = 720

fun TireState.isStale(now: Long) = packet != null && now - lastSeen > STALE_MS

fun TireState.ingest(p: Packet, now: Long): TireState {
    val sample = Sample(now, p.pressureKpa, p.temperatureC)
    val window = recent.filter { now - it.time in 0..RATE_WINDOW_MS }
    val base = window.firstOrNull()?.takeIf { now - it.time >= RATE_MIN_SPAN_MS }
    val rate = base?.let { (p.pressureKpa - it.kpa) / ((now - it.time) / 60_000.0) } ?: 0.0
    val last = history.lastOrNull()
    val keep = last == null || now - last.time >= HISTORY_STEP_MS ||
        kotlin.math.abs(p.pressureKpa - last.kpa) >= HISTORY_JUMP_KPA
    return copy(
        packet = p,
        lastSeen = now,
        rateKpaPerMin = rate,
        history = if (keep) (history + sample).takeLast(HISTORY_MAX) else history,
        recent = window + sample,
    )
}

fun evaluate(tire: TireState, config: Config, now: Long): Code {
    val p = tire.packet ?: return if (tire.sensorId == null) Code.NO_SENSOR else Code.WAITING
    val target = config.targetKpa(tire.wheel)
    val leaking = now - tire.lastSeen < RATE_VALID_MS && tire.rateKpaPerMin <= -config.leakKpaPerMin
    return when {
        p.leakFlag || leaking -> Code.RAPID_LEAK
        p.pressureKpa <= target - config.criticalOffsetKpa -> Code.CRITICAL_LOW
        p.temperatureC >= config.highTempC -> Code.HIGH_TEMP
        p.pressureKpa <= target - config.lowOffsetKpa -> Code.LOW_PRESSURE
        p.pressureKpa >= target + config.highOffsetKpa -> Code.HIGH_PRESSURE
        p.batteryPercent != null && p.batteryPercent <= config.lowBatteryPercent -> Code.LOW_BATTERY
        else -> Code.OK
    }
}

/** Decides when a fault deserves a new alert, so a value hovering at a threshold does not nag. */
class AlertGate(private val repeatMs: Long = 10 * 60_000L) {
    private val current = mutableMapOf<Wheel, Code>()
    private val lastRaised = mutableMapOf<Pair<Wheel, Code>, Long>()

    fun shouldRaise(wheel: Wheel, code: Code, now: Long): Boolean {
        val previous = current.put(wheel, code)
        if (code.severity < Severity.WARNING || previous == code) return false
        // Settling down (critical -> warning) is not news.
        if (previous != null && previous.severity > code.severity) return false
        val last = lastRaised[wheel to code]
        if (last != null && now - last < repeatMs) return false
        lastRaised[wheel to code] = now
        return true
    }

    fun reset() {
        current.clear()
        lastRaised.clear()
    }
}

enum class Rotation(val moves: Map<Wheel, Wheel>) {
    FRONT_REAR(mapOf(Wheel.FL to Wheel.RL, Wheel.RL to Wheel.FL, Wheel.FR to Wheel.RR, Wheel.RR to Wheel.FR)),
    X_PATTERN(mapOf(Wheel.FL to Wheel.RR, Wheel.RR to Wheel.FL, Wheel.FR to Wheel.RL, Wheel.RL to Wheel.FR)),
    /** Front-wheel drive: fronts go straight back, rears cross to the front. */
    FORWARD_CROSS(mapOf(Wheel.FL to Wheel.RL, Wheel.FR to Wheel.RR, Wheel.RL to Wheel.FR, Wheel.RR to Wheel.FL)),
    /** Rear-wheel / all-wheel drive: rears go straight forward, fronts cross to the back. */
    REARWARD_CROSS(mapOf(Wheel.RL to Wheel.FL, Wheel.RR to Wheel.FR, Wheel.FL to Wheel.RR, Wheel.FR to Wheel.RL)),
}

/** Moves tyres (with their sensor, reading and history) to new positions; [moves] maps old -> new. */
fun Map<Wheel, TireState>.moved(moves: Map<Wheel, Wheel>): Map<Wheel, TireState> {
    val from = moves.entries.associate { (old, new) -> new to old }
    return mapValues { (wheel, tire) -> from[wheel]?.let { getValue(it).copy(wheel = wheel) } ?: tire }
}
