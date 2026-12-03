package app.calorietraining

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class MergedExerciseCardsTest {
    @get:Rule val ui = createComposeRule()
    private val bench = "Жим штанги лёжа"
    private val squat = "Приседания со штангой"
    private val start = LocalDateTime.parse("2026-11-23T19:05")
    private var event: WorkoutEvent? = null

    private fun set(id: Long, group: String, exercise: String, kg: String, reps: String) =
        SetDraft(id, group, exercise, kg, reps, doneAt = start.plusMinutes(id))

    private fun workout(vararg sets: SetDraft, finished: Boolean = false) = Workout(7, sets.toList(),
        day = start.toLocalDate(), startedAt = start, live = true,
        finishedAt = if (finished) start.plusHours(1) else null)

    private fun show(workout: Workout) {
        ui.setContent { MaterialTheme {
            WorkoutContent(WorkoutState(day = LocalDate.of(2026, 11, 24), list = listOf(workout), opened = workout.id),
                { event = it })
        } }
    }

    private fun reveal(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(matcher)
        return ui.onNode(matcher)
    }

    private val two = arrayOf(set(1, "A", bench, "40", "10"), set(2, "B", bench, "20", "2"))

    @Test fun twoAdjacentCardsOfSameExerciseBecomeOne() {
        show(workout(*two))
        reveal(hasText("40 кг × 10")).assertIsDisplayed()
        reveal(hasText("20 кг × 2")).assertIsDisplayed()
        ui.onAllNodesWithText(bench).assertCountEquals(1)
        ui.onAllNodesWithText("+ записать").assertCountEquals(1)
        ui.onNode(hasContentDescription("Подход 1: 40 кг × 10, выполнен")).assertExists()
        ui.onNode(hasContentDescription("Подход 2: 20 кг × 2, выполнен")).assertExists()
    }

    @Config(qualifiers = "ru-rRU-w360dp-h2000dp")
    @Test fun otherExerciseBetweenKeepsThreeCardsNewestFirst() {
        show(workout(set(1, "A", bench, "40", "10"), set(2, "B", squat, "60", "5"), set(3, "C", bench, "20", "2")))
        ui.onAllNodesWithText(bench).assertCountEquals(2)
        ui.onAllNodesWithText(squat).assertCountEquals(1)
        ui.onAllNodesWithText("+ записать").assertCountEquals(3)
        fun top(text: String) = ui.onNode(hasText(text)).fetchSemanticsNode().boundsInRoot.top
        val benchTops = ui.onAllNodesWithText(bench).fetchSemanticsNodes().map { it.boundsInRoot.top }.sorted()
        assertTrue(benchTops[0] < top(squat))
        assertTrue(top(squat) < benchTops[1])
        fun tile(text: String) = ui.onNode(hasContentDescription(text)).fetchSemanticsNode().boundsInRoot.top
        assertTrue(benchTops[0] < tile("Подход 1: 20 кг × 2, выполнен") && tile("Подход 1: 20 кг × 2, выполнен") < top(squat))
        assertTrue(benchTops[1] < tile("Подход 1: 40 кг × 10, выполнен"))
    }

    @Test fun chainOfThreeIsOneCardInTimeOrder() {
        show(workout(set(1, "A", bench, "40", "10"), set(2, "B", bench, "30", "8"), set(3, "C", bench, "20", "2")))
        ui.onAllNodesWithText(bench).assertCountEquals(1)
        ui.onNode(hasContentDescription("Подход 1: 40 кг × 10, выполнен")).assertExists()
        ui.onNode(hasContentDescription("Подход 2: 30 кг × 8, выполнен")).assertExists()
        ui.onNode(hasContentDescription("Подход 3: 20 кг × 2, выполнен")).assertExists()
    }

    @Test fun addSetGoesToNewestMergedGroup() {
        show(workout(*two))
        reveal(hasText("+ записать")).performClick()
        val draft = (event as WorkoutEvent.Edit).draft
        assertEquals("B", draft.group)
        assertEquals(null, draft.id)
    }

    @Test fun editingSetTouchesOnlyThatSet() {
        show(workout(*two))
        reveal(hasContentDescription("Подход 1: 40 кг × 10, выполнен")).performClick()
        assertEquals(WorkoutEvent.Edit(7, two[0]), event)
    }

    @Test fun finishedWorkoutViewShowsOneCard() {
        show(workout(*two, finished = true))
        ui.onAllNodesWithText(bench).assertCountEquals(1)
        ui.onAllNodesWithText("+ записать").assertCountEquals(0)
    }

    @Test fun metricsStayPerSet() {
        show(workout(*two))
        reveal(hasText("2/2")).assertIsDisplayed()
        reveal(hasText("440 кг")).assertIsDisplayed()
    }
}
