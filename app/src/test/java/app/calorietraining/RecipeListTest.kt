package app.calorietraining

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class RecipeListTest {
    @get:Rule val ui = createComposeRule()

    private val pilaf = Recipe(name = "Плов", cooked = "850", ingredients = listOf(
        FoodDraft(name = "Рис", weighted = true, grams = "200", energy = "130"),
        FoodDraft(name = "Курица", weighted = true, grams = "300", energy = "190"),
    ))
    private var state by mutableStateOf(FoodUiState(loaded = true, addingMeal = Meal.BREAKFAST))

    @Test fun recipeBookButtonFillsContentWidth() {
        show()
        val expected = contentWidth()
        openRecipeBook()
        assertEquals(expected, buttonWidth("Создать рецепт"), 1f)
    }

    @Test fun recipesTabButtonFillsContentWidth() {
        show()
        val expected = contentWidth()
        openRecipesTab()
        assertEquals(expected, buttonWidth("Создать рецепт"), 1f)
    }

    @Test fun showsRecipeCaloriesPerHundredGrams() {
        show()
        openRecipeBook()
        node("Выход 850 г · 98 ккал на 100 г").assertIsDisplayed()
    }

    @Test fun missingIngredientCaloriesShowOnlyYield() {
        val rice = pilaf.ingredients.first()
        val chicken = pilaf.ingredients.last().copy(energy = "")
        show(recipes = listOf(pilaf.copy(ingredients = listOf(rice, chicken))))
        openRecipesTab()
        node("Выход 850 г").assertIsDisplayed()
    }

    @Test fun missingYieldShowsItsOwnLabel() {
        show()
        openRecipeBook(listOf(pilaf.copy(cooked = "")))
        node("Выход не указан").assertIsDisplayed()
    }

    @Test fun roundsExactHalfUp() {
        val recipe = pilaf.copy(cooked = "200",
            ingredients = listOf(FoodDraft(name = "Курица", weighted = true, grams = "100", energy = "197")))
        show(recipes = listOf(recipe))
        openRecipesTab()
        node("Выход 200 г · 99 ккал на 100 г").assertIsDisplayed()
    }

    @Test fun createFromRecipeBookOpensEmptyEditor() {
        show()
        openRecipeBook()
        assertCreatesEmptyRecipe()
    }

    @Test fun createFromRecipesTabOpensEmptyEditor() {
        show()
        openRecipesTab()
        assertCreatesEmptyRecipe()
    }

    @Test fun dark393() = captureLists(ThemeMode.DARK, 393)
    @Test fun light393() = captureLists(ThemeMode.LIGHT, 393)

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h850dp")
    fun dark320() = captureLists(ThemeMode.DARK, 320)

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h850dp")
    fun light320() = captureLists(ThemeMode.LIGHT, 320)

    private fun show(mode: ThemeMode = ThemeMode.DARK, recipes: List<Recipe> = listOf(pilaf)) =
        ui.setScreenshotContent(mode) {
            FoodContent(state, { event ->
                when (event) {
                    FoodEvent.Recipes -> state = state.copy(recipes = recipes)
                    is FoodEvent.EditRecipe -> {
                        assertEquals(Recipe(), event.value)
                        state = state.copy(recipe = event.value)
                    }
                    else -> Unit
                }
            })
        }

    private fun openRecipeBook(recipes: List<Recipe> = listOf(pilaf)) {
        ui.runOnIdle { state = state.copy(addingMeal = null, recipes = recipes) }
        node("Мои рецепты").assertIsDisplayed()
    }

    private fun openRecipesTab() {
        node("Рецепты").performClick()
        node("Создать рецепт").assertIsDisplayed()
    }

    private fun assertCreatesEmptyRecipe() {
        node("Создать рецепт").performClick()
        node("Название блюда").assertIsDisplayed()
        node("Вес готового блюда без посуды, г").assertIsDisplayed()
        node("Сохранить рецепт").assertIsNotEnabled()
    }

    private fun captureLists(mode: ThemeMode, width: Int) {
        val recipes = listOf(pilaf.copy(name = "Домашний плов с курицей, рисом, морковью и ароматными специями"))
        val screen = show(mode, recipes)
        val suffix = "$width-${mode.name.lowercase()}.png"
        openRecipesTab()
        screen.captureScreen("recipe-list-tab-$suffix").recycle()
        openRecipeBook(recipes)
        screen.captureScreen("recipe-list-book-$suffix").recycle()
    }

    private fun node(label: String) = ui.onNodeWithText(label)
    /** Ширина экрана без полей по 20 dp: так же растянуты вкладки под полем поиска. */
    private fun contentWidth(): Float {
        val bounds = ui.onRoot().getUnclippedBoundsInRoot()
        return (bounds.right - bounds.left).value - 40f
    }

    private fun buttonWidth(label: String): Float {
        val bounds = node(label).getUnclippedBoundsInRoot()
        return (bounds.right - bounds.left).value
    }
}
