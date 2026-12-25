package io.github.nikarmo.autotpms.core

import kotlin.math.min
import kotlin.math.sin

enum class DemoScenario { NORMAL, SLOW_LEAK, PUNCTURE, HOT_BRAKE, WEAK_BATTERY }

/** The wheel that [scenario] goes wrong on. The scenario decides the side, [front] the axle. */
fun demoFault(scenario: DemoScenario, type: VehicleType, front: Boolean): Wheel? {
    val left = when (scenario) {
        DemoScenario.NORMAL -> return null
        DemoScenario.SLOW_LEAK, DemoScenario.HOT_BRAKE -> true
        DemoScenario.PUNCTURE, DemoScenario.WEAK_BATTERY -> type == VehicleType.MOTORCYCLE
    }
    return if (front) (if (left) Wheel.FL else Wheel.FR) else if (left) Wheel.RL else Wheel.RR
}

/** Deterministic simulated drive; [seconds] may be negative for the pre-generated history. */
fun demoPacket(scenario: DemoScenario, config: Config, wheel: Wheel, seconds: Double, front: Boolean): Packet {
    val i = wheel.ordinal
    val warm = ((seconds + 1200) / 1200).coerceIn(0.0, 1.0)
    var temp = 24 + warm * (if (wheel == Wheel.SPARE) 0.0 else 9.0 - i) + sin(seconds / 47 + i)
    var kpa = config.targetKpa(wheel) - 8 + warm * 12 + i + sin(seconds / 61 + i * 2) * 1.5
    var battery = 94 - i * 3
    val t = seconds.coerceAtLeast(0.0)
    val fault = demoFault(scenario, config.vehicleType, front)
    var leak = false
    if (wheel == fault) when (scenario) {
        DemoScenario.SLOW_LEAK -> kpa -= 42 + min(t / 60 * 1.5, 40.0)
        DemoScenario.PUNCTURE -> {
            kpa -= min(t * 1.2, config.targetKpa(wheel) - 40)
            leak = t > 6
        }
        DemoScenario.HOT_BRAKE -> {
            val heat = min(t * 1.5, 48.0)
            temp += heat
            kpa += heat * 0.6
        }
        DemoScenario.WEAK_BATTERY -> battery = 9
        DemoScenario.NORMAL -> Unit
    }
    return Packet("DEMO-$wheel", kpa.coerceAtLeast(0.0), temp, battery, leak, "Demo", rssi = -60 - i * 5)
}
