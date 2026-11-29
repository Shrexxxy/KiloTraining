package app.calorietraining

import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class MergedExerciseCardsScreenshotTest {
    @get:Rule val ui = createComposeRule()
    private val bench = "Жим штанги лёжа"
    private val start = LocalDateTime.parse("2026-11-23T19:05")

    @Test fun mergedDark() = capture(ThemeMode.DARK, "workout-merged-dark.png", false)
    @Test fun mergedLight() = capture(ThemeMode.LIGHT, "workout-merged-light.png", false)
    @Test fun separatedDark() = capture(ThemeMode.DARK, "workout-separated-dark.png", true)
    @Test fun separatedLight() = capture(ThemeMode.LIGHT, "workout-separated-light.png", true)

    private fun capture(mode: ThemeMode, filename: String, withOther: Boolean) {
        fun set(id: Long, group: String, exercise: String, kg: String, reps: String) =
            SetDraft(id, group, exercise, kg, reps, doneAt = start.plusMinutes(id))
        val sets = if (withOther) listOf(set(1, "A", bench, "40", "10"),
            set(2, "B", "Приседания со штангой", "60", "5"), set(3, "C", bench, "20", "2"))
        else listOf(set(1, "A", bench, "40", "10"), set(2, "B", bench, "20", "2"))
        val workout = Workout(1, sets, "Грудь", 20, day = start.toLocalDate(), startedAt = start, live = true)
        val clock = WorkoutTestClock().apply { set("2026-11-23T19:26:40") }
        ui.setScreenshotContent(mode, training = true) {
            WorkoutContent(WorkoutState(list = listOf(workout), opened = workout.id, clock = clock), {})
        }.captureScreen(filename)
    }
}
