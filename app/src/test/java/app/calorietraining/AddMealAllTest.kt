package app.calorietraining

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun e3RecentOpensSamePortionFormAsDiaryForSelectedMeal() {
        openBreakfast { save(LocalDate.now().minusDays(1), food("Овсянка").copy(meal = Meal.DINNER)) }
        repeat(2) { attempt ->
            if (attempt == 1) tab("Из дневника").performClick()
            ui.onNodeWithText("Овсянка").performClick()
            awaitText("Порция")
            ui.onNodeWithText("Овсянка").assertIsDisplayed()
            ui.onNodeWithText("Завтрак").assertIsSelected()
            ui.headerBack()
            awaitText("Добавить · Завтрак")
        }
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
        search.performTextInput("чай")
        awaitText("Чай из каталога")
        heading("Недавние").assertDoesNotExist()
        tab("Всё").assertDoesNotExist()
        search.performTextClearance()
        tab("Всё").assertIsSelected()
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
        val state = FoodUiState(loaded = true, addingMeal = Meal.BREAKFAST, recent = names.map(::food),
            favorites = listOf(FavoriteFood(food("Банан"), true)))
        val screen = ui.setScreenshotContent(mode) { FoodContent(state, {}) }
        tab("Всё").assertIsSelected()
        val field = ui.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
        val first = tab("Всё").getUnclippedBoundsInRoot()
        assertEquals(12f, (first.top - field.bottom).value, 1f)
        assertFalse(tab("Заведения").isDisplayed())
        val name = "add-meal-all-$width-${mode.name.lowercase()}"
        screen.captureScreen("$name-start.png").recycle()
        tab("Заведения").performScrollTo().assertIsDisplayed()
        assertFalse(tab("Всё").isDisplayed())
        screen.captureScreen("$name-end.png").recycle()
    }

    private fun openBreakfast(seed: FoodStore.() -> Unit = {}): FoodViewModel {
        FoodStore(context).use(seed)
        val model = FoodViewModel(context, Dispatchers.IO, { null }) { term ->
            if (term == "чай") listOf(food("Чай из каталога")) else emptyList()
        }
        ui.setScreenshotContent { FoodContent(model.uiState.collectAsState().value, model::onEvent) }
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
