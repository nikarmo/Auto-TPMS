package io.github.nikarmo.autotpms.core

enum class Wheel {
    FL, FR, RL, RR, SPARE;

    val isFront get() = this == FL || this == FR
}

enum class PressureUnit { BAR, PSI, KPA }
enum class TemperatureUnit { C, F }
enum class VehicleType { CAR, MOTORCYCLE }
enum class ThemeMode { SYSTEM, DARK, LIGHT }
enum class Accent { SKY, SAGE, AMBER, VIOLET, DYNAMIC }

/** All pressures are gauge pressures in kPa, all temperatures in °C. Units are a display concern. The first six belong to a vehicle, the rest to the app. */
data class Config(
    val vehicleName: String = "",
    val vehicleType: VehicleType = VehicleType.CAR,
    val includeSpare: Boolean = false,
    val frontTargetKpa: Double = 230.0,
    val rearTargetKpa: Double = 230.0,
    val spareTargetKpa: Double = 300.0,
    /** Drop below target that raises a warning / a critical alert. */
    val lowOffsetKpa: Double = 35.0,
    val criticalOffsetKpa: Double = 60.0,
    val highOffsetKpa: Double = 60.0,
    val highTempC: Double = 70.0,
    val leakKpaPerMin: Double = 10.0,
    val lowBatteryPercent: Int = 15,
    val pressureUnit: PressureUnit = PressureUnit.BAR,
    val temperatureUnit: TemperatureUnit = TemperatureUnit.C,
    val soundAlerts: Boolean = true,
    val backgroundMonitoring: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val accent: Accent = Accent.SKY,
    /** How much of a lit tire the bodywork above it hides, in percent. */
    val bodyCover: Int = 35,
) {
    val wheels: List<Wheel>
        get() = when {
            vehicleType == VehicleType.MOTORCYCLE -> listOf(Wheel.FL, Wheel.RL)
            includeSpare -> Wheel.entries
            else -> Wheel.entries - Wheel.SPARE
        }

    /** These settings with the name, wheels and target pressures of [vehicle]. */
    fun forVehicle(vehicle: Config) = copy(
        vehicleName = vehicle.vehicleName, vehicleType = vehicle.vehicleType, includeSpare = vehicle.includeSpare,
        frontTargetKpa = vehicle.frontTargetKpa, rearTargetKpa = vehicle.rearTargetKpa, spareTargetKpa = vehicle.spareTargetKpa,
    )

    fun targetKpa(wheel: Wheel) = when {
        wheel == Wheel.SPARE -> spareTargetKpa
        wheel.isFront -> frontTargetKpa
        else -> rearTargetKpa
    }
}

/** One decoded sensor transmission. Battery is null when the protocol does not report it reliably. */
data class Packet(
    val sensorId: String,
    val pressureKpa: Double,
    val temperatureC: Double,
    val batteryPercent: Int?,
    val leakFlag: Boolean,
    val protocol: String,
    /** Wheel the sensor was labelled for at the factory, when it says so. */
    val suggestedWheel: Wheel? = null,
    val rssi: Int = 0,
)

data class Sample(val time: Long, val kpa: Double, val tempC: Double)

data class TireState(
    val wheel: Wheel,
    val sensorId: String? = null,
    val packet: Packet? = null,
    val lastSeen: Long = 0,
    val rateKpaPerMin: Double = 0.0,
    val history: List<Sample> = emptyList(),
    /** Raw samples of the last few minutes, used only for the leak rate. */
    val recent: List<Sample> = emptyList(),
)

enum class Severity { OK, UNKNOWN, WARNING, CRITICAL }

enum class Code(val severity: Severity) {
    OK(Severity.OK),
    NO_SENSOR(Severity.UNKNOWN),
    WAITING(Severity.UNKNOWN),
    LOW_BATTERY(Severity.WARNING),
    HIGH_PRESSURE(Severity.WARNING),
    LOW_PRESSURE(Severity.WARNING),
    HIGH_TEMP(Severity.CRITICAL),
    CRITICAL_LOW(Severity.CRITICAL),
    RAPID_LEAK(Severity.CRITICAL),
}

fun emptyTires() = Wheel.entries.associateWith { TireState(it) }

/** A vehicle with its own sensors, readings and alerts. */
data class Vehicle(
    val id: Int,
    val config: Config = Config(),
    val tires: Map<Wheel, TireState> = emptyTires(),
    val alerts: List<AlertEntry> = emptyList(),
) {
    val activeTires get() = config.wheels.map { tires.getValue(it) }
    val hasSensors get() = activeTires.any { it.sensorId != null }
    val lastSeen get() = activeTires.maxOf { it.lastSeen }

    fun tireWith(sensorId: String) = tires.values.find { it.sensorId == sensorId }
}

data class AlertEntry(
    val time: Long,
    val wheel: Wheel,
    val code: Code,
    val kpa: Double,
    val tempC: Double,
)
