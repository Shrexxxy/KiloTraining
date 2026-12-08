package app.calorietraining

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class AddMealAllTest {
    @get:Rule val ui = createComposeRule()
    private val context get() = RuntimeEnvironment.getApplication()
    private val names = listOf("Овсянка", "Яблоко", "Банан", "Кефир", "Рис", "Гречка", "Суп")

    @Test
    @Config(qualifiers = "ru-rRU-w393dp-h1250dp")
    fun e1OpensAllWithOrderedSectionsAndFavoriteIdentity() {
        openBreakfast {
            seedRecent()
            val favorite = FavoriteFood(food("Овсянка"), true)
            val olderFavorite = FavoriteFood(food("СУП"), true)
            toggleFavorite(favorite)
            toggleFavorite(olderFavorite)
        }
        tab("Всё").assertIsSelected()
        val expected = listOf("Недавние") + names.take(5) +
            listOf("Избранное", "Овсянка", "СУП", "Из дневника", "Гречка")
        val actual = ui.onAllNodes(hasAnyAncestor(hasScrollToIndexAction())).fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.top }
            .flatMap { it.config.getOrElse(SemanticsProperties.Text) { emptyList() } }
            .map { it.text }
            .filter { it in expected || it == "Суп" }
        assertEquals(expected, actual)
    }

    @Test fun e2HidesEmptySections() {
        openBreakfast { save(LocalDate.now().minusDays(1), food("Овсянка")) }
        heading("Недавние").assertIsDisplayed()
        heading("Избранное").assertDoesNotExist()
        heading("Из дневника").assertDoesNotExist()
    }

    @Test fun e2ShowsHintWhenAllSectionsAreEmpty() {
        openBreakfast()
        ui.onNodeWithText("Найдите продукт поиском", substring = true).assertIsDisplayed()
        for (label in listOf("Недавние", "Избранное", "Из дневника")) heading(label).assertDoesNotExist()
    }

    @Test fun recentAndFullDiaryOpenSamePortionFormForSelectedMeal() {
        val model = openBreakfast {
            seedLongDiary()
            save(LocalDate.now().minusDays(1), food("Овсянка").copy(meal = Meal.DINNER))
        }
        repeat(2) { attempt ->
            if (attempt == 1) openFullDiary()
            ui.mealList().performScrollToNode(hasText("Овсянка"))
            ui.onNodeWithText("Овсянка").performClick()
            awaitText("Порция")
            ui.onNodeWithText("Овсянка").assertIsDisplayed()
            assertEquals(Meal.BREAKFAST, model.uiState.value.draft?.meal)
            ui.headerBack()
            awaitText("Добавить · Завтрак")
        }
    }

    @Test fun fullDiaryShowsAllTwelveAndBothBackActionsRestoreScroll() {
        openBreakfast { seedLongDiary() }
        val showAll = ui.onNodeWithText("Показать все")
        ui.mealList().performScrollToNode(hasText("Показать все"))
        val before = showAll.getUnclippedBoundsInRoot().top
        showAll.performClick()
        heading("Из дневника").assertIsDisplayed()
        ui.onNodeWithText("Недавние и частые продукты из ваших записей").assertIsDisplayed()
        (1..12).forEach { index ->
            val name = "Продукт $index"
            ui.mealList().performScrollToNode(hasText(name))
            ui.onNodeWithText(name).assertIsDisplayed()
        }
        ui.headerBack()
        tab("Всё").assertIsSelected()
        assertEquals(before.value, showAll.getUnclippedBoundsInRoot().top.value, 1f)
        showAll.performClick()
        ui.runOnIdle { backDispatcher.onBackPressed() }
        tab("Всё").assertIsSelected()
        assertEquals(before.value, showAll.getUnclippedBoundsInRoot().top.value, 1f)
    }

    @Test fun diarySectionExplainsHistory() {
        openBreakfast { seedLongDiary() }
        val subtitle = "Недавние и частые продукты из ваших записей"
        ui.mealList().performScrollToNode(hasText(subtitle))
        ui.onNodeWithText(subtitle).assertIsDisplayed()
    }

    @Test fun swipingSelectsFavoritesLoadsRecipesAndLeavesThemOnReturn() {
        val model = openBreakfast {
            seedRecent()
            toggleFavorite(FavoriteFood(food("Капуста"), false))
            saveRecipe(Recipe(name = "Салат", cooked = "300",
                ingredients = listOf(food("Огурец").copy(weighted = true, grams = "300"))))
        }
        ui.mealList().performTouchInput { swipeLeft() }
        tab("Избранное").assertIsSelected()
        ui.onNodeWithText("Капуста").assertIsDisplayed()
        ui.mealList().performTouchInput { swipeLeft() }
        tab("Рецепты").assertIsSelected()
        awaitText("Салат")
        ui.mealList().performTouchInput { swipeRight() }
        tab("Избранное").assertIsSelected()
        ui.awaitUntil(5_000) { model.uiState.value.recipes == null }
        ui.mealList().performTouchInput { swipeRight() }
        tab("Всё").assertIsSelected()
    }

    @Test fun mostlyVerticalGestureScrollsWithoutChangingTab() {
        openBreakfast { seedLongDiary() }
        val first = ui.onNodeWithText("Продукт 1")
        val before = first.getUnclippedBoundsInRoot().top
        ui.mealList().performTouchInput {
            swipe(Offset(width * .6f, height * .8f), Offset(width * .54f, height * .25f))
        }
        tab("Всё").assertIsSelected()
        assertTrue(!first.isDisplayed() || first.getUnclippedBoundsInRoot().top < before)
    }

    @Test fun portionExplainsInvalidTimeAndAllowsValidOrBlankTime() {
        val initial = FoodUiState(loaded = true, portionDay = LocalDate.now(),
            draft = FoodDraft(name = "Овсянка", energy = "140", weighted = true, grams = "150"))
        val state = mutableStateOf(initial)
        ui.setScreenshotContent {
            FoodContent(state.value, { event ->
                if (event is FoodEvent.Edit) state.value = state.value.copy(draft = event.value)
            })
        }
        val time = ui.onNode(hasSetTextAction() and hasText("Время еды"))
        val hint = ui.onNodeWithText("Введите время в формате ЧЧ:ММ")
        val save = ui.onNodeWithText("Сохранить")
        time.performTextReplacement("99:99")
        hint.assertIsDisplayed()
        save.assertIsNotEnabled()
        time.performTextReplacement("08:15")
        hint.assertDoesNotExist()
        save.assertIsEnabled()
        time.performTextClearance()
        ui.onNodeWithText("Можно оставить пустым").assertIsDisplayed()
        save.assertIsEnabled()
    }

    @Test fun e4TogglesRecentFavoriteWithoutMovingCurrentRow() {
        val model = openBreakfast {
            seedRecent()
            repeat(8) { toggleFavorite(FavoriteFood(food("Продукт ${it + 1}"), false)) }
        }
        ui.mealList().performScrollToIndex(3)
        val row = ui.onAllNodesWithText("Банан")[0]
        val rowTop = row.fetchSemanticsNode().boundsInRoot.top
        star("Банан", "Добавить в избранное").performClick()
        tab("Всё").assertIsSelected()
        ui.awaitUntil(5_000) { model.uiState.value.favorites.any { it.food.name == "Банан" } }
        assertEquals(rowTop, row.fetchSemanticsNode().boundsInRoot.top, 1f)
        ui.mealList().performScrollToIndex(15)
        row.assertIsDisplayed()
        ui.mealList().performScrollToIndex(3)
        star("Банан", "Убрать из избранного", occurrence = 0).performClick()
        ui.awaitUntil(5_000) { model.uiState.value.favorites.none { it.food.name == "Банан" } }
        assertEquals(rowTop, row.fetchSemanticsNode().boundsInRoot.top, 1f)
        ui.mealList().performScrollToNode(hasText("Гречка"))
        row.assertDoesNotExist()
    }

    @Test fun e5SearchReplacesAllAndClearingRestoresIt() {
        openBreakfast { seedRecent() }
        val search = ui.onNode(hasSetTextAction() and hasText("Название продукта или блюда"))
        tab("Избранное").performClick()
        search.performTextInput("гре")
        awaitText("Грецкий орех")
        ui.mealList().performTouchInput { swipeLeft() }
        ui.onNodeWithText("Грецкий орех").assertIsDisplayed()
        heading("Недавние").assertDoesNotExist()
        tab("Всё").assertDoesNotExist()
        search.performTextClearance()
        tab("Избранное").assertIsSelected()
        tab("Всё").performClick().assertIsSelected()
        heading("Недавние").assertIsDisplayed()
    }

    @Test fun e6FavoritesTabOnlyShowsFavorites() {
        openBreakfast {
            seedRecent()
            toggleFavorite(FavoriteFood(food("Капуста"), false))
        }
        tab("Избранное").performClick().assertIsSelected()
        ui.onNodeWithText("Капуста").assertIsDisplayed()
        ui.onNodeWithText("Овсянка").assertDoesNotExist()
        heading("Недавние").assertDoesNotExist()
    }

    @Test fun e7Dark393() = captureTabs(ThemeMode.DARK, 393)
    @Test fun e7Light393() = captureTabs(ThemeMode.LIGHT, 393)

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h850dp")
    fun e7Dark320() = captureTabs(ThemeMode.DARK, 320)

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h850dp")
    fun e7Light320() = captureTabs(ThemeMode.LIGHT, 320)

    private fun captureTabs(mode: ThemeMode, width: Int) {
        val initial = FoodUiState(loaded = true, addingMeal = Meal.BREAKFAST,
            recent = names.map(::food) + (1..5).map { food("Продукт $it") },
            favorites = listOf(FavoriteFood(food("Банан"), true)))
        val screen = ui.setScreenshotContent(mode) {
            var state by remember { mutableStateOf(initial) }
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                FoodContent(state, { event ->
                    state = when (event) {
                        FoodEvent.Close -> state.copy(addingMeal = null, recipes = null)
                        FoodEvent.Recipes -> state.copy(recipes = listOf(Recipe(name = "Овсянка с ягодами", cooked = "350")))
                        FoodEvent.LeaveRecipes -> state.copy(recipes = null)
                        else -> state
                    }
                })
            }
        }
        val name = "add-meal-$width-${mode.name.lowercase()}"
        val labels = listOf("Всё", "Избранное", "Рецепты")
        val tabs = labels.map { tab(it).assertIsDisplayed().getUnclippedBoundsInRoot() }
        tabs.forEach { assertEquals((tabs.first().right - tabs.first().left).value, (it.right - it.left).value, 1f) }
        tabs.zipWithNext().forEach { (left, right) -> assertEquals(left.right.value, right.left.value, 1f) }
        tab("Всё").assertIsSelected()
        screen.captureScreen("$name-all.png").recycle()
        openFullDiary()
        screen.captureScreen("$name-diary.png").recycle()
        ui.headerBack()
        tab("Избранное").performClick().assertIsSelected()
        screen.captureScreen("$name-favorites.png").recycle()
        tab("Рецепты").performClick().assertIsSelected()
        ui.onNodeWithText("Овсянка с ягодами").assertIsDisplayed()
        screen.captureScreen("$name-recipes.png").recycle()
        ui.headerBack()
        val products = ui.onNode(hasText("Мои продукты") and hasClickAction()).assertIsDisplayed().getUnclippedBoundsInRoot()
        val recipes = ui.onNode(hasText("Рецепты") and hasClickAction()).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(products.right <= recipes.left)
        assertEquals((products.top + products.bottom).value, (recipes.top + recipes.bottom).value, 1f)
        screen.captureScreen("$name-nutrition.png").recycle()
    }

    private lateinit var backDispatcher: androidx.activity.OnBackPressedDispatcher

    private fun openFullDiary() {
        ui.mealList().performScrollToNode(hasText("Показать все"))
        ui.onNodeWithText("Показать все").performClick()
    }

    private fun FoodStore.seedLongDiary() {
        val day = LocalDate.now()
        (1..12).forEach { save(day.minusDays(it.toLong()), food("Продукт $it")) }
    }

    private fun openBreakfast(seed: FoodStore.() -> Unit = {}): FoodViewModel {
        FoodStore(context).use(seed)
        val model = FoodViewModel(context, Dispatchers.IO, { null }) { term ->
            when (term) {
                "чай" -> listOf(food("Чай из каталога"))
                "гре" -> listOf(food("Грецкий орех"))
                else -> emptyList()
            }
        }
        ui.setScreenshotContent {
            backDispatcher = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            FoodContent(model.uiState.collectAsState().value, model::onEvent)
        }
        ui.awaitUntil(10_000) { model.uiState.value.loaded }
        ui.addInMeal(Meal.BREAKFAST)
        ui.awaitUntil(10_000) { !model.uiState.value.busy }
        return model
    }

    private fun FoodStore.seedRecent() {
        val day = LocalDate.now()
        names.forEachIndexed { index, name -> save(day.minusDays(index + 1L), food(name)) }
        save(day.minusDays(10), food("Гречка"))
        save(day.minusDays(11), food("Овсянка"))
    }

    private fun food(name: String) = FoodDraft(name = name, energy = "120", meal = Meal.BREAKFAST)
    private fun tab(label: String) = ui.onNode(hasText(label) and isSelectable())
    private fun heading(label: String) = ui.onNode(hasText(label) and !hasClickAction())
    private fun awaitText(label: String) = ui.awaitUntil(10_000) {
        ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
    }
    private fun star(name: String, description: String, occurrence: Int = 0) = ui.onAllNodes(
        hasContentDescription(description) and hasAnyAncestor(hasAnyDescendant(hasText(name)) and hasClickAction()),
        useUnmergedTree = true
    )[occurrence]
}
