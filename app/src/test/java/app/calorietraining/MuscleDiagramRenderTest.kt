package app.calorietraining

import android.graphics.Bitmap
import android.graphics.Color as Pixel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w1000dp-h1100dp-mdpi")
class MuscleDiagramRenderTest {
    @get:Rule val ui = createComposeRule()

    @Test fun onlyChestIsFilledOnBothSidesOfTheFrontView() {
        val image = fullFigure("chest") { if (it == Muscle.Chest) Color.Red else Color.Transparent }
        image.assertRed(200, 218)
        image.assertRed(295, 218)
        image.assertNoRed(310, 570)
        image.assertNoRed(487 + 8 + 190, 480)
    }

    @Test fun shoulderAndGapBetweenArmAndTorsoStayOutsideTheFill() {
        val image = fullFigure("silhouette") { Color.Red }
        // Обе точки лежат внутри многоугольников, но снаружи силуэта.
        image.assertNoRed(117, 193)
        image.assertNoRed(75, 473)
        image.assertRed(310, 570)
    }

    @Test fun pectoralContourIsTintedOverTheFill() {
        val image = fullFigure("contour") { Color.Red }
        image.assertBlue(222, 278)
        image.assertRed(200, 218)
    }

    @Test fun exerciseWithoutLegsShowsTheTopOfTheImageDownToTheWaist() {
        val screen = show {
            val technique = ExerciseTechnique(listOf(Muscle.Chest), emptyList(), emptyList())
            MuscleDiagram(technique, Color.Red, Color.Transparent, upperOnly = true)
        }
        val image = screen.captureScreen("muscle-figure-waist.png")
        val row = ui.onNodeWithTag("muscle-figure-upper").fetchSemanticsNode().boundsInRoot
        val caption = ui.onNodeWithText("Спереди").fetchSemanticsNode().boundsInRoot
        assertEquals(978f * 0.52f, caption.top - row.top, 1f)
        image.assertRed(200, 218)
        // У нижнего края осталась кисть на уровне пояса.
        image.assertBlue(32, 495)
    }

    private fun fullFigure(name: String, fill: (Muscle) -> Color): Bitmap {
        val screen = show { MuscleDiagram("Мышцы", figureHeight = 978.dp, showCaptions = false, fill = fill) }
        return screen.captureScreen("muscle-figure-$name.png")
    }

    private fun show(content: @Composable () -> Unit) = ui.setScreenshotContent {
        MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(onSurfaceVariant = Color.Blue)) {
            // При mdpi обе картинки с промежутком 8 dp помещаются пиксель в пиксель.
            Box(Modifier.width(982.dp).background(Color.White)) { content() }
        }
    }

    private fun Bitmap.assertRed(x: Int, y: Int) {
        val pixel = getPixel(x, y)
        assertTrue("($x, $y) = ${pixel.toUInt().toString(16)}", Pixel.red(pixel) - maxOf(Pixel.blue(pixel), Pixel.green(pixel)) > 100)
    }

    private fun Bitmap.assertNoRed(x: Int, y: Int) {
        val pixel = getPixel(x, y)
        assertTrue("($x, $y) = ${pixel.toUInt().toString(16)}", Pixel.red(pixel) <= maxOf(Pixel.blue(pixel), Pixel.green(pixel)) + 10)
    }

    private fun Bitmap.assertBlue(x: Int, y: Int) {
        val pixel = getPixel(x, y)
        assertTrue("($x, $y) = ${pixel.toUInt().toString(16)}", Pixel.blue(pixel) - Pixel.red(pixel) > 100)
    }
}
