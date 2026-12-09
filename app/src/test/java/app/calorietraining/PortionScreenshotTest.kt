package app.calorietraining

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Снимки порций: «Порция» с переключателем единиц, карточка продукта, строка дневника. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class PortionScreenshotTest {
    @get:Rule val ui = createComposeRule()

    private val day = LocalDate.of(2026, 12, 9)
    private val sugar = FoodDraft(name = "Сахар", weighted = true, energy = "400", macros = Macros("0", "0", "100"),
        mealTime = "12:00", portions = listOf(PortionUnit("Кружка", BigDecimal(300)), PortionUnit("Штука", BigDecimal(25))))

    private fun shoot(name: String, fontScale: Float = 1f, act: () -> Unit = {}, content: @Composable () -> Unit) {
        val screen = ui.setScreenshotContent(ThemeMode.DARK) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                DiaryBackground(food = true) { content() }
            }
        }
        ui.waitForIdle()
        act()
        ui.waitForIdle()
        screen.captureScreen("portions-088-$name.png").recycle()
    }

    private fun portionState(draft: FoodDraft) =
        FoodUiState(day = day, today = day, loaded = true, draft = draft, portionDay = day)

    private val fractional = sugar.withUnit(sugar.units.single { it.label == "ст. л." }).withQuantity("1,5")

    @Test fun portionWithUnitSwitcherAndFractionalQuantity() = shoot("portion") { FoodContent(portionState(fractional), {}) }

    @Test fun portionLargeFont() = shoot("portion-font2", fontScale = 2f) { FoodContent(portionState(fractional), {}) }

    @Test fun portionInGrams() = shoot("portion-grams") { FoodContent(portionState(sugar.copy(grams = "150")), {}) }

    @Test fun productCardWithPortions() = shoot("card", act = { ui.onNodeWithText("Кофе с молоком").performClick() }) {
        MyProductsScreen(listOf(MyProduct(id = 1, name = "Кофе с молоком", energy = "50", macros = Macros("2", "2", "4"),
            portions = listOf(PortionUnit("Кружка", BigDecimal(400)), PortionUnit("Ложка", BigDecimal(10))))), {}, {}, {})
    }

    @Test fun diaryRowWithPortion() = shoot("diary") {
        FoodContent(FoodUiState(day = day, today = day, loaded = true, goals = DailyGoals(2200), rows = listOf(
            FoodEntry(1, "Печенье", "450", "50", BigDecimal("225"), Meal.BREAKFAST, "08:30", portionLabel = "шт", portionQty = "2"),
            FoodEntry(2, "Сахар", "400", "22.5", BigDecimal("90"), Meal.BREAKFAST, "08:30", portionLabel = "ст. л.", portionQty = "1.5"),
            FoodEntry(3, "Кефир", "40", "150", BigDecimal("60"), Meal.BREAKFAST, "08:30"))), {})
    }
}
