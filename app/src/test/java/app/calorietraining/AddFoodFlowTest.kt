package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Экран «Добавить»: «+» у поиска, карточка продукта отдельно от записи, весь приём за раз. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class AddFoodFlowTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    private val day = LocalDate.now()

    @Before fun openNutrition() {
        ui.onNode(hasText("Питание") and isSelectable()).performClick()
    }

    private fun text(label: String) = ui.onNodeWithText(label)
    private fun waitFor(label: String) = ui.awaitUntil(10_000) {
        ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
    }

    private fun seedProducts() {
        FoodStore(ui.activity.application).use {
            it.saveMyProduct(MyProduct(name = "Кофе", weighted = true, energy = "40", macros = Macros("1", "2", "3")))
            it.saveMyProduct(MyProduct(name = "Сыр", weighted = true, energy = "360", macros = Macros("25", "30", "0")))
        }
    }

    private fun addBreakfast() = ui.addInMeal(Meal.BREAKFAST)

    private fun entries() = FoodStore(ui.activity.application).use { it.entries(day) }

    private fun addPortion(name: String, grams: String) {
        text(name).performClick()
        text("Порция").assertIsDisplayed()
        text("Вес порции, г").performTextInput(grams)
        text("Добавить").performClick()
        waitFor("Добавить · Завтрак")
    }

    private fun bar(count: String) = ui.onNode(hasText(count, substring = true) and hasClickAction())

    private fun openPlus() {
        ui.onNodeWithContentDescription("Новый продукт").performClick()
    }

    @Test fun portionInBasketModeOffersDishPhoto() {
        seedProducts()
        addBreakfast()
        text("Кофе").performClick()
        text("Порция").assertIsDisplayed()
        text("Фото блюда").assertIsDisplayed().assertHasClickAction()
    }

    @Test fun s1HeaderHasVenueScannerAndPlusBesideSearchField() {
        addBreakfast()
        ui.onNodeWithContentDescription("Из заведения").assertIsDisplayed().assertHasClickAction()
        ui.onNodeWithContentDescription("Сканировать штрихкод").assertIsDisplayed().assertHasClickAction()
        ui.onAllNodesWithText("Новый продукт").assertCountEquals(0)
        ui.onAllNodesWithText("Из заведения").assertCountEquals(0)
        val plus = ui.onNodeWithContentDescription("Новый продукт").assertIsDisplayed().assertHasClickAction()
        val button = plus.getUnclippedBoundsInRoot()
        assertTrue("Зона нажатия «+» не меньше 48 dp", button.width.value >= 48f && button.height.value >= 48f)
        val field = ui.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
        assertTrue("«+» справа от поля", button.left.value >= field.right.value - 1f)
        // Рамка поля ниже его узла на отступ под плавающую подпись, поэтому сверяем по центру и высоте рамки.
        assertEquals("«+» по центру поля", field.top.value + field.height.value / 2, button.top.value + button.height.value / 2, 1f)
        assertTrue("«+» той же высоты, что рамка поля", button.height.value in (field.height.value - 12f)..field.height.value)
        assertEquals("«+» квадратная", button.width.value, button.height.value, 1f)
        val title = ui.onNodeWithText("Добавить · Завтрак").getUnclippedBoundsInRoot()
        assertTrue("Заголовок в одну строку: ${title.height}", title.height.value < 32f)
        val tabs = ui.onNodeWithText("Всё").getUnclippedBoundsInRoot()
        assertTrue("Вкладки сразу под полем", tabs.top.value - field.bottom.value in -1f..40f)
    }

    @Test fun s2PlusOpensProductFormWithoutMenu() {
        addBreakfast()
        openPlus()
        text("Новый продукт").assertIsDisplayed()
        text("Название").assertIsDisplayed()
        text("Производитель").assertIsDisplayed()
        ui.onAllNodesWithText("Из заведения").assertCountEquals(0)
    }

    @Test fun s3VenueIconOpensVenueList() {
        addBreakfast()
        ui.onNodeWithContentDescription("Из заведения").performClick()
        waitFor("Заведения")
        text("Заведения").assertIsDisplayed()
    }

    @Test fun r1ProductFormHasNoMealTimeVenueOrPhotoAndSavesNoRecord() {
        addBreakfast()
        openPlus()
        for (label in listOf("Время еды", "Заведение", "Завтрак", "Вес порции, г")) {
            ui.onAllNodesWithText(label).assertCountEquals(0)
        }
        ui.onAllNodesWithContentDescription("Фото блюда").assertCountEquals(0)
        text("Сохранить").assertIsNotEnabled()
        text("Название").performTextInput("Творог 5%")
        text("Производитель").performTextInput("Простоквашино")
        text("Ккал на 100 г").performTextInput("121")
        text("Сохранить").assertIsEnabled().performClick()
        waitFor("Порция")
        text("Творог 5%").assertIsDisplayed()
        assertTrue(entries().isEmpty())
        FoodStore(ui.activity.application).use {
            assertEquals("Простоквашино", it.myProducts().single().brand)
        }
    }

    @Test fun p1ManufacturerIsShownGreyUnderNameInAddList() {
        addBreakfast()
        openPlus()
        text("Название").performTextInput("Творог 5%")
        text("Производитель").performTextInput("Простоквашино")
        text("Ккал на 100 г").performTextInput("121")
        text("Сохранить").performClick()
        waitFor("Порция")
        text("Вес порции, г").performTextInput("200")
        text("Добавить").performClick()
        waitFor("Добавить · Завтрак")
        text("Простоквашино").assertIsDisplayed()
    }

    @Test fun r3PerPortionCardHasNoWeightField() {
        addBreakfast()
        openPlus()
        text("Название").performTextInput("Бутерброд")
        text("За порцию").performClick()
        text("Ккал на порцию").performTextInput("320")
        text("Сохранить").performClick()
        waitFor("Порция")
        text("Вес порции, г").assertDoesNotExist()
        text("Добавить").assertIsEnabled()
    }

    @Test fun n1PortionReturnsToAddListAndBarCountsPositions() {
        seedProducts()
        addBreakfast()
        addPortion("Кофе", "250")
        bar("1 продукт · 100 ккал").assertIsDisplayed()
        ui.onNodeWithContentDescription("Добавлено в приём").assertIsDisplayed()
        addPortion("Сыр", "30")
        bar("2 продукта · 208 ккал").assertIsDisplayed()
        text("Сохранить").assertIsEnabled()
        assertTrue(entries().isEmpty())
    }

    @Test fun n2SaveWritesAllWithOneTimeAndReturnsToNutrition() {
        seedProducts()
        addBreakfast()
        addPortion("Кофе", "250")
        addPortion("Сыр", "30")
        bar("2 продукта").performClick()
        ui.onNode(hasSetTextAction() and hasText("Время еды")).performTextReplacement("08:15")
        text("Сохранить").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Добавить · Завтрак").fetchSemanticsNodes().isEmpty() }
        ui.awaitUntil(10_000) { entries().size == 2 }
        val rows = entries()
        assertEquals(listOf("08:15", "08:15"), rows.map { it.mealTime })
        assertEquals(setOf("250", "30"), rows.map { it.grams }.toSet())
        assertEquals(setOf(Meal.BREAKFAST), rows.map { it.meal }.toSet())
        ui.onAllNodesWithText("Добавить · Завтрак").assertCountEquals(0)
    }

    @Test fun n3ExpandedBasketEditsWeightAndRemovesPosition() {
        seedProducts()
        addBreakfast()
        addPortion("Кофе", "250")
        addPortion("Сыр", "30")
        bar("2 продукта").performClick()
        ui.onNodeWithTag("basket-item-1").assertIsDisplayed().performClick()
        text("Порция").assertIsDisplayed()
        text("Вес порции, г").performTextReplacement("50")
        text("Готово").performClick()
        waitFor("Добавить · Завтрак")
        bar("2 продукта · 280 ккал").assertIsDisplayed()
        bar("2 продукта").performClick()
        ui.onNodeWithContentDescription("Убрать Кофе").performClick()
        bar("1 продукт · 180 ккал").assertIsDisplayed()
        text("Сохранить").performClick()
        ui.awaitUntil(10_000) { entries().size == 1 }
        assertEquals("Сыр", entries().single().name)
        assertEquals("50", entries().single().grams)
    }

    @Test fun n4BackWithBasketAsksAndCanCancelDiscardOrSave() {
        seedProducts()
        addBreakfast()
        addPortion("Кофе", "250")
        val inDialog = hasAnyAncestor(isDialog())
        ui.headerBack()
        text("Сохранить приём?").assertIsDisplayed()
        ui.onNode(hasText("Отмена") and inDialog).performClick()
        text("Добавить · Завтрак").assertIsDisplayed()
        ui.headerBack()
        ui.onNode(hasText("Не сохранять") and inDialog).performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Добавить · Завтрак").fetchSemanticsNodes().isEmpty() }
        assertTrue(entries().isEmpty())

        ui.addInMeal(Meal.LUNCH)
        addPortionIn("Обед", "Кофе", "100")
        ui.headerBack()
        ui.onNode(hasText("Сохранить") and inDialog).performClick()
        ui.awaitUntil(10_000) { entries().size == 1 }
        assertEquals(Meal.LUNCH, entries().single().meal)
    }

    private fun addPortionIn(meal: String, name: String, grams: String) {
        text(name).performClick()
        text("Вес порции, г").performTextInput(grams)
        text("Добавить").performClick()
        waitFor("Добавить · $meal")
    }

    @Test fun n5BasketSurvivesRotationAndScanner() {
        seedProducts()
        addBreakfast()
        addPortion("Кофе", "250")
        addPortion("Сыр", "30")
        ui.grantCameraPermission()
        ui.onNodeWithContentDescription("Сканировать штрихкод").performClick()
        ui.deliverScan(null)
        waitFor("Добавить · Завтрак")
        bar("2 продукта · 208 ккал").assertIsDisplayed()
        ui.activityRule.scenario.recreate()
        waitFor("Добавить · Завтрак")
        bar("2 продукта · 208 ккал").assertIsDisplayed()
        openPlus()
        ui.onNodeWithContentDescription("Назад").performClick()
        waitFor("Добавить · Завтрак")
        bar("2 продукта · 208 ккал").assertIsDisplayed()
    }
}
