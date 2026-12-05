package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import java.time.LocalDate
import org.junit.Assert.*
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
class ScannedProductPageTest {
    @get:Rule val ui = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val code = "4607112814141"
    private val nameField = hasText("Название с упаковки") and hasSetTextAction()

    private fun scanned(draft: FoodDraft = FoodDraft(), outcome: ScanOutcome = ScanOutcome.MISSING) =
        FoodUiState(scanOutcome = outcome, draft = FoodDraft(weighted = true, barcode = code, meal = Meal.LUNCH,
            mealTime = "14:50").copy(name = draft.name, energy = draft.energy, macros = draft.macros))

    private val events = mutableListOf<FoodEvent>()
    private val state = mutableStateOf(FoodUiState())

    private fun show(initial: FoodUiState, theme: ThemeMode = ThemeMode.DARK, fontScale: Float = 1f,
        onEvent: (FoodEvent) -> Unit = {}): ScreenCapture {
        state.value = initial
        return ui.setScreenshotContent(theme) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                FoodContent(state.value, { event ->
                    events += event
                    if (event is FoodEvent.Edit) state.value = state.value.copy(draft = event.value)
                    onEvent(event)
                })
            }
        }
    }

    private fun tag(name: String) = ui.onNodeWithTag("field-$name")
    private fun type(name: String, value: String) = tag(name).performTextReplacement(value)

    @Test fun missingProductOpensPackagePage() {
        show(scanned())
        ui.onNodeWithText("Новый продукт").assertIsDisplayed()
        ui.onNodeWithText(code, substring = true).assertIsDisplayed()
        ui.onNodeWithText("нет в каталогах", substring = true).assertIsDisplayed()
        ui.onNode(nameField).assertIsDisplayed().assertIsFocused()
        for (row in listOf("Энергия", "Белки", "Жиры", "Углеводы")) ui.onNodeWithText(row).assertIsDisplayed()
        tag("grams").assertTextContains("100")
        ui.onNodeWithText("Обед", substring = true).assertIsDisplayed()
        ui.onNodeWithText("Сохранить").assertIsDisplayed().assertIsNotEnabled()
        ui.onNodeWithText("Заполните название и энергию").assertIsDisplayed()
        ui.onNodeWithText("Этого товара нет в Open Food Facts", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Если значение неизвестно", substring = true).assertDoesNotExist()
        ui.onAllNodes(hasScrollAction()).fetchSemanticsNodes().forEach {
            assertEquals(0f, it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue())
        }
    }

    @Test fun enteredValuesGiveTotalAndSaveToDay() {
        val store = FoodStore(app)
        show(scanned()) { if (it == FoodEvent.Save) store.save(LocalDate.now(), requireNotNull(state.value.draft)) }
        ui.onNode(nameField).performTextInput("Йогурт")
        type("kcal", "245")
        type("protein", "7")
        type("fat", "9,5")
        ui.onNodeWithTag("weight-chip-60").performClick().assertIsSelected()
        ui.onNodeWithText("147 ккал").assertIsDisplayed()
        ui.onNodeWithText("Б 4,2 · Ж 5,7 · У 0", substring = true).assertIsDisplayed()
        ui.onNodeWithText("Сохранить").assertIsEnabled().performClick()
        val entry = store.entries(LocalDate.now()).single()
        assertEquals("Йогурт", entry.name)
        assertEquals(0, java.math.BigDecimal("147").compareTo(entry.calories))
        assertEquals("60", entry.grams)
        assertEquals(Macros("7", "9,5", ""), entry.macros)
        assertEquals(ScanOutcome.PHONE, store.lookup(code) { error("Товар должен быть на телефоне") }.outcome)
        store.close()
    }

    @Test fun ownWeightClearsChipSelection() {
        show(scanned())
        ui.onNodeWithTag("weight-chip-100").assertIsSelected()
        type("grams", "75")
        ui.onNodeWithTag("weight-chip-100").assertIsNotSelected()
        ui.onNodeWithTag("weight-chip-150").performClick().assertIsSelected()
        tag("grams").assertTextContains("150")
    }

    @Test fun catalogProductWithoutEnergyKeepsKnownValues() {
        show(scanned(FoodDraft(name = "Йогурт", macros = Macros("5", "3", "10")), ScanOutcome.NO_ENERGY))
        ui.onNodeWithText("в каталоге без калорий", substring = true).assertIsDisplayed()
        ui.onNode(nameField).assertTextContains("Йогурт")
        tag("protein").assertTextContains("5")
        tag("fat").assertTextContains("3")
        tag("carbs").assertTextContains("10")
        ui.onNodeWithText("Сохранить").assertIsNotEnabled()
    }

    @Test fun unavailableCatalogCanBeRetried() {
        show(scanned(outcome = ScanOutcome.UNAVAILABLE))
        ui.onNodeWithText("каталог недоступен", substring = true).assertIsDisplayed()
        ui.onNodeWithText("Повторить поиск").performClick()
        assertTrue(FoodEvent.Barcode(code) in events)
    }

    @Test fun mealSheetChangesMeal() {
        val store = FoodStore(app)
        show(scanned()) { if (it == FoodEvent.Save) store.save(LocalDate.now(), requireNotNull(state.value.draft)) }
        ui.onNode(nameField).performTextInput("Йогурт")
        type("kcal", "245")
        ui.onNodeWithText("изменить").performClick()
        ui.onNodeWithText("Время еды").assertIsDisplayed()
        ui.onNodeWithText("Ужин").performClick()
        assertEquals(Meal.DINNER, state.value.draft?.meal)
        assertTrue(events.any { it is FoodEvent.Edit && it.value.meal == Meal.DINNER })
        ui.onNodeWithText("Готово").performClick()
        ui.onNodeWithText("Сохранить").performClick()
        assertEquals(Meal.DINNER, store.entries(LocalDate.now()).single().meal)
        store.close()
    }

    @Test fun recipeIngredientHasNoMealRow() {
        show(scanned().copy(recipe = Recipe(name = "Суп")))
        ui.onNodeWithText("Новый ингредиент").assertIsDisplayed()
        ui.onNodeWithText("Вес ингредиента").assertIsDisplayed()
        ui.onNodeWithText("изменить").assertDoesNotExist()
        ui.onNodeWithText("Обед", substring = true).assertDoesNotExist()
    }

    @Test fun nutritionFieldsAlignAtDefaultFontScale() = checkNutritionAlignment(1f)

    @Test fun nutritionFieldsAlignAtLargeFontScale() = checkNutritionAlignment(2f)

    private fun checkNutritionAlignment(fontScale: Float) {
        show(scanned().copy(recipe = Recipe(name = "Суп")), fontScale = fontScale)
        val fields = listOf("kcal", "protein", "fat", "carbs").map {
            tag(it).performScrollTo().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        val bounds = fields.first()
        fields.drop(1).forEach { other ->
            assertEquals(bounds.left, other.left, .5f)
            assertEquals(bounds.right, other.right, .5f)
        }
        ui.onNodeWithText("ккал", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun emptyNutritionFieldsHaveNoDashesAndAcceptValues() {
        show(scanned().copy(recipe = Recipe(name = "Суп")))
        ui.onAllNodesWithText("—", useUnmergedTree = true).assertCountEquals(0)
        type("kcal", "245")
        type("protein", "7")
        tag("kcal").assertTextContains("245")
        tag("protein").assertTextContains("7")
    }

    private fun shoot(theme: ThemeMode, scale: Float) {
        val filled = scanned(FoodDraft(name = "Йогурт «Савушкин» персик", energy = "245", macros = Macros("7", "9,5", "")))
        val suffix = "${theme.name.lowercase()}-${scale.toString().replace('.', '_')}"
        val screen = show(filled, theme, scale)
        ui.onNodeWithText("Сохранить").assertIsDisplayed()
        screen.captureScreen("scan-product-filled-$suffix.png").recycle()
        state.value = scanned()
        ui.waitForIdle()
        ui.onNodeWithText("Сохранить").assertIsDisplayed()
        screen.captureScreen("scan-product-empty-$suffix.png").recycle()
    }

    @Test fun screenshotDarkNormalFont() = shoot(ThemeMode.DARK, 1f)
    @Test fun screenshotLightNormalFont() = shoot(ThemeMode.LIGHT, 1f)
    @Test fun screenshotDarkLargeFont() = shoot(ThemeMode.DARK, 2f)
    @Test fun screenshotLightLargeFont() = shoot(ThemeMode.LIGHT, 2f)
}
