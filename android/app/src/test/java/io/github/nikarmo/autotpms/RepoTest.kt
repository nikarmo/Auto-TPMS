package io.github.nikarmo.autotpms

import android.app.NotificationManager
import android.os.Looper
import androidx.car.app.notification.CarAppExtender
import io.github.nikarmo.autotpms.core.*
import io.github.nikarmo.autotpms.data.*
import io.github.nikarmo.autotpms.ui.toCsv
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.File

@RunWith(RobolectricTestRunner::class)
class RepoTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun packet(id: String, kpa: Double) = Packet(id, kpa, 21.5, null, false, "test", rssi = -60)

    @Test fun `state survives a restart`() {
        val file = File(context.cacheDir, "roundtrip.json")
        val saved = Saved(
            Config(vehicleName = "Żółty", includeSpare = true, frontTargetKpa = 245.0, pressureUnit = PressureUnit.PSI, accent = Accent.VIOLET, soundAlerts = false, bodyCover = 50),
            emptyTires() + (Wheel.RL to TireState(Wheel.RL, "A").ingest(packet("A", 221.0), 5000).copy(recent = emptyList())),
            listOf(AlertEntry(1, Wheel.RL, Code.LOW_PRESSURE, 190.0, 20.0)),
        )
        Store(file).save(saved)
        assertEquals(saved, Store(file).load())
    }

    @Test fun `damaged file falls back to defaults`() {
        val file = File(context.cacheDir, "bad.json").apply { writeText("{\"config\":") }
        assertEquals(Saved(), Store(file).load())
    }

    @Test fun `assigning, alerting and moving a sensor`() {
        Repo.onPacket(packet("A", 230.0))
        assertNull(Repo.state.value.realTires.getValue(Wheel.FL).sensorId)
        Repo.assign("A", Wheel.FL)
        assertEquals(230.0, Repo.state.value.realTires.getValue(Wheel.FL).packet!!.pressureKpa, 0.0)

        Repo.onPacket(packet("A", 150.0))
        assertEquals(Code.CRITICAL_LOW, Repo.state.value.realAlerts.single().code)
        val notification = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertTrue("must be extended to appear in the car", CarAppExtender.isExtended(notification))
        assertEquals(NotificationManager.IMPORTANCE_HIGH, CarAppExtender(notification).importance)

        Repo.assign("A", Wheel.RR)
        assertNull(Repo.state.value.realTires.getValue(Wheel.FL).sensorId)
        assertEquals("A", Repo.state.value.realTires.getValue(Wheel.RR).sensorId)
    }

    @Test fun `demo does not touch real data`() {
        Repo.assign("B", Wheel.RL)
        val before = Repo.state.value.realTires
        Repo.setDemo(DemoScenario.SLOW_LEAK, front = false)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(setOf(Wheel.RL), Repo.state.value.demoAlerts.map { it.wheel }.toSet())
        Repo.setDemo(DemoScenario.WEAK_BATTERY)
        assertFalse("the axle stays chosen", Repo.state.value.demoFront)
        Repo.setDemo(DemoScenario.SLOW_LEAK, front = true)
        assertEquals(setOf(Wheel.FL), Repo.state.value.demoAlerts.map { it.wheel }.toSet())
        Repo.setDemo(null)
        assertEquals(before, Repo.state.value.realTires)
        assertTrue(Repo.state.value.alerts.none { it.wheel == Wheel.RL })
    }

    @Test fun `csv is locale independent`() {
        val csv = toCsv(listOf(TireState(Wheel.FL, history = listOf(Sample(0, 230.04, 21.0)))))
        assertEquals("time,wheel,pressure_kpa,temperature_c\n1970-01-01T00:00:00Z,FL,230.0,21.0\n", csv)
    }
}
