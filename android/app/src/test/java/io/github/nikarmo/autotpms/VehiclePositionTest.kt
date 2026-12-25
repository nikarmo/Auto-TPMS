package io.github.nikarmo.autotpms

import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import io.github.nikarmo.autotpms.core.*
import io.github.nikarmo.autotpms.data.Repo
import io.github.nikarmo.autotpms.data.ScanStatus
import io.github.nikarmo.autotpms.ui.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The vehicle stays where it is when the user switches between the pages that show it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "pl-w411dp-h914dp-night-420dpi")
class VehiclePositionTest {
    @get:Rule val compose = createComposeRule()

    private val shown = mutableStateOf(Repo.state.value to Tab.MONITOR)

    @Before fun clock() = TestClock.install()

    @After fun reset() {
        Repo.setDemo(null)
        Repo.setScan(ScanStatus.IDLE)
        Repo.updateConfig { io.github.nikarmo.autotpms.core.Config() }
        Wheel.entries.forEach(Repo::unassign)
    }

    private fun top(tab: Tab): Float {
        shown.value = Repo.state.value to tab
        compose.waitForIdle()
        return compose.onNodeWithTag("vehicle").getUnclippedBoundsInRoot().top.value
    }

    private fun check() {
        compose.setContent { key(shown.value) { Root(shown.value.first, Repo.clock(), shown.value.second) } }
        val expected = top(Tab.MONITOR)
        fun same(case: String) = listOf(Tab.MONITOR, Tab.SENSORS).forEach { assertEquals("$case, $it", expected, top(it), 0.01f) }

        ScanStatus.entries.forEach { Repo.setScan(it); same("no sensors, $it") }
        Repo.onPacket(Packet("80:EA:CA:10:4B:11", 231.0, 24.0, 95, false, "TPMS-16", Wheel.FL, -58))
        Repo.assign("80:EA:CA:10:4B:11", Wheel.FL)
        ScanStatus.entries.forEach { Repo.setScan(it); same("one sensor, $it") }
        Repo.updateConfig { it.copy(vehicleName = "Volkswagen Passat Variant 2.0T") }
        same("long name")
        Repo.setDemo(DemoScenario.PUNCTURE)
        same("demo")
    }

    @Test fun `the vehicle stays at the same height`() = check()

    @Test @Config(fontScale = 1.5f) fun `the vehicle stays at the same height with a large font`() = check()
}
