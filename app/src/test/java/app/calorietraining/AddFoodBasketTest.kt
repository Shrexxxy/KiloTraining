package app.calorietraining

import androidx.lifecycle.viewModelScope
import java.math.BigDecimal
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Продукт отдельно от записи и весь приём за раз: логика состояния без экрана. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AddFoodBasketTest {
    private val application get() = RuntimeEnvironment.getApplication()
    private val clock = FlakyClock(Instant.parse("2026-12-09T06:30:00Z"))
    private val code = "4607001771159"

    private val coffee = FoodDraft(name = "Кофе", weighted = true, energy = "40", macros = Macros("1", "2", "3"))
    private val cheese = FoodDraft(name = "Сыр", weighted = true, energy = "360", macros = Macros("25", "30", "0"))

    private fun withModel(fetch: (String) -> Product? = { null }, test: suspend TestScope.(FoodViewModel) -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val model = FoodViewModel(application, dispatcher, { null }, clock, { emptyList() })
        model.fetchProduct = { fetch(it) }
        try {
            runCurrent()
            model.onEvent(FoodEvent.AddInMeal(Meal.BREAKFAST))
            runCurrent()
            test(model)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    private fun FoodViewModel.state() = uiState.value

    private fun TestScope.addPortion(model: FoodViewModel, food: FoodDraft, grams: String) {
        model.onEvent(FoodEvent.RepeatFood(food))
        runCurrent()
        model.onEvent(FoodEvent.Edit(requireNotNull(model.state().draft).copy(grams = grams)))
        model.onEvent(FoodEvent.Save)
        runCurrent()
    }

    private fun entries(model: FoodViewModel) = FoodStore(application, clock = clock).use { it.entries(model.state().day) }

    private fun TestScope.newProduct(model: FoodViewModel, product: MyProduct) {
        model.onEvent(FoodEvent.NewProduct)
        model.onEvent(FoodEvent.EditNewProduct(product))
        model.onEvent(FoodEvent.SaveNewProduct)
        runCurrent()
    }

    @Test fun h1PortionReturnsToAddListAndCollectsBasket() = withModel { model ->
        addPortion(model, coffee, "250")
        assertEquals(1, model.state().basket.size)
        assertNull(model.state().draft)
        assertNull(model.state().portionDay)
        assertEquals(Meal.BREAKFAST, model.state().addingMeal)
        addPortion(model, cheese, "30")
        val state = model.state()
        assertEquals(listOf("Кофе", "Сыр"), state.basket.map { it.name })
        assertEquals(listOf("250", "30"), state.basket.map { it.grams })
        assertEquals(0, BigDecimal("208").compareTo(state.basketCalories))
        assertEquals(Meal.BREAKFAST, state.addingMeal)
        assertTrue("В дневнике до сохранения пусто", entries(model).isEmpty())
    }

    @Test fun h1SameProductTwiceIsTwoPositions() = withModel { model ->
        addPortion(model, coffee, "200")
        addPortion(model, coffee, "100")
        assertEquals(listOf("200", "100"), model.state().basket.map { it.grams })
    }

    @Test fun h1VenueDishGoesToBasketAndLeavesVenueScreen() = withModel { model ->
        model.onEvent(FoodEvent.Venues)
        assertTrue(model.state().venueTab)
        addPortion(model, FoodDraft(name = "Шаурма", energy = "500", venueName = "Кафе"), "")
        assertEquals(listOf("Шаурма"), model.state().basket.map { it.name })
        assertEquals("Кафе", model.state().basket.single().venueName)
        assertTrue(!model.state().venueTab)
        assertNull(model.state().openVenue)
        assertEquals(Meal.BREAKFAST, model.state().addingMeal)
    }

    @Test fun h1BasketTimeDefaultsToNowOfToday() = withModel { model ->
        addPortion(model, coffee, "100")
        assertEquals("06:30", model.state().basketTime)
    }

    @Test fun h2SaveWritesAllPositionsWithOneTimeAndReturnsToNutrition() = withModel { model ->
        addPortion(model, coffee, "250")
        addPortion(model, cheese, "30")
        model.onEvent(FoodEvent.BasketTime("08:15"))
        model.onEvent(FoodEvent.SaveBasket)
        runCurrent()
        val state = model.state()
        assertNull(state.addingMeal)
        assertTrue(state.basket.isEmpty())
        assertNull(state.error)
        val rows = entries(model)
        assertEquals(2, rows.size)
        assertEquals(setOf("Кофе", "Сыр"), rows.map { it.name }.toSet())
        assertEquals(setOf(Meal.BREAKFAST), rows.map { it.meal }.toSet())
        assertEquals(listOf("08:15", "08:15"), rows.map { it.mealTime })
        assertEquals(setOf("250", "30"), rows.map { it.grams }.toSet())
        assertEquals(0, BigDecimal("208").compareTo(rows.sumOf { it.calories }))
    }

    @Test fun h2InvalidTimeDoesNotSave() = withModel { model ->
        addPortion(model, coffee, "250")
        model.onEvent(FoodEvent.BasketTime("99:99"))
        model.onEvent(FoodEvent.SaveBasket)
        runCurrent()
        assertEquals(1, model.state().basket.size)
        assertTrue(entries(model).isEmpty())
    }

    @Test fun h3EditWeightAndRemovePosition() = withModel { model ->
        addPortion(model, coffee, "250")
        addPortion(model, cheese, "30")
        model.onEvent(FoodEvent.BasketEdit(1))
        assertEquals("Сыр", model.state().draft?.name)
        assertNotNull(model.state().portionDay)
        model.onEvent(FoodEvent.Edit(requireNotNull(model.state().draft).copy(grams = "50")))
        model.onEvent(FoodEvent.Save)
        runCurrent()
        assertEquals(listOf("250", "50"), model.state().basket.map { it.grams })
        assertEquals(2, model.state().basket.size)
        model.onEvent(FoodEvent.BasketRemove(0))
        assertEquals(listOf("Сыр"), model.state().basket.map { it.name })
        assertEquals(0, BigDecimal("180").compareTo(model.state().basketCalories))
        model.onEvent(FoodEvent.SaveBasket)
        runCurrent()
        val rows = entries(model)
        assertEquals(listOf("Сыр"), rows.map { it.name })
        assertEquals("50", rows.single().grams)
    }

    @Test fun h3BackFromEditKeepsPosition() = withModel { model ->
        addPortion(model, coffee, "250")
        model.onEvent(FoodEvent.BasketEdit(0))
        model.onEvent(FoodEvent.Edit(requireNotNull(model.state().draft).copy(grams = "999")))
        model.onEvent(FoodEvent.Close)
        assertEquals(listOf("250"), model.state().basket.map { it.grams })
        assertEquals(Meal.BREAKFAST, model.state().addingMeal)
        assertNull(model.state().basketEdit)
    }

    @Test fun h4DiscardLeavesWithoutRecords() = withModel { model ->
        addPortion(model, coffee, "250")
        model.onEvent(FoodEvent.DiscardBasket)
        runCurrent()
        assertNull(model.state().addingMeal)
        assertTrue(model.state().basket.isEmpty())
        assertTrue(entries(model).isEmpty())
    }

    @Test fun h4SaveFromDialogWritesRecord() = withModel { model ->
        addPortion(model, coffee, "250")
        model.onEvent(FoodEvent.SaveBasket)
        runCurrent()
        assertEquals(listOf("Кофе"), entries(model).map { it.name })
    }

    @Test fun h5BasketSurvivesScannerAndNewProductForm() = withModel { model ->
        addPortion(model, coffee, "250")
        addPortion(model, cheese, "30")
        model.onEvent(FoodEvent.Scan)
        assertTrue(model.state().scanning)
        model.onEvent(FoodEvent.Close)
        assertEquals(Meal.BREAKFAST, model.state().addingMeal)
        assertEquals(2, model.state().basket.size)
        model.onEvent(FoodEvent.NewProduct)
        model.onEvent(FoodEvent.CloseNewProduct)
        assertNull(model.state().newProduct)
        assertEquals(Meal.BREAKFAST, model.state().addingMeal)
        assertEquals(2, model.state().basket.size)
        model.onEvent(FoodEvent.Venues)
        model.onEvent(FoodEvent.LeaveVenues)
        assertEquals(2, model.state().basket.size)
    }

    @Test fun h5ReopeningAddStartsWithEmptyBasket() = withModel { model ->
        addPortion(model, coffee, "250")
        model.onEvent(FoodEvent.DiscardBasket)
        runCurrent()
        model.onEvent(FoodEvent.AddInMeal(Meal.LUNCH))
        runCurrent()
        assertTrue(model.state().basket.isEmpty())
    }

    @Test fun h6FailureOnSecondPositionWritesNothingAndKeepsBasket() = withModel { model ->
        addPortion(model, coffee, "250")
        addPortion(model, FoodDraft(name = "Сбой", weighted = true, energy = "100"), "100")
        FoodStore(application, clock = clock).use {
            it.writableDatabase.execSQL(
                "CREATE TRIGGER test_fail BEFORE INSERT ON food WHEN NEW.name = 'Сбой' BEGIN SELECT RAISE(ABORT, 'test'); END")
        }
        model.onEvent(FoodEvent.SaveBasket)
        runCurrent()
        val state = model.state()
        assertEquals(Meal.BREAKFAST, state.addingMeal)
        assertEquals(listOf("Кофе", "Сбой"), state.basket.map { it.name })
        assertNotNull(state.error)
        assertTrue("Первая позиция не должна остаться в дневнике", entries(model).isEmpty())
    }

    @Test fun p1ProductCardKeepsManufacturerAndOpensPortionWithoutRecord() = withModel { model ->
        newProduct(model, MyProduct(name = "Творог 5%", brand = "Простоквашино", weighted = true, energy = "121",
            macros = Macros("16", "5", "3")))
        val state = model.state()
        assertNull(state.newProduct)
        assertEquals("Творог 5%", state.draft?.name)
        assertEquals("Простоквашино", state.draft?.brand)
        assertNotNull(state.portionDay)
        assertTrue("Запись не создаётся", entries(model).isEmpty())
        val card = FoodStore(application, clock = clock).use { it.myProducts().single { it.name == "Творог 5%" } }
        assertEquals("Простоквашино", card.brand)
        assertEquals("121", card.energy)
        assertEquals(Macros("16", "5", "3"), card.macros)
    }

    @Test fun p1NewProductGoesToBasketThroughPortion() = withModel { model ->
        newProduct(model, MyProduct(name = "Творог 5%", brand = "Простоквашино", weighted = true, energy = "121"))
        model.onEvent(FoodEvent.Edit(requireNotNull(model.state().draft).copy(grams = "200")))
        model.onEvent(FoodEvent.Save)
        runCurrent()
        assertEquals(listOf("Творог 5%"), model.state().basket.map { it.name })
        assertEquals(Meal.BREAKFAST, model.state().addingMeal)
        assertTrue(entries(model).isEmpty())
    }

    @Test fun p3WithoutManufacturerKeepsEmptyBrand() = withModel { model ->
        newProduct(model, MyProduct(name = "Хлеб", weighted = true, energy = "250"))
        val card = FoodStore(application, clock = clock).use { it.myProducts().single { it.name == "Хлеб" } }
        assertEquals("", card.brand)
    }

    @Test fun r1IncompleteFormDoesNotSave() = withModel { model ->
        model.onEvent(FoodEvent.NewProduct)
        model.onEvent(FoodEvent.EditNewProduct(MyProduct(name = "Без калорий")))
        model.onEvent(FoodEvent.SaveNewProduct)
        runCurrent()
        assertNotNull(model.state().newProduct)
        assertTrue(FoodStore(application, clock = clock).use { it.myProducts() }.isEmpty())
    }

    @Test fun r2MissingBarcodeOpensCardFormWithCode() = withModel { model ->
        model.onEvent(FoodEvent.Scan)
        model.onEvent(FoodEvent.Barcode(code))
        runCurrent()
        val form = requireNotNull(model.state().newProduct)
        assertEquals(code, form.barcode)
        assertNull(model.state().draft)
        assertTrue(!model.state().scanning)
        model.onEvent(FoodEvent.EditNewProduct(form.copy(name = "Йогурт", energy = "90")))
        model.onEvent(FoodEvent.SaveNewProduct)
        runCurrent()
        assertEquals(code, model.state().draft?.barcode)
        assertNotNull(model.state().portionDay)
        assertTrue(entries(model).isEmpty())
        assertEquals(code, FoodStore(application, clock = clock).use { it.myProducts().single().barcode })
    }

    @Test fun r2FoundBarcodeGoesStraightToPortion() = withModel { model ->
        FoodStore(application, clock = clock).use { it.saveMyProduct(MyProduct(name = "Йогурт", barcode = code, energy = "120")) }
        model.onEvent(FoodEvent.Scan)
        model.onEvent(FoodEvent.Barcode(code))
        runCurrent()
        assertEquals("Йогурт", model.state().draft?.name)
        assertNotNull(model.state().portionDay)
        assertNull(model.state().newProduct)
    }

    @Test fun r3PerPortionCardCountsLikeBefore() = withModel { model ->
        newProduct(model, MyProduct(name = "Бутерброд", weighted = false, energy = "320"))
        val draft = requireNotNull(model.state().draft)
        assertTrue(!draft.weighted)
        assertEquals(0, BigDecimal("320").compareTo(draft.calories))
    }

    @Test fun cardWithoutCaloriesOpensCardFormAndKeepsBasket() = withModel { model ->
        addPortion(model, coffee, "250")
        addPortion(model, cheese, "30")
        FoodStore(application, clock = clock).use { it.saveMyProduct(MyProduct(name = "Пустой", weighted = true)) }
        val card = FoodStore(application, clock = clock).use { it.myProducts().single { c -> c.name == "Пустой" } }
        model.onEvent(FoodEvent.RepeatFood(card.toDraft()))
        runCurrent()
        val opened = model.state()
        assertEquals("Пустой", opened.newProduct?.name)
        assertNull("Старая форма записи не открывается", opened.draft)
        assertEquals(2, opened.basket.size)
        model.onEvent(FoodEvent.EditNewProduct(requireNotNull(opened.newProduct).copy(energy = "200")))
        model.onEvent(FoodEvent.SaveNewProduct)
        runCurrent()
        assertEquals("Пустой", model.state().draft?.name)
        model.onEvent(FoodEvent.Edit(requireNotNull(model.state().draft).copy(grams = "100")))
        model.onEvent(FoodEvent.Save)
        runCurrent()
        val state = model.state()
        assertEquals(listOf("Кофе", "Сыр", "Пустой"), state.basket.map { it.name })
        assertEquals(Meal.BREAKFAST, state.addingMeal)
        assertTrue("Дневник пуст до сохранения приёма", entries(model).isEmpty())
        val cards = FoodStore(application, clock = clock).use { it.myProducts() }.filter { it.name == "Пустой" }
        assertEquals("Карточка обновлена, а не задвоена", 1, cards.size)
        assertEquals("200", cards.single().energy)
    }

    @Test fun saveInAddModeWithoutPortionNeverWritesDiary() = withModel { model ->
        addPortion(model, coffee, "250")
        model.onEvent(FoodEvent.Edit(FoodDraft(name = "Прямая", energy = "100", mealTime = "06:30")))
        model.onEvent(FoodEvent.Save)
        runCurrent()
        assertTrue(entries(model).isEmpty())
        assertEquals(1, model.state().basket.size)
        assertEquals(Meal.BREAKFAST, model.state().addingMeal)
    }

    private fun TestScope.photoFor(model: FoodViewModel): String {
        val capture = java.io.File.createTempFile("shot-", ".jpg", application.cacheDir)
        val bitmap = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
        capture.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        model.onEvent(FoodEvent.VenuePhoto(android.net.Uri.fromFile(capture), capture))
        runCurrent()
        return requireNotNull(model.state().draft?.photoPath)
    }

    private fun TestScope.addPortionWithPhoto(model: FoodViewModel, food: FoodDraft, grams: String): String {
        model.onEvent(FoodEvent.RepeatFood(food))
        runCurrent()
        val path = photoFor(model)
        model.onEvent(FoodEvent.Edit(requireNotNull(model.state().draft).copy(grams = grams)))
        model.onEvent(FoodEvent.Save)
        runCurrent()
        return path
    }

    @Test fun photoOfPositionIsWrittenWithTheEntry() = withModel { model ->
        val path = addPortionWithPhoto(model, coffee, "250")
        assertEquals(path, model.state().basket.single().photoPath)
        assertTrue(java.io.File(path).exists())
        model.onEvent(FoodEvent.SaveBasket)
        runCurrent()
        assertEquals(path, entries(model).single().photoPath)
        assertTrue(java.io.File(path).exists())
    }

    @Test fun secondPhotoDoesNotRemoveFirstPositionPhoto() = withModel { model ->
        val first = addPortionWithPhoto(model, coffee, "250")
        val second = addPortionWithPhoto(model, cheese, "30")
        assertTrue(java.io.File(first).exists())
        model.onEvent(FoodEvent.SaveBasket)
        runCurrent()
        assertEquals(listOf(first, second), entries(model).map { it.photoPath }.sortedBy { listOf(first, second).indexOf(it) })
        assertTrue(java.io.File(first).exists() && java.io.File(second).exists())
    }

    @Test fun discardingBasketRemovesPhotoFiles() = withModel { model ->
        val first = addPortionWithPhoto(model, coffee, "250")
        val second = addPortionWithPhoto(model, cheese, "30")
        model.onEvent(FoodEvent.DiscardBasket)
        runCurrent()
        assertTrue(!java.io.File(first).exists())
        assertTrue(!java.io.File(second).exists())
    }

    @Test fun removingPositionRemovesItsPhoto() = withModel { model ->
        val first = addPortionWithPhoto(model, coffee, "250")
        val second = addPortionWithPhoto(model, cheese, "30")
        model.onEvent(FoodEvent.BasketRemove(0))
        runCurrent()
        assertTrue(!java.io.File(first).exists())
        assertTrue(java.io.File(second).exists())
        assertEquals(listOf("Сыр"), model.state().basket.map { it.name })
    }

    @Test fun replacingPhotoOfPositionRemovesOldFile() = withModel { model ->
        val old = addPortionWithPhoto(model, coffee, "250")
        model.onEvent(FoodEvent.BasketEdit(0))
        runCurrent()
        val replaced = photoFor(model)
        model.onEvent(FoodEvent.Save)
        runCurrent()
        assertEquals(replaced, model.state().basket.single().photoPath)
        assertTrue(!java.io.File(old).exists())
        assertTrue(java.io.File(replaced).exists())
    }

    @Test fun leavingPortionWithoutAddingRemovesNewPhoto() = withModel { model ->
        model.onEvent(FoodEvent.RepeatFood(coffee))
        runCurrent()
        val path = photoFor(model)
        model.onEvent(FoodEvent.Close)
        runCurrent()
        assertTrue(!java.io.File(path).exists())
        assertTrue(model.state().basket.isEmpty())
    }

    /** Запись дневника с фото, как у блюда из заведения, избранного или дневника: файл общий. */
    private fun savedDishWithPhoto(model: FoodViewModel): Pair<FoodDraft, java.io.File> {
        val file = java.io.File.createTempFile("venue-", ".jpg", java.io.File(application.filesDir, "photos").apply { mkdirs() })
        val bitmap = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        val dish = FoodDraft(name = "Шаурма", energy = "500", venueName = "Кафе", photoPath = file.absolutePath,
            meal = Meal.LUNCH, mealTime = "13:00")
        FoodStore(application, clock = clock).use { it.save(model.state().day, dish) }
        return dish to file
    }

    private fun TestScope.assertSavedDishIntact(model: FoodViewModel, file: java.io.File) {
        assertTrue("Файл сохранённой записи цел", file.exists())
        val saved = FoodStore(application, clock = clock).use { it.entries(model.state().day) }
        assertEquals(listOf(file.absolutePath), saved.map { it.photoPath })
    }

    @Test fun removingPositionKeepsPhotoOfSavedDish() = withModel { model ->
        val (dish, file) = savedDishWithPhoto(model)
        addPortion(model, dish.copy(id = null), "")
        assertEquals(file.absolutePath, model.state().basket.single().photoPath)
        model.onEvent(FoodEvent.BasketRemove(0))
        runCurrent()
        assertSavedDishIntact(model, file)
    }

    @Test fun discardingBasketKeepsPhotoOfSavedDish() = withModel { model ->
        val (dish, file) = savedDishWithPhoto(model)
        addPortion(model, dish.copy(id = null), "")
        model.onEvent(FoodEvent.DiscardBasket)
        runCurrent()
        assertSavedDishIntact(model, file)
    }

    @Test fun leavingAddScreenKeepsPhotoOfSavedDish() = withModel { model ->
        val (dish, file) = savedDishWithPhoto(model)
        addPortion(model, dish.copy(id = null), "")
        model.onEvent(FoodEvent.Close)
        runCurrent()
        assertSavedDishIntact(model, file)
    }

    @Test fun replacingPhotoOfSavedDishKeepsOriginalFile() = withModel { model ->
        val (dish, file) = savedDishWithPhoto(model)
        addPortion(model, dish.copy(id = null), "")
        model.onEvent(FoodEvent.BasketEdit(0))
        runCurrent()
        val replaced = photoFor(model)
        model.onEvent(FoodEvent.Save)
        runCurrent()
        assertSavedDishIntact(model, file)
        assertTrue(java.io.File(replaced).exists())
    }

    @Test fun renamingCardKeepsItsId() = withModel { model ->
        FoodStore(application, clock = clock).use { it.saveMyProduct(MyProduct(name = "Пустой", weighted = true)) }
        val card = FoodStore(application, clock = clock).use { it.myProducts().single { c -> c.name == "Пустой" } }
        model.onEvent(FoodEvent.RepeatFood(card.toDraft()))
        runCurrent()
        model.onEvent(FoodEvent.EditNewProduct(requireNotNull(model.state().newProduct).copy(name = "Новое имя", energy = "120")))
        model.onEvent(FoodEvent.SaveNewProduct)
        runCurrent()
        val cards = FoodStore(application, clock = clock).use { it.myProducts() }
        assertEquals(listOf("Новое имя"), cards.map { it.name })
        assertEquals(card.id, cards.single().id)
    }

    @Test fun unexpectedFailureDuringSaveDoesNotLeaveScreenBusy() = withModel { model ->
        addPortion(model, coffee, "250")
        clock.fail = true
        model.onEvent(FoodEvent.SaveBasket)
        runCurrent()
        clock.fail = false
        val state = model.state()
        assertTrue("Экран не должен зависнуть в busy", !state.busy)
        assertNotNull(state.error)
        assertEquals(1, state.basket.size)
    }
}

/** Часы, которые по команде бросают не SQL-исключение. */
private class FlakyClock(private val now: Instant) : Clock() {
    var fail = false
    override fun getZone() = ZoneOffset.UTC
    override fun withZone(zone: java.time.ZoneId) = this
    override fun instant(): Instant {
        check(!fail) { "сбой часов" }
        return now
    }
}
