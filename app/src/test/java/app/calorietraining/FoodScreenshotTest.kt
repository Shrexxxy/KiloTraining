package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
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

    @Test fun mealsEditorDark() = captureEditor(ThemeMode.DARK, "meals-editor-dark.png")

    @Test fun mealsEditorLight() = captureEditor(ThemeMode.LIGHT, "meals-editor-light.png")

    private fun captureEditor(mode: ThemeMode, filename: String) = captureState(mode,
        FoodUiState(loaded = true, addingMeal = Meal.LUNCH,
            draft = FoodDraft(name = "Гречка", weighted = true, energy = "110", grams = "150",
                meal = Meal.LUNCH, mealTime = "13:00", macros = Macros("4", "1", "22"))), filename)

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

    private fun captureState(mode: ThemeMode, state: FoodUiState, filename: String, fontScale: Float = 1f) {
        ui.setScreenshotContent(mode) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                DiaryBackground(food = true) { FoodContent(state, {}) }
            }
        }.captureScreen(filename)
        if (fontScale == 2f && state.rows.isNotEmpty()) {
            val layout = mutableListOf<TextLayoutResult>()
            ui.onNodeWithText("УГЛЕВОДЫ").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
            assertEquals("Подпись кольца целиком", 1, layout.single().lineCount)
        }
    }
}
