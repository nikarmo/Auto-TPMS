package io.github.nikarmo.autotpms

import io.github.nikarmo.autotpms.core.Decoder
import io.github.nikarmo.autotpms.core.Wheel
import org.junit.Assert.*
import org.junit.Test

/** Payloads marked "captured" are real transmissions published by the reverse-engineering projects. */
class DecoderTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun decode16(payload: String, name: String? = null) =
        Decoder.decode(0x0100, hex(payload), hex(payload).take(6).joinToString(":") { "%02X".format(it) }, name, false)

    @Test fun `16 byte sensor on tire, captured`() {
        val p = decode16("82eaca334fe2d91e0300f40900006200", "TPMS3_334FE2")!!
        assertEquals("82:EA:CA:33:4F:E2", p.sensorId)
        assertEquals(204.5, p.pressureKpa, 0.05)
        assertEquals(25.48, p.temperatureC, 0.001)
        assertEquals(98, p.batteryPercent)
        assertFalse(p.leakFlag)
        assertEquals(Wheel.RL, p.suggestedWheel)
    }

    @Test fun `16 byte sensor in open air raises its alarm, captured`() {
        val p = decode16("82eaca334fe200000000250800006301")!!
        assertEquals(0.0, p.pressureKpa, 0.0)
        assertTrue(p.leakFlag)
        assertEquals(Wheel.RL, p.suggestedWheel)
    }

    @Test fun `sub-zero temperature`() {
        assertEquals(-12.5, decode16("80eaca334fe2d91e03001efbffff6200")!!.temperatureC, 0.001)
        assertEquals(-12.5, decode16("80eaca334fe2d91e03001efb00006200")!!.temperatureC, 0.001)
    }

    @Test fun `LyTPMS, captured`() {
        val p = Decoder.decode(0x00AC, hex("b42d4d020af0006c281111115bc45b"), "5B:C4:5B:11:11:11", null, false)!!
        assertEquals(140.6, p.pressureKpa, 0.05)
        assertEquals(22.0, p.temperatureC, 0.0)
        assertNull(p.batteryPercent)
        assertFalse(p.leakFlag)
    }

    @Test fun `BR, captured, first two bytes arrive as company id`() {
        val p = Decoder.decode(0x1d28, hex("130105a376"), "AC:15:85:C3:A2:01", "BR", true)!!
        assertEquals(78.7, p.pressureKpa, 0.1) // 26.1 psi absolute
        assertEquals(19.0, p.temperatureC, 0.0)
        assertEquals(87, p.batteryPercent)
    }

    @Test fun `foreign advertisements are ignored`() {
        assertNull(Decoder.decode(0x0100, ByteArray(16) { 7 }, "11:22:33:44:55:66", "Watch", false))
        assertNull(Decoder.decode(0x00AC, ByteArray(15) { 7 }, "11:22:33:44:55:66", null, false))
        assertNull(Decoder.decode(0x004C, ByteArray(5), "11:22:33:44:55:66", null, false))
        assertNull(decode16("82eaca334fe2ffffffff250800006300"))
        assertNull(Decoder.decode(0x0100, ByteArray(0), "11:22:33:44:55:66", null, false))
    }
}
