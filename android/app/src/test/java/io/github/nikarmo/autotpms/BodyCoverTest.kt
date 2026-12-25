package io.github.nikarmo.autotpms

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import io.github.nikarmo.autotpms.core.*
import io.github.nikarmo.autotpms.data.Repo
import io.github.nikarmo.autotpms.draw.ArtColors
import io.github.nikarmo.autotpms.draw.VehicleArt
import io.github.nikarmo.autotpms.ui.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "pl-w411dp-h2400dp-night-420dpi")
class BodyCoverTest {
    @get:Rule val compose = createComposeRule()

    @After fun reset() = Repo.updateConfig { io.github.nikarmo.autotpms.core.Config() }

    @Test fun `the slider changes the setting in steps of five`() {
        compose.setContent { Root(Repo.state.value, Repo.clock(), Tab.SETTINGS) }
        val slider = compose.onNodeWithContentDescription("Krycie karoserii nad oponą")
        for ((set, expected) in listOf(61f to 60, 0f to 0, 100f to 100)) {
            slider.performSemanticsAction(SemanticsActions.SetProgress) { it(set) }
            compose.waitForIdle()
            assertEquals(expected, Repo.state.value.config.bodyCover)
        }
    }

    @Test fun `more cover hides more of the tire`() {
        // The picture is 120 x 220 units, here 4 px each. The front right tire is around (94, 49).
        fun red(cover: Int, severity: Severity = Severity.CRITICAL) = Bitmap.createBitmap(480, 880, Bitmap.Config.ARGB_8888).also {
            VehicleArt.draw(
                Canvas(it), RectF(0f, 0f, 480f, 880f), VehicleType.CAR, mapOf(Wheel.FR to severity), ArtColors.Dark.copy(bodyCover = cover),
            )
        }.let { Color.red(it.getPixel(377, 196)) }
        val shades = listOf(0, 20, 35, 50, 70, 100).map { red(it) }
        assertEquals("$shades", shades.sortedDescending().distinct(), shades)
        assertEquals("fully covered, it looks like any other", red(100, Severity.OK), shades.last())
    }
}
