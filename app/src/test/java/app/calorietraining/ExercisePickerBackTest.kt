package app.calorietraining

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class ExercisePickerBackTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    private val row = "Тяга гантели одной рукой"
    private val search = "Название или группа мышц"

    @Test fun systemBackRestoresFilters() {
        chooseFilteredExercise()
        systemBack()
        assertFilteredPicker()
    }

    @Test fun headerBackRestoresFilters() {
        chooseFilteredExercise()
        ui.headerBack()
        assertFilteredPicker()
    }

    @Test fun backFromReopenedPickerDiscardsTheDraft() {
        val session = chooseFilteredExercise()
        systemBack()
        assertFilteredPicker()
        ui.headerBack()
        await("+ Добавить упражнение").assertIsDisplayed()
        ui.onNodeWithText(row).assertDoesNotExist()
        FoodStore(ui.activity.application).use { store ->
            assertEquals(emptyList<SetDraft>(), store.workouts(activeOnly = true).single { it.id == session }.sets)
        }
    }

    @Test fun anotherSelectionReplacesTheExercise() {
        chooseFilteredExercise()
        systemBack()
        assertFilteredPicker()
        ui.onNode(hasSetTextAction() and hasText(search)).performTextClearance()
        ui.onNodeWithText("Шраги с гантелями").performClick()
        await("Новое упражнение").assertIsDisplayed()
        ui.onNodeWithText("Шраги с гантелями").assertIsDisplayed()
        ui.onNodeWithText(row).assertDoesNotExist()
    }

    @Test fun backAfterActivityRecreationRestoresFilters() {
        chooseFilteredExercise()
        ui.activityRule.scenario.recreate()
        await("Новое упражнение").assertIsDisplayed()
        systemBack()
        assertFilteredPicker()
    }

    @Test fun backFromNewAndEditedSetsReturnsToWorkout() {
        openWorkout(SetDraft(group = "bench", exercise = "Жим штанги лёжа", weight = "60", reps = "8"))
        ui.onNodeWithTag("set-edit-free").performClick()
        await("Новый подход · Жим штанги лёжа").assertIsDisplayed()
        systemBack()
        await("+ Добавить упражнение").assertIsDisplayed()
        ui.onNodeWithText("60 кг × 8", substring = true).performClick()
        await("Изменить подход").assertIsDisplayed()
        ui.headerBack()
        await("+ Добавить упражнение").assertIsDisplayed()
    }

    @Test fun backRestoresListScroll() {
        openWorkout()
        openPicker()
        val list = ui.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(12)
        val position = listPosition(list)
        ui.onNodeWithText(exerciseCatalog[12].name).assertIsDisplayed().performClick()
        await("Новое упражнение").assertIsDisplayed()
        ui.headerBack()
        await("Каталог упражнений").assertIsDisplayed()
        ui.awaitUntil(10_000) {
            ui.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(position, listPosition(ui.onNode(hasScrollToIndexAction())), 0.01f)
    }

    private fun listPosition(list: SemanticsNodeInteraction): Float =
        list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun openWorkout(set: SetDraft? = null): Long {
        val session = FoodStore(ui.activity.application).use { store ->
            val start = LocalDateTime.now().minusMinutes(5).withNano(0)
            store.fixture("Силовая", start.toString(), live = true).also { id ->
                if (set != null) store.saveSet(id, set)
            }
        }
        val trainingTab = hasText("Тренировки") or hasContentDescription("Тренировки", substring = true)
        ui.onNode(trainingTab and isSelectable()).performClick()
        ui.onNode(hasText("Главная") and isSelectable()).performClick()
        await("Продолжить")
        // Выше навигации: иначе нажатие попадает во вкладку под кнопкой.
        ui.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(); swipeUp() }
        ui.onNodeWithText("Продолжить").performClick()
        await("+ Добавить упражнение").assertIsDisplayed()
        return session
    }

    private fun openPicker() {
        ui.onNodeWithText("+ Добавить упражнение").performClick()
        await("Новое упражнение").assertIsDisplayed()
        ui.onNodeWithContentDescription("Выбрать из каталога").performClick()
        await("Каталог упражнений").assertIsDisplayed()
        ui.awaitUntil(10_000) {
            ui.onAllNodes(hasContentDescription("Добавить в избранное") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun chooseFilteredExercise(): Long {
        val session = openWorkout()
        openPicker()
        ui.onNode(hasText("Спина") and isSelectable()).performClick()
        ui.onNode(hasText("Гантели") and isSelectable()).performClick()
        ui.onNode(hasSetTextAction() and hasText(search)).performTextInput("тяга")
        ui.onNodeWithText(row).performClick()
        await("Новое упражнение").assertIsDisplayed()
        ui.onNodeWithText(row).assertIsDisplayed()
        return session
    }

    private fun assertFilteredPicker() {
        await("Каталог упражнений").assertIsDisplayed()
        ui.onNode(hasText("Спина") and isSelectable()).assertIsSelected()
        ui.onNode(hasText("Гантели") and isSelectable()).assertIsSelected()
        ui.onNode(hasSetTextAction() and hasText("тяга")).assertIsDisplayed()
        ui.onNodeWithText("Найдено: 1").assertIsDisplayed()
        ui.onNodeWithText(row).assertIsDisplayed()
        ui.onNodeWithText("+ Добавить упражнение").assertDoesNotExist()
    }

    private fun systemBack() = ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }

    private fun await(text: String): SemanticsNodeInteraction {
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        return ui.onNodeWithText(text)
    }
}
