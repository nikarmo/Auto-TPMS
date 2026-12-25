package io.github.nikarmo.autotpms

import android.content.Context
import io.github.nikarmo.autotpms.core.*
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
