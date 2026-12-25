package io.github.nikarmo.autotpms

import android.app.NotificationManager
import androidx.car.app.HandshakeInfo
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestCarContext
import androidx.car.app.testing.TestScreenManager
import androidx.car.app.ScreenManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import io.github.nikarmo.autotpms.car.DashboardScreen
import io.github.nikarmo.autotpms.car.VehiclesScreen
import io.github.nikarmo.autotpms.core.*
import io.github.nikarmo.autotpms.data.*
import io.github.nikarmo.autotpms.ui.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** An Octavia at 2.3 bar with sensors O-FL… and, on screen, a Transit at 3.5 bar with T-FL…. Nothing heard yet. */
fun twoVehicles() {
    Repo.reset()
    Repo.updateConfig { it.copy(vehicleName = "Škoda Octavia") }
    val wheels = Wheel.entries - Wheel.SPARE
    wheels.forEach { Repo.assign("O-$it", it) }
    Repo.addVehicle("Ford Transit")
    Repo.updateConfig { it.copy(frontTargetKpa = 350.0, rearTargetKpa = 420.0) }
    wheels.forEach { Repo.assign("T-$it", it) }
}

fun hear(id: String, kpa: Double) = Repo.onPacket(Packet(id, kpa, 21.0, 90, false, "test", rssi = -60))

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "pl-w411dp-h2400dp-night-420dpi")
class VehiclesTest {
    @get:Rule val compose = createComposeRule()

    private val s get() = Repo.state.value
    private fun vehicle(name: String) = s.vehicles.single { it.config.vehicleName == name }

    @Before fun start() {
        TestClock.install()
        twoVehicles()
    }

    @After fun reset() = Repo.reset()

    @Test fun `each vehicle keeps its own sensors and pressures`() {
        assertEquals(listOf("Škoda Octavia", "Ford Transit"), s.vehicles.map { it.config.vehicleName })
        assertEquals(350.0, s.config.frontTargetKpa, 0.0)
        assertEquals("T-FL", s.realTires.getValue(Wheel.FL).sensorId)
        Repo.updateConfig { it.copy(pressureUnit = PressureUnit.PSI) }

        Repo.selectVehicle(vehicle("Škoda Octavia").id)
        assertEquals(230.0, s.config.frontTargetKpa, 0.0)
        assertEquals("O-FL", s.realTires.getValue(Wheel.FL).sensorId)
        assertEquals("units are shared", PressureUnit.PSI, s.config.pressureUnit)
        assertEquals("the order stays", listOf("Škoda Octavia", "Ford Transit"), s.vehicles.map { it.config.vehicleName })
    }

    @Test fun `the vehicle off screen raises alerts against its own pressures`() {
        hear("T-FL", 350.0)
        hear("O-FL", 232.0)
        assertTrue("232 kPa is right for the Octavia", s.vehicles.all { it.alerts.isEmpty() })
        hear("O-FL", 160.0)
        assertTrue(s.realAlerts.isEmpty())
        assertEquals(Code.CRITICAL_LOW, vehicle("Škoda Octavia").alerts.single().code)
        assertEquals(160.0, vehicle("Škoda Octavia").tires.getValue(Wheel.FL).packet!!.pressureKpa, 0.0)
        val manager = RuntimeEnvironment.getApplication().getSystemService(NotificationManager::class.java)
        val title = shadowOf(manager).allNotifications.last().extras.getCharSequence("android.title").toString()
        assertEquals("Škoda Octavia · Lewy przód: Krytycznie niskie", title)
    }

    @Test fun `a sensor belongs to one vehicle only`() {
        Repo.assign("O-FL", Wheel.RR)
        assertEquals("O-FL", s.realTires.getValue(Wheel.RR).sensorId)
        assertNull(vehicle("Škoda Octavia").tires.getValue(Wheel.FL).sensorId)
    }

    @Test fun `the silent vehicle on screen gives a hint about the one that is heard`() {
        assertNull(s.heardInstead())
        hear("T-FL", 350.0)
        hear("O-FL", 232.0)
        assertNull("both are here", s.heardInstead())
        TestClock.advance(6 * 60)
        assertNull("both are silent", s.heardInstead())
        hear("O-FR", 232.0)
        assertEquals("Škoda Octavia", s.heardInstead()!!.config.vehicleName)
        Repo.selectVehicle(s.heardInstead()!!.id)
        assertNull(s.heardInstead())
    }

    @Test fun `removing a vehicle leaves the other one alone`() {
        val octavia = vehicle("Škoda Octavia")
        Repo.removeVehicle()
        assertEquals(listOf(octavia), s.vehicles)
        Repo.removeVehicle()
        assertEquals("the last one stays", listOf(octavia), s.vehicles)
    }

    @Test fun `vehicles survive a restart`() {
        hear("O-FL", 160.0)
        val file = File(RuntimeEnvironment.getApplication().cacheDir, "vehicles.json")
        val others = s.others.map { v -> v.copy(tires = v.tires.mapValues { it.value.copy(recent = emptyList()) }) }
        val saved = Saved(s.config, s.realTires, s.realAlerts, s.vehicleId, others)
        Store(file).save(saved)
        assertEquals(saved, Store(file).load())
    }

    @Test fun `a file from before there were several vehicles still loads`() {
        val file = File(RuntimeEnvironment.getApplication().cacheDir, "old.json")
        file.writeText(
            """{"config":{"name":"Golf","vehicle":"CAR","front":245,"rear":250,"cover":70},
            "tires":{"FL":{"id":"A","seen":5000,"packet":{"p":241,"t":20,"b":90,"leak":false,"proto":"x","rssi":-60},"history":[5000,241,20]}},
            "alerts":[{"t":1,"w":"FL","c":"LOW_PRESSURE","p":190,"temp":20}]}""",
        )
        val saved = Store(file).load()
        assertEquals("Golf", saved.config.vehicleName)
        assertEquals(245.0, saved.config.frontTargetKpa, 0.0)
        assertEquals(70, saved.config.bodyCover)
        assertEquals("A", saved.tires.getValue(Wheel.FL).sensorId)
        assertEquals(1, saved.alerts.size)
        assertEquals(1, saved.vehicleId)
        assertTrue(saved.others.isEmpty())
    }

    @Test fun `a vehicle is added, set up and removed in the settings`() {
        compose.setContent {
            val state by Repo.state.collectAsState()
            Root(state, Repo.clock(), Tab.SETTINGS)
        }
        compose.onNodeWithText("Dodaj pojazd").performClick()
        compose.waitForIdle()
        val added = s.config.vehicleName
        assertEquals(3, s.vehicles.size)
        assertEquals("Zalecane ciśnienia · $added", 230.0, s.config.frontTargetKpa, 0.0)
        compose.onNodeWithText("Zalecane ciśnienia · $added").assertExists()
        compose.onNodeWithContentDescription("Zwiększ: Przednia oś").performClick()
        compose.waitForIdle()
        assertEquals(235.0, s.config.frontTargetKpa, 0.0)
        assertEquals(350.0, vehicle("Ford Transit").config.frontTargetKpa, 0.0)

        compose.onNodeWithText("Usuń pojazd").performClick()
        compose.onNodeWithText("Usunąć $added?").assertExists()
        assertEquals("only after the question", 3, s.vehicles.size)
        compose.onNodeWithText("Usuń").performClick()
        compose.waitForIdle()
        assertEquals(listOf("Škoda Octavia", "Ford Transit"), s.vehicles.map { it.config.vehicleName })
    }

    @Test fun `the title of the monitor leads to the other vehicle`() {
        compose.setContent {
            val state by Repo.state.collectAsState()
            Root(state, Repo.clock(), Tab.MONITOR)
        }
        compose.onNodeWithText("Ford Transit").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Škoda Octavia").performClick()
        compose.waitForIdle()
        assertEquals("Škoda Octavia", s.config.vehicleName)
    }

    @Test fun `the car switches vehicles too`() {
        val car = TestCarContext.createCarContext(RuntimeEnvironment.getApplication()).apply { updateHandshakeInfo(HandshakeInfo("host", 7)) }
        hear("O-FL", 160.0)
        val actions = (DashboardScreen(car).onGetTemplate() as PaneTemplate).pane.actions
        assertEquals(listOf("Kafelki", "Pojazd"), actions.map { it.title.toString() })

        val screen = VehiclesScreen(car, null, null)
        ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        val rows = (screen.onGetTemplate() as ListTemplate).singleList!!.items.map { it as Row }
        assertEquals(listOf("Škoda Octavia", "Ford Transit"), rows.map { it.title.toString() })
        assertEquals(listOf("Krytycznie niskie", "Czekam na sygnał"), rows.map { it.texts.single().toString() })
        rows.first().onClickDelegate!!.sendClick(object : androidx.car.app.OnDoneCallback {})
        assertEquals("Škoda Octavia", s.config.vehicleName)
    }
}
