package io.github.nikarmo.autotpms

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import androidx.car.app.HandshakeInfo
import androidx.car.app.Screen
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.*
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestCarContext
import androidx.car.app.testing.TestScreenManager
import androidx.car.app.ScreenManager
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
    private val car = TestCarContext.createCarContext(RuntimeEnvironment.getApplication()).apply {
        updateHandshakeInfo(HandshakeInfo("host", 7))
    }

    @Before fun clock() = TestClock.install()

    @After fun reset() = Repo.reset()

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

    // ---- drawn by the app itself, behind the host's card

    private fun lend(canvas: CarCanvas) = canvas.onSurfaceAvailable(SurfaceContainer(null, 1212, 895, 240))

    /** Shows [screen] on a surface of [w] x [h] with [free] left beside the card, and saves what was drawn. */
    private fun drawn(name: String, canvas: CarCanvas, screen: Screen, w: Int, h: Int, free: Rect, dpi: Int = 240): Bitmap {
        canvas.onSurfaceAvailable(SurfaceContainer(null, w, h, dpi))
        canvas.onVisibleAreaChanged(free)
        ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        drive(3)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        canvas.paint(Canvas(bmp))
        File("build/outputs/car/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bmp
    }

    private fun card(screen: Screen) = (screen.onGetTemplate() as MapWithContentTemplate).contentTemplate
    private val beside = Rect(500, 0, 1212, 895)

    @Test fun `the monitor fills every size of panel`() {
        Repo.updateConfig { it.copy(vehicleName = "Škoda Octavia") }
        for (d in listOf(DemoScenario.NORMAL, DemoScenario.PUNCTURE, DemoScenario.SLOW_LEAK)) {
            Repo.setDemo(d)
            drive(60)
            val canvas = CarCanvas(car)
            val bmp = drawn("map-$d", canvas, DashboardScreen(car, canvas), 1212, 895, beside)
            assertTrue("dark", bmp.getColor(600, 880).luminance() < 0.05f)
            assertTrue("something is drawn", (500 until 1212 step 4).any { x -> (200 until 700 step 4).any { y -> Color.red(bmp.getPixel(x, y)) > 150 } })
        }
        for ((name, size) in mapOf("wide" to Rect(560, 0, 1900, 895), "narrow" to Rect(0, 330, 638, 895), "tiny" to Rect(300, 0, 560, 400))) {
            val canvas = CarCanvas(car)
            drawn("map-$name", canvas, DashboardScreen(car, canvas), size.right, size.bottom, size)
        }
        Repo.updateConfig { it.copy(includeSpare = true) }
        CarCanvas(car).let { drawn("map-spare", it, DashboardScreen(car, it), 1212, 895, beside) }
        Repo.updateConfig { it.copy(includeSpare = false, vehicleType = VehicleType.MOTORCYCLE) }
        CarCanvas(car).let { drawn("map-moto", it, DashboardScreen(car, it), 1212, 895, beside) }
    }

    @Test fun `the wheel page follows the list`() {
        Repo.setDemo(DemoScenario.PUNCTURE)
        drive(60)
        val canvas = CarCanvas(car)
        val screen = WheelsScreen(car, canvas, Wheel.FR)
        drawn("map-wheel", canvas, screen, 1212, 895, beside)
        drawn("map-wheel-wide", canvas, screen, 1900, 700, Rect(560, 0, 1900, 700))
        val list = (card(screen) as ListTemplate).singleList!!
        assertEquals(listOf("Lewy przód", "Prawy przód", "Lewy tył", "Prawy tył"), list.items.map { (it as Row).title.toString() })
        assertEquals(1, list.selectedIndex)
    }

    @Test fun `the card says what the drawing does not, and only its texts change`() {
        Repo.setDemo(DemoScenario.PUNCTURE)
        val canvas = CarCanvas(car).also(::lend)
        val screen = DashboardScreen(car, canvas)
        fun rows() = (card(screen) as PaneTemplate).pane.rows
        val titles = rows().map { it.title.toString() }
        val before = rows().first().texts.map { it.toString() }
        drive(60)
        assertEquals(listOf("Stan opon", "Zalecane"), titles)
        assertEquals(titles, rows().map { it.title.toString() })
        assertNotEquals(before, rows().first().texts.map { it.toString() })
        assertEquals("Ucieka powietrze", rows().first().texts.first().toString())
    }

    @Test fun `the card beside the map leads to the other vehicle`() {
        twoVehicles()
        val canvas = CarCanvas(car)
        lend(canvas)
        val screen = DashboardScreen(car, canvas)
        assertEquals("nothing heard yet", listOf("Koła", "Pojazd"), (card(screen) as PaneTemplate).pane.actions.map { it.title.toString() })
        hear("T-FL", 350.0)
        assertEquals(listOf("Koła", "Pojazd"), (card(screen) as PaneTemplate).pane.actions.map { it.title.toString() })
        TestClock.advance(6 * 60)
        hear("O-FL", 232.0)
        val texts = (card(screen) as PaneTemplate).pane.rows.first().texts.map { it.toString() }
        assertEquals("Odbieram czujniki: Škoda Octavia", texts.last())

        (card(screen) as PaneTemplate).pane.actions.last().onClickDelegate!!.sendClick(object : androidx.car.app.OnDoneCallback {})
        val pushed = (car.getCarService(ScreenManager::class.java) as TestScreenManager).screensPushed.last()
        val list = card(pushed) as ListTemplate
        assertEquals(listOf("Škoda Octavia", "Ford Transit"), list.singleList!!.items.map { (it as Row).title.toString() })
        Repo.setDemo(DemoScenario.NORMAL)
        assertEquals("a demo is left first", listOf("Koła", "Zakończ demo"), (card(screen) as PaneTemplate).pane.actions.map { it.title.toString() })
    }

    @Test fun `a tap beside a wheel opens it`() {
        Repo.setDemo(DemoScenario.NORMAL)
        val canvas = CarCanvas(car)
        val screen = DashboardScreen(car, canvas)
        val screens = car.getCarService(ScreenManager::class.java) as TestScreenManager
        screens.push(screen)
        drawn("map-tap", canvas, screen, 1212, 895, beside)
        canvas.onClick(100f, 200f)
        assertTrue("under the card", screens.top is DashboardScreen)
        canvas.onClick(1100f, 700f)
        val opened = screens.top as WheelsScreen
        assertEquals(3, (card(opened) as ListTemplate).singleList!!.selectedIndex)
    }

    @Test fun `without a surface the plain templates take over`() {
        Repo.setDemo(DemoScenario.NORMAL)
        val first = CarCanvas(car).apply { open() }
        val screen = DashboardScreen(car, first)
        assertTrue(screen.onGetTemplate() is MapWithContentTemplate)
        ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        drive(6)
        assertTrue(screen.onGetTemplate() is PaneTemplate)

        assertTrue("one more try", CarCanvas(car).apply { open() }.available)
        assertFalse("then straight to plain templates", CarCanvas(car).available)
    }

    @Test fun `a surface that arrives clears earlier failures`() {
        CarCanvas(car).open()
        CarCanvas(car).apply { open(); lend(this) }
        assertTrue(CarCanvas(car).apply { open() }.available)
        assertTrue(CarCanvas(car).available)
    }

    @Test fun `messages keep the drawing behind them`() {
        val canvas = CarCanvas(car).also(::lend)
        assertTrue(card(DashboardScreen(car, canvas)) is MessageTemplate)
        drawn("map-empty", canvas, DashboardScreen(car, canvas), 1212, 895, beside)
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
