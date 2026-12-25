package io.github.nikarmo.autotpms

import io.github.nikarmo.autotpms.core.*
import org.junit.Assert.*
import org.junit.Test

class MonitorTest {
    private val config = Config()
    private fun packet(kpa: Double, temp: Double = 25.0, battery: Int? = 90, leak: Boolean = false) =
        Packet("A", kpa, temp, battery, leak, "test")

    private fun code(kpa: Double, temp: Double = 25.0, battery: Int? = 90, leak: Boolean = false) =
        evaluate(TireState(Wheel.FL, "A").ingest(packet(kpa, temp, battery, leak), 0), config, 0)

    @Test fun thresholds() {
        assertEquals(Code.OK, code(230.0))
        assertEquals(Code.LOW_PRESSURE, code(195.0))
        assertEquals(Code.CRITICAL_LOW, code(170.0))
        assertEquals(Code.HIGH_PRESSURE, code(290.0))
        assertEquals(Code.HIGH_TEMP, code(230.0, temp = 70.0))
        assertEquals(Code.LOW_BATTERY, code(230.0, battery = 10))
        assertEquals(Code.OK, code(230.0, battery = null))
        assertEquals(Code.RAPID_LEAK, code(230.0, leak = true))
        assertEquals(Code.NO_SENSOR, evaluate(TireState(Wheel.FL), config, 0))
        assertEquals(Code.WAITING, evaluate(TireState(Wheel.FL, "A"), config, 0))
    }

    @Test fun `a quiet flat tire is still flat`() {
        val t = TireState(Wheel.FL, "A").ingest(packet(100.0), 0)
        val later = 24 * 3_600_000L
        assertTrue(t.isStale(later))
        assertEquals(Code.CRITICAL_LOW, evaluate(t, config, later))
    }

    @Test fun `leak rate needs a minute of data, so sensor noise is not a leak`() {
        var t = TireState(Wheel.FL, "A")
        listOf(230.0, 228.0, 230.0, 228.0).forEachIndexed { i, p -> t = t.ingest(packet(p), i * 4000L) }
        assertEquals(Code.OK, evaluate(t, config, 12_000))

        t = TireState(Wheel.FL, "A")
        for (s in 0..90 step 10) t = t.ingest(packet(230 - s * 0.25), s * 1000L)
        assertEquals(-15.0, t.rateKpaPerMin, 0.01)
        assertEquals(Code.RAPID_LEAK, evaluate(t, config, 90_000))
        assertEquals(Code.OK, evaluate(t, config, 90_000 + 11 * 60_000L))
    }

    @Test fun `a rate is not computed across a long silence`() {
        val t = TireState(Wheel.FL, "A").ingest(packet(230.0), 0).ingest(packet(200.0), 3_600_000)
        assertEquals(0.0, t.rateKpaPerMin, 0.0)
    }

    @Test fun `alerts do not nag`() {
        val g = AlertGate()
        assertTrue(g.shouldRaise(Wheel.FL, Code.LOW_PRESSURE, 0))
        assertFalse(g.shouldRaise(Wheel.FL, Code.LOW_PRESSURE, 1000))
        assertFalse(g.shouldRaise(Wheel.FL, Code.OK, 2000))
        assertFalse("flapping", g.shouldRaise(Wheel.FL, Code.LOW_PRESSURE, 3000))
        assertTrue("escalation", g.shouldRaise(Wheel.FL, Code.CRITICAL_LOW, 4000))
        assertFalse("settling", g.shouldRaise(Wheel.FL, Code.LOW_PRESSURE, 5000))
        assertTrue("other wheel", g.shouldRaise(Wheel.RR, Code.LOW_PRESSURE, 5000))
        g.shouldRaise(Wheel.FL, Code.OK, 6000)
        assertTrue("much later", g.shouldRaise(Wheel.FL, Code.LOW_PRESSURE, 700_000))
    }

    @Test fun `rotation moves sensors with their readings`() {
        val tires = Wheel.entries.associateWith { TireState(it, "id-$it") }
        Rotation.entries.forEach { r ->
            val moved = tires.moved(r.moves)
            r.moves.forEach { (from, to) -> assertEquals("$r", "id-$from", moved.getValue(to).sensorId) }
            assertTrue(moved.all { (w, t) -> t.wheel == w })
            assertEquals("nothing lost", Wheel.entries.size, moved.values.map { it.sensorId }.toSet().size)
            assertEquals("id-SPARE", moved.getValue(Wheel.SPARE).sensorId)
        }
    }

    @Test fun `demo scenarios show what they promise`() {
        fun codes(d: DemoScenario, front: Boolean, config: Config = this.config) = config.wheels.associateWith { w ->
            var t = TireState(w, "D")
            for (s in 0..120 step 2) t = t.ingest(demoPacket(d, config, w, s.toDouble(), front), s * 1000L)
            evaluate(t, config, 120_000)
        }.filterValues { it != Code.OK }
        val promised = mapOf(
            DemoScenario.SLOW_LEAK to Code.LOW_PRESSURE, DemoScenario.PUNCTURE to Code.RAPID_LEAK,
            DemoScenario.HOT_BRAKE to Code.HIGH_TEMP, DemoScenario.WEAK_BATTERY to Code.LOW_BATTERY,
        )
        val left = setOf(DemoScenario.SLOW_LEAK, DemoScenario.HOT_BRAKE)
        val moto = config.copy(vehicleType = VehicleType.MOTORCYCLE)
        for (front in listOf(true, false)) {
            assertEquals(emptyMap<Wheel, Code>(), codes(DemoScenario.NORMAL, front))
            for ((d, code) in promised) {
                val wheel = if (front) (if (d in left) Wheel.FL else Wheel.FR) else if (d in left) Wheel.RL else Wheel.RR
                assertEquals("$d", mapOf(wheel to code), codes(d, front))
                assertEquals("$d on a motorcycle", mapOf((if (front) Wheel.FL else Wheel.RL) to code), codes(d, front, moto))
            }
        }
    }
}
