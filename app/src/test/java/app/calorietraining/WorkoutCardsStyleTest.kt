package app.calorietraining

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import android.graphics.Color as Pixel

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h1400dp-mdpi")
class WorkoutCardsStyleTest {
    @get:Rule val ui = createComposeRule()
    private val start = LocalDateTime.parse("2026-11-30T18:00")
    private val bench = "Жим штанги лёжа"
    private val squat = "Приседания со штангой"
    private val benchSet = SetDraft(1, "bench", bench, "60", "8", doneAt = start.plusMinutes(3))
    private val squatSet = SetDraft(2, "squat", squat, "80", "5", doneAt = start.plusMinutes(9))
    private val clock = WorkoutTestClock().apply { set("2026-11-30T18:30") }

    private fun active() = Workout(7, listOf(benchSet, squatSet), "Силовая", null, day = start.toLocalDate(),
        startedAt = start, live = true)

    private fun finished() = Workout(7, listOf(benchSet, squatSet), "Силовая", null, day = start.toLocalDate(),
        startedAt = start, live = false, finishedAt = start.plusHours(1))

    private fun stateOf(workout: Workout, previous: Map<String, PreviousExercise>) = WorkoutState(
        list = listOf(workout), opened = workout.id, clock = clock,
        history = WorkoutHistory(workout.id, workout.day, previous, setOf(bench, squat)))

    private val earlier = PreviousExercise(start.toLocalDate().minusDays(7), listOf(PreviousSet("55", "8")))

    private fun newStar() = ui.onNode(hasContentDescription("Новое упражнение") and
        hasAnyAncestor(hasTestTag("glass-card") and hasAnyDescendant(hasText(bench))), useUnmergedTree = true)

    // region звёздочка

    @Test fun collapsedCardOfFirstTimeExerciseShowsStarWithoutText() {
        // Приседания записаны последними и раскрыты, жим свёрнут.
        val screen = ui.setScreenshotContent(ThemeMode.DARK, training = true) {
            WorkoutContent(stateOf(active(), emptyMap()), {})
        }
        newStar().assertExists()
        screen.captureScreen("workout-collapsed-first-time-star.png").recycle()
        ui.onAllNodesWithContentDescription("Новое упражнение", useUnmergedTree = true).assertCountEquals(1)
        ui.onAllNodesWithText("Впервые!", substring = true).assertCountEquals(1)
        ui.onNodeWithTag("first-time-badge", useUnmergedTree = true).assertExists()
    }

    @Test fun collapsedCardOfKnownExerciseHasNoStar() {
        val known = mapOf(bench to earlier, squat to earlier)
        ui.setContent { DiaryTheme(ThemeMode.DARK) { WorkoutContent(stateOf(active(), known), {}) } }
        ui.onAllNodesWithContentDescription("Новое упражнение", useUnmergedTree = true).assertCountEquals(0)
        ui.onAllNodesWithText("Впервые!", substring = true).assertCountEquals(0)
    }

    @Test fun onlyNewExerciseGetsStarWhenOtherIsKnown() {
        ui.setContent { DiaryTheme(ThemeMode.DARK) { WorkoutContent(stateOf(active(), mapOf(bench to earlier)), {}) } }
        ui.onAllNodesWithContentDescription("Новое упражнение", useUnmergedTree = true).assertCountEquals(0)
    }

    // endregion

    // region подсветка разминки

    @Test fun warmupSegmentUsesWarmupIconColorDark() = warmupSegment(ThemeMode.DARK, Color(0xFFE9C27A))

    @Test fun warmupSegmentUsesWarmupIconColorLight() = warmupSegment(ThemeMode.LIGHT, Color(0xFFB07A12))

    private fun warmupSegment(mode: ThemeMode, warm: Color) {
        val editing = benchSet.copy(warmup = true)
        val state = stateOf(finished().copy(sets = listOf(editing)), emptyMap()).copy(draft = editing, session = 7)
        val screen = ui.setScreenshotContent(mode, training = true) { WorkoutContent(state, {}) }
        val bounds = ui.onNodeWithTag("set-type").fetchSemanticsNode().boundsInRoot
        val shot = screen.captureScreen("workout-edit-warmup-${mode.name.lowercase()}.png")
        try {
            val y = bounds.center.y.roundToInt()
            assertPixel("Выбранный «Разминочный»", warm.toArgb(), shot.getPixel(bounds.right.roundToInt() - 12, y), 4)
            val work = shot.getPixel(bounds.left.roundToInt() + 12, y)
            assertTrue("Невыбранный «Рабочий» не жёлтый", abs(Pixel.red(work) - Pixel.red(warm.toArgb())) > 20 ||
                abs(Pixel.blue(work) - Pixel.blue(warm.toArgb())) > 20)
        } finally {
            shot.recycle()
        }
    }

    // endregion

    // region заливка без обводки

    @Test fun editorCountersAreSolidWithoutBorderDark() = editorCounters(ThemeMode.DARK)

    @Test fun editorCountersAreSolidWithoutBorderLight() = editorCounters(ThemeMode.LIGHT)

    private fun editorCounters(mode: ThemeMode) {
        val editing = benchSet.copy()
        val state = stateOf(finished().copy(sets = listOf(editing)), emptyMap()).copy(draft = editing, session = 7)
        val screen = ui.setScreenshotContent(mode, training = true) { WorkoutContent(state, {}) }
        val weight = card("Вес, кг")
        val reps = card("Повторы")
        val shot = screen.captureScreen("workout-edit-counters-${mode.name.lowercase()}.png")
        try {
            assertSolid(shot, weight, mode)
            assertSolid(shot, reps, mode)
        } finally {
            shot.recycle()
        }
    }

    @Test fun finishedWorkoutBlocksAreSolidWithoutBorderDark() = finishedBlocks(ThemeMode.DARK)

    @Test fun finishedWorkoutBlocksAreSolidWithoutBorderLight() = finishedBlocks(ThemeMode.LIGHT)

    private fun finishedBlocks(mode: ThemeMode) {
        val state = stateOf(finished(), mapOf(bench to earlier, squat to earlier))
        val screen = ui.setScreenshotContent(mode, training = true) { WorkoutContent(state, {}) }
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Длительность").fetchSemanticsNodes().isNotEmpty() }
        val times = card("Длительность")
        val exercise = card(squat)
        val shot = screen.captureScreen("workout-finished-${mode.name.lowercase()}.png")
        try {
            assertSolid(shot, times, mode)
            assertSolid(shot, exercise, mode)
        } finally {
            shot.recycle()
        }
    }

    private fun card(text: String) = ui.onAllNodes(hasTestTag("glass-card") and hasAnyDescendant(hasText(text)),
        useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot

    /** Край карточки не отличается от заливки, а заливка - общая карточка KiloKit поверх фона. */
    private fun assertSolid(shot: Bitmap, bounds: androidx.compose.ui.geometry.Rect, mode: ThemeMode) {
        val x = bounds.center.x.roundToInt()
        val top = bounds.top.roundToInt()
        val inner = shot.getPixel(x, top + 3)
        assertPixel("Край карточки", inner, shot.getPixel(x, top), 7)
        val fill = kiloCardColor(mode == ThemeMode.DARK).copy(alpha = .82f)
        val background = shot.getPixel(bounds.left.roundToInt() - 6, top + 3)
        assertPixel("Заливка карточки", fill.compositeOver(Color(background)).toArgb(), inner, 9)
    }

    private fun assertPixel(label: String, expected: Int, actual: Int, tolerance: Int) {
        val channels = listOf(Pixel::red, Pixel::green, Pixel::blue)
        assertTrue("$label: ожидался %08X, получен %08X".format(expected, actual),
            channels.all { abs(it(expected) - it(actual)) <= tolerance })
    }

    // endregion
}
