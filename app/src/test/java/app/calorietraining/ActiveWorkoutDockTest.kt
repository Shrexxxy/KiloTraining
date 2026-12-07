package app.calorietraining

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h800dp")
class ActiveWorkoutDockTest {
    @get:Rule val ui = createComposeRule()

    private val start = LocalDateTime.of(2026, 12, 6, 18, 0)
    private val completedAt = start.plusSeconds(18)
    private val exercise = "Жим лёжа"
    private val planned = SetDraft(1, "press", exercise, "24", "8", planned = true)
    private var workout by mutableStateOf(Workout(1, listOf(planned), day = start.toLocalDate(), startedAt = start, live = true))
    private var now by mutableStateOf(start.plusSeconds(5))

    @Test fun timerIsInsetFromPanelEdge() {
        show()
        val timer = timerBounds("ВРЕМЯ")
        val panelLeft = ui.onNodeWithTag("workout-body").fetchSemanticsNode().boundsInRoot.left
        val inset = with(ui.density) { (timer.left - panelLeft).toDp() }
        assertTrue("Отступ колонки таймера: $inset", inset >= 14.dp)
    }

    @Test fun titlePositionIsStableWhenRestStartsAndTimeGrows() {
        show()
        timerText("0:05").assertIsDisplayed()
        val before = title(planned = true).fetchSemanticsNode().boundsInRoot.left
        startRest()
        timerText("0:42").assertIsDisplayed()
        val during = title(planned = false).fetchSemanticsNode().boundsInRoot.left
        ui.runOnIdle { now = completedAt.plusMinutes(12).plusSeconds(34) }
        timerText("12:34").assertIsDisplayed()
        val later = title(planned = false).fetchSemanticsNode().boundsInRoot.left
        val tolerance = with(ui.density) { 0.5.dp.toPx() }
        assertEquals("Начало названия в ОТДЫХ 0:42", before, during, tolerance)
        assertEquals("Начало названия в ОТДЫХ 12:34", before, later, tolerance)
    }

    @Test fun restTitleIsCloseToTimer() {
        show()
        startRest()
        val gap = title(planned = false).fetchSemanticsNode().boundsInRoot.left - timerBounds("ОТДЫХ").right
        assertTrue("Расстояние от таймера до названия: $gap px", gap in 0f..with(ui.density) { 22.dp.toPx() })
    }

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h800dp")
    fun timerTitleAndRecordButtonFitOnNarrowScreenWithLargerFont() {
        show(fontScale = 1.3f)
        startRest()
        ui.runOnIdle { now = completedAt.plusMinutes(59).plusSeconds(59) }
        val timer = timerText("59:59").assertIsDisplayed()
        val name = title(planned = false).assertIsDisplayed()
        val record = ui.onNodeWithTag("set-record").assertIsDisplayed().assertIsEnabled()
        val timerLayout = textLayout(timer)
        val titleLayout = textLayout(name)
        assertEquals(1, timerLayout.lineCount)
        assertEquals("59:59".length, timerLayout.getLineEnd(0, visibleEnd = true))
        val timerWidth = timer.fetchSemanticsNode().boundsInRoot.width
        assertTrue("Строка времени выходит за ширину $timerWidth px",
            timerLayout.getLineLeft(0) >= 0f && timerLayout.getLineRight(0) <= timerWidth)
        assertTrue(titleLayout.lineCount in 1..2)
        assertFalse(titleLayout.isLineEllipsized(titleLayout.lineCount - 1))
        assertTrue(timerBounds("ОТДЫХ").right <= name.fetchSemanticsNode().boundsInRoot.left)
        assertTrue(name.fetchSemanticsNode().boundsInRoot.right <= record.fetchSemanticsNode().boundsInRoot.left)
    }

    @Test fun screenshots393Dark() = captures(ThemeMode.DARK, 393)
    @Test fun screenshots393Light() = captures(ThemeMode.LIGHT, 393)

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h800dp")
    fun screenshots320Dark() = captures(ThemeMode.DARK, 320)

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h800dp")
    fun screenshots320Light() = captures(ThemeMode.LIGHT, 320)

    private fun captures(mode: ThemeMode, width: Int) {
        val shot = show(mode)
        val suffix = "$width-${mode.name.lowercase()}.png"
        timerText("0:05").assertIsDisplayed()
        shot.captureScreen("workout-dock-time-$suffix").recycle()
        startRest()
        timerText("0:42").assertIsDisplayed()
        shot.captureScreen("workout-dock-rest-$suffix").recycle()
    }

    private fun show(mode: ThemeMode = ThemeMode.DARK, fontScale: Float = 1f) =
        ui.setScreenshotContent(mode, training = true) {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalDiaryNavigationClearance provides DiaryNavigationClearance,
            ) { Content() }
        }

    @Composable
    private fun Content() {
        val clock = WorkoutTestClock().apply { set(now.toString()) }
        val state = WorkoutState(day = workout.day, list = listOf(workout), opened = workout.id, clock = clock)
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().padding(horizontal = 16.dp).testTag("workout-body")) {
                ActiveWorkoutBody(state, workout, now, "Сегодня", rememberLazyListState(), event = { event ->
                    check(event == WorkoutEvent.Complete(workout.id, requireNotNull(planned.id)))
                    workout = workout.copy(sets = listOf(planned.copy(planned = false, doneAt = completedAt)))
                    now = completedAt.plusSeconds(42)
                }, onMuscles = {}, onFinish = {})
            }
            DiaryNavigationBar("Тренировки", state, modifier = Modifier.align(Alignment.BottomCenter)) {}
        }
    }

    private fun startRest() {
        ui.onNodeWithTag("set-complete").performClick()
        timerText("ОТДЫХ").assertIsDisplayed()
    }

    private fun timerText(value: String) = ui.onNode(
        hasText(value) and !hasTestTag("nav-workout-timer"), useUnmergedTree = true,
    )

    private fun timerBounds(label: String) = timerText(label).fetchSemanticsNode().layoutInfo
        .let { node -> ui.runOnIdle { requireNotNull(node.parentInfo).coordinates.boundsInRoot() } }

    private fun title(planned: Boolean) = ui.onNode(
        hasText(if (planned) "Следующий · $exercise" else exercise) and
            hasAnyAncestor(hasTestTag(if (planned) "set-edit-planned" else "set-edit-free")),
        useUnmergedTree = true,
    )

    private fun textLayout(node: SemanticsNodeInteraction): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }
}
