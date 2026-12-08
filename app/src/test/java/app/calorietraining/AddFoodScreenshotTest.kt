package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Снимки экрана «Добавить»: новая шапка, форма продукта, набор приёма. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class AddFoodScreenshotTest {
    @get:Rule val ui = createComposeRule()

    private val coffee = FoodDraft(name = "Кофе", weighted = true, grams = "250", energy = "40", meal = Meal.BREAKFAST)
    private val cheese = FoodDraft(name = "Сыр", brand = "Брест-Литовск", weighted = true, grams = "30", energy = "360",
        meal = Meal.BREAKFAST)
    private val adding = FoodUiState(loaded = true, addingMeal = Meal.BREAKFAST,
        myProducts = listOf(MyProduct(name = "Кофе", energy = "40"),
            MyProduct(name = "Сыр", brand = "Брест-Литовск", energy = "360"),
            MyProduct(name = "Творог 5%", brand = "Простоквашино", energy = "121")),
        venues = listOf(Venue(1, "Кафе", null, 1)))

    private fun shoot(name: String, state: FoodUiState, dialog: Boolean = false, fontScale: Float = 1f, act: () -> Unit = {}) {
        val screen = ui.setScreenshotContent(ThemeMode.DARK) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                DiaryBackground(food = true) { FoodContent(state, {}) }
            }
        }
        ui.waitForIdle()
        act()
        ui.waitForIdle()
        screen.captureScreen("add-food-flow-087-$name.png", includeDialog = dialog).recycle()
    }

    @Test fun addScreenHeader() = shoot("header", adding)

    @Test fun productForm() = shoot("product-form", adding.copy(newProduct = MyProduct(name = "Творог 5%",
        brand = "Простоквашино", weighted = true, energy = "121", macros = Macros("16", "5", "3"))))

    @Test fun basketCollapsed() = shoot("basket-collapsed", adding.copy(basket = listOf(coffee, cheese), basketTime = "08:15"))

    @Test fun basketExpanded() = shoot("basket-expanded", adding.copy(basket = listOf(coffee, cheese), basketTime = "08:15")) {
        ui.onNode(hasText("2 продукта", substring = true) and hasClickAction()).performClick()
    }

    @Test fun leaveDialog() = shoot("leave-dialog", adding.copy(basket = listOf(coffee, cheese), basketTime = "08:15"), dialog = true) {
        ui.headerBack()
    }

    @Test fun portionWithPhotoButton() = shoot("portion", adding.copy(portionDay = java.time.LocalDate.of(2026, 12, 9),
        draft = coffee.copy(grams = "250", mealTime = "")))

    @Test fun basketCollapsedLargeFont() = shoot("basket-collapsed-font2", adding.copy(basket = listOf(coffee, cheese),
        basketTime = "08:15"), fontScale = 2f)

    @Test fun basketExpandedLargeFont() = shoot("basket-expanded-font2", adding.copy(basket = listOf(coffee, cheese),
        basketTime = "08:15"), fontScale = 2f) {
        ui.onNode(hasText("2 продукта", substring = true) and hasClickAction()).performClick()
    }
}
