package app.calorietraining

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class ActiveWorkoutScreenTest {
    @get:Rule val ui = createComposeRule()
    private val app = RuntimeEnvironment.getApplication()
    private val clock = WorkoutTestClock().apply { set("2026-11-30T18:38:00") }
    private val start = LocalDateTime.parse("2026-11-30T18:00:00")
    private val front = "Подъём гантелей вперёд"
    private val middle = "Махи в стороны"
    private val rear = "Разведение в наклоне"

    private fun draft(exercise: String, kg: String, reps: String, doneAt: LocalDateTime? = null) =
        SetDraft(group = exercise, exercise = exercise, weight = kg, reps = reps, doneAt = doneAt)

    private fun show(vararg sets: Pair<SetDraft, Boolean>): Long {
        val session = FoodStore(app, clock = clock).use { store ->
            val id = store.fixture("Плечи", start.toString(), live = true)
            sets.forEach { (set, planned) -> store.saveSet(id, set, planned = planned) }
            id
        }
        val model = WorkoutViewModel(app, clock)
        ui.setContent { MaterialTheme { WorkoutContent(model.uiState.collectAsState().value, model::event) } }
        ui.awaitUntil(10_000) { !model.uiState.value.busy && model.uiState.value.list.isNotEmpty() }
        ui.runOnIdle { model.event(WorkoutEvent.Open(session)) }
        await("Плечи")
        return session
    }

    private fun await(text: String): SemanticsNodeInteraction {
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        return ui.onNodeWithText(text)
    }

    private fun reveal(text: String): SemanticsNodeInteraction {
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
        return ui.onNodeWithText(text)
    }

    @Test fun activeHeaderShowsElapsedSetsAndVolumeWithoutOldCards() {
        show(draft(front, "10", "10") to false, draft(front, "12", "8") to true)
        ui.onNodeWithText("38 мин · 1/2 · 100 кг").assertIsDisplayed()
        for (oldMetric in listOf("ПОДХОДЫ", "ВРЕМЯ", "ОБЪЁМ", "ОТДЫХ ИДЁТ")) {
            ui.onNodeWithText(oldMetric).assertDoesNotExist()
        }
        ui.onNodeWithTag("rest-ring").assertDoesNotExist()
        val next = ui.onNodeWithText("Следующий · $front")
        assertTrue(next.fetchSemanticsNode().boundsInRoot.top >
            ui.onNodeWithText("Плечи").fetchSemanticsNode().boundsInRoot.bottom)
        next.assert(!hasAnyAncestor(hasScrollToIndexAction()))
    }

    @Test fun dockKeepsRestAndPlannedActionsVisibleAtListEnd() {
        val longPlan = List(12) { draft(front, (10 + it).toString(), "12") to true }
        val session = show(*(listOf(draft(front, "8", "12") to false) + longPlan).toTypedArray())
        clock.set("2026-11-30T18:39:32")
        ui.mainClock.advanceTimeBy(1_100)
        ui.onNodeWithText("ОТДЫХ").assertIsDisplayed()
        ui.onNodeWithText("1:32").assertIsDisplayed()
        reveal("Завершить тренировку").assertIsDisplayed()
        val edit = ui.onNodeWithText("Следующий · $front")
        edit.assertIsDisplayed().performClick()
        await("Изменить подход").assertIsDisplayed()
        ui.onNodeWithContentDescription("Вес одной гантели, кг").assertTextContains("10")
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithText("Засчитать").assertIsDisplayed().performClick()
        await("39 мин · 2/13 · 216 кг")
        ui.onNode(hasText("11 кг × 12") and !hasAnyAncestor(hasScrollToIndexAction())).assertIsDisplayed()
        FoodStore(app, clock = clock).use { store ->
            val sets = store.workouts(session).single().sets
            assertEquals("10", sets.filterNot { it.planned }.last().weight)
            assertEquals(11, sets.count { it.planned })
        }
    }

    @Test fun recordingInNewExercisesCollapsesTheOtherStartedExercises() {
        val session = show(draft(front, "10", "10") to false,
            draft(front, "12", "8") to false, draft(middle, "8", "12") to true, draft(rear, "6", "15") to true)
        val middleSet = hasContentDescription("Подход 1: 8 кг × 12, в плане")
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(middleSet)
        ui.onNode(middleSet).assertIsDisplayed()
        clock.set("2026-11-30T18:39:00")
        if (!ui.onNodeWithText("Засчитать").isDisplayed()) reveal("Засчитать")
        ui.onNodeWithText("Засчитать").performClick()
        await("2 подхода · 12 кг × 8").assertIsDisplayed()
        ui.onNodeWithContentDescription("Подход 1: 10 кг × 10, выполнен").assertDoesNotExist()
        clock.set("2026-11-30T18:40:00")
        ui.onNodeWithText("Засчитать").performClick()
        await("1 подход · 8 кг × 12").assertIsDisplayed()
        ui.onNode(hasContentDescription("План выполнен") and hasAnySibling(hasText(middle))).assertIsDisplayed()
        reveal("2 подхода · 12 кг × 8").assertIsDisplayed()
        FoodStore(app, clock = clock).use { store ->
            assertTrue(store.workouts(session).single().sets.none { it.planned })
        }
    }

    @Test fun pinnedExerciseStaysOpenAndManualTapTogglesIt() {
        show(draft(front, "10", "10") to false, draft(middle, "8", "12") to true, draft(rear, "6", "15") to true)
        reveal(front).assertIsDisplayed()
        ui.onNodeWithContentDescription("Закрепить $front").performClick()
        ui.onNodeWithText("Засчитать").performClick()
        await("Следующий · $rear")
        ui.onNodeWithText("Засчитать").performClick()
        await("1 подход · 8 кг × 12")
        reveal("10 кг × 10").assertIsDisplayed()
        ui.onNodeWithContentDescription("Открепить $front").assertExists()
        ui.onNodeWithText(front).performClick()
        ui.onNodeWithContentDescription("Подход 1: 10 кг × 10, выполнен").assertDoesNotExist()
        ui.onNodeWithText(front).performClick()
        ui.onNodeWithContentDescription("Подход 1: 10 кг × 10, выполнен").assertIsDisplayed()
        ui.onNodeWithContentDescription("Открепить $front").performClick()
        ui.onNodeWithContentDescription("Подход 1: 10 кг × 10, выполнен").assertIsDisplayed()
    }

    @Test fun freeWorkoutDockOpensInheritedDraft() {
        show(draft(front, "12,5", "10") to false)
        ui.onNodeWithText("38 мин · 1 · 125 кг").assertIsDisplayed()
        ui.onNodeWithText("Записать").assertIsDisplayed().performClick()
        await("Новый подход · $front").assertIsDisplayed()
        ui.onNodeWithContentDescription("Вес одной гантели, кг").assertTextContains("12,5")
        ui.onNodeWithContentDescription("Повторы").assertTextContains("10")
    }

    @Test fun dockShowsSessionElapsedTimeBeforeTheFirstSet() {
        show(draft(front, "10", "10") to true)
        ui.onNodeWithText("ОТДЫХ").assertDoesNotExist()
        ui.onNodeWithText("38:00").assertIsDisplayed()
        ui.onNodeWithText("Засчитать").assertIsDisplayed()
    }

    @Test fun moreMenuChangesStartAndConfirmsDeletion() {
        val session = show(draft(front, "10", "10") to false)
        val menu = ui.onNodeWithContentDescription("Действия тренировки")
        menu.performClick()
        listOf("Дата и время", "Повторить тренировку", "Сохранить как шаблон", "Удалить тренировку")
            .forEach { ui.onNodeWithText(it).assertIsDisplayed() }
        ui.onNodeWithText("Дата и время").performClick()
        await("Изменить время начала")
        ui.onNodeWithText("Дата").performClick()
        ui.onNodeWithText(", 29 ноября 2026", substring = true).performClick()
        ui.onNodeWithText("Выбрать").performClick()
        ui.onNode(hasSetTextAction() and hasText("Часы")).performTextReplacement("17")
        ui.onNodeWithText("Сохранить").performClick()
        await("1538 мин · 1 · 100 кг")
        FoodStore(app, clock = clock).use { store ->
            assertEquals(start.minusDays(1).minusHours(1), store.workouts(session).single().startedAt)
        }
        reveal("Завершить тренировку")
        listOf("Действия", "Дата", "Начало", "Длительность", "Удалить тренировку")
            .forEach { ui.onNodeWithText(it).assertDoesNotExist() }
        menu.performClick()
        ui.onNodeWithText("Удалить тренировку").performClick()
        await("Удалить тренировку?").assertIsDisplayed()
        ui.onNodeWithText("Удалить").performClick()
        ui.awaitUntil(10_000) { FoodStore(app, clock = clock).use { it.workouts(session).isEmpty() } }
    }

    @Test fun finishFollowsAddAndRetainsConfirmationAndSummary() {
        val sets = List(15) { draft(front, "10", "10") to false }
        val session = show(*sets.toTypedArray())
        ui.onNodeWithText("Завершить тренировку").assertIsNotDisplayed()
        val complete = reveal("Завершить тренировку")
        val add = ui.onNodeWithText("+ Добавить упражнение")
        add.assertIsDisplayed()
        assertTrue(add.fetchSemanticsNode().boundsInRoot.bottom <= complete.fetchSemanticsNode().boundsInRoot.top)
        complete.performClick()
        await("Завершить тренировку?").assertIsDisplayed()
        ui.onNodeWithText("Завершить").performClick()
        await("Тренировка завершена").assertIsDisplayed()
        FoodStore(app, clock = clock).use { store -> assertTrue(store.workouts(session).single().completed) }
    }
}

