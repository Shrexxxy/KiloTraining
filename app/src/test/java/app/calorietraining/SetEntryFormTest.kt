package app.calorietraining

import android.graphics.Insets
import android.view.View
import android.view.WindowInsets
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class SetEntryFormTest {

    @get:Rule val ui = createComposeRule()

    private lateinit var composeView: View
    private val app get() = RuntimeEnvironment.getApplication()
    private val day = LocalDate.now()
    private val weight get() = input("Вес, кг")
    private val reps get() = input("Повторы")
    private val save get() = ui.onNodeWithText("Записать подход")
    private val plan get() = ui.onNodeWithText("Добавить в план")
    private val plusWeight get() = ui.onNodeWithContentDescription("Увеличить вес на 2,5")
    private val minusWeight get() = ui.onNodeWithContentDescription("Уменьшить вес на 2,5")
    private val plusReps get() = ui.onNodeWithContentDescription("Увеличить повторы на 1")
    private val minusReps get() = ui.onNodeWithContentDescription("Уменьшить повторы на 1")

    private fun input(label: String) =
        ui.onNode((hasText(label) or hasContentDescription(label)) and hasSetTextAction())

    private fun SemanticsNodeInteraction.value() = fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun setup(
        draft: SetDraft = SetDraft(exercise = "Свои подтягивания", reps = "8"),
        history: Boolean = false,
        fontScale: Float = 1f,
    ): Long {
        val id = FoodStore(app).use { store ->
            if (history) {
                val earlier = store.newWorkout(day.minusDays(1))
                store.saveSet(earlier, draft.copy(weight = "25", reps = "14", warmup = true))
            }
            store.newWorkout(day)
        }
        val model = WorkoutViewModel(app)
        ui.setContent {
            composeView = LocalView.current
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                MaterialTheme { WorkoutContent(model.uiState.collectAsState().value, model::event) }
            }
        }
        ui.awaitUntil(10_000) { !model.uiState.value.busy }
        ui.runOnIdle {
            model.event(WorkoutEvent.Open(id))
            model.event(WorkoutEvent.Edit(id, draft))
        }
        return id
    }

    private fun stored(id: Long): List<SetDraft> =
        FoodStore(app).use { store -> store.workouts(day).single { it.id == id }.sets }

    @Test fun allControlsUseTheSameEdgesAtDefaultScale() = checkEdges(1f)

    @Test fun allControlsUseTheSameEdgesAtDoubleScale() = checkEdges(2f)

    private fun checkEdges(scale: Float) {
        setup(fontScale = scale)
        val name = input("Название упражнения").performScrollTo()
        val edges = name.fetchSemanticsNode().boundsInRoot
        val fields = listOf("set-type", "set-weight", "set-reps").map { ui.onNodeWithTag(it).performScrollTo()
            .fetchSemanticsNode().boundsInRoot }
        val actions = listOf(save, plan).map { it.assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        (fields + actions).forEach { bounds ->
            assertEquals(edges.left, bounds.left, 1f)
            assertEquals(edges.right, bounds.right, 1f)
        }
        with(ui.density) {
            listOf(plusWeight, minusWeight, plusReps, minusReps).forEach { button ->
                val bounds = button.performScrollTo().fetchSemanticsNode().boundsInRoot
                assertTrue(bounds.width >= 48.dp.toPx() - 1)
                assertTrue(bounds.height >= 48.dp.toPx() - 1)
            }
        }
        ui.onNodeWithContentDescription("Выбрать из каталога").assertHasClickAction()
    }

    @Test fun emptyWeightStepsAndSavesAsBodyweight() {
        val id = setup()
        ui.onNodeWithText("Свой вес").assertIsDisplayed()
        plusWeight.performClick()
        assertEquals("2,5", weight.value())
        plusWeight.performClick()
        assertEquals("5", weight.value())
        minusWeight.performClick()
        minusWeight.performClick()
        minusWeight.performClick()
        assertEquals("", weight.value())
        ui.onNodeWithText("Свой вес").assertIsDisplayed()
        save.performClick()
        ui.awaitUntil(10_000) { stored(id).isNotEmpty() }
        assertEquals("", stored(id).single().weight)
    }

    @Test fun typedWeightKeepsExactDecimalStepsAndOriginalValidation() {
        setup()
        weight.performClick().performTextReplacement("61,25")
        plusWeight.performClick()
        assertEquals("63,75", weight.value())
        minusWeight.performClick()
        assertEquals("61,25", weight.value())
        for (valid in listOf("62,5", "62.5")) {
            weight.performTextReplacement(valid)
            save.assertIsEnabled()
            plan.assertIsEnabled()
        }
        weight.performTextReplacement("абв")
        save.assertIsNotEnabled()
        plan.assertIsNotEnabled()
    }

    @Test fun dumbbellUsesOneKgAndKeepsTheLabel() {
        setup(SetDraft(exercise = "Жим Арнольда", reps = "8"))
        val dumbbell = input("Вес одной гантели, кг")
        ui.onNodeWithContentDescription("Увеличить вес на 1").performClick()
        assertEquals("1", dumbbell.value())
        ui.onNodeWithContentDescription("Уменьшить вес на 1").performClick()
        assertEquals("", dumbbell.value())
    }

    @Test fun repetitionsStepFromEmptyAndNeverGoBelowOne() {
        setup(SetDraft(exercise = "Свои подтягивания"))
        plusReps.performClick()
        assertEquals("1", reps.value())
        minusReps.performClick()
        assertEquals("1", reps.value())
        reps.performClick().performTextReplacement("12")
        assertEquals("12", reps.value())
        save.assertIsEnabled()
        reps.performTextReplacement("0")
        save.assertIsNotEnabled()
        plan.assertIsNotEnabled()
    }

    @Test fun shortPressStepsOnceAndHoldStopsWhenReleased() {
        setup()
        plusWeight.performScrollTo()
        ui.mainClock.autoAdvance = false
        try {
            plusWeight.performTouchInput { down(center) }
            ui.mainClock.advanceTimeBy(100)
            assertEquals("", weight.value())
            plusWeight.performTouchInput { up() }
            ui.mainClock.advanceTimeBy(1_000)
            assertEquals("2,5", weight.value())

            plusWeight.performTouchInput { down(center) }
            ui.mainClock.advanceTimeBy(400)
            assertEquals("2,5", weight.value())
            ui.mainClock.advanceTimeBy(96)
            assertEquals("5", weight.value())
            ui.mainClock.advanceTimeBy(504)
            val held = weight.value().replace(',', '.').toBigDecimal()
            assertTrue(held > "5".toBigDecimal())
            plusWeight.performTouchInput { up() }
            ui.mainClock.advanceTimeBy(1_000)
            assertEquals(held, weight.value().replace(',', '.').toBigDecimal())
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    @Test
    @Config(qualifiers = "ru-rRU-w360dp-h420dp")
    fun swipeThatStartsOnStepButtonScrollsWithoutChangingWeight() {
        setup(SetDraft(exercise = "Свои подтягивания", weight = "50", reps = "8"), fontScale = 2f)
        plusWeight.performScrollTo().assertIsDisplayed()
        val startY = plusWeight.fetchSemanticsNode().boundsInRoot.top
        val distance = with(ui.density) { 96.dp.toPx() }
        plusWeight.performTouchInput { swipeUp(startY = centerY, endY = centerY - distance, durationMillis = 200) }
        val endY = plusWeight.fetchSemanticsNode().boundsInRoot.top
        assertTrue("Форма должна прокрутиться: $startY → $endY", endY < startY - distance / 2)
        assertEquals("50", weight.value())
    }

    @Test fun repeatRestoresPreviousValuesAndTypeAndTheSwitchChangesType() {
        setup(history = true)
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Повторить").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Повторить").performScrollTo().performClick()
        assertEquals("25", weight.value())
        assertEquals("14", reps.value())
        ui.onNodeWithText("Разминочный").assertIsSelected()
        ui.onNodeWithText("Рабочий").performScrollTo().performClick().assertIsSelected()
        ui.onNodeWithText("Разминочный").assertIsNotSelected()
    }

    @Test fun savesPlansEditsAndDeletesTheSameData() {
        val id = setup()
        weight.performTextReplacement("50")
        save.performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("+ записать").fetchSemanticsNodes().isNotEmpty() }
        val recorded = stored(id).single()
        assertEquals("50", recorded.weight)
        assertEquals("8", recorded.reps)
        assertFalse(recorded.planned)
        val list = ui.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("+ записать"))
        ui.onNodeWithText("+ записать").performClick()
        reps.performTextReplacement("9")
        plan.performClick()
        ui.awaitUntil(10_000) { stored(id).size == 2 }
        val planned = stored(id).single { it.planned }
        assertEquals("50", planned.weight)
        assertEquals("9", planned.reps)

        val tile = hasContentDescription("Подход 2: 50 кг × 9, в плане")
        list.performScrollToNode(tile)
        ui.onNode(tile).performClick()
        reps.performTextReplacement("12")
        ui.onNodeWithText("Сохранить изменения").performClick()
        ui.awaitUntil(10_000) { stored(id).any { it.id == planned.id && it.reps == "12" } }
        val edited = hasContentDescription("Подход 2: 50 кг × 12, в плане")
        list.performScrollToNode(edited)
        ui.onNode(edited).performClick()
        ui.onNodeWithText("Удалить подход").performScrollTo().performClick()
        ui.onNodeWithText("Удалить", useUnmergedTree = false).performClick()
        ui.awaitUntil(10_000) { stored(id).size == 1 }
        assertEquals(recorded, stored(id).single())
    }

    @Test
    @Config(qualifiers = "ru-rRU-w360dp-h420dp")
    fun primaryActionsStayVisibleWhileEnteringNumbersOnShortScreen() {
        val id = setup(fontScale = 2f)
        reps.performScrollTo().performClick().assertIsFocused().performTextReplacement("12")
        val bottom = ui.onRoot().fetchSemanticsNode().boundsInRoot.bottom
        val imeHeight = with(ui.density) { 180.dp.roundToPx() }
        ui.runOnIdle {
            composeView.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, imeHeight))
                .setVisible(WindowInsets.Type.ime(), true)
                .build())
        }
        save.assertIsDisplayed().assertIsEnabled()
        plan.assertIsDisplayed().assertIsEnabled()
        assertTrue(plan.fetchSemanticsNode().boundsInRoot.bottom <= bottom - imeHeight + 1)
        save.performClick()
        ui.awaitUntil(10_000) { stored(id).singleOrNull()?.reps == "12" }
    }
}
