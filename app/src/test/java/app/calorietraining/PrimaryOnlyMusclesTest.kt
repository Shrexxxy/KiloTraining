package app.calorietraining

import android.graphics.Bitmap
import android.graphics.Color as Pixel
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp-mdpi")
class PrimaryOnlyMusclesTest {
    @get:Rule val ui = createComposeRule()

    private val bench = "Жим штанги лёжа"

    @Test fun cardFillsOnlyPrimaryMusclesAndHasNoSecondaryLegend() {
        val technique = photoForExercise(bench)!!.technique
        assertTrue(Muscle.Triceps in technique.secondary)
        val image = openCard(bench, ThemeMode.DARK)
        ui.onNodeWithText("Основные", substring = true).assertExists()
        ui.onNodeWithText("Дополнительные", substring = true).assertDoesNotExist()
        val untouched = figurePixel(image, BodyView.Back, Muscle.Calves)
        assertSame("трицепс не должен быть залит", untouched, figurePixel(image, BodyView.Back, Muscle.Triceps))
        assertDifferent("грудь должна быть залита", untouched, figurePixel(image, BodyView.Front, Muscle.Chest))
    }

    @Test fun cardFillsOnlyPrimaryMusclesInLightTheme() {
        val image = openCard(bench, ThemeMode.LIGHT)
        val untouched = figurePixel(image, BodyView.Back, Muscle.Calves)
        assertSame("трицепс не должен быть залит", untouched, figurePixel(image, BodyView.Back, Muscle.Triceps))
        assertDifferent("грудь должна быть залита", untouched, figurePixel(image, BodyView.Front, Muscle.Chest))
    }

    @Test fun upperBodyCardShowsWholeFigure() = assertWholeFigure("Отжимания на брусьях на грудь")
    @Test fun legsOnlyCardShowsWholeFigure() = assertWholeFigure("Разгибание ног сидя")

    private fun assertWholeFigure(name: String) {
        openCard(name, ThemeMode.DARK)
        ui.onNode(hasTestTag("muscle-figure-full")).assertExists()
        ui.onNode(hasTestTag("muscle-figure-upper")).assertDoesNotExist()
        ui.onNode(hasTestTag("muscle-figure-lower")).assertDoesNotExist()
    }

    @Test fun loadKnowsWhichMusclesAreWorkedAsPrimaryOnly() {
        val today = LocalDate.of(2026, 11, 30)
        val set = SetDraft(1, "bench", bench, "60", "8")
        val load = muscleLoad(listOf(Workout(1, listOf(set), day = today)), today) { photoForExercise(it)?.technique }
        assertEquals(setOf(Muscle.Chest), load.primary)
        assertTrue(Muscle.Triceps in load.scores)
    }

    private fun openCard(name: String, theme: ThemeMode): Bitmap {
        val screen = ui.setScreenshotContent(theme, training = true) {
            ExerciseMusclesScreen(photoForExercise(name)!!, onBack = {})
        }
        ui.onNodeWithText(name).assertIsDisplayed()
        return screen.captureScreen("muscles-primary-${name.hashCode()}-${theme.name.lowercase()}.png")
    }

    /** Цвет в точке мышцы на фигуре карточки: холст 260 dp по высоте, картинка вписана по центру. */
    private fun figurePixel(image: Bitmap, view: BodyView, muscle: Muscle): Int {
        val row = ui.onNodeWithTag("muscle-figure-full").fetchSemanticsNode().boundsInRoot
        val column = (row.width - 8f) / 2f
        val factor = minOf(column / 487f, 260f / 978f)
        val (x, y) = innerPoint(view, muscle)
        val left = row.left + (if (view == BodyView.Back) column + 8f else 0f) + (column - 487f * factor) / 2f
        val top = row.top + (260f - 978f * factor) / 2f
        return image.getPixel((left + x * factor).toInt(), (top + y * factor).toInt())
    }

    private fun innerPoint(view: BodyView, muscle: Muscle): Pair<Int, Int> {
        val labels = MuscleMap.labels(RuntimeEnvironment.getApplication(), view)
        val lines = android.graphics.BitmapFactory.decodeResource(
            RuntimeEnvironment.getApplication().resources, view.lines,
            android.graphics.BitmapFactory.Options().apply { inScaled = false })
        fun clear(x: Int, y: Int) = (-3..3).all { dy -> (-3..3).all { dx ->
            labels.muscleAt(x + dx, y + dy) == muscle && Pixel.alpha(lines.getPixel(x + dx, y + dy)) < 20
        } }
        val own = (6 until 972).flatMap { y -> (6 until 481).map { x -> x to y } }.filter { (x, y) -> labels.muscleAt(x, y) == muscle }
        val cx = own.sumOf { it.first } / own.size
        val cy = own.sumOf { it.second } / own.size
        return own.filter { (x, y) -> clear(x, y) }.minBy { (x, y) -> (x - cx) * (x - cx) + (y - cy) * (y - cy) }
    }

    private fun distance(a: Int, b: Int) = abs(Pixel.red(a) - Pixel.red(b)) +
        abs(Pixel.green(a) - Pixel.green(b)) + abs(Pixel.blue(a) - Pixel.blue(b))

    private fun assertSame(message: String, expected: Int, actual: Int) =
        assertTrue("$message: ${expected.toUInt().toString(16)} и ${actual.toUInt().toString(16)}", distance(expected, actual) <= 24)

    private fun assertDifferent(message: String, expected: Int, actual: Int) =
        assertTrue("$message: ${expected.toUInt().toString(16)} и ${actual.toUInt().toString(16)}", distance(expected, actual) >= 40)
}
