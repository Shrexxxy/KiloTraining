package app.calorietraining

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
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
class AddMealTabsTest {
    @get:Rule val ui = createComposeRule()

    @Test fun tabsAtDefaultFontScale() = checkTabs(1f)
    @Test fun tabsAtLargeFontScale() = checkTabs(1.3f)

    @Test fun searchResultsFromBothRemoteSourcesUseFullEditor() {
        val server = FoodDraft(name = "Чай из базы", energy = "20")
        val catalog = FoodDraft(name = "Чай из каталога", energy = "10")
        val initial = FoodUiState(loaded = true, addingMeal = Meal.LUNCH,
            online = CatalogSearch.Results("чай", listOf(catalog), serverFoods = listOf(server)))
        ui.setScreenshotContent {
            var state by remember { mutableStateOf(initial) }
            FoodContent(state, { event ->
                when (event) {
                    is FoodEvent.Edit -> state = initial.copy(draft = event.value)
                    FoodEvent.Close -> state = initial
                    else -> Unit
                }
            })
        }
        for (result in listOf(server, catalog)) {
            ui.onNodeWithText("Название продукта или блюда").performTextInput("чай")
            ui.onNodeWithText(result.name).performClick()
            ui.onNodeWithText("Новая запись").assertIsDisplayed()
            ui.onNodeWithText("Ккал на порцию").assertExists()
            ui.headerBack()
        }
    }

    @Test fun barcodeEntryHasHeadingWithoutBasisChips() {
        ui.setScreenshotContent {
            FoodContent(FoodUiState(loaded = true, draft = FoodDraft(name = "Кефир",
                barcode = "11111111", weighted = true, energy = "50")), {})
        }
        ui.onNodeWithText("КБЖУ на 100 г").assertExists()
        ui.onNodeWithText("За порцию").assertDoesNotExist()
        ui.onNodeWithText("На 100 г").assertDoesNotExist()
    }

    @Test fun recipeIngredientHasHeadingWithoutBasisChips() {
        ui.setScreenshotContent {
            FoodContent(FoodUiState(loaded = true, recipe = Recipe(name = "Суп"),
                draft = FoodDraft(name = "Морковь", weighted = true, energy = "35")), {})
        }
        ui.onNodeWithText("КБЖУ на 100 г").assertExists()
        ui.onNodeWithText("За порцию").assertDoesNotExist()
        ui.onNodeWithText("На 100 г").assertDoesNotExist()
        ui.onNodeWithText("Вес ингредиента, г").assertExists()
    }

    private fun checkTabs(fontScale: Float) {
        val screen = ui.setScreenshotContent {
            val density = Density(LocalDensity.current.density, fontScale)
            var state by remember {
                mutableStateOf(FoodUiState(loaded = true, addingMeal = Meal.LUNCH))
            }
            CompositionLocalProvider(LocalDensity provides density) {
                FoodContent(state, { event ->
                    if (event == FoodEvent.Venues) {
                        state = state.copy(venueTab = true, venues = listOf(Venue(1, "Тестовое кафе", null, 1)))
                    }
                })
            }
        }
        ui.onNodeWithText("Добавить · Обед").assertIsDisplayed()
        val labels = listOf("Избранное", "Из дневника", "Мои продукты", "Рецепты", "Заведения")
        ui.onNodeWithText("Из дневника").assertIsSelected()
        ui.onNodeWithText("Избранное").performClick()
        ui.onNodeWithText("Отметьте продукт звёздочкой, и он появится здесь").assertIsDisplayed()
        val lineCounts = labels.associateWith { label ->
            val layouts = mutableListOf<TextLayoutResult>()
            ui.onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            layouts.single().lineCount
        }
        assertEquals(labels.associateWith { 1 }, lineCounts)
        if (fontScale == 1f) screen.captureScreen("add-meal-tabs-dark.png").recycle()

        ui.onNodeWithText("Заведения").performScrollTo().assertIsDisplayed().performClick()
        ui.onNodeWithText("Заведения").assertIsSelected()
        ui.onNodeWithText("Тестовое кафе").assertIsDisplayed()
    }
}
