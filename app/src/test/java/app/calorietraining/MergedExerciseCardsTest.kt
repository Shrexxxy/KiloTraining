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

    private fun show(workout: Workout, expanded: Set<String> = emptySet()) {
        ui.setContent { MaterialTheme {
            WorkoutContent(WorkoutState(day = LocalDate.of(2026, 11, 24), list = listOf(workout), opened = workout.id,
                activeExercises = ActiveWorkoutExercises(expanded = expanded.associateWith { true })),
                { event = it })
        } }
    }

    private fun exerciseTitle(exercise: String): SemanticsMatcher =
        hasText(exercise) and hasAnyAncestor(hasScrollToIndexAction())

    private fun reveal(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(matcher)
        return ui.onNode(matcher)
    }

    private val two = arrayOf(set(1, "A", bench, "40", "10"), set(2, "B", bench, "20", "2"))

    @Test fun twoAdjacentCardsOfSameExerciseBecomeOne() {
        show(workout(*two))
        reveal(hasText("40 кг × 10")).assertIsDisplayed()
        reveal(hasText("20 кг × 2")).assertIsDisplayed()
        ui.onAllNodes(exerciseTitle(bench)).assertCountEquals(1)
        ui.onAllNodesWithText("+ записать").assertCountEquals(1)
        ui.onNode(hasContentDescription("Подход 1: 40 кг × 10, выполнен")).assertExists()
        ui.onNode(hasContentDescription("Подход 2: 20 кг × 2, выполнен")).assertExists()
    }

    @Config(qualifiers = "ru-rRU-w360dp-h2000dp")
    @Test fun otherExerciseBetweenKeepsThreeCardsNewestFirst() {
        show(workout(set(1, "A", bench, "40", "10"), set(2, "B", squat, "60", "5"), set(3, "C", bench, "20", "2")),
            expanded = setOf("A", "B", "C"))
        val benchCards = ui.onAllNodes(exerciseTitle(bench)).assertCountEquals(2)
        val squatCard = ui.onNode(exerciseTitle(squat)).assertExists()
        ui.onAllNodesWithText("+ записать").assertCountEquals(3)
        val squatTop = squatCard.fetchSemanticsNode().boundsInRoot.top
        val benchTops = benchCards.fetchSemanticsNodes().map { it.boundsInRoot.top }.sorted()
        assertTrue(benchTops[0] < squatTop)
        assertTrue(squatTop < benchTops[1])
        fun tile(text: String) = ui.onNode(hasContentDescription(text)).fetchSemanticsNode().boundsInRoot.top
        val latestBenchSet = tile("Подход 1: 20 кг × 2, выполнен")
        assertTrue(benchTops[0] < latestBenchSet && latestBenchSet < squatTop)
        assertTrue(benchTops[1] < tile("Подход 1: 40 кг × 10, выполнен"))
    }

    @Test fun chainOfThreeIsOneCardInTimeOrder() {
        show(workout(set(1, "A", bench, "40", "10"), set(2, "B", bench, "30", "8"), set(3, "C", bench, "20", "2")))
        ui.onAllNodes(exerciseTitle(bench)).assertCountEquals(1)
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
        ui.onNodeWithText("· 2 · 440 кг", substring = true).assertIsDisplayed()
    }
}
