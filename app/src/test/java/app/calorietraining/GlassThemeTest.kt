package app.calorietraining

import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class GlassThemeTest {
    @get:Rule val ui = createComposeRule()

    @Test fun darkMealAccents() = checkMealAccents(ThemeMode.DARK)
    @Test fun lightMealAccents() = checkMealAccents(ThemeMode.LIGHT)

    @Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h1000dp")
    @Test fun foodCards() {
        val rows = listOf(Meal.BREAKFAST, Meal.LUNCH).mapIndexed { index, meal ->
            FoodEntry(index.toLong() + 1, meal.label, "100", "", 100.toBigDecimal(), meal, "08:00", Macros())
        }
        ui.setContent { DiaryTheme(ThemeMode.DARK) {
            FoodContent(FoodUiState(rows = rows, loaded = true), {})
        } }
        ui.onAllNodesWithTag("glass-card").assertCountEquals(5)
    }

    @Test fun appBackground() {
        OnboardingSettings(org.robolectric.RuntimeEnvironment.getApplication()).skipped = true
        ui.setContent { DiaryTheme(ThemeMode.DARK) { DiaryApp(ThemeMode.DARK, {}) } }
        ui.onNodeWithTag("diary-background").assertExists()
    }

    private fun checkMealAccents(mode: ThemeMode) {
        val rows = Meal.entries.mapIndexed { index, meal ->
            FoodEntry(index.toLong() + 1, "Блюдо", "100", "", 100.toBigDecimal(), meal, "08:00", Macros())
        }
        val screen = ui.setScreenshotContent(mode) {
            DiaryBackground(food = true) { FoodContent(FoodUiState(rows = rows, loaded = true), {}) }
        }
        for (meal in Meal.entries) {
            val card = hasTestTag("glass-card") and hasAnyDescendant(hasText(meal.label))
            ui.onNode(hasScrollAction()).performScrollToNode(card)
            val bounds = ui.onNode(card).fetchSemanticsNode().boundsInRoot
            val bitmap = screen.captureScreen("mint-meal-${meal.name}-$mode.png")
            val x = bounds.left.roundToInt()
            val y = bounds.center.y.roundToInt()
            val base = Color(bitmap.getPixel(1, y))
            val expected = (if (mode == ThemeMode.DARK) Color(0xFF181C1C) else Color.White)
                .copy(alpha = .82f).compositeOver(base)
            val actual = Color(bitmap.getPixel(x + 5, y))
            assertTrue("Заливка ${meal.label}: ${actual.toArgb()}", abs(expected.red - actual.red) < .02f &&
                abs(expected.green - actual.green) < .02f && abs(expected.blue - actual.blue) < .02f)
        }
    }
}
