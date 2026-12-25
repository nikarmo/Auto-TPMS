package io.github.nikarmo.autotpms

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.nikarmo.autotpms.core.*
import io.github.nikarmo.autotpms.data.AppUpdateInfo
import io.github.nikarmo.autotpms.data.AppUpdateState
import io.github.nikarmo.autotpms.data.AppUpdater
import io.github.nikarmo.autotpms.data.Repo
import io.github.nikarmo.autotpms.data.ScanStatus
import io.github.nikarmo.autotpms.data.UpdateStep
import io.github.nikarmo.autotpms.ui.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Screenshots: ./gradlew recordRoborazziDebug, results in build/outputs/roborazzi. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "pl-w411dp-h914dp-night-420dpi")
class PhoneScreensTest {
    @Before fun clock() = TestClock.install()

    @After fun reset() {
        Repo.setDemo(null)
        Repo.updateConfig { io.github.nikarmo.autotpms.core.Config() }
        Wheel.entries.forEach(Repo::unassign)
    }

    private fun demo(d: DemoScenario) {
        Repo.updateConfig { it.copy(vehicleName = "Škoda Octavia") }
        Repo.setDemo(d)
        TestClock.advance(60)
    }

    private fun shot(name: String, content: @Composable () -> Unit) =
        captureRoboImage("build/outputs/roborazzi/$name.png", content = content)

    private fun root(name: String, tab: Tab) {
        val state = Repo.state.value
        shot(name) { Root(state, Repo.clock(), tab) }
    }

    @Test fun welcome() = root("welcome", Tab.MONITOR)

    @Test fun monitor() {
        demo(DemoScenario.NORMAL)
        root("monitor", Tab.MONITOR)
    }

    @Test fun monitorPuncture() {
        demo(DemoScenario.PUNCTURE)
        root("monitor-puncture", Tab.MONITOR)
    }

    @Test fun monitorPartial() {
        Repo.updateConfig { it.copy(includeSpare = true) }
        Repo.onPacket(Packet("80:EA:CA:10:4B:11", 231.0, 24.0, 95, false, "TPMS-16", Wheel.FL, -58))
        Repo.assign("80:EA:CA:10:4B:11", Wheel.FL)
        root("monitor-partial", Tab.MONITOR)
    }

    @Test @Config(qualifiers = "+notnight") fun monitorLight() {
        demo(DemoScenario.SLOW_LEAK)
        root("monitor-light", Tab.MONITOR)
    }

    @Test @Config(qualifiers = "pl-w1280dp-h800dp-land-night-mdpi") fun tablet() {
        demo(DemoScenario.HOT_BRAKE)
        root("tablet", Tab.MONITOR)
    }

    @Test @Config(fontScale = 1.5f) fun largeFont() {
        demo(DemoScenario.PUNCTURE)
        root("large-font", Tab.MONITOR)
    }

    @Test fun longName() = longName("long-name")

    @Test @Config(fontScale = 1.5f) fun longNameLargeFont() = longName("long-name-large-font")

    private fun longName(name: String) {
        demo(DemoScenario.NORMAL)
        Repo.updateConfig { it.copy(vehicleName = "Volkswagen Passat Variant 2.0T") }
        root(name, Tab.MONITOR)
    }

    @Test fun history() {
        demo(DemoScenario.PUNCTURE)
        root("history", Tab.HISTORY)
    }

    @Test fun details() {
        demo(DemoScenario.SLOW_LEAK)
        val state = Repo.state.value
        shot("details") { TpmsTheme(state.config) { Surface { TireDetails(state, Repo.clock(), Wheel.RL) } } }
    }

    private fun update(state: AppUpdateState, test: () -> Unit) {
        AppUpdater._state.value = state
        try { test() } finally { AppUpdater._state.value = AppUpdateState() }
    }

    private val newer = AppUpdateInfo(112, "0.1.0+b12", "https://nikarmo.github.io/Auto-TPMS/AutoTPMS-112.apk")

    @Test fun monitorUpdate() = update(AppUpdateState(newer)) {
        demo(DemoScenario.NORMAL)
        root("monitor-update", Tab.MONITOR)
    }

    @Test @Config(qualifiers = "pl-w411dp-h2400dp-night-420dpi") fun settingsUpdate() =
        update(AppUpdateState(newer, UpdateStep.DOWNLOADING, 42, mayLeaveAndroidAuto = true)) { root("settings-update", Tab.SETTINGS) }

    @Test fun settings() = root("settings", Tab.SETTINGS)

    @Test @Config(qualifiers = "pl-w384dp-h1900dp-night-420dpi") fun settingsNarrow() = root("settings-narrow", Tab.SETTINGS)

    @Test @Config(qualifiers = "pl-w384dp-h2400dp-night-420dpi", fontScale = 1.5f) fun settingsLargeFont() = root("settings-large-font", Tab.SETTINGS)

    @Test @Config(qualifiers = "pl-w384dp-h1100dp-night-420dpi") fun sensorsNarrow() = sensors("sensors-narrow")

    @Test fun sensors() = sensors("sensors")

    @Test @Config(qualifiers = "+notnight") fun sensorsLight() = sensors("sensors-light")

    @Test @Config(qualifiers = "+notnight") fun settingsLight() = root("settings-light", Tab.SETTINGS)

    @Test @Config(fontScale = 1.5f) fun sensorsLargeFont() = sensors("sensors-large-font")

    @Test fun sensorsMotorcycle() {
        Repo.updateConfig { it.copy(vehicleType = VehicleType.MOTORCYCLE) }
        sensors("sensors-motorcycle")
    }

    private fun sensors(name: String) {
        Repo.setScan(ScanStatus.SCANNING)
        Repo.onPacket(Packet("80:EA:CA:10:4B:11", 231.0, 24.0, 95, false, "TPMS-16", Wheel.FL, -58))
        Repo.onPacket(Packet("81:EA:CA:10:4B:12", 228.0, 23.0, 94, false, "TPMS-16", Wheel.FR, -66))
        Repo.assign("80:EA:CA:10:4B:11", Wheel.FL)
        root(name, Tab.SENSORS)
    }
}
