package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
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
                history = WorkoutHistory(1, workout.day, history)), {})
        }.captureScreen("set-compare-$name-${mode.name.lowercase()}.png")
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
}
