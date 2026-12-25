package io.github.nikarmo.autotpms

import android.graphics.Bitmap
import androidx.car.app.Screen
import androidx.car.app.model.*
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestCarContext
import androidx.lifecycle.Lifecycle
import io.github.nikarmo.autotpms.car.*
import io.github.nikarmo.autotpms.core.*
import io.github.nikarmo.autotpms.data.Repo
import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Building a template validates it against the host rules; the bitmaps land in build/outputs/car. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "pl-night")
class CarScreensTest {
    private val car = TestCarContext.createCarContext(RuntimeEnvironment.getApplication())

    @Before fun clock() = TestClock.install()

    @After fun reset() {
        Repo.setDemo(null)
        Repo.updateConfig { Config() }
        Repo.unassign(Wheel.FL)
    }

    private fun Config() = io.github.nikarmo.autotpms.core.Config()

    private fun dump(name: String, icon: CarIcon) {
        val bmp = icon.icon!!.bitmap!!
        assertTrue("fits a binder transaction", bmp.byteCount < 1_000_000)
        val f = File("build/outputs/car/$name.png").apply { parentFile!!.mkdirs() }
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun pane(screen: Screen) = (screen.onGetTemplate() as PaneTemplate).pane
    private fun drive(seconds: Long) = TestClock.advance(seconds)

    @Test fun `without sensors the car explains what to do`() {
        assertTrue(DashboardScreen(car).onGetTemplate() is MessageTemplate)
    }

    @Test fun `missing permission is asked for`() {
        Repo.assign("A", Wheel.FL)
        Repo.setScan(io.github.nikarmo.autotpms.data.ScanStatus.NO_PERMISSION)
        val t = DashboardScreen(car).onGetTemplate() as MessageTemplate
        assertEquals("Zezwól", t.actions.single().title.toString())
    }

    @Test fun `every scenario renders on every screen`() {
        for (d in DemoScenario.entries) {
            Repo.setDemo(d)
            drive(60)
            dump("dash-$d", pane(DashboardScreen(car)).image!!)
            (TilesScreen(car).onGetTemplate() as GridTemplate).singleList!!.items.forEachIndexed { i, item ->
                if (d == DemoScenario.PUNCTURE) dump("tile-$i", (item as GridItem).image!!)
            }
            Wheel.entries.minus(Wheel.SPARE).forEach { pane(TireScreen(car, it)) }
        }
        Repo.setDemo(DemoScenario.PUNCTURE)
        drive(60)
        dump("trend", pane(TireScreen(car, Wheel.FR)).image!!)
    }

    @Test fun `live updates count as refreshes, not new templates`() {
        Repo.setDemo(DemoScenario.PUNCTURE)
        fun titles() = pane(DashboardScreen(car)).rows.map { it.title.toString() }
        fun texts() = pane(DashboardScreen(car)).rows.map { it.texts.toString() }
        val title = (DashboardScreen(car).onGetTemplate() as PaneTemplate).title.toString()
        val rows = titles()
        val before = texts()
        drive(60)
        assertEquals(rows, titles())
        assertEquals(title, (DashboardScreen(car).onGetTemplate() as PaneTemplate).title.toString())
        assertNotEquals(before, texts())
    }

    @Test fun `visible screen redraws itself while driving`() {
        Repo.setDemo(DemoScenario.PUNCTURE)
        val controller = ScreenController(DashboardScreen(car)).moveToState(Lifecycle.State.RESUMED)
        controller.reset()
        drive(20)
        val n = controller.templatesReturned.size
        assertTrue("got $n", n in 5..11)
    }

    @Test @Config(qualifiers = "pl-notnight") fun `pictures stay readable when the car reports day mode`() {
        Repo.setDemo(DemoScenario.NORMAL)
        drive(60)
        val picture = pane(DashboardScreen(car)).image!!
        val tile = ((TilesScreen(car).onGetTemplate() as GridTemplate).singleList!!.items.first() as GridItem).image!!
        for (icon in listOf(picture, tile, pane(TireScreen(car, Wheel.FL)).image!!)) {
            val bmp = icon.icon!!.bitmap!!
            val background = bmp.getColor(bmp.width / 2, bmp.height / 50)
            assertEquals(1f, background.alpha(), 0f)
            assertTrue("dark", background.luminance() < 0.05f)
        }
        dump("dash-day", picture)
    }

    @Test fun `motorcycle and spare`() {
        Repo.updateConfig { it.copy(vehicleType = VehicleType.MOTORCYCLE) }
        Repo.setDemo(DemoScenario.SLOW_LEAK)
        assertEquals(listOf("Przód", "Tył"), pane(DashboardScreen(car)).rows.map { it.title.toString() })
        dump("moto", pane(DashboardScreen(car)).image!!)
        Repo.updateConfig { it.copy(vehicleType = VehicleType.CAR, includeSpare = true) }
        drive(4)
        assertEquals(4, pane(DashboardScreen(car)).rows.size)
        assertEquals(5, (TilesScreen(car).onGetTemplate() as GridTemplate).singleList!!.items.size)
        dump("spare", pane(DashboardScreen(car)).image!!)
    }
}
