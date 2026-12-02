package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class ScanCameraTest {
    @get:Rule val ui = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private var launches = 0
    private var deliver: ((String?) -> Unit)? = null
    private val title = "Добавить · Обед"

    private fun showAddFood(): FoodViewModel {
        val model = FoodViewModel(app)
        ui.setContent {
            CompositionLocalProvider(LocalScanLauncher provides { onResult ->
                deliver = onResult
                ({ launches++ })
            }) {
                val state by model.uiState.collectAsState()
                FoodContent(state, model::onEvent)
            }
        }
        ui.awaitUntil(10_000) { model.uiState.value.loaded }
        model.onEvent(FoodEvent.AddInMeal(Meal.LUNCH))
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
        return model
    }

    private fun scan() {
        ui.onNodeWithContentDescription("Сканировать штрихкод").performClick()
        ui.awaitUntil(10_000) { launches == 1 }
        ui.waitForIdle()
    }

    @Test fun barcodeButtonOpensCameraAtOnce() {
        showAddFood()
        scan()
        assertEquals(1, launches)
        ui.onNodeWithText("Цифры штрихкода").assertDoesNotExist()
        ui.onNodeWithText("Открыть камеру").assertDoesNotExist()
        ui.onNodeWithText("Штрихкод продукта").assertDoesNotExist()
    }

    @Test fun closedCameraReturnsToAddFoodSilently() {
        val model = showAddFood()
        scan()
        ui.runOnIdle { requireNotNull(deliver)(null) }
        ui.awaitUntil(10_000) { !model.uiState.value.scanning }
        ui.onNodeWithText(title).assertIsDisplayed()
        ui.onNodeWithText("Нужен штрихкод с упаковки").assertDoesNotExist()
        assertEquals(1, launches)
        assertEquals(null, model.uiState.value.error)
        FoodStore(app).use { assertEquals(emptyList<FoodEntry>(), it.entries(java.time.LocalDate.now())) }
    }

    @Test fun notProductCodeReturnsWithMessage() {
        val model = showAddFood()
        scan()
        ui.runOnIdle { requireNotNull(deliver)("123") }
        ui.awaitUntil(10_000) { !model.uiState.value.scanning }
        ui.onNodeWithText(title).assertIsDisplayed()
        ui.onNodeWithText("Нужен штрихкод с упаковки").assertIsDisplayed()
        assertEquals(1, launches)
    }

    @Test fun recipeIngredientScanOpensCameraAtOnce() {
        val state = mutableStateOf(FoodUiState(recipe = Recipe(name = "Суп"), draft = FoodDraft(weighted = true)))
        ui.setContent {
            CompositionLocalProvider(LocalScanLauncher provides { onResult ->
                deliver = onResult
                ({ launches++ })
            }) {
                FoodContent(state.value, { if (it == FoodEvent.Scan) state.value = state.value.copy(scanning = true) })
            }
        }
        ui.onNodeWithText("Сканировать штрихкод").performClick()
        ui.awaitUntil(10_000) { launches == 1 }
        assertNotNull(deliver)
        ui.onNodeWithText("Цифры штрихкода").assertDoesNotExist()
    }
}
