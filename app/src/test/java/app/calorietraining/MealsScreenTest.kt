package app.calorietraining

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

internal val addMealButton = hasText("+ Добавить") or hasText("Добавить")

internal fun SemanticsNodeInteractionsProvider.mealList() = onNode(
    hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
)

internal fun androidx.compose.ui.test.junit4.ComposeTestRule.addInMeal(meal: Meal) {
    awaitUntil(10_000) { onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().isNotEmpty() }
    mealList().performScrollToIndex(0)
    val goal = hasText("Задать дневную цель") or hasText("Изменить цель")
    awaitUntil(10_000) { onAllNodes(goal).fetchSemanticsNodes().isNotEmpty() }
    mealList().performScrollToNode(hasText(meal.label))
    val header = onNodeWithText(meal.label).fetchSemanticsNode().boundsInRoot
    val buttons = onAllNodes(addMealButton)
    val index = buttons.fetchSemanticsNodes().indexOfFirst { it.boundsInRoot.top >= header.top }
    assertTrue("У приёма ${meal.label} должна быть кнопка добавления", index >= 0)
    buttons[index].performScrollTo().performClick()
    val title = "Добавить · ${meal.label}"
    awaitUntil(10_000) {
        onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class MealsScreenTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    private val day = LocalDate.now()
    private val meals = listOf(Meal.BREAKFAST, Meal.LUNCH, Meal.DINNER, Meal.SNACK)

    @Before fun openNutrition() {
        ui.onNode(hasText("Питание") and isSelectable()).performClick()
    }

    private fun text(label: String) = ui.onNodeWithText(label)
    private fun waitFor(label: String) = ui.awaitUntil(10_000) {
        ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
    }
    private fun seed(block: FoodStore.() -> Unit) {
        FoodStore(ui.activity.application).use(block)
        waitFor("Задать дневную цель")
        changeDay("Предыдущий день", day.minusDays(1))
        changeDay("Следующий день", day)
    }
    private fun changeDay(label: String, destination: LocalDate) {
        val enabledArrow = hasContentDescription(label) and isEnabled()
        ui.awaitUntil(10_000) { ui.onAllNodes(enabledArrow).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(enabledArrow).performClick()
        waitFor(destination.caption())
    }
    private fun add(meal: Meal) {
        ui.addInMeal(meal)
        text("Добавить · ${meal.label}").assertIsDisplayed()
    }
    /** «Добавить» на «Порции»: позиция уходит в набор приёма, дневник пока пуст. */
    private fun addPortion(meal: Meal, grams: String? = null) {
        grams?.let { text("Вес порции, г").performTextInput(it) }
        text("Добавить").performClick()
        waitFor("Добавить · ${meal.label}")
    }
    private fun save(name: String, meal: Meal) {
        text("Сохранить").performClick()
        ui.awaitUntil(10_000) {
            ui.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().isNotEmpty() &&
                ui.onAllNodesWithContentDescription("Выбрать дату, ${day.caption()}").fetchSemanticsNodes().isNotEmpty()
        }
        ui.mealList().performScrollToNode(hasText(name))
        text(name).assertIsDisplayed()
        FoodStore(ui.activity.application).use {
            assertEquals(meal, it.entries(day).single { row -> row.name == name }.meal)
        }
    }

    @Test fun m1EmptyDayShowsFourMeals() {
        for (meal in meals) {
            add(meal)
            ui.headerBack()
        }
        ui.mealList().performScrollToNode(hasText(Meal.SNACK.label))
        text("Без категории").assertDoesNotExist()
        text("Рецепты").assertIsDisplayed()
        listOf("Сканировать штрихкод", "Найти", "Вручную", "За этот день пока нет записей")
            .forEach { text(it).assertDoesNotExist() }
    }

    @Test fun m2ManualEntryInLunch() {
        add(Meal.LUNCH)
        ui.onNodeWithContentDescription("Новый продукт").performClick()
        text("Название").performTextInput("Гречка")
        text("Ккал на 100 г").performTextInput("110")
        text("Сохранить").performClick()
        waitFor("Порция")
        addPortion(Meal.LUNCH, "150")
        assertTrue(FoodStore(ui.activity.application).use { it.entries(day) }.isEmpty())
        save("Гречка", Meal.LUNCH)
        FoodStore(ui.activity.application).use {
            assertEquals("150", it.entries(day).single().grams)
            assertEquals("110", it.myProducts().single().energy)
        }
    }

    @Test fun m3FrequentFoodsPrecedeRecentWithoutDuplicates() {
        seed {
            repeat(5) { index ->
                save(day.minusDays(2L + index), FoodDraft(name = "Овсянка", energy = "145",
                    macros = Macros("5", "3", "22")))
            }
            save(day.minusDays(1), FoodDraft(name = "Банан", energy = "90"))
            repeat(10) { index ->
                save(day.minusDays(10L + index), FoodDraft(name = "Продукт $index", energy = "80"))
            }
        }
        add(Meal.BREAKFAST)
        ui.mealList().performScrollToNode(hasText("Показать все"))
        text("Показать все").performClick()
        assertTrue(text("Овсянка").fetchSemanticsNode().boundsInRoot.top <
            text("Банан").fetchSemanticsNode().boundsInRoot.top)
        text("Овсянка").performClick()
        text("Порция").assertIsDisplayed()
        text("Завтрак").assertDoesNotExist()
        assertPortionNutrition("Овсянка", "145", "5", "3", "22")
        text("Вес порции, г").assertDoesNotExist()
    }

    private fun assertPortionNutrition(name: String, vararg amounts: String) {
        text(name).assertIsDisplayed()
        val nutrition = ui.onNode(hasText("ккал", substring = true) and !hasSetTextAction())
        nutrition.assertIsDisplayed()
        amounts.forEach { nutrition.assert(hasText(it, substring = true)) }
        for (label in listOf("Название", "Ккал на порцию", "Ккал на 100 г", "Белки, г", "Жиры, г", "Углеводы, г")) {
            text(label).assertDoesNotExist()
        }
    }

    @Test fun repeatDiaryPortionIntoLunch() {
        val yesterday = day.minusDays(1)
        val macros = Macros("4", "3", "8")
        seed { save(yesterday, FoodDraft(name = "Кофе с молоком", energy = "75", macros = macros)) }
        add(Meal.LUNCH)
        text("Кофе с молоком").performClick()
        text("Порция").assertIsDisplayed()
        assertPortionNutrition("Кофе с молоком", "75", "4", "3", "8")
        text("Вес порции, г").assertDoesNotExist()
        addPortion(Meal.LUNCH)
        save("Кофе с молоком", Meal.LUNCH)
        FoodStore(ui.activity.application).use {
            val original = it.entries(yesterday).single()
            val repeat = it.entries(day).single()
            assertEquals(original.calories, repeat.calories)
            assertEquals(macros, repeat.macros)
            assertEquals("", repeat.grams)
        }
    }

    @Test fun repeatWeightedProductIntoLunchWithOneBasketTime() {
        seed { saveMyProduct(MyProduct(name = "Творог", weighted = true, energy = "120")) }
        add(Meal.LUNCH)
        ui.onNode(hasSetTextAction()).performTextInput("творог")
        text("Творог").performClick()
        text("Добавить").assertIsNotEnabled()
        text("Порция").assertIsDisplayed()
        text("Время еды").assertDoesNotExist()
        text("Вес порции, г").performTextInput("150")
        text("Добавить").performClick()
        waitFor("Добавить · Обед")
        ui.onNode(hasText("1 продукт", substring = true) and hasClickAction()).performClick()
        ui.onNode(hasSetTextAction() and hasText("Время еды")).performTextReplacement("19:15")
        save("Творог", Meal.LUNCH)
        FoodStore(ui.activity.application).use {
            val entry = it.entries(day).single()
            assertEquals(Meal.LUNCH, entry.meal)
            assertEquals("150", entry.grams)
            assertEquals("19:15", entry.mealTime)
            assertEquals("180", entry.calories.display())
        }
    }

    @Test fun incompleteSavedProductOpensFullEditor() {
        seed { saveMyProduct(MyProduct(name = "Основа", weighted = true, energy = "")) }
        add(Meal.LUNCH)
        ui.onNode(hasSetTextAction()).performTextInput("основа")
        text("Основа").performClick()
        text("Ккал на 100 г").assertExists()
        text("Сохранить").assertIsNotEnabled()
    }

    @Test fun m4BarcodeFromDinner() {
        seed { saveMyProduct(MyProduct(name = "Йогурт", barcode = "12345678", energy = "120")) }
        add(Meal.DINNER)
        ui.grantCameraPermission()
        ui.onNodeWithContentDescription("Сканировать штрихкод").performClick()
        ui.deliverScan("12345678")
        waitFor("Вес порции, г")
        text("Йогурт").assertIsDisplayed()
        text("Ужин").assertDoesNotExist()
        addPortion(Meal.DINNER, "75")
        save("Йогурт", Meal.DINNER)
    }

    @Test fun m5RecipeInSnack() {
        seed {
            saveRecipe(Recipe(name = "Рисовая каша", cooked = "300", ingredients =
                listOf(FoodDraft(name = "Рис", weighted = true, energy = "350", grams = "100"))))
        }
        add(Meal.SNACK)
        text("Рецепты").assertIsDisplayed().performClick()
        waitFor("Рисовая каша")
        text("Рисовая каша").performClick()
        text("Порция").assertIsDisplayed()
        addPortion(Meal.SNACK, "150")
        save("Рисовая каша", Meal.SNACK)
        FoodStore(ui.activity.application).use {
            assertEquals("175", it.entries(day).single().calories.display())
            assertTrue(it.myProducts().none { product -> product.name == "Рисовая каша" })
        }
    }

    @Test fun m6MoveLunchEntryToDinner() {
        seed { save(day, FoodDraft(name = "Гречка", energy = "165", meal = Meal.LUNCH)) }
        waitFor("Гречка")
        ui.mealList().performScrollToNode(hasText("Гречка"))
        text("Гречка").performClick()
        text("Обед").assertIsSelected()
        text("Ужин").performClick()
        save("Гречка", Meal.DINNER)
    }

    @Test fun m7LegacyEntryCanBeCategorized() {
        seed { save(day, FoodDraft(name = "Гречка", energy = "165", meal = Meal.UNSPECIFIED)) }
        waitFor("Питание")
        ui.mealList().performScrollToNode(hasText("Без категории"))
        val legacyTop = text("Без категории").fetchSemanticsNode().boundsInRoot.top
        assertTrue(text("Перекус").fetchSemanticsNode().boundsInRoot.top < legacyTop)
        assertTrue(ui.onAllNodes(addMealButton).fetchSemanticsNodes().none { it.boundsInRoot.top > legacyTop })
        ui.mealList().performTouchInput { swipeUp(startY = height * .75f, endY = height * .25f) }
        ui.mealList().performScrollToNode(hasText("Гречка"))
        text("Гречка").performClick()
        waitFor("Изменить запись")
        meals.forEach { text(it.label).assertIsNotSelected() }
        text("Завтрак").performClick()
        save("Гречка", Meal.BREAKFAST)
        ui.mealList().performScrollToNode(hasText(Meal.SNACK.label))
        text("Без категории").assertDoesNotExist()
    }

    @Test fun diarySuggestionBackReturnsToLunchWithoutSaving() {
        seed {
            save(day.minusDays(1), FoodDraft(name = "Гречка", energy = "165", meal = Meal.LUNCH))
            repeat(11) { index ->
                save(day.minusDays(2L + index), FoodDraft(name = "Продукт $index", energy = "80"))
            }
        }
        add(Meal.LUNCH)
        ui.mealList().performScrollToNode(hasText("Показать все"))
        text("Показать все").performClick()
        text("Гречка").performClick()
        text("Порция").assertIsDisplayed()
        text("Гречка").assertIsDisplayed()

        ui.headerBack()
        text("Добавить · Обед").assertIsDisplayed()
        ui.headerBack()
        ui.mealList().assertExists()
        FoodStore(ui.activity.application).use { assertTrue(it.entries(day).isEmpty()) }
    }

    @Test fun existingLunchEntryBackReturnsToNutrition() {
        seed { save(day, FoodDraft(name = "Гречка", energy = "165", meal = Meal.LUNCH)) }
        ui.mealList().performScrollToNode(hasText("Гречка"))
        text("Гречка").performClick()
        text("Обед").assertIsSelected()

        ui.headerBack()
        ui.mealList().performScrollToNode(hasText("Гречка"))
        text("Гречка").assertIsDisplayed()
        text("Добавить · Обед").assertDoesNotExist()
    }

    @Test fun m8ProductFormHasNoMealSelector() {
        add(Meal.LUNCH)
        ui.onNodeWithContentDescription("Новый продукт").performClick()
        text("Название").assertIsDisplayed()
        for (meal in meals) text(meal.label).assertDoesNotExist()
    }
}
