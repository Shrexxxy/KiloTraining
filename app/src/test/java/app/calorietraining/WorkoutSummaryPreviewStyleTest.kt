package app.calorietraining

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
class WorkoutSummaryPreviewStyleTest {
    @get:Rule val ui = createComposeRule()

    @Test fun previewIsSolidWithoutBorderDark() = preview(ThemeMode.DARK)

    @Test fun previewIsSolidWithoutBorderLight() = preview(ThemeMode.LIGHT)

    private fun preview(mode: ThemeMode) {
        val start = LocalDateTime.parse("2026-11-30T18:00")
        val sets = listOf(SetDraft(1, "bench", "Жим штанги лёжа", "60", "8", doneAt = start.plusMinutes(3)))
        val workout = Workout(7, sets, "Силовая", null, day = start.toLocalDate(), startedAt = start, live = false,
            finishedAt = start.plusHours(1))
        val state = WorkoutState(list = listOf(workout), opened = workout.id, clock = WorkoutTestClock().apply { set("2026-11-30T18:30") })
        val screen = ui.setScreenshotContent(mode, training = true) { WorkoutContent(state, {}) }
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Итоги").fetchSemanticsNodes().isNotEmpty() }
        val bounds = ui.onAllNodes(hasTestTag("glass-card") and hasAnyDescendant(hasText("Итоги")), useUnmergedTree = true)
            .onFirst().fetchSemanticsNode().boundsInRoot
        val shot = screen.captureScreen("summary-preview-${mode.name.lowercase()}.png")
        try {
            val x = bounds.center.x.roundToInt()
            val top = bounds.top.roundToInt()
            val inner = shot.getPixel(x, top + 3)
            assertPixel("Край карточки", inner, shot.getPixel(x, top), 7)
            val fill = kiloCardColor(mode == ThemeMode.DARK).copy(alpha = .82f)
            val background = shot.getPixel(bounds.left.roundToInt() - 6, top + 3)
            assertPixel("Заливка карточки", fill.compositeOver(Color(background)).toArgb(), inner, 9)
        } finally {
            shot.recycle()
        }
    }

    private fun assertPixel(label: String, expected: Int, actual: Int, tolerance: Int) {
        val channels = listOf(Pixel::red, Pixel::green, Pixel::blue)
        assertTrue("$label: ожидался %08X, получен %08X".format(expected, actual),
            channels.all { abs(it(expected) - it(actual)) <= tolerance })
    }
}
