package app.calorietraining

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35], qualifiers="ru-rRU-w393dp-h850dp")
class RecipeFlowTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    private fun node(label: String) = compose.onNodeWithText(label)
    private fun waitFor(label: String) = compose.awaitUntil(10_000) {
        runCatching { node(label).fetchSemanticsNode() }.isSuccess
    }

    private fun openRecipes() {
        node("Питание").performClick()
        waitFor("Завтрак")
        compose.addInMeal(Meal.BREAKFAST)
        node("Рецепты").assertIsDisplayed().performClick()
        waitFor("Создать рецепт")
    }

    @Test fun directRecipeBookSupportsCreateEditAndBackToTheSameDay() {
        val today = LocalDate.now()
        node("Питание").performClick()
        compose.awaitUntil(10_000) { compose.onAllNodesWithTag("nutrition-card").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Предыдущий день").performClick()
        waitFor(today.minusDays(1).caption())
        node("Рецепты").assertIsDisplayed().performClick()
        waitFor("Мои рецепты")
        node("Создать рецепт").performClick()
        node("Название блюда").performTextInput("Овощной салат")
        node("Вес готового блюда без посуды, г").performTextInput("100")
        addIngredient("Морковь")
        node("Сохранить рецепт").performClick()
        waitFor("Мои рецепты")
        node("Овощной салат").assertIsDisplayed()
        compose.onNodeWithContentDescription("Изменить").performClick()
        node("Название блюда").assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitFor("Мои рецепты")
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitFor(today.minusDays(1).caption())
        node("Рецепты").assertIsDisplayed()
    }

    @Test fun existingDraftCanBeContinuedAfterReturningToList() {
        openRecipes()
        node("Создать рецепт").performClick()
        node("Название блюда").performTextInput("Картофель с курицей")
        compose.onNodeWithContentDescription("Назад").performClick()
        node("Создать рецепт").performClick()
        waitFor("Продолжить черновик")
        node("Продолжить черновик").performClick()
        waitFor("Картофель с курицей")
    }

    @Test fun databaseKeepsUnfinishedRecipeOnDisk() {
        openRecipes()
        node("Создать рецепт").performClick()
        node("Название блюда").performTextInput("Картофель с курицей")
        compose.awaitUntil(10_000) {
            FoodStore(RuntimeEnvironment.getApplication()).use { store ->
                store.readableDatabase.rawQuery("SELECT name FROM recipe_draft", null).use {
                    it.moveToFirst() && it.getString(0) == "Картофель с курицей"
                }
            }
        }
    }
    @Test fun startingOverClearsDraftAndSavingPublishesRecipe() {
        openRecipes()
        node("Создать рецепт").performClick()
        node("Название блюда").performTextInput("Черновик")
        compose.onNodeWithContentDescription("Назад").performClick()
        node("Создать рецепт").performClick()
        waitFor("Начать заново")
        node("Начать заново").performClick()
        waitFor("Название блюда")
        FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            org.junit.Assert.assertNull(store.recipeDraft())
        }
        node("Название блюда").performTextInput("Салат")
        node("Вес готового блюда без посуды, г").performTextInput("300")
        addIngredient("Морковь")
        node("Сохранить рецепт").performClick()
        waitFor("Создать рецепт")
        FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            org.junit.Assert.assertEquals("Салат", store.recipes().single().name)
            org.junit.Assert.assertNull(store.recipeDraft())
        }
    }

    @Test fun ingredientsArePersistedAndSavedAsUniqueProductsBeforeRecipe() {
        openRecipes()
        node("Создать рецепт").performClick()
        node("Название блюда").performTextInput("Картофель с курицей")
        val ingredients = listOf("Картофель", "Морковь", "Помидоры")
        ingredients.forEach(::addIngredient)

        val app = RuntimeEnvironment.getApplication()
        val models = ViewModelStore()
        try {
            val recreated = compose.runOnIdle {
                ViewModelProvider(models, ViewModelProvider.AndroidViewModelFactory(app))[FoodViewModel::class.java]
            }
            compose.awaitUntil(10_000) { recreated.uiState.value.loaded }
            compose.runOnIdle {
                recreated.onEvent(FoodEvent.EditRecipe(Recipe()))
                org.junit.Assert.assertEquals("Картофель с курицей", recreated.uiState.value.recipeDraftName)
                recreated.onEvent(FoodEvent.UseRecipeDraft(true))
            }
            org.junit.Assert.assertEquals(ingredients, recreated.uiState.value.recipe?.ingredients?.map { it.name })
        } finally {
            compose.runOnIdle { models.clear() }
        }

        addIngredient("морковь")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Добавить ингредиент"))
        node("Добавить ингредиент").performClick()
        node("Найти продукт").performClick()
        waitFor("Морковь")
        node("Морковь").performClick()
        node("Название").performTextReplacement("Морковь для салата")
        node("Вес ингредиента, г").performScrollTo().performTextInput("150")
        node("Сохранить").performClick()
        FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            val draft = requireNotNull(store.recipeDraft())
            org.junit.Assert.assertEquals("Картофель с курицей", draft.name)
            org.junit.Assert.assertEquals(ingredients + listOf("морковь", "Морковь для салата"),
                draft.ingredients.map { it.name })
            org.junit.Assert.assertEquals(setOf("Картофель", "Морковь", "Помидоры"),
                store.myProducts().map { it.name }.toSet())
            org.junit.Assert.assertTrue(store.recipes().isEmpty())
        }
    }

    @Test fun continuingAnEditedRecipeLeavesSavedRecipeUnchanged() {
        val app = RuntimeEnvironment.getApplication()
        FoodStore(app).use { store ->
            store.saveRecipe(Recipe(name = "Плов", cooked = "400",
                ingredients = listOf(FoodDraft(name = "Рис", weighted = true, grams = "100", energy = "350"))))
        }
        openRecipes()
        compose.onNodeWithContentDescription("Изменить").performClick()
        node("Вес готового блюда без посуды, г").performTextReplacement("500")
        compose.onNodeWithContentDescription("Назад").performClick()
        compose.onNodeWithContentDescription("Изменить").performClick()
        waitFor("Продолжить черновик")
        node("Продолжить черновик").performClick()
        waitFor("500")
        FoodStore(app).use { store ->
            org.junit.Assert.assertEquals("400", store.recipes().single().cooked)
        }
    }

    private fun addIngredient(name: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Добавить ингредиент"))
        node("Добавить ингредиент").performClick()
        node("Название").performScrollTo().performTextInput(name)
        node("Вес ингредиента, г").performScrollTo().performTextInput("100")
        node("Ккал на 100 г").performScrollTo().performTextInput("35")
        node("Белки, г").performScrollTo().performTextInput("1")
        node("Жиры, г").performScrollTo().performTextInput("0")
        node("Углеводы, г").performScrollTo().performTextInput("8")
        node("Сохранить").performClick()
    }

    @Test fun barcodeIngredientBecomesLoggedPortion() {
        node("Питание").performClick()
        FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            store.cacheProduct("12345678", Product("Рис", "350", Macros("7","0","80")))
        }
        waitFor("Завтрак")
        compose.addInMeal(Meal.BREAKFAST)
        node("Рецепты").assertIsDisplayed().performClick()
        waitFor("Создать рецепт")
        node("Создать рецепт").performClick()
        node("Название блюда").performTextInput("Рисовая каша")
        node("Вес готового блюда без посуды, г").performTextInput("300")
        node("Добавить ингредиент").performClick()
        compose.grantCameraPermission()
        node("Сканировать штрихкод").performClick()
        compose.deliverScan("12345678")
        waitFor("Рис")
        node("Вес ингредиента, г").performScrollTo().performTextInput("100")
        node("Сохранить").performClick()
        node("Сохранить рецепт").performClick()
        compose.awaitUntil(10_000) {
            compose.onAllNodesWithText("Сохранить рецепт").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithText("Рисовая каша").fetchSemanticsNodes().isNotEmpty()
        }
        node("Рисовая каша").performClick()
        waitFor("Порция")
        node("Вес порции, г").performScrollTo().performTextInput("150")
        node("Добавить").performClick()
        node("Сохранить").performClick()
        waitFor("175")
    }
}
