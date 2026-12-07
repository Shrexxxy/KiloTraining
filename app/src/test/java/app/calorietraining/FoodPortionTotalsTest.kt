package app.calorietraining

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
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
class FoodPortionTotalsTest {
    @get:Rule val ui = createComposeRule()

    private val context get() = RuntimeEnvironment.getApplication()
    private val food = FoodDraft(name = "Овсянка", weighted = true, energy = "140",
        grams = "100", macros = Macros("4", "2", "20"))
    private val weight get() = ui.onNode(hasSetTextAction() and hasText("Вес порции, г"))

    @Test fun showsNutritionForEnteredWeight() {
        openPortion(food.copy(energy = "200"))
        weight.performTextReplacement("150")
        expectTotal("300 ккал · Б 6 · Ж 3 · У 30")
    }

    @Test fun asksForCaloriesWhenWeightIsPresent() {
        val draft = showIncompletePortion(food.copy(energy = ""))
        weight.performTextReplacement("150")
        expectTotal("Укажите калорийность на 100 г")
        ui.onNodeWithText("Введите вес порции").assertDoesNotExist()

        ui.runOnIdle { draft.value = draft.value.copy(energy = "1,2,3") }
        expectTotal("Укажите калорийность на 100 г")
    }

    @Test fun flagsInvalidMacrosWhenWeightAndCaloriesArePresent() {
        showIncompletePortion(food.copy(macros = Macros(protein = "1,2,3")))
        weight.performTextReplacement("150")
        expectTotal("Проверьте белки, жиры и углеводы")
        ui.onNodeWithText("Введите вес порции").assertDoesNotExist()
    }

    @Test fun asksForNameWhenOtherPortionFieldsAreValid() {
        showIncompletePortion(food.copy(name = ""))
        weight.performTextReplacement("150")
        expectTotal("Введите название")
    }

    @Test fun recalculatesImmediatelyWhenWeightChanges() {
        openPortion()
        weight.performTextReplacement("150")
        weight.performTextReplacement("75")
        expectTotal("105 ккал · Б 3 · Ж 1,5 · У 15")
        ui.onNodeWithText("210 ккал · Б 6 · Ж 3 · У 30").assertDoesNotExist()
        ui.onNode(hasSetTextAction() and hasText("Время еды")).performTextReplacement("99:99")
        expectTotal("105 ккал · Б 3 · Ж 1,5 · У 15")
        ui.onNodeWithText("Сохранить").assertIsNotEnabled()
    }

    @Test fun savesNutritionForTheSameWeight() {
        val model = openPortion()
        weight.performTextReplacement("150")
        val saved = savePortion(model)
        assertEquals("210", saved.calories.display())
        assertEquals(Macros("6", "3", "30"), saved.edit().portionMacros)
    }

    @Test fun asksForWeightWhenEmptyOrInvalid() {
        openPortion()
        weight.performTextReplacement("150")
        weight.performTextClearance()
        for (invalid in listOf("", "0", "1,2,3")) {
            if (invalid.isNotEmpty()) weight.performTextReplacement(invalid)
            ui.onNodeWithText("В порции").assertIsDisplayed()
            ui.onNodeWithText("Введите вес порции").performScrollTo().assertIsDisplayed()
            ui.onAllNodesWithText("ккал", substring = true).assertCountEquals(1)
            ui.onNodeWithText("Сохранить").assertIsNotEnabled()
        }
    }

    @Test fun showsRoundedTotalsAndKeepsPreciseNutrientsInStorage() {
        val macros = Macros("4,123456", "", "")
        val model = openPortion(food.copy(energy = "333,33", macros = macros))
        weight.performTextReplacement("37")
        expectTotal("123,33 ккал · Б 1,53 · Ж 0 · У 0")
        val saved = savePortion(model)
        assertEquals("123,33", saved.calories.display())
        assertEquals("333,33", saved.energy)
        assertEquals("37", saved.grams)
        assertEquals(macros, saved.macros)
        assertEquals("1,53", saved.edit().portionMacros.protein)
    }

    @Test fun omitsTotalsForFoodSoldByPortion() {
        openPortion(food.copy(weighted = false, grams = ""))
        ui.onNodeWithText("За порцию · 140 ккал · Б 4 г · Ж 2 г · У 20 г").assertIsDisplayed()
        weight.assertDoesNotExist()
        ui.onNodeWithText("В порции").assertDoesNotExist()
    }

    private fun openPortion(draft: FoodDraft = food): FoodViewModel {
        val model = FoodViewModel(context, Dispatchers.IO, { null }) { emptyList() }
        ui.setScreenshotContent {
            FoodContent(model.uiState.collectAsState().value, model::onEvent)
        }
        ui.awaitUntil(10_000) { model.uiState.value.loaded && !model.uiState.value.busy }
        ui.runOnIdle { model.onEvent(FoodEvent.RepeatFood(draft)) }
        ui.onNodeWithText("Порция").assertIsDisplayed()
        return model
    }

    private fun expectTotal(value: String) {
        ui.onNodeWithText("В порции").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText(value).performScrollTo().assertIsDisplayed()
    }

    private fun showIncompletePortion(food: FoodDraft): MutableState<FoodDraft> {
        val draft = mutableStateOf(food.copy(grams = ""))
        val day = LocalDate.now()
        ui.setScreenshotContent {
            FoodContent(FoodUiState(day = day, loaded = true, draft = draft.value, portionDay = day), { event ->
                if (event is FoodEvent.Edit) draft.value = event.value
            })
        }
        ui.onNodeWithText("Порция").assertIsDisplayed()
        return draft
    }

    private fun savePortion(model: FoodViewModel): FoodEntry {
        val day = requireNotNull(model.uiState.value.portionDay)
        ui.onNodeWithText("Сохранить").performClick()
        ui.awaitUntil(10_000) { model.uiState.value.draft == null && !model.uiState.value.busy }
        return FoodStore(context).use { it.entries(day).single() }
    }
}
