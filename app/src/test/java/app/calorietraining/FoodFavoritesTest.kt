package app.calorietraining

import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.Dispatchers
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.StringWriter
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class FoodFavoritesTest {
    @get:Rule val ui = createComposeRule()
    private val context get() = RuntimeEnvironment.getApplication()
    private val compote = MyProduct(name = "Компот сливовый", barcode = "11111111", energy = "59",
        macros = Macros("0,3"), source = "openfoodfacts").toDraft()

    @Test fun remoteFavoriteReopensOfflineSortsFirstAndCanBeRemoved() {
        val offline = AtomicBoolean(false)
        val model = FoodViewModel(context, Dispatchers.IO, { null }) { term ->
            if (offline.get() || term != "компот") emptyList()
            else listOf(compote.copy(name = "Компот грушевый", barcode = "22222222"), compote)
        }
        ui.setScreenshotContent { FoodContent(model.uiState.collectAsState().value, model::onEvent) }

        ui.awaitUntil(5_000) { model.uiState.value.loaded }
        openLunch()
        search()
        ui.awaitUntil(5_000) { ui.onAllNodesWithText(compote.name).fetchSemanticsNodes().isNotEmpty() }
        star(compote.name, "Добавить в избранное").performClick()
        ui.awaitUntil(5_000) { model.uiState.value.favorites.size == 1 }
        star(compote.name, "Убрать из избранного").assertIsDisplayed()
        assertTrue(ui.onNodeWithText(compote.name).fetchSemanticsNode().boundsInRoot.top <
            ui.onNodeWithText("Компот грушевый").fetchSemanticsNode().boundsInRoot.top)
        ui.headerBack()

        offline.set(true)
        openLunch()
        ui.onNodeWithText("Всё").assertIsSelected()
        ui.onNodeWithText("59 ккал").assertIsDisplayed()
        ui.onNodeWithText(compote.name).performClick()
        ui.onNodeWithText("Порция").assertIsDisplayed()
        ui.onNode(hasText("На 100 г", substring = true) and hasText("59 ккал", substring = true)).assertIsDisplayed()
        ui.onNode(hasText("0,3", substring = true) and !hasSetTextAction()).assertIsDisplayed()
        ui.onNodeWithText("Вес порции, г").assertIsDisplayed()
        ui.headerBack()
        star(compote.name, "Убрать из избранного").performClick()
        ui.awaitUntil(5_000) { model.uiState.value.favorites.isEmpty() }
        ui.onNodeWithText(compote.name).assertDoesNotExist()
        ui.headerBack()

        openLunch()
        ui.onNodeWithText("Всё").assertIsSelected()
    }

    @Test fun barcodeUnifiesSourcesAndBackupReplacesFavorites() {
        FoodStore(context, "favorite-source").use { source ->
            source.toggleFavorite(FavoriteFood(compote, repeat = false))
            assertEquals(compote, source.favoriteFoods().single().food)
            val sameBarcode = FavoriteFood(compote.copy(name = "Компот из базы"), repeat = true)
            source.toggleFavorite(sameBarcode)
            assertTrue(source.favoriteFoods().isEmpty())
            source.toggleFavorite(FavoriteFood(compote, repeat = false))
            val backup = StringWriter().also(source::exportDiary).toString()
            val old = JSONObject(backup).apply {
                put("format", "calorietraining/20")
                remove("food_favorite")
                withoutStreak()
            }
            FoodStore(context, "favorite-restored").use { restored ->
                FoodStore(context, "favorite-staged").use { stage ->
                    stage.readBackup(backup.reader())
                    restored.replaceFrom(stage)
                }
                assertEquals(source.favoriteFoods(), restored.favoriteFoods())
                FoodStore(context, "favorite-legacy").use { stage ->
                    stage.readBackup(old.toString().reader())
                    restored.replaceFrom(stage)
                }
                assertTrue(restored.favoriteFoods().isEmpty())
            }
        }
    }

    @Test fun serverFavoriteWithShortBarcodeSurvivesBackupByName() {
        val product = ServerProduct("Компот из базы", 59.0, barcode = "123")
        val model = FoodViewModel(context, Dispatchers.IO, {
            object : FakeProductServer() {
                override suspend fun search(query: String, limit: Int) = listOf(product)
            }
        }) { emptyList() }
        ui.setScreenshotContent { FoodContent(model.uiState.collectAsState().value, model::onEvent) }
        ui.awaitUntil(5_000) { model.uiState.value.loaded }
        openLunch()
        search()
        ui.awaitUntil(5_000) { ui.onAllNodesWithText(product.name).fetchSemanticsNodes().isNotEmpty() }
        star(product.name, "Добавить в избранное").performClick()
        ui.awaitUntil(5_000) { model.uiState.value.favorites.size == 1 }

        val restored = restoreFavorite()
        assertEquals(product.name, restored.food.name)
        assertNull(restored.food.barcode)
        assertFalse(restored.repeat)
        star(product.name, "Убрать из избранного").performClick()
        ui.awaitUntil(5_000) { model.uiState.value.favorites.isEmpty() }
    }

    @Test fun localFavoriteWithoutEnergySurvivesBackup() {
        val product = MyProduct(name = "Домашний компот", energy = "", macros = Macros("0,3"))
        FoodStore(context).use { it.saveMyProduct(product) }
        val model = FoodViewModel(context, Dispatchers.IO, { null }) { emptyList() }
        ui.setScreenshotContent { FoodContent(model.uiState.collectAsState().value, model::onEvent) }
        ui.awaitUntil(5_000) { model.uiState.value.loaded }
        openLunch()
        ui.mealList().performScrollToNode(hasText(product.name))
        star(product.name, "Добавить в избранное").performClick()
        ui.awaitUntil(5_000) { model.uiState.value.favorites.size == 1 }

        val restored = restoreFavorite()
        assertEquals(product.name, restored.food.name)
        assertEquals("", restored.food.energy)
        assertEquals(product.macros, restored.food.macros)
        assertTrue(restored.repeat)
    }

    private fun restoreFavorite(): FavoriteFood {
        val backup = FoodStore(context).use { source -> StringWriter().also(source::exportDiary).toString() }
        return FoodStore(context, "favorite-review-staged").use { staged ->
            staged.readBackup(backup.reader())
            FoodStore(context, "favorite-review-restored").use { restored ->
                restored.replaceFrom(staged)
                restored.favoriteFoods().single()
            }
        }
    }

    private fun openLunch() = ui.addInMeal(Meal.LUNCH)

    private fun search() = ui.onNodeWithText("Продукт или блюдо").performTextInput("компот")

    private fun star(name: String, description: String) = ui.onNode(
        hasContentDescription(description) and hasAnyAncestor(hasAnyDescendant(hasText(name)) and hasClickAction()),
        useUnmergedTree = true
    )
}
