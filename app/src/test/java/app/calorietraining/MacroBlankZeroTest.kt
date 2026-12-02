package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import org.junit.Assert.*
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
class MacroBlankZeroTest {
    @get:Rule val ui = createComposeRule()

    private fun weighed(id: Long, name: String, grams: String, macros: Macros) =
        FoodEntry(id, name, "100", grams, 100.toBigDecimal(), Meal.BREAKFAST, "08:00", macros)

    private val coffee = weighed(1, "Кофе", "400", Macros("1,5", "1,25", "2,35"))
    private val bar = weighed(2, "Батончик", "60", Macros("13,6", "21,3", "49,8"))
    private val oil = weighed(3, "Масло растительное", "15", Macros("", "99,8", ""))
    private val goals = DailyGoals(1880, MacroGoals(130, 50, 300))

    private fun show(state: FoodUiState, mode: ThemeMode = ThemeMode.LIGHT) = ui.setScreenshotContent(mode) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
            DiaryBackground(food = true) { FoodContent(state, {}) }
        }
    }

    @Test fun b1_blankFieldCountsAsZeroInDayTotal() {
        val a = FoodEntry(1, "A", "80", "", 80.toBigDecimal(), macros = Macros("10", "0", "1"))
        val b = FoodEntry(2, "B", "50", "", 50.toBigDecimal(), macros = Macros("", "0", "1"))
        assertEquals("10", listOf(a, b).dailyMacros().protein)
    }

    @Test fun b2_dayFromPhoneLight() = dayFromPhone(ThemeMode.LIGHT)
    @Test fun b2_dayFromPhoneDark() = dayFromPhone(ThemeMode.DARK)

    private fun dayFromPhone(mode: ThemeMode) {
        val rows = listOf(coffee, bar, oil)
        assertEquals(Macros("14,16", "32,75", "39,28"), rows.dailyMacros())
        val state = FoodUiState(day = LocalDate.now(), rows = rows, goals = goals, loaded = true)
        show(state, mode).captureScreen("macro-blank-zero-${mode.name.lowercase()}.png")
        ui.onNodeWithText("14 / 130 г").assertIsDisplayed()
        ui.onNodeWithText("33 / 50 г").assertIsDisplayed()
        ui.onNodeWithText("39 / 300 г").assertIsDisplayed()
        ui.onNodeWithText("Прочерк означает, что для итога не хватает данных").assertDoesNotExist()
        ui.onNodeWithText("— / 130 г").assertDoesNotExist()
    }

    @Test fun b3_excessBelowOneGramIsNotShown() {
        assertNull(ringState("50,37".amount(), 50)!!.over)
        assertEquals(1, ringState("50,6".amount(), 50)!!.over)
        val fat = FoodEntry(1, "Жирное", "100", "", 100.toBigDecimal(), macros = Macros("1", "50,37", "1"))
        ui.setContent { DiaryTheme(ThemeMode.LIGHT) {
            FoodContent(FoodUiState(day = LocalDate.now(), rows = listOf(fat), goals = goals, loaded = true), {})
        } }
        ui.onNodeWithText("50 / 50 г").assertIsDisplayed()
        ui.onNodeWithText("+0").assertDoesNotExist()
        ui.onNodeWithContentDescription("сверх", substring = true).assertDoesNotExist()
    }

    @Test fun b3_excessOfOneGramIsShown() {
        val fat = FoodEntry(1, "Жирное", "100", "", 100.toBigDecimal(), macros = Macros("1", "50,6", "1"))
        ui.setContent { DiaryTheme(ThemeMode.LIGHT) {
            FoodContent(FoodUiState(day = LocalDate.now(), rows = listOf(fat), goals = goals, loaded = true), {})
        } }
        ui.onNodeWithText("+1").assertIsDisplayed()
    }

    @Test fun b4_recipeIngredientWithBlankCarbsAddsZero() {
        val rice = FoodDraft(name = "Рис", weighted = true, grams = "500", energy = "350", macros = Macros("7", "0", "80"))
        val sauce = FoodDraft(name = "Соус", weighted = true, grams = "100", energy = "50", macros = Macros("1", "0", ""))
        val food = Recipe(name = "Плов", cooked = "600", ingredients = listOf(rice, sauce)).food()!!
        assertEquals("66,67", food.macros.carbs.amount()!!.setScale(2, java.math.RoundingMode.HALF_UP).display())
    }

    @Test fun b5_emptyDayStaysEmpty() {
        assertEquals(Macros(), emptyList<FoodEntry>().dailyMacros())
    }

    @Test fun b5_blankFieldIsZeroNotUnknown() {
        val a = FoodEntry(1, "A", "80", "", 80.toBigDecimal(), macros = Macros("4", "0", "8"))
        val b = FoodEntry(2, "B", "50", "", 50.toBigDecimal(), macros = Macros("2", "", "0"))
        assertEquals(Macros("6", "0", "8"), listOf(a, b).dailyMacros())
    }
}
