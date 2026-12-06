package app.calorietraining

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h1500dp")
class WorkoutSetCompareScreenshotTest {
    @get:Rule val ui = createComposeRule()
    private val bench = "Жим штанги лёжа"
    private val pullups = "Подтягивания"
    private val start = LocalDateTime.parse("2026-11-30T18:00")

    private fun set(id: Long, exercise: String, kg: String, reps: String, warmup: Boolean = false, planned: Boolean = false) =
        SetDraft(id, exercise, exercise, kg, reps, planned, warmup, if (planned) null else start.plusMinutes(id * 3))

    private fun prev(vararg sets: PreviousSet) = PreviousExercise(LocalDate.parse("2026-11-27"), sets.toList())

    private fun capture(mode: ThemeMode, name: String, sets: List<SetDraft>, history: Map<String, PreviousExercise>) {
        val workout = Workout(1, sets, "Спина и грудь", day = start.toLocalDate(), startedAt = start, live = true)
        val clock = WorkoutTestClock().apply { set("2026-11-30T18:42:00") }
        ui.setScreenshotContent(mode, training = true) {
            WorkoutContent(WorkoutState(list = listOf(workout), opened = 1, clock = clock,
                history = WorkoutHistory(1, workout.day, history, sets.map { it.exercise }.toSet())), {})
        }.captureScreen("set-compare-$name-${mode.name.lowercase()}.png")
    }

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h800dp")
    fun pastWorkoutShowsYearInComparisonColumn() {
        val date = LocalDate.parse("2025-12-04")
        val workout = Workout(1, listOf(set(1, bench, "60", "10")), "Спина и грудь", day = date,
            startedAt = date.atTime(18, 42, 31))
        val clock = WorkoutTestClock().apply { set("2026-12-06T19:00") }
        val state = WorkoutState(list = listOf(workout), opened = 1, clock = clock,
            history = WorkoutHistory(1, date, mapOf(bench to PreviousExercise(date.minusDays(2),
                listOf(PreviousSet("55", "8")))), setOf(bench)))
        val screen = ui.setScreenshotContent(ThemeMode.DARK, training = true) { WorkoutContent(state, {}) }
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("60 кг × 10"))
        ui.onNodeWithText("4 дек. 2025").assertIsDisplayed()
        ui.onNodeWithText("Было").assertIsDisplayed()
        screen.captureScreen("set-compare-past-year-320-dark.png").recycle()
    }

    private val standard = listOf(set(1, bench, "20", "25", warmup = true), set(2, bench, "60", "10"),
        set(3, pullups, "", "8"), set(4, pullups, "", "7"))
    private val standardHistory = mapOf(
        bench to prev(PreviousSet("20", "2", true), PreviousSet("40", "10"), PreviousSet("40", "10"),
            PreviousSet("70", "4"), PreviousSet("60", "10"), PreviousSet("60", "5")),
        pullups to prev(PreviousSet("", "6"), PreviousSet("", "5"), PreviousSet("52", "6")))

    @Test fun standardDark() = capture(ThemeMode.DARK, "standard", standard, standardHistory)
    @Test fun standardLight() = capture(ThemeMode.LIGHT, "standard", standard, standardHistory)

    private val warmups = listOf(set(1, bench, "20", "10", warmup = true), set(2, bench, "40", "8", warmup = true),
        set(3, bench, "60", "5"), set(4, bench, "62,5", "5", planned = true))
    private val warmupHistory = mapOf(bench to prev(PreviousSet("20", "10", true), PreviousSet("30", "8", true),
        PreviousSet("40", "6", true), PreviousSet("60", "6"), PreviousSet("60", "6")))

    @Test fun warmupsDark() = capture(ThemeMode.DARK, "warmups", warmups, warmupHistory)
    @Test fun warmupsLight() = capture(ThemeMode.LIGHT, "warmups", warmups, warmupHistory)

    private val long = (1L..9L).map { set(it, bench, (40 + it * 2).toString(), "10") }
    private val longHistory = mapOf(bench to prev(*(1..12).map { PreviousSet((40 + it).toString(), "10") }.toTypedArray()))

    @Test fun longDark() = capture(ThemeMode.DARK, "long", long, longHistory)
    @Test fun longLight() = capture(ThemeMode.LIGHT, "long", long, longHistory)

    @Test
    @Config(qualifiers = "ru-rRU-w393dp-h850dp")
    fun firstAndReturningDark() = firstAndReturning(ThemeMode.DARK, 393)

    @Test
    @Config(qualifiers = "ru-rRU-w393dp-h850dp")
    fun firstAndReturningLight() = firstAndReturning(ThemeMode.LIGHT, 393)

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h800dp")
    fun firstAndReturningNarrowDark() = firstAndReturning(ThemeMode.DARK, 320)

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h800dp")
    fun firstAndReturningNarrowLight() = firstAndReturning(ThemeMode.LIGHT, 320)

    private fun firstAndReturning(mode: ThemeMode, width: Int) {
        val row = "Тяга гантели одной рукой"
        val sets = listOf(set(1, bench, "60", "8"), set(2, row, "10", "12", warmup = true), set(3, row, "20", "10"))
        val workout = Workout(1, sets, "Спина и грудь", day = start.toLocalDate(), startedAt = start, live = true)
        val clock = WorkoutTestClock().apply { set("2026-11-30T18:42:00") }
        val state = WorkoutState(list = listOf(workout), opened = 1, clock = clock,
            history = WorkoutHistory(1, workout.day, mapOf(bench to prev(PreviousSet("55", "8"))), setOf(bench, row)),
            activeExercises = ActiveWorkoutExercises(expanded = mapOf(bench to true, row to true)))
        val screen = ui.setScreenshotContent(mode, training = true) { WorkoutContent(state, {}) }
        ui.onNodeWithTag("first-time-badge").assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        ui.onNodeWithText("Впервые! Новое упражнение в вашем дневнике")
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertTrue("Строк при $width dp: ${layout.lineCount}", layout.lineCount <= if (width == 393) 1 else 2)
        assertFalse(layout.multiParagraph.didExceedMaxLines)
        assertTrue("Текст обрезан по ширине", (0 until layout.lineCount).all { layout.getLineRight(it) <= layout.size.width })
        ui.onNodeWithText("55 кг × 8").assertIsDisplayed()
        screen.captureScreen("first-time-cards-$width-${mode.name.lowercase()}.png").recycle()
    }
}
