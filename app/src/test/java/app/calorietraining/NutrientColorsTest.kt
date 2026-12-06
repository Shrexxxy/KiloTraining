package app.calorietraining

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class NutrientColorsTest {
    @get:Rule val ui = createComposeRule()
    private val draft = FoodDraft(name = "Овсяная каша", weighted = true, energy = "324",
        macros = Macros("10", "5", "40"), grams = "100")
    private val day = LocalDate.of(2026, 12, 6)

    @Test fun portionDark() = portion(ThemeMode.DARK)
    @Test fun portionLight() = portion(ThemeMode.LIGHT)
    @Test fun editDark() = edit(ThemeMode.DARK)
    @Test fun editLight() = edit(ThemeMode.LIGHT)
    @Test fun productDark() = product(ThemeMode.DARK)
    @Test fun productLight() = product(ThemeMode.LIGHT)
    @Test fun labelDark() = label(ThemeMode.DARK)
    @Test fun labelLight() = label(ThemeMode.LIGHT)

    private fun portion(mode: ThemeMode) {
        lateinit var nutrients: NutrientColors
        var neutral = Color.Unspecified
        val screen = ui.setScreenshotContent(mode) {
            nutrients = LocalNutrientColors.current
            neutral = MaterialTheme.colorScheme.onSurfaceVariant
            DiaryBackground(food = true) {
                FoodContent(FoodUiState(day = day, portionDay = day, draft = draft), {})
            }
        }
        val text = "На 100 г · 324 ккал · Б 10 г · Ж 5 г · У 40 г"
        val layout = mutableListOf<TextLayoutResult>()
        ui.onNodeWithText(text).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
        screen.captureScreen("nutrient-portion-${mode.name.lowercase()}.png").recycle()
        val result = layout.single().layoutInput
        assertEquals(text, result.text.text)
        assertEquals(neutral, result.style.color)
        val expected = mapOf("324 ккал" to nutrients.kcal, "Б 10 г" to nutrients.protein,
            "Ж 5 г" to nutrients.fat, "У 40 г" to nutrients.carbs)
        assertEquals(expected, result.text.spanStyles.associate {
            text.substring(it.start, it.end) to it.item.color
        })
    }

    private fun edit(mode: ThemeMode) {
        val screen = ui.setScreenshotContent(mode) {
            DiaryBackground(food = true) { FoodContent(FoodUiState(day = day, draft = draft.copy(id = 1)), {}) }
        }
        ui.onNodeWithText("Изменить запись").assertIsDisplayed()
        ui.onNode(hasText("Углеводы, г") and hasSetTextAction()).performScrollTo()
        screen.captureScreen("nutrient-edit-${mode.name.lowercase()}.png").recycle()
        assertDots()
    }

    private fun product(mode: ThemeMode) {
        val screen = ui.setScreenshotContent(mode) {
            DiaryBackground(food = true) {
                MyProductsScreen(listOf(MyProduct(id = 1, name = draft.name, weighted = true,
                    energy = draft.energy, macros = draft.macros)), {}, {}, {})
            }
        }
        ui.onNodeWithText(draft.name).performClick()
        ui.onNodeWithText("Правка продукта").assertIsDisplayed()
        screen.captureScreen("nutrient-product-${mode.name.lowercase()}.png").recycle()
        assertDots()
    }

    private fun label(mode: ThemeMode) {
        val screen = ui.setScreenshotContent(mode) {
            DiaryBackground(food = true) { FoodContent(FoodUiState(day = day, draft = draft), {}) }
        }
        ui.onNodeWithText("Ввести с этикетки").performScrollTo().performClick()
        ui.onNodeWithText("С этикетки").assertIsDisplayed()
        screen.captureScreen("nutrient-label-${mode.name.lowercase()}.png").recycle()
        assertDots()
    }

    private fun assertDots() {
        for (nutrient in listOf("kcal", "protein", "fat", "carbs")) {
            ui.onNodeWithTag("nutrient-dot-$nutrient", useUnmergedTree = true)
                .performScrollTo().assertIsDisplayed()
        }
    }
}
