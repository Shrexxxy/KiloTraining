package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Порции на экранах: переключатель единиц, дробное количество, «Новая порция», карточка и дневник. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class PortionUiTest {
    @get:Rule val ui = createComposeRule()

    private val day = LocalDate.of(2026, 12, 9)
    private var state by mutableStateOf(FoodUiState())

    private val sugar = FoodDraft(name = "Сахар", weighted = true, energy = "400", mealTime = "12:00",
        portions = listOf(PortionUnit("Кружка", BigDecimal(300))))

    private fun show(initial: FoodUiState) {
        state = initial
        ui.setContent {
            CompositionLocalProvider(LocalDiaryNavigationClearance provides DiaryNavigationClearance) {
                FoodContent(state, { event ->
                    when (event) {
                        is FoodEvent.Edit -> state = state.copy(draft = event.value)
                        is FoodEvent.EditNewProduct -> state = state.copy(newProduct = event.value)
                        else -> Unit
                    }
                })
            }
        }
    }

    private fun showPortion(draft: FoodDraft = sugar) =
        show(FoodUiState(day = day, today = day, loaded = true, draft = draft, portionDay = day))

    private val quantity get() = ui.onNodeWithText("Количество")

    @Test fun unitSwitcherOffersGramsOwnAndCommonPortions() {
        showPortion()
        for (label in listOf("г", "Кружка", "ч. л.", "ст. л.", "стак.")) ui.onNodeWithText(label).assertIsDisplayed()
        ui.onNodeWithText("Вес порции, г").assertIsDisplayed()
        ui.onNodeWithText("Новая порция").assertIsDisplayed()
    }

    @Test fun p3FractionalQuantityWithStepButtonsShowsGramsAndNutrition() {
        showPortion()
        ui.onNodeWithText("ст. л.").performClick()
        quantity.assertTextContains("1")
        ui.onNodeWithText("1 ст. л. = 15 г").assertIsDisplayed()
        ui.onNodeWithContentDescription("Увеличить на 0,5").performClick()
        quantity.assertTextContains("1,5")
        ui.onNodeWithText("22,5 г").assertIsDisplayed()
        ui.onNodeWithText("90 ккал", substring = true).assertIsDisplayed()
        ui.onNodeWithContentDescription("Уменьшить на 0,5").performClick()
        ui.onNodeWithContentDescription("Уменьшить на 0,5").performClick()
        quantity.assertTextContains("0,5")
        ui.onNodeWithContentDescription("Уменьшить на 0,5").performClick()
        quantity.assertTextContains("0,5")
        ui.onNodeWithText("Сохранить").assertIsEnabled()
    }

    @Test fun glassWeightIsApproximate() {
        showPortion()
        ui.onNodeWithText("стак.").performClick()
        ui.onNodeWithText("1 стак. ≈ 250 г").assertIsDisplayed()
    }

    @Test fun d4ManualQuantityIsRoundedBlockedAndHinted() {
        showPortion()
        ui.onNodeWithText("ст. л.").performClick()
        quantity.performTextReplacement("1,555")
        assertEquals("1,56", state.draft?.portionQtyText)
        ui.onNodeWithText("23,4 г").assertIsDisplayed()
        ui.onNodeWithText("Сохранить").assertIsEnabled()
        for (bad in listOf("0", "", "-2")) {
            quantity.performTextReplacement(bad)
            ui.onNodeWithText("Введите количество порций").assertIsDisplayed()
            ui.onNodeWithText("Сохранить").assertIsNotEnabled()
        }
    }

    @Test fun backToGramsKeepsTheWeight() {
        showPortion()
        ui.onNodeWithText("ст. л.").performClick()
        ui.onNodeWithText("г").performClick()
        assertEquals(null, state.draft?.portionLabel)
        ui.onNodeWithText("Вес порции, г").assertIsDisplayed()
    }

    @Test fun p2NewPortionDialogAddsAndSelectsThePortion() {
        showPortion(sugar.copy(portions = emptyList()))
        ui.onNodeWithText("Новая порция").performClick()
        ui.onNodeWithText("Название порции").performTextInput("Штука")
        ui.onNodeWithText("Вес, г").performTextInput("25")
        ui.onNodeWithText("Добавить порцию").performClick()
        val draft = requireNotNull(state.draft)
        assertEquals(listOf("Штука"), draft.portions.map { it.name })
        assertEquals("шт", draft.portionLabel)
        assertEquals("1", draft.portionQty)
        assertEquals("25", draft.grams)
        ui.onNodeWithText("Штука").assertIsDisplayed()
        quantity.assertTextContains("1")
    }

    @Test fun newPortionNeedsNameAndWeight() {
        showPortion()
        ui.onNodeWithText("Новая порция").performClick()
        ui.onNodeWithText("Добавить порцию").assertIsNotEnabled()
        ui.onNodeWithText("Название порции").performTextInput("Штука")
        ui.onNodeWithText("Добавить порцию").assertIsNotEnabled()
        ui.onNodeWithText("Вес, г").performTextInput("0")
        ui.onNodeWithText("Добавить порцию").assertIsNotEnabled()
        ui.onNodeWithText("Вес, г").performTextReplacement("25")
        ui.onNodeWithText("Добавить порцию").assertIsEnabled()
    }

    @Test fun editEntryOffersTheSameUnitSwitcher() {
        val entry = sugar.copy(id = 7, grams = "50", portionLabel = "Кружка", portionQty = "0,5")
        show(FoodUiState(day = day, today = day, loaded = true, draft = entry))
        ui.onNodeWithText("Кружка").assertIsDisplayed()
        quantity.assertTextContains("0,5")
        ui.onNodeWithContentDescription("Увеличить на 0,5").performClick()
        assertEquals("1", state.draft?.portionQty)
        assertEquals("300", state.draft?.grams)
    }

    @Test fun diaryRowShowsPortionAndGrams() {
        show(FoodUiState(day = day, today = day, loaded = true, rows = listOf(
            FoodEntry(1, "Печенье", "450", "50", BigDecimal("225"), Meal.BREAKFAST, portionLabel = "шт", portionQty = "2"),
            FoodEntry(2, "Сахар", "400", "22.5", BigDecimal("90"), Meal.BREAKFAST, portionLabel = "ст. л.", portionQty = "1.5"),
            FoodEntry(3, "Кефир", "40", "150", BigDecimal("60"), Meal.BREAKFAST))))
        ui.onNodeWithText("2 шт (50 г)").assertIsDisplayed()
        ui.onNodeWithText("1,5 ст. л. (22,5 г)").assertIsDisplayed()
        ui.onNodeWithText("150 г").assertIsDisplayed()
    }

    @Test fun p1CardEditorListsAddsRenamesAndDeletesPortions() {
        val saved = mutableListOf<MyProduct>()
        val card = MyProduct(id = 1, name = "Кофе с молоком", energy = "50",
            portions = listOf(PortionUnit("Кружка", BigDecimal(400))))
        ui.setContent { MyProductsScreen(listOf(card), { saved += it }, {}, {}) }
        ui.onNodeWithText("Кофе с молоком").performClick()
        ui.onNodeWithText("Кружка").assertIsDisplayed()
        ui.onAllNodesWithText("Название порции")[0].performTextReplacement("Большая кружка")
        ui.onNodeWithText("Добавить порцию").performClick()
        ui.onAllNodesWithText("Название порции")[1].performTextInput("Ложка")
        ui.onAllNodesWithText("Вес, г")[1].performTextInput("12,5")
        ui.onNodeWithText("Сохранить").performClick()
        assertEquals(listOf("Большая кружка" to "400", "Ложка" to "12.5"),
            saved.single().portions.map { it.name to it.grams.toPlainString() })
    }

    @Test fun cardEditorDeletesAPortion() {
        val saved = mutableListOf<MyProduct>()
        val card = MyProduct(id = 1, name = "Кофе", energy = "50", portions = listOf(
            PortionUnit("Кружка", BigDecimal(400)), PortionUnit("Ложка", BigDecimal(10))))
        ui.setContent { MyProductsScreen(listOf(card), { saved += it }, {}, {}) }
        ui.onNodeWithText("Кофе").performClick()
        ui.onNodeWithContentDescription("Удалить порцию Кружка").performClick()
        ui.onNodeWithText("Сохранить").performClick()
        assertEquals(listOf("Ложка"), saved.single().portions.map { it.name })
    }

    @Test fun newProductFormHasThePortionList() {
        show(FoodUiState(day = day, today = day, loaded = true, addingMeal = Meal.BREAKFAST,
            newProduct = MyProduct(name = "Печенье", energy = "450")))
        ui.onNodeWithText("Добавить порцию").performScrollTo().performClick()
        ui.onNodeWithText("Название порции").performTextInput("Штука")
        ui.onNodeWithText("Вес, г").performTextInput("25")
        val portions = requireNotNull(state.newProduct).portions
        assertTrue(portions.single().name == "Штука" && portions.single().grams.compareTo(BigDecimal(25)) == 0)
    }

    private fun openCardWithAddedRow(): MutableList<MyProduct> {
        val saved = mutableListOf<MyProduct>()
        ui.setContent { MyProductsScreen(listOf(MyProduct(id = 1, name = "Кофе", energy = "50")), { saved += it }, {}, {}) }
        ui.onNodeWithText("Кофе").performClick()
        ui.onNodeWithText("Добавить порцию").performClick()
        return saved
    }

    @Test fun rowWithNameButNoWeightBlocksSavingAndShowsHint() {
        val saved = openCardWithAddedRow()
        ui.onNodeWithText("Название порции").performTextInput("Кружка")
        ui.onNodeWithText("Укажите вес порции").assertIsDisplayed()
        ui.onNodeWithText("Сохранить").assertIsNotEnabled()
        ui.onNodeWithText("Вес, г").performTextInput("400")
        ui.onNodeWithText("Сохранить").assertIsEnabled().performClick()
        assertEquals(listOf("Кружка"), saved.single().portions.map { it.name })
    }

    @Test fun rowWithWeightButNoNameBlocksSavingAndEmptyRowDoesNot() {
        val saved = openCardWithAddedRow()
        ui.onNodeWithText("Сохранить").assertIsEnabled()
        ui.onNodeWithText("Вес, г").performTextInput("400")
        ui.onNodeWithText("Укажите название порции").assertIsDisplayed()
        ui.onNodeWithText("Сохранить").assertIsNotEnabled()
        ui.onNodeWithText("Вес, г").performTextReplacement("")
        ui.onNodeWithText("Сохранить").assertIsEnabled().performClick()
        assertTrue(saved.single().portions.isEmpty())
    }

    @Test fun twoOwnPortionsWithTheSameShortLabelAreBlocked() {
        openCardWithAddedRow()
        ui.onNodeWithText("Название порции").performTextInput("Штука")
        ui.onNodeWithText("Вес, г").performTextInput("25")
        ui.onNodeWithText("Добавить порцию").performClick()
        ui.onAllNodesWithText("Название порции")[1].performTextInput("шт")
        ui.onAllNodesWithText("Вес, г")[1].performTextInput("10")
        ui.onNodeWithText("Такая порция уже есть").assertIsDisplayed()
        ui.onNodeWithText("Сохранить").assertIsNotEnabled()
        ui.onAllNodesWithText("Название порции")[1].performTextReplacement("Пакет")
        ui.onNodeWithText("Сохранить").assertIsEnabled()
    }

    @Test fun editorRowsSurviveRecreation() {
        val tester = StateRestorationTester(ui)
        tester.setContent { PortionListEditor(emptyList(), {}, {}) }
        ui.onNodeWithText("Добавить порцию").performClick()
        ui.onNodeWithText("Название порции").performTextInput("Кружка")
        tester.emulateSavedInstanceStateRestore()
        ui.onNodeWithText("Кружка").assertIsDisplayed()
        ui.onNodeWithText("Укажите вес порции").assertIsDisplayed()
    }

    @Test fun newPortionFormRefusesTheLabelOfExistingPortion() {
        showPortion(sugar.copy(portions = listOf(PortionUnit("Штука", BigDecimal(25)))))
        ui.onNodeWithText("Новая порция").performClick()
        ui.onNodeWithText("Название порции").performTextInput("шт")
        ui.onNodeWithText("Вес, г").performTextInput("10")
        ui.onNodeWithText("Такая порция уже есть").assertIsDisplayed()
        ui.onNodeWithText("Добавить порцию").assertIsNotEnabled()
        assertEquals(null, sugar.copy(portions = listOf(PortionUnit("Штука", BigDecimal(25)))).withNewPortion("шт", "10"))
    }
}
