package io.github.nikarmo.autotpms.core

/**
 * Decoders for broadcast-only BLE TPMS sensors. They never accept a connection: the reading is in the
 * advertisement's manufacturer data. Byte layouts come from community reverse engineering
 * (ricallinson/tpms, andi38/TPMS, julianjc84/TPMS, theengs/decoder).
 */
object Decoder {
    const val COMPANY_TPMS = 0x0100
    const val COMPANY_LY = 0x00AC

    private const val ATMOSPHERE_KPA = 101.3
    private const val KPA_PER_PSI = 6.894757

    /**
     * @param companyId 16-bit id Android parsed from the first two payload bytes (little endian)
     * @param data payload without those two bytes
     */
    fun decode(
        companyId: Int,
        data: ByteArray,
        address: String,
        name: String?,
        hasBrService: Boolean,
        rssi: Int = 0,
    ): Packet? {
        val packet = when {
            companyId == COMPANY_TPMS && data.size == 16 -> decode16(data, address, name)
            companyId == COMPANY_LY && data.size == 15 -> decodeLy(data, address)
            // "BR" sensors put data where the company id belongs, so glue those bytes back on.
            data.size == 5 && (name == "BR" || hasBrService) ->
                decodeBr(byteArrayOf(companyId.toByte(), (companyId shr 8).toByte()) + data, address)
            else -> null
        } ?: return null
        return packet.takeIf { it.pressureKpa in 0.0..1500.0 && it.temperatureC in -50.0..150.0 }?.copy(rssi = rssi)
    }

    /** MAC(6) pressure Pa u32le, temperature 0.01 °C le, battery %, alarm. */
    private fun decode16(d: ByteArray, address: String, name: String?): Packet? {
        val mac = (0..5).joinToString(":") { "%02X".format(d[it]) }
        val looksLikeTpms = mac.equals(address, true) || (d.u8(1) == 0xEA && d.u8(2) == 0xCA)
        if (!looksLikeTpms) return null
        val pa = d.u8(6).toLong() or (d.u8(7).toLong() shl 8) or (d.u8(8).toLong() shl 16) or (d.u8(9).toLong() shl 24)
        // Low 16 bits read as signed cover both int16 and int32 encodings of sub-zero temperatures.
        val temp = (d.u8(10) or (d.u8(11) shl 8)).toShort() / 100.0
        val position = name?.takeIf { it.startsWith("TPMS", true) }?.getOrNull(4)?.digitToIntOrNull()
            ?: (d.u8(0) - 0x7F)
        return Packet(
            sensorId = address,
            pressureKpa = pa / 1000.0,
            temperatureC = temp,
            batteryPercent = d.u8(14).coerceAtMost(100),
            leakFlag = d.u8(15) and 1 != 0,
            protocol = "TPMS-16",
            suggestedWheel = Wheel.entries.getOrNull(position - 1)?.takeIf { it != Wheel.SPARE },
        )
    }

    /** header, pressure 1/32 bar, temperature + 55, trend, battery mV be (scale unconfirmed), ?, ?, ?, reversed MAC. */
    private fun decodeLy(d: ByteArray, address: String): Packet? {
        val mac = (14 downTo 9).joinToString(":") { "%02X".format(d[it]) }
        if (!mac.equals(address, true)) return null
        return Packet(
            sensorId = address,
            pressureKpa = d.u8(1) / 32.0 * 100,
            temperatureC = d.u8(2) - 55.0,
            batteryPercent = null,
            leakFlag = d.u8(3) == 1,
            protocol = "LyTPMS",
        )
    }

    /** status, battery 0.1 V, temperature °C, absolute pressure 0.1 psi be, checksum(2). */
    private fun decodeBr(d: ByteArray, address: String): Packet {
        val absoluteKpa = ((d.u8(3) shl 8) or d.u8(4)) / 10.0 * KPA_PER_PSI
        val volts = d.u8(1) / 10.0
        return Packet(
            sensorId = address,
            pressureKpa = (absoluteKpa - ATMOSPHERE_KPA).coerceAtLeast(0.0),
            temperatureC = d[2].toDouble(),
            batteryPercent = ((volts - 2.2) / 0.8 * 100).toInt().coerceIn(0, 100),
            leakFlag = false,
            protocol = "BR",
        )
    }

    private fun ByteArray.u8(i: Int) = this[i].toInt() and 0xFF
}
