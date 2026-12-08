package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class FoodScreenshotTest {
    @get:Rule val ui = createComposeRule()

    @Test fun dark() = capture(ThemeMode.DARK, "food-dark.png")
    @Test fun light() = capture(ThemeMode.LIGHT, "food-light.png")

    @Test fun pastelDark() = capturePastel(ThemeMode.DARK)
    @Test fun pastelLight() = capturePastel(ThemeMode.LIGHT)

    private fun capturePastel(mode: ThemeMode) {
        val meal = FoodEntry(1, "Обед дня", "787,81", "", "787.81".toBigDecimal(),
            Meal.LUNCH, "13:00", Macros("31", "31", "97"))
        val breakfast = FoodEntry(2, "Завтрак дня", "574,19", "", "574.19".toBigDecimal(),
            Meal.BREAKFAST, "08:00", Macros("20", "20", "78"))
        val state = FoodUiState(rows = listOf(meal, breakfast), loaded = true,
            goals = DailyGoals(1880, MacroGoals(130, 50, 300)))
        ui.setScreenshotContent(mode) {
            DiaryBackground(food = true) { FoodContent(state, {}) }
        }.captureScreen("nutrition-pastel-${mode.name.lowercase()}.png").apply {
            assertPastelNutrients(mode)
            recycle()
        }
    }

    @Test fun mealsEmptyDark() = captureState(ThemeMode.DARK, FoodUiState(loaded = true), "meals-empty-dark.png")

    @Test fun mealsEmptyLight() = captureState(ThemeMode.LIGHT, FoodUiState(loaded = true), "meals-empty-light.png")

    @Test fun foodDarkLargeFont() = capture(ThemeMode.DARK, "food-font2-dark.png", 2f)
    @Test fun foodLightLargeFont() = capture(ThemeMode.LIGHT, "food-font2-light.png", 2f)
    @Test fun emptyDarkLargeFont() = captureState(ThemeMode.DARK, FoodUiState(loaded = true), "meals-empty-font2-dark.png", 2f)
    @Test fun emptyLightLargeFont() = captureState(ThemeMode.LIGHT, FoodUiState(loaded = true), "meals-empty-font2-light.png", 2f)

    @Test fun venueDark() = venue(ThemeMode.DARK)
    @Test fun venueLight() = venue(ThemeMode.LIGHT)

    private fun venue(mode: ThemeMode) = captureState(mode, FoodUiState(loaded = true, addingMeal = Meal.LUNCH,
        venueTab = true, openVenue = Venue(1, "Кафе", null, 1),
        venueDishes = listOf(FoodDraft(name = "Салат", energy = "180"))), "mint-venue-$mode.png")

    @Config(qualifiers = "ru-rRU-w360dp-h1300dp")
    @Test fun mealsFilledDark() = capture(ThemeMode.DARK, "meals-filled-dark.png")

    @Test fun mealsAddDark() = add(ThemeMode.DARK)
    @Test fun mealsAddLight() = add(ThemeMode.LIGHT)

    private fun add(mode: ThemeMode) = captureState(mode, FoodUiState(loaded = true, addingMeal = Meal.LUNCH,
        frequent = listOf(FoodDraft(name = "Овсяная каша", weighted = true, energy = "140")),
        recent = listOf(FoodDraft(name = "Банан", weighted = true, energy = "89"),
            FoodDraft(name = "Творог", weighted = true, energy = "121"))), "meals-add-${mode.name.lowercase()}.png")

    @Test fun addingFoodDark() = addingFood(ThemeMode.DARK)
    @Test fun addingFoodLight() = addingFood(ThemeMode.LIGHT)

    private fun addingFood(mode: ThemeMode) {
        val porridge = FoodDraft(name = "Овсяная каша с ягодами", weighted = true, energy = "140",
            grams = "150", macros = Macros("4", "3", "22"), meal = Meal.LUNCH, mealTime = "13:00")
        val initial = FoodUiState(loaded = true, addingMeal = Meal.LUNCH,
            recent = listOf(porridge, FoodDraft(name = "Кофе с молоком", energy = "75")) +
                (1..10).map { FoodDraft(name = "Продукт $it", energy = "80") },
            myProducts = listOf(MyProduct(name = "Творог мягкий", brand = "Домашний",
                energy = "121"), MyProduct(name = "Ржаной хлеб", energy = "210")),
            venues = listOf(Venue(1, "Кафе на набережной", null, 2), Venue(2, "Столовая", null, 4)))
        val screen = ui.setScreenshotContent(mode) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                var state by remember { mutableStateOf(initial) }
                DiaryBackground(food = true) {
                    FoodContent(state, { event ->
                        state = when (event) {
                            FoodEvent.Recipes -> state.copy(recipes = listOf(
                                Recipe(name = "Овсянка с яблоком", cooked = "350"),
                                Recipe(name = "Рис с овощами", cooked = "630")))
                            FoodEvent.LeaveRecipes -> state.copy(recipes = null)
                            FoodEvent.Venues -> state.copy(venueTab = true)
                            FoodEvent.LeaveVenues -> state.copy(venueTab = false)
                            FoodEvent.Close -> state.copy(addingMeal = null, recipes = null, draft = null, portionDay = null)
                            FoodEvent.ManageProducts -> state.copy(managingProducts = true)
                            FoodEvent.LeaveProducts -> state.copy(managingProducts = false)
                            is FoodEvent.RepeatFood -> state.copy(draft = event.food, portionDay = state.day)
                            else -> state
                        }
                    })
                }
            }
        }
        fun capture(view: String) = screen.captureScreen("add-food-$view-${mode.name.lowercase()}.png").recycle()
        fun choose(label: String) = ui.onNodeWithText(label).performClick()
        ui.onNodeWithText(porridge.name).assertIsDisplayed()
        capture("all")
        ui.mealList().performScrollToNode(hasText("Показать все"))
        choose("Показать все")
        capture("diary")
        ui.headerBack()
        choose("Рецепты")
        ui.onNodeWithText("Рис с овощами").assertIsDisplayed()
        capture("recipes")
        ui.onNodeWithContentDescription("Из заведения").performClick()
        ui.onNodeWithText("Столовая").assertIsDisplayed()
        capture("venues")
        ui.headerBack()
        choose("Всё")
        ui.mealList().performScrollToNode(hasText("Показать все"))
        choose("Показать все")
        choose(porridge.name)
        ui.onNodeWithText("Порция").assertIsDisplayed()
        capture("portion")
        ui.headerBack()
        choose("Мои продукты")
        ui.onNodeWithText("Творог мягкий").assertIsDisplayed()
        capture("products")
    }

    @Test fun favoritesDark() = favorites(ThemeMode.DARK)
    @Test fun favoritesLight() = favorites(ThemeMode.LIGHT)

    private fun favorites(mode: ThemeMode) = captureState(mode,
        FoodUiState(loaded = true, addingMeal = Meal.LUNCH, favorites = listOf(
            FavoriteFood(FoodDraft(name = "Компот", weighted = true, energy = "59"), repeat = false),
            FavoriteFood(FoodDraft(name = "Овсяная каша", weighted = true, energy = "140"), repeat = true)
        )), "favorites-${mode.name.lowercase()}.png") {
        ui.onNode(hasText("Избранное") and isSelectable()).performClick()
    }

    @Test fun mealsEditorDark() = captureEditor(ThemeMode.DARK, "meals-editor-dark.png")

    @Test fun mealsEditorLight() = captureEditor(ThemeMode.LIGHT, "meals-editor-light.png")

    private fun captureEditor(mode: ThemeMode, filename: String) {
        val state = FoodUiState(loaded = true, addingMeal = Meal.LUNCH,
            draft = FoodDraft(name = "Гречка", weighted = true, energy = "110", grams = "150",
                meal = Meal.LUNCH, mealTime = "13:00", macros = Macros("4", "1", "22")))
        val screen = ui.setScreenshotContent(mode) {
            DiaryBackground(food = true) { FoodContent(state, {}) }
        }
        screen.captureScreen(filename).recycle()
        ui.onNodeWithText("В порции: 165 ккал").performScrollTo().assertIsDisplayed()
        screen.captureScreen("meals-editor-nutrition-${mode.name.lowercase()}.png").recycle()
    }

    private fun capture(mode: ThemeMode, filename: String, fontScale: Float = 1f) {
        fun food(id: Long, name: String, kcal: Int, protein: Int, meal: Meal, time: String) =
            FoodEntry(id, name, kcal.toString(), "", kcal.toBigDecimal(), meal, time, Macros(protein.toString(), "5", "16"))
        val rows = listOf(
            food(1, "Овсяная каша", 240, 8, Meal.BREAKFAST, "08:10"),
            food(2, "Творог с ягодами", 180, 22, Meal.BREAKFAST, "08:10"),
            food(3, "Банан", 100, 1, Meal.BREAKFAST, "08:30"),
            food(4, "Гречка", 220, 8, Meal.LUNCH, "13:00"),
            food(5, "Куриное филе", 250, 36, Meal.LUNCH, "13:00"),
            food(6, "Овощной салат", 100, 3, Meal.LUNCH, "13:15"),
            food(7, "Омлет", 280, 19, Meal.DINNER, "19:10"),
            food(8, "Яблоко", 166, 1, Meal.DINNER, "19:20")
        )
        val screenshotRows = if (filename == "meals-filled-dark.png") listOf(
            rows[0], rows[3], rows[6], food(9, "Кефир", 95, 6, Meal.UNSPECIFIED, "20:00")
        ) else rows
        captureState(mode, FoodUiState(rows = screenshotRows,
            goals = DailyGoals(2200, MacroGoals(140, 70, 250)), loaded = true), filename, fontScale)
    }

    private fun captureState(mode: ThemeMode, state: FoodUiState, filename: String, fontScale: Float = 1f,
        beforeCapture: () -> Unit = {}) {
        val screen = ui.setScreenshotContent(mode) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                DiaryBackground(food = true) { FoodContent(state, {}) }
            }
        }
        beforeCapture()
        screen.captureScreen(filename)
        if (fontScale == 2f && state.rows.isNotEmpty()) {
            val layout = mutableListOf<TextLayoutResult>()
            ui.onNodeWithText("Углеводы").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
            assertEquals("Подпись показателя целиком", 1, layout.single().lineCount)
        }
    }
}
