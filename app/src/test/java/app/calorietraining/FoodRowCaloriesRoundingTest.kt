package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class FoodRowCaloriesRoundingTest {
    @get:Rule val ui = createComposeRule()

    private fun dish(id: Long, name: String, kcal: String, meal: Meal = Meal.BREAKFAST) =
        FoodEntry(id, name, kcal, "", kcal.replace(',', '.').toBigDecimal(), meal, "08:00")

    private fun show(rows: List<FoodEntry>, mode: ThemeMode = ThemeMode.LIGHT) = ui.setScreenshotContent(mode) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
            DiaryBackground(food = true) {
                FoodContent(FoodUiState(day = LocalDate.now(), rows = rows, goals = DailyGoals(1880, MacroGoals(130, 50, 300)), loaded = true), {})
            }
        }
    }

    @Test fun k1_rowShowsRoundedKcal() {
        show(listOf(dish(1, "Плов", "787,81")))
        ui.onNodeWithText("787,81 ккал").assertDoesNotExist()
        assertEquals(2, ui.onAllNodesWithText("788 ккал").fetchSemanticsNodes().size)
    }

    @Test fun k1_boundaryBelowHalfGoesDown() {
        show(listOf(dish(1, "Суп", "787,49")))
        ui.onNodeWithText("787,49 ккал").assertDoesNotExist()
        assertEquals(2, ui.onAllNodesWithText("787 ккал").fetchSemanticsNodes().size)
    }

    @Test fun k1_boundaryHalfGoesUp() {
        show(listOf(dish(1, "Каша", "787,50")))
        ui.onNodeWithText("787,5 ккал").assertDoesNotExist()
        assertEquals(2, ui.onAllNodesWithText("788 ккал").fetchSemanticsNodes().size)
    }

    @Test fun k1_thousandsSeparatorInRow() {
        show(listOf(dish(1, "Пицца", "1346,4")))
        ui.onNodeWithText("1346,4 ккал").assertDoesNotExist()
        assertEquals(2, ui.onAllNodesWithText("1 346 ккал").fetchSemanticsNodes().size)
    }

    @Test fun k2_totalSumsOriginalValues() {
        val rows = listOf(dish(1, "Суп", "787,49"), dish(2, "Рис", "787,49"))
        show(rows)
        assertEquals(2, ui.onAllNodesWithText("787 ккал").fetchSemanticsNodes().size)
        assertEquals(1, ui.onAllNodesWithText("1\u00a0575 ккал").fetchSemanticsNodes().size)
        assertEquals("787,49", rows[0].calories.display())
        assertEquals("787,49", rows[0].edit().energy)
    }

    @Test fun k3_screenshotLight() = shot(ThemeMode.LIGHT)
    @Test fun k3_screenshotDark() = shot(ThemeMode.DARK)

    private fun shot(mode: ThemeMode) {
        show(listOf(dish(1, "Плов с курицей и сушёными овощами по-домашнему", "787,81"), dish(2, "Суп", "787,49")), mode)
            .captureScreen("food-row-rounding-${mode.name.lowercase()}.png")
        ui.onNodeWithText("787,81 ккал").assertDoesNotExist()
    }
}
