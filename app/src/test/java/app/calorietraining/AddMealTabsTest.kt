package app.calorietraining

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class AddMealTabsTest {
    @get:Rule val ui = createComposeRule()

    @Test fun productsManagementOpensFromNutritionHeader() {
        val app = RuntimeEnvironment.getApplication()
        FoodStore(app).use { it.saveMyProduct(MyProduct(name = "Домашний хлеб", energy = "210")) }
        val model = FoodViewModel(app, Dispatchers.IO, { null }) { emptyList() }
        ui.setScreenshotContent { FoodContent(model.uiState.collectAsState().value, model::onEvent) }
        ui.awaitUntil(10_000) { model.uiState.value.loaded }
        val recipes = ui.onNode(hasText("Рецепты") and hasClickAction()).assertIsDisplayed()
        val products = ui.onNode(hasText("Мои продукты") and hasClickAction()).assertIsDisplayed()
        val recipeBounds = recipes.getUnclippedBoundsInRoot()
        val productBounds = products.getUnclippedBoundsInRoot()
        assertEquals((recipeBounds.top + recipeBounds.bottom).value,
            (productBounds.top + productBounds.bottom).value, 1f)
        products.performClick()
        ui.awaitUntil(10_000) { model.uiState.value.managingProducts && !model.uiState.value.busy }
        ui.onNodeWithText("Домашний хлеб").assertIsDisplayed()
        ui.onNodeWithText("Ваши сохранённые карточки продуктов. Здесь их можно изменить или удалить").assertIsDisplayed()
    }

    @Test fun tabsAtDefaultFontScale() = checkTabs(1f)
    @Test fun tabsAtLargeFontScale() = checkTabs(1.3f)

    @Test fun searchResultsFromBothRemoteSourcesOpenPortion() {
        val server = FoodDraft(name = "Чай из базы", energy = "20")
        val catalog = FoodDraft(name = "Чай из каталога", energy = "10")
        val initial = FoodUiState(loaded = true, addingMeal = Meal.LUNCH,
            online = CatalogSearch.Results("чай", listOf(catalog), serverFoods = listOf(server)))
        ui.setScreenshotContent {
            var state by remember { mutableStateOf(initial) }
            FoodContent(state, { event ->
                when (event) {
                    is FoodEvent.RepeatFood -> state = initial.copy(draft = event.food, portionDay = state.day)
                    FoodEvent.Close -> state = initial
                    else -> Unit
                }
            })
        }
        for (result in listOf(server, catalog)) {
            ui.onNodeWithText("Название продукта или блюда").performTextInput("чай")
            ui.onNodeWithText(result.name).performClick()
            ui.onNodeWithText("Порция").assertIsDisplayed()
            ui.onNodeWithText(result.name).assertIsDisplayed()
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
                    state = when (event) {
                        FoodEvent.Venues -> state.copy(venueTab = true, venues = listOf(Venue(1, "Тестовое кафе", null, 1)))
                        FoodEvent.LeaveVenues -> state.copy(venueTab = false)
                        else -> state
                    }
                })
            }
        }
        ui.onNodeWithText("Добавить · Обед").assertIsDisplayed()
        val labels = listOf("Всё", "Избранное", "Рецепты")
        ui.onAllNodes(isSelectable()).assertCountEquals(3)
        labels.forEach { ui.onNode(hasText(it) and isSelectable()).assertIsDisplayed() }
        ui.onNodeWithText("Всё").assertIsSelected()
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

        ui.onNodeWithContentDescription("Из заведения").assertIsDisplayed().performClick()
        ui.onNodeWithText("Заведения").assertIsDisplayed()
        ui.onNodeWithText("Тестовое кафе").assertIsDisplayed()
        ui.headerBack()
        ui.onNodeWithText("Добавить · Обед").assertIsDisplayed()
        ui.onNodeWithText("Избранное").assertIsSelected()
    }
}
