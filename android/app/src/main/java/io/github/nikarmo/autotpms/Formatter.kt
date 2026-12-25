package io.github.nikarmo.autotpms

import android.content.Context
import io.github.nikarmo.autotpms.core.*
import io.github.nikarmo.autotpms.data.AppState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

const val KPA_PER_PSI = 6.894757

/** Turns canonical units into localized text. */
class Formatter(private val context: Context, private val config: Config) {
    private val locale: Locale = context.resources.configuration.locales[0]

    val pressureUnit = when (config.pressureUnit) {
        PressureUnit.BAR -> "bar"
        PressureUnit.PSI -> "psi"
        PressureUnit.KPA -> "kPa"
    }

    fun toUnit(kpa: Double) = when (config.pressureUnit) {
        PressureUnit.BAR -> kpa / 100
        PressureUnit.PSI -> kpa / KPA_PER_PSI
        PressureUnit.KPA -> kpa
    }

    fun pressureValue(kpa: Double): String = when (config.pressureUnit) {
        PressureUnit.BAR -> String.format(locale, "%.2f", toUnit(kpa))
        PressureUnit.PSI -> String.format(locale, "%.1f", toUnit(kpa))
        PressureUnit.KPA -> String.format(locale, "%.0f", toUnit(kpa))
    }

    fun pressure(kpa: Double) = "${pressureValue(kpa)} $pressureUnit"

    fun delta(kpa: Double) = (if (kpa < 0) "−" else "+") + pressure(abs(kpa))

    fun temperature(c: Double) = when (config.temperatureUnit) {
        TemperatureUnit.C -> "${c.roundToInt()}°C"
        TemperatureUnit.F -> "${(c * 9 / 5 + 32).roundToInt()}°F"
    }

    fun vehicle(v: Config): String = v.vehicleName.ifBlank { context.getString(R.string.my_car) }

    /** A vehicle in a list: its worst fault, or when it was last heard. */
    fun status(v: Vehicle, now: Long): Line {
        val worst = v.activeTires.maxOf { evaluate(it, v.config, now).takeIf { c -> c.severity >= Severity.WARNING } ?: Code.OK }
        return when {
            !v.hasSensors -> Line(Severity.UNKNOWN, context.getString(R.string.vehicle_no_sensors), "")
            v.lastSeen == 0L -> Line(Severity.UNKNOWN, code(Code.WAITING), "")
            worst != Code.OK -> Line(worst.severity, code(worst), "")
            else -> Line(Severity.OK, "${context.getString(R.string.last_reading)}: ${ago(v.lastSeen, now)}", "")
        }
    }

    fun wheel(w: Wheel): String {
        val moto = config.vehicleType == VehicleType.MOTORCYCLE
        return context.getString(
            when (w) {
                Wheel.FL -> if (moto) R.string.wheel_front else R.string.wheel_fl
                Wheel.FR -> R.string.wheel_fr
                Wheel.RL -> if (moto) R.string.wheel_rear else R.string.wheel_rl
                Wheel.RR -> R.string.wheel_rr
                Wheel.SPARE -> R.string.wheel_spare
            }
        )
    }

    fun code(c: Code): String = context.getString(
        when (c) {
            Code.OK -> R.string.code_ok
            Code.NO_SENSOR -> R.string.code_no_sensor
            Code.WAITING -> R.string.code_waiting
            Code.LOW_BATTERY -> R.string.code_low_battery
            Code.HIGH_PRESSURE -> R.string.code_high_pressure
            Code.LOW_PRESSURE -> R.string.code_low_pressure
            Code.HIGH_TEMP -> R.string.code_high_temp
            Code.CRITICAL_LOW -> R.string.code_critical_low
            Code.RAPID_LEAK -> R.string.code_rapid_leak
        }
    )

    class Line(val severity: Severity, val title: String, val detail: String)

    /** What the readings mean, in words: every fault, or the all-clear. */
    fun summary(s: AppState, now: Long): List<Line> {
        val faults = s.faults(now)
        if (faults.isEmpty()) {
            val silent = s.activeTires.count { it.packet == null }
            val target = "${context.getString(R.string.target)} ${targets()}"
            return listOf(
                when (silent) {
                    0 -> Line(Severity.OK, context.getString(R.string.all_good), target)
                    s.activeTires.size -> Line(Severity.UNKNOWN, context.getString(R.string.no_data_yet), target)
                    else -> Line(Severity.UNKNOWN, context.getString(R.string.partial_data), target)
                }
            )
        }
        return faults.map { (wheel, code) ->
            val tire = s.tires.getValue(wheel)
            val detail = when (code) {
                Code.RAPID_LEAK -> tire.rateKpaPerMin.takeIf { it < 0 }?.let { context.getString(R.string.losing, pressure(-it)) }
                Code.HIGH_TEMP -> tire.packet?.let { temperature(it.temperatureC) }
                Code.LOW_BATTERY -> tire.packet?.batteryPercent?.let { "$it%" }
                else -> null
            } ?: tire.packet?.let { context.getString(R.string.off_target, delta(it.pressureKpa - config.targetKpa(wheel))) }
            Line(code.severity, code(code), listOfNotNull(wheel(wheel), detail).joinToString(" · "))
        }
    }

    /** "2.30 bar", or "2.30 / 2.50 bar" when the axles differ. */
    fun targets(): String =
        config.wheels.filter { it != Wheel.SPARE }.map { pressureValue(config.targetKpa(it)) }.distinct().joinToString(" / ") + " $pressureUnit"

    fun ago(time: Long, now: Long): String {
        val min = ((now - time) / 60_000).coerceAtLeast(0).toInt()
        return when {
            min < 1 -> context.getString(R.string.ago_now)
            min < 60 -> context.getString(R.string.ago_min, min)
            min < 48 * 60 -> context.getString(R.string.ago_h, min / 60)
            else -> context.getString(R.string.ago_d, min / 1440)
        }
    }
}
