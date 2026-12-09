package app.calorietraining

import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Порции в «Порции» и в дневнике: события экрана без интерфейса. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PortionFlowTest {
    private val application get() = RuntimeEnvironment.getApplication()
    private val clock = Clock.fixed(Instant.parse("2026-12-09T06:30:00Z"), ZoneOffset.UTC)

    private val cookies = FoodDraft(name = "Печенье", weighted = true, energy = "450")
    private val sugar = FoodDraft(name = "Сахар", weighted = true, energy = "400")
    private val coffee = FoodDraft(name = "Кофе", weighted = true, energy = "40")

    private fun withModel(test: suspend TestScope.(FoodViewModel) -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val model = FoodViewModel(application, dispatcher, { null }, clock, { emptyList() })
        try {
            runCurrent()
            test(model)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    private fun FoodViewModel.state() = uiState.value
    private fun FoodViewModel.draft() = requireNotNull(state().draft)
    private fun entries(model: FoodViewModel) = FoodStore(application, clock = clock).use { it.entries(model.state().day) }

    private fun TestScope.open(model: FoodViewModel, food: FoodDraft) {
        model.onEvent(FoodEvent.RepeatFood(food))
        runCurrent()
    }

    private fun TestScope.change(model: FoodViewModel, edit: (FoodDraft) -> FoodDraft?) {
        model.onEvent(FoodEvent.Edit(requireNotNull(edit(model.draft()))))
    }

    private fun TestScope.save(model: FoodViewModel) {
        model.onEvent(FoodEvent.Save)
        runCurrent()
    }

    private fun TestScope.logNewPortion(model: FoodViewModel, food: FoodDraft, name: String, grams: String, qty: String) {
        open(model, food)
        change(model) { it.withNewPortion(name, grams)?.withQuantity(qty) }
        save(model)
    }

    @Test fun p2NewPortionWhileLoggingGoesToTheDiaryAndToTheProduct() = withModel { model ->
        logNewPortion(model, cookies, "Штука", "25", "2")
        val entry = entries(model).single()
        assertEquals("2 шт (50 г)", entry.portionText())
        assertEquals("50", entry.grams)
        FoodStore(application, clock = clock).use { store ->
            assertEquals(listOf("Штука"), store.myProducts().single { it.name == "Печенье" }.portions.map { it.name })
        }
        open(model, cookies)
        assertEquals(listOf("шт", "ч. л.", "ст. л.", "стак."), model.draft().units.map { it.label })
    }

    @Test fun p5GramsOnlyStayInGrams() = withModel { model ->
        open(model, coffee)
        assertNull(model.draft().portionLabel)
        change(model) { it.copy(grams = "150") }
        save(model)
        val entry = entries(model).single()
        assertEquals("150", entry.grams)
        assertNull(entry.portionText())
    }

    @Test fun p6TheLastUsedUnitIsChosenByDefault() = withModel { model ->
        logNewPortion(model, coffee, "Кружка", "400", "1")
        open(model, coffee)
        val draft = model.draft()
        assertEquals("Кружка", draft.portionLabel)
        assertEquals("1", draft.portionQty)
        assertEquals("400", draft.grams)
        assertNotNull(draft.portionUnit)
        change(model) { it.withUnit(null).copy(grams = "150") }
        save(model)
        open(model, coffee)
        assertNull(model.draft().portionLabel)
    }

    @Test fun p7EditingAnEntryShowsItsPortionAndChangesIt() = withModel { model ->
        logNewPortion(model, cookies, "Штука", "25", "2")
        model.onEvent(FoodEvent.Edit(entries(model).single().edit()))
        val draft = model.draft()
        assertEquals("шт", draft.portionLabel)
        assertEquals("2", draft.portionQty)
        assertEquals("Штука", requireNotNull(draft.portionUnit).name)
        change(model) { it.withQuantity("3") }
        save(model)
        val entry = entries(model).single()
        assertEquals("3 шт (75 г)", entry.portionText())
        assertEquals(0, java.math.BigDecimal("337.5").compareTo(entry.calories))
    }

    @Test fun p8RepeatKeepsPortionAndQuantity() = withModel { model ->
        logNewPortion(model, cookies, "Штука", "25", "2")
        val food = FoodStore(application, clock = clock).use { it.foodSuggestions(model.state().day).single() }
        open(model, food)
        val draft = model.draft()
        assertEquals("шт", draft.portionLabel)
        assertEquals("2", draft.portionQty)
        assertEquals("50", draft.grams)
        assertNotNull(draft.portionUnit)
        save(model)
        assertEquals(listOf("2 шт (50 г)", "2 шт (50 г)"), entries(model).map { it.portionText() })
    }

    @Test fun p10BasketKeepsPortionsOfBothPositions() = withModel { model ->
        model.onEvent(FoodEvent.AddInMeal(Meal.BREAKFAST))
        runCurrent()
        open(model, cookies)
        change(model) { it.withNewPortion("Штука", "25")?.withQuantity("2") }
        save(model)
        open(model, sugar)
        change(model) { it.withUnit(it.units.single { unit -> unit.label == "ст. л." }).withQuantity("1,5") }
        save(model)
        assertEquals(listOf("шт", "ст. л."), model.state().basket.map { it.portionLabel })
        model.onEvent(FoodEvent.SaveBasket)
        runCurrent()
        assertEquals(listOf("2 шт (50 г)", "1,5 ст. л. (22,5 г)"), entries(model).map { it.portionText() })
    }

    @Test fun newProductMatchingAnExistingCardKeepsItsPortions() = withModel { model ->
        FoodStore(application, clock = clock).use {
            it.saveMyProduct(MyProduct(name = "Кофе", energy = "40", portions = listOf(PortionUnit("Кружка", java.math.BigDecimal(400)))))
        }
        model.onEvent(FoodEvent.AddInMeal(Meal.BREAKFAST))
        runCurrent()
        model.onEvent(FoodEvent.NewProduct)
        model.onEvent(FoodEvent.EditNewProduct(MyProduct(name = "Кофе", energy = "45")))
        model.onEvent(FoodEvent.SaveNewProduct)
        runCurrent()
        FoodStore(application, clock = clock).use { store ->
            val card = store.myProducts().single { it.name == "Кофе" }
            assertEquals("45", card.energy)
            assertEquals(listOf("Кружка"), card.portions.map { it.name })
        }
    }

    @Test fun editingTheCardCanStillDeleteAPortion() = withModel { model ->
        val card = FoodStore(application, clock = clock).use {
            it.saveMyProduct(MyProduct(name = "Кофе", energy = "40", portions = listOf(PortionUnit("Кружка", java.math.BigDecimal(400)))))
            it.myProducts().single()
        }
        model.onEvent(FoodEvent.SaveProduct(card.copy(portions = emptyList())))
        runCurrent()
        FoodStore(application, clock = clock).use { assertEquals(emptyList<PortionUnit>(), it.myProducts().single().portions) }
    }
}
