package app.calorietraining

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class WorkoutSummaryTest {
    @get:Rule val ui = createComposeRule()

    private val day = LocalDate.parse("2026-11-29")
    private fun set(weight: String, reps: Int, warmup: Boolean = false, planned: Boolean = false) =
        SetDraft(exercise = "Жим", weight = weight, reps = reps.toString(), warmup = warmup, planned = planned)

    private fun comparison(weight: String, reps: Int, previous: PreviousSet?) =
        compareExercise("Жим", listOf(set(weight, reps)), previous?.let { PreviousExercise(day.minusDays(1), listOf(it)) })

    @Test fun moreRepetitions() {
        val result = comparison("60", 15, PreviousSet("60", "10"))
        assertEquals("лучше", result.status.label)
        assertEquals("+5 повторений", result.delta)
    }

    @Test fun lessWeightAndFewerRepetitions() {
        val result = comparison("20", 8, PreviousSet("22", "10"))
        assertEquals("чуть ниже", result.status.label)
        assertEquals("−2 кг, −2 повторения", result.delta)
    }

    @Test fun equal() {
        assertEquals("так же", comparison("15", 12, PreviousSet("15,0", "12")).status.label)
    }

    @Test fun firstTime() {
        assertEquals("впервые", comparison("15", 12, null).status.label)
    }

    @Test fun warmupAndPlannedSetsDoNotContribute() {
        val sets = listOf(set("60", 10), set("100", 40, warmup = true), set("200", 8, planned = true))
        val past = PreviousExercise(day.minusDays(1), listOf(PreviousSet("60", "9"), PreviousSet("90", "20", true)))
        assertEquals("+1 повторение", compareExercise("Жим", sets, past).delta)
        assertEquals("600", Workout(1, sets).workingVolume().display())
    }

    @Test fun heavierWithFewerRepetitions() {
        val result = comparison("62,5", 8, PreviousSet("60", "10"))
        assertEquals("лучше", result.status.label)
        assertEquals("+2,5 кг, −2 повторения", result.delta)
    }

    @Test fun bodyweight() {
        val result = comparison("своё тело", 12, PreviousSet("", "10"))
        assertEquals("лучше", result.status.label)
        assertEquals("+2 повторения", result.delta)
    }

    private fun workout(id: Long, weight: String, title: String = "Грудь и руки") =
        Workout(id, listOf(set(weight, 10)), title, day = day.minusDays(5 - id))

    @Test fun fourWorkoutsWithMatchingName() {
        val today = workout(5, "70")
        val past = listOf(workout(4, "100", "Ноги"), workout(1, "40"), workout(3, "60"), workout(2, "50"))
        val series = today.volumeHistory(past + today)
        assertEquals(listOf(1L, 2L, 3L, 5L), series.map { it.id })
        assertEquals("100", (today.workingVolume() - series[2].workingVolume()).display())
    }

    @Test fun noSeriesForBlankOrUniqueTitle() {
        val past = listOf(workout(1, "40"), workout(2, "50", ""))
        assertTrue(workout(5, "70", "").volumeHistory(past).isEmpty())
        assertTrue(workout(5, "70", "Ноги").volumeHistory(past).isEmpty())
    }

    @Test fun recordMustBeatEveryPreviousWorkout() {
        val today = workout(5, "70")
        assertEquals("Жим 70 кг × 10", today.workoutRecords(listOf(workout(1, "60"), workout(3, "65"))).single())
        assertTrue(today.workoutRecords(listOf(workout(1, "75"), workout(3, "65"))).isEmpty())
    }

    @Test fun pastWorkoutComparisonUsesItsDate() {
        val workoutDay = LocalDate.parse("2026-12-04")
        showSummaryPage(workoutDay, 2, "По сравнению с прошлым разом")

        ui.onNode(inDialog and hasText(workoutDay.caption())).assertIsDisplayed()
        ui.onNode(inDialog and hasText("Сегодня")).assertDoesNotExist()
    }

    @Test fun todayWorkoutComparisonUsesToday() {
        showSummaryPage(LocalDate.parse("2026-12-07"), 2, "По сравнению с прошлым разом")

        ui.onNode(inDialog and hasText("Сегодня")).assertIsDisplayed()
    }

    @Test fun pastWorkoutVolumeUsesDateInLabelAndDescription() {
        showSummaryPage(LocalDate.parse("2026-12-04"), 3, "Общий объём")

        ui.onNode(inDialog and hasText("04.12")).assertIsDisplayed()
        ui.onNode(inDialog and hasContentDescription("04.12 · 700 кг")).assertExists()
        ui.onNode(inDialog and hasText("Сегодня")).assertDoesNotExist()
    }

    @Test fun todayWorkoutVolumeUsesTodayInLabelAndDescription() {
        val today = LocalDate.parse("2026-12-17")
        showSummaryPage(today, 3, "Общий объём", today = today)

        ui.onNode(inDialog and hasText("Сегодня")).assertIsDisplayed()
        ui.onNode(inDialog and hasContentDescription("Сегодня, 17.12 · 700 кг")).assertExists()
    }

    private val inDialog = hasAnyAncestor(isDialog())

    private fun showSummaryPage(workoutDay: LocalDate, page: Int, heading: String,
        today: LocalDate = LocalDate.parse("2026-12-07")) {
        val clock = WorkoutTestClock().apply { set(today.atTime(20, 0).toString()) }
        val workouts = FoodStore(RuntimeEnvironment.getApplication(), clock = clock).use { store ->
            val past = store.fixture("Грудь и руки", "2026-12-01T18:00")
            val current = store.fixture("Грудь и руки", workoutDay.atTime(18, 0).toString())
            store.saveSet(past, set("60", 10))
            store.saveSet(current, set("70", 10))
            store.workouts()
        }
        val state = WorkoutState(list = workouts, opened = workouts.first().id, clock = clock)
        ui.setContent { MaterialTheme { WorkoutContent(state, {}) } }
        ui.awaitUntil(5_000) { ui.onAllNodesWithText("1 лучше").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Итоги").performClick()
        ui.onNodeWithContentDescription("Страница $page из 4").performClick()
        ui.awaitUntil(5_000) { ui.onAllNodes(inDialog and hasText(heading)).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(inDialog and hasText(heading)).assertIsDisplayed()
    }
}
