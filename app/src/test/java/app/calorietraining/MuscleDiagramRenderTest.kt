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
import org.robolectric.RuntimeEnvironment
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w1000dp-h1500dp-mdpi")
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
            MuscleDiagram(technique, Color.Red, Color.Transparent, fitToMuscles = true)
        }
        val image = screen.captureScreen("muscle-figure-waist.png")
        val row = ui.onNodeWithTag("muscle-figure-upper").fetchSemanticsNode().boundsInRoot
        val caption = ui.onNodeWithText("Спереди").fetchSemanticsNode().boundsInRoot
        assertEquals(978f * 0.52f, caption.top - row.top, 1f)
        image.assertRed(200, 218)
        // У нижнего края осталась кисть на уровне пояса.
        image.assertBlue(32, 495)
    }

    @Test fun chestAndUpperChestUpToCollarboneAreFilledAndTheTorsoSideIsNot() {
        val image = fullFigure("chest-map") { if (it == Muscle.Chest) Color.Red else Color.Transparent }
        for (point in listOf(200 to 240, 200 to 200)) {
            // Точка из сценария может лежать на линии рисунка: берём ближайшую чистую точку той же мышцы.
            val (x, y) = nearestClear(BodyView.Front, Muscle.Chest, point)
            image.assertRed(x, y)
            image.assertRed(485 - x, y)
        }
        image.assertNoRed(228, 350)
        image.assertNoRed(157, 310)
    }

    @Test fun onlyBicepsIsFilledNotTheTorsoSideOrTheArmBehindIt() {
        val image = fullFigure("biceps-map") { if (it == Muscle.Biceps) Color.Red else Color.Transparent }
        image.assertRed(125, 300)
        image.assertNoRed(157, 310)
        image.assertNoRed(102, 310)
    }

    @Test fun fillNeverLeavesTheSilhouette() {
        val image = fullFigure("outside") { Color.Red }
        val front = decode(R.drawable.muscle_front_body)
        val back = decode(R.drawable.muscle_back_body)
        for (y in 0 until 978) for (x in 0 until 487) {
            if (Pixel.alpha(front.getPixel(x, y)) == 0) image.assertNoRed(x, y)
            if (Pixel.alpha(back.getPixel(x, y)) == 0) image.assertNoRed(487 + 8 + x, y)
        }
    }

    @Test fun shoulderZoomAppearsWithADeltoidAndShowsItInBothViews() {
        fullFigure("zoom-side-delts") { if (it == Muscle.SideDelts) Color.Red else Color.Transparent }
        val zoom = ui.onNodeWithTag("muscle-shoulder-zoom").fetchSemanticsNode().boundsInRoot
        val image = lastScreen.captureScreen("muscle-zoom-side-delts.png")
        val middle = ((zoom.left + zoom.right) / 2).toInt()
        val rows = zoom.top.toInt() until zoom.bottom.toInt()
        assertTrue("спереди", rows.any { y -> (zoom.left.toInt() until middle).any { Pixel.red(image.getPixel(it, y)) - Pixel.blue(image.getPixel(it, y)) > 100 } })
        assertTrue("сзади", rows.any { y -> (middle until zoom.right.toInt()).any { Pixel.red(image.getPixel(it, y)) - Pixel.blue(image.getPixel(it, y)) > 100 } })
    }

    @Test fun everyDeltoidAloneBringsTheZoom() {
        fullFigure("zoom-rear-delts") { if (it == Muscle.RearDelts) Color.Red else Color.Transparent }
        ui.onNodeWithTag("muscle-shoulder-zoom").assertExists()
    }

    @Test fun noZoomWithoutDeltoids() {
        fullFigure("zoom-none") { if (it == Muscle.Chest) Color.Red else Color.Transparent }
        ui.onNodeWithTag("muscle-shoulder-zoom").assertDoesNotExist()
    }

    @Test fun legsOnlyExerciseShowsTheLowerPartWithoutTheHead() {
        val screen = show {
            val technique = ExerciseTechnique(listOf(Muscle.Quadriceps), listOf(Muscle.Calves), emptyList())
            MuscleDiagram(technique, Color.Red, Color.Red, fitToMuscles = true)
        }
        ui.onNodeWithTag("muscle-figure-lower").assertExists()
        ui.onNodeWithTag("muscle-figure-upper").assertDoesNotExist()
        ui.onNodeWithTag("muscle-figure-full").assertDoesNotExist()
        val row = ui.onNodeWithTag("muscle-figure-lower").fetchSemanticsNode().boundsInRoot
        val caption = ui.onNodeWithText("Спереди").fetchSemanticsNode().boundsInRoot
        assertEquals(978f * 0.58f, caption.top - row.top, 1f)
        val image = screen.captureScreen("muscle-figure-lower.png")
        val (x, y) = innerPoint(BodyView.Front, Muscle.Quadriceps)
        image.assertRed(x, y - (978 * 0.42f).toInt() + row.top.toInt())
        ui.onNodeWithTag("muscle-shoulder-zoom").assertDoesNotExist()
    }

    @Test fun mixedExerciseShowsTheWholeFigure() {
        show {
            val technique = ExerciseTechnique(listOf(Muscle.Quadriceps), listOf(Muscle.LowerBack), emptyList())
            MuscleDiagram(technique, Color.Red, Color.Red, fitToMuscles = true)
        }
        ui.onNodeWithTag("muscle-figure-full").assertExists()
    }

    private lateinit var lastScreen: ScreenCapture

    private fun innerPoint(view: BodyView, muscle: Muscle): Pair<Int, Int> {
        val labels = MuscleMap.labels(RuntimeEnvironment.getApplication(), view)
        val own = (0 until labels.height).flatMap { y -> (0 until labels.width).map { x -> x to y } }
            .filter { (x, y) -> labels.muscleAt(x, y) == muscle }
        return nearestClear(view, muscle, own.sumOf { it.first } / own.size to own.sumOf { it.second } / own.size)
    }

    /** Ближайшая к точке пиксель мышцы, вокруг которого (радиус 2) нет линий рисунка. */
    private fun nearestClear(view: BodyView, muscle: Muscle, point: Pair<Int, Int>): Pair<Int, Int> {
        val labels = MuscleMap.labels(RuntimeEnvironment.getApplication(), view)
        val lines = decode(view.lines)
        fun clear(x: Int, y: Int) = (-2..2).all { dy -> (-2..2).all { dx ->
            labels.muscleAt(x + dx, y + dy) == muscle && Pixel.alpha(lines.getPixel(x + dx, y + dy)) < 20
        } }
        return (0 until 978).flatMap { y -> (2 until 485).map { x -> x to y } }
            .filter { (x, y) -> y in 2 until 976 && clear(x, y) }
            .minBy { (x, y) -> (x - point.first) * (x - point.first) + (y - point.second) * (y - point.second) }
    }

    private fun decode(resource: Int) = android.graphics.BitmapFactory.decodeResource(
        RuntimeEnvironment.getApplication().resources, resource,
        android.graphics.BitmapFactory.Options().apply { inScaled = false })

    private fun fullFigure(name: String, fill: (Muscle) -> Color): Bitmap {
        val screen = show { MuscleDiagram("Мышцы", figureHeight = 978.dp, showCaptions = false, fill = fill) }
        lastScreen = screen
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
