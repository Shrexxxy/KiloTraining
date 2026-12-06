package app.calorietraining

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h800dp-mdpi")
class AddFoodRowsTest {
    @get:Rule val ui = createComposeRule()
    @get:Rule val files = TemporaryFolder()

    @Test fun caloriesAreOnTheRightOfTheFirstTitleLine() {
        showProducts(FoodDraft(name = "Гречка ядрица", brand = "Домашняя", weighted = true, energy = "323,6"))
        ui.onNodeWithText("на 100 г", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Домашняя", useUnmergedTree = true).assertIsDisplayed()
        assertCaloriesBesideTitle("Гречка ядрица", "324 ккал")
    }

    @Test fun portionCaloriesHaveNoUnitSuffix() {
        showProducts(FoodDraft(name = "Омлет", weighted = false, energy = "250"))
        ui.onNodeWithText("250 ккал", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText("за порцию", substring = true).assertDoesNotExist()
    }

    @Test fun productTitlesStartAtTheSameXWithAndWithoutPhoto() {
        showProducts(FoodDraft(name = "Гречка", photoPath = photo()), FoodDraft(name = "Рис басмати"))
        awaitPhoto()
        assertEquals(bounds("Гречка").left, bounds("Рис басмати").left, 0.5f)
    }

    @Test fun productWithoutPhotoHasCategoryIconInThumbnailSlot() {
        showProducts(FoodDraft(name = "Рис басмати"))
        val icon = ui.onNodeWithTag("food-icon-grains", useUnmergedTree = true)
        icon.assertIsDisplayed()
        icon.assertWidthIsEqualTo(24.dp)
        val iconBounds = icon.fetchSemanticsNode().boundsInRoot
        assertTrue(iconBounds.right < bounds("Рис басмати").left)
    }

    @Test fun slowSearchShowsProgressInsideFieldUntilResponse() {
        val response = CompletableDeferred<List<FoodDraft>>()
        showSearch(response)
        enterQuery()
        ui.awaitUntil(5_000) {
            ui.onAllNodesWithContentDescription("Идёт поиск", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        progress.assert(hasAnyAncestor(hasTestTag("diary-field")))
        ui.onNodeWithTag("loading").assertDoesNotExist()
        val fieldBounds = field.fetchSemanticsNode().boundsInRoot
        val progressBounds = progress.fetchSemanticsNode().boundsInRoot
        assertTrue(progressBounds.left > fieldBounds.center.x && progressBounds.right <= fieldBounds.right)
        assertTrue(progressBounds.top >= fieldBounds.top && progressBounds.bottom <= fieldBounds.bottom)
        response.complete(listOf(FoodDraft(name = "Гречка")))
        ui.awaitUntil(5_000) { ui.onNodeWithText("Гречка").isDisplayed() }
        progress.assertDoesNotExist()
        assertEquals(fieldBounds, field.fetchSemanticsNode().boundsInRoot)
    }

    @Test fun quickSearchDoesNotFlashProgress() {
        ui.mainClock.autoAdvance = false
        val response = CompletableDeferred<List<FoodDraft>>()
        var requested = false
        showSearch(response, onSearch = { requested = true })
        enterQuery()
        ui.mainClock.advanceTimeBy(550)
        ui.awaitUntil(5_000) { requested }
        repeat(5) {
            ui.mainClock.advanceTimeByFrame()
            progress.assertDoesNotExist()
        }
        response.complete(listOf(FoodDraft(name = "Гречка")))
        repeat(22) {
            ui.mainClock.advanceTimeByFrame()
            progress.assertDoesNotExist()
        }
        ui.awaitUntil(5_000) { ui.onNodeWithText("Гречка").isDisplayed() }
    }

    @Test fun dark393() = capture(ThemeMode.DARK, 393)
    @Test fun light393() = capture(ThemeMode.LIGHT, 393)

    @Config(qualifiers = "ru-rRU-w320dp-h800dp-mdpi")
    @Test fun dark320() = capture(ThemeMode.DARK, 320)

    @Config(qualifiers = "ru-rRU-w320dp-h800dp-mdpi")
    @Test fun light320() = capture(ThemeMode.LIGHT, 320)

    @Test fun savedProductsSectionHasCaloriesAndIconSlot() {
        val screen = ui.setScreenshotContent(ThemeMode.DARK) {
            AddMealFood(Meal.LUNCH, FoodUiState(recent = listOf(FoodDraft(name = "Кофе латте", energy = "58")),
                myProducts = listOf(MyProduct(name = "Творог 5% зерновой", brand = "Простоквашино", energy = "121"),
                    MyProduct(name = "Лосось слабосолёный", energy = "202"))), {}, Modifier)
        }
        ui.awaitUntil(5_000) { ui.onNodeWithText("Творог 5% зерновой", useUnmergedTree = true).isDisplayed() }
        ui.onNodeWithTag("food-icon-dairy", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithTag("food-icon-fish", useUnmergedTree = true).assertIsDisplayed()
        assertCaloriesBesideTitle("Творог 5% зерновой", "121 ккал")
        assertEquals(bounds("Кофе латте").left, bounds("Лосось слабосолёный").left, 0.5f)
        screen.captureScreen("food-rows-products-dark-393.png").recycle()
    }

    @Test fun drawnCategoryIconsDark() = drawnIcons(ThemeMode.DARK)
    @Test fun drawnCategoryIconsLight() = drawnIcons(ThemeMode.LIGHT)

    private fun drawnIcons(mode: ThemeMode) {
        val screen = ui.setScreenshotContent(mode) {
            FoodLibrary(listOf("Сыр Российский", "Огурцы свежие", "Морковь", "Картофель", "Помидоры черри", "Куриное филе")
                .map { FoodDraft(name = it, energy = "100") }, {}, {}, search = {}, online = CatalogSearch.Idle)
        }
        for (tag in listOf("cheese", "cucumber", "carrot", "potato", "tomato", "chicken")) {
            ui.onNodeWithTag("food-icon-$tag", useUnmergedTree = true).assertIsDisplayed()
        }
        screen.captureScreen("food-rows-drawn-icons-${mode.name.lowercase()}.png").recycle()
    }

    private val field get() = ui.onNodeWithTag("diary-field", useUnmergedTree = true)
    private val progress get() = ui.onNodeWithContentDescription("Идёт поиск", useUnmergedTree = true)

    private fun enterQuery() = field.performTextInput("гречка")

    private fun showProducts(vararg foods: FoodDraft) = ui.setScreenshotContent {
        FoodLibrary(foods.toList(), {}, {}, search = {}, online = CatalogSearch.Idle)
    }

    private fun showSearch(response: CompletableDeferred<List<FoodDraft>>, onSearch: () -> Unit = {}) =
        ui.setScreenshotContent {
            var online by remember { mutableStateOf<CatalogSearch>(CatalogSearch.Idle) }
            val scope = rememberCoroutineScope()
            FoodLibrary(emptyList(), {}, {}, search = { term ->
                onSearch()
                online = CatalogSearch.Loading(term)
                scope.launch { online = CatalogSearch.Results(term, response.await()) }
            }, online = online, meal = Meal.LUNCH)
        }

    private fun capture(mode: ThemeMode, width: Int) {
        val longName = "Гречка ядрица с сушёными грибами и ароматными травами"
        val foods = listOf(FoodDraft(name = longName, brand = "Домашняя", energy = "324", photoPath = photo()),
            FoodDraft(name = "Рис басмати", energy = "355"), FoodDraft(name = "Помидоры черри", energy = "18"),
            FoodDraft(name = "Шоколад горький", energy = "549"), FoodDraft(name = "Куриное филе", energy = "165"))
        val response = CompletableDeferred<List<FoodDraft>>()
        val screen = ui.setScreenshotContent(mode) {
            var state by remember { mutableStateOf(FoodUiState(recent = foods)) }
            val scope = rememberCoroutineScope()
            AddMealFood(Meal.LUNCH, state, { event ->
                if (event is FoodEvent.FindFood) {
                    state = state.copy(online = CatalogSearch.Loading(event.term))
                    scope.launch { state = state.copy(online = CatalogSearch.Results(event.term, response.await())) }
                }
            }, Modifier)
        }
        val suffix = "${mode.name.lowercase()}-$width"
        awaitPhoto()
        assertCaloriesBesideTitle(longName, "324 ккал")
        screen.captureScreen("food-rows-all-$suffix.png").recycle()
        enterQuery()
        ui.awaitUntil(5_000) { progress.isDisplayed() }
        screen.captureScreen("food-rows-loading-$suffix.png").recycle()
        response.complete(foods)
        ui.awaitUntil(5_000) { ui.onNodeWithText(longName).isDisplayed() }
        awaitPhoto()
        assertCaloriesBesideTitle(longName, "324 ккал")
        screen.captureScreen("food-rows-results-$suffix.png").recycle()
    }

    private fun awaitPhoto() = ui.awaitUntil(5_000) {
        ui.onNodeWithContentDescription("Фото блюда", useUnmergedTree = true).isDisplayed()
    }

    private fun assertCaloriesBesideTitle(name: String, kcal: String) {
        val title = ui.onNodeWithText(name, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        title.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val titleBounds = title.fetchSemanticsNode().boundsInRoot
        val kcalBounds = bounds(kcal)
        val firstLineCenter = titleBounds.top + (layout.getLineTop(0) + layout.getLineBottom(0)) / 2
        assertTrue(layout.lineCount <= 2)
        assertTrue(kcalBounds.left >= titleBounds.right)
        assertEquals(firstLineCenter, kcalBounds.center.y, 4f)
    }

    private fun bounds(text: String): Rect =
        ui.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun photo(): String {
        val file = files.newFile("food.png")
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(160, 112, 62))
        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
        return file.path
    }
}

