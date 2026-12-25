package io.github.nikarmo.autotpms.data

import android.util.AtomicFile
import android.util.Log
import io.github.nikarmo.autotpms.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Saved(
    val config: Config = Config(),
    val tires: Map<Wheel, TireState> = emptyTires(),
    val alerts: List<AlertEntry> = emptyList(),
    /** The vehicle that all of the above belongs to. */
    val vehicleId: Int = 1,
    val others: List<Vehicle> = emptyList(),
)

/** Everything lives in one small JSON file, written atomically. */
class Store(file: File) {
    private val atomic = AtomicFile(file)

    fun load(): Saved = try {
        if (atomic.baseFile.exists()) decode(JSONObject(String(atomic.readFully()))) else Saved()
    } catch (e: Exception) {
        Log.e("Store", "Saved state unreadable, starting fresh", e)
        Saved()
    }

    @Synchronized
    fun save(saved: Saved) {
        val bytes = encode(saved).toString().toByteArray()
        val out = atomic.startWrite()
        try {
            out.write(bytes)
            atomic.finishWrite(out)
        } catch (e: java.io.IOException) {
            atomic.failWrite(out)
            Log.e("Store", "Saving failed", e)
        }
    }

    // The vehicle on screen is written the way the only vehicle used to be, so older files load as they are.
    private fun encode(s: Saved) = encodeVehicle(Vehicle(s.vehicleId, s.config, s.tires, s.alerts))
        .put("others", JSONArray(s.others.map(::encodeVehicle)))

    private fun decode(o: JSONObject): Saved {
        val v = decodeVehicle(o)
        val others = o.optJSONArray("others") ?: JSONArray()
        return Saved(v.config, v.tires, v.alerts, v.id, (0 until others.length()).map { decodeVehicle(others.getJSONObject(it)) })
    }

    private fun encodeVehicle(v: Vehicle) = JSONObject().apply {
        put("id", v.id)
        put("config", encodeConfig(v.config))
        put("tires", JSONObject().apply { v.tires.forEach { (w, t) -> put(w.name, encodeTire(t)) } })
        put("alerts", JSONArray(v.alerts.map {
            JSONObject().put("t", it.time).put("w", it.wheel.name).put("c", it.code.name)
                .put("p", it.kpa).put("temp", it.tempC)
        }))
    }

    private fun decodeVehicle(o: JSONObject): Vehicle {
        val tires = o.optJSONObject("tires")
        val alerts = o.optJSONArray("alerts") ?: JSONArray()
        return Vehicle(
            id = o.optInt("id", 1),
            config = o.optJSONObject("config")?.let(::decodeConfig) ?: Config(),
            tires = Wheel.entries.associateWith { w -> tires?.optJSONObject(w.name)?.let { decodeTire(w, it) } ?: TireState(w) },
            alerts = (0 until alerts.length()).map { alerts.getJSONObject(it) }.map {
                AlertEntry(it.getLong("t"), Wheel.valueOf(it.getString("w")), Code.valueOf(it.getString("c")), it.getDouble("p"), it.getDouble("temp"))
            },
        )
    }

    private fun encodeConfig(c: Config) = JSONObject()
        .put("name", c.vehicleName).put("vehicle", c.vehicleType.name).put("spare", c.includeSpare)
        .put("front", c.frontTargetKpa).put("rear", c.rearTargetKpa).put("spareTarget", c.spareTargetKpa)
        .put("low", c.lowOffsetKpa).put("critical", c.criticalOffsetKpa).put("high", c.highOffsetKpa)
        .put("temp", c.highTempC).put("leak", c.leakKpaPerMin).put("battery", c.lowBatteryPercent)
        .put("pUnit", c.pressureUnit.name).put("tUnit", c.temperatureUnit.name)
        .put("sound", c.soundAlerts).put("background", c.backgroundMonitoring)
        .put("theme", c.theme.name).put("accent", c.accent.name).put("cover", c.bodyCover)

    private fun decodeConfig(o: JSONObject): Config {
        val d = Config()
        return Config(
            o.optString("name", d.vehicleName), o.enum("vehicle", d.vehicleType), o.optBoolean("spare", d.includeSpare),
            o.optDouble("front", d.frontTargetKpa), o.optDouble("rear", d.rearTargetKpa), o.optDouble("spareTarget", d.spareTargetKpa),
            o.optDouble("low", d.lowOffsetKpa), o.optDouble("critical", d.criticalOffsetKpa), o.optDouble("high", d.highOffsetKpa),
            o.optDouble("temp", d.highTempC), o.optDouble("leak", d.leakKpaPerMin), o.optInt("battery", d.lowBatteryPercent),
            o.enum("pUnit", d.pressureUnit), o.enum("tUnit", d.temperatureUnit),
            o.optBoolean("sound", d.soundAlerts), o.optBoolean("background", d.backgroundMonitoring),
            o.enum("theme", d.theme), o.enum("accent", d.accent), o.optInt("cover", d.bodyCover),
        )
    }

    private inline fun <reified T : Enum<T>> JSONObject.enum(key: String, default: T): T =
        enumValues<T>().find { it.name == optString(key) } ?: default

    private fun encodeTire(t: TireState) = JSONObject().apply {
        put("id", t.sensorId ?: JSONObject.NULL)
        put("seen", t.lastSeen)
        t.packet?.let { p ->
            put("packet", JSONObject().put("p", p.pressureKpa).put("t", p.temperatureC)
                .put("b", p.batteryPercent ?: JSONObject.NULL).put("leak", p.leakFlag).put("proto", p.protocol).put("rssi", p.rssi))
        }
        put("history", JSONArray().apply { t.history.forEach { put(it.time); put(it.kpa); put(it.tempC) } })
    }

    private fun decodeTire(w: Wheel, o: JSONObject): TireState {
        val id = if (o.isNull("id")) null else o.getString("id")
        val h = o.optJSONArray("history") ?: JSONArray()
        return TireState(
            wheel = w,
            sensorId = id,
            lastSeen = o.optLong("seen"),
            packet = o.optJSONObject("packet")?.let {
                Packet(id.orEmpty(), it.getDouble("p"), it.getDouble("t"), if (it.isNull("b")) null else it.getInt("b"),
                    it.getBoolean("leak"), it.getString("proto"), rssi = it.optInt("rssi"))
            },
            history = (0 until h.length() / 3).map { Sample(h.getLong(it * 3), h.getDouble(it * 3 + 1), h.getDouble(it * 3 + 2)) },
        )
    }
}
