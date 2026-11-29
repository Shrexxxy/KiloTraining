package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class SetEntryScreenshotTest {
    @get:Rule val ui = createComposeRule()

    @Test fun editorsOnTrainingBackground() {
        val day = LocalDate.of(2026, 11, 23)
        val bench = SetDraft(id = 1, group = "bench", exercise = "Жим штанги лёжа", weight = "61,25", reps = "8")
        val workout = Workout(7, listOf(bench), day = day)
        val state = WorkoutState(list = listOf(workout), opened = workout.id, session = workout.id)
        val previous = PreviousExercise(day.minusDays(2), listOf(PreviousSet("60", "10", warmup = true)))
        val cases = listOf(
            "new-exercise" to state.copy(draft = SetDraft()),
            "catalog-exercise" to state.copy(draft = SetDraft(exercise = "Жим Арнольда", weight = "12", reps = "8")),
            "new-set" to state.copy(draft = bench.copy(id = null), previous = previous),
            "edit-set" to state.copy(draft = bench),
        )
        var scene by mutableStateOf(cases.first().second)
        var theme by mutableStateOf(ThemeMode.DARK)
        var fontScale by mutableStateOf(1f)
        val capture = ui.setScreenshotContent({ theme }, training = true) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                WorkoutContent(scene, {})
            }
        }
        for ((name, editor) in cases) {
            for (mode in listOf(ThemeMode.DARK, ThemeMode.LIGHT)) {
                for (scale in listOf(1, 2)) {
                    ui.runOnIdle {
                        scene = editor
                        theme = mode
                        fontScale = scale.toFloat()
                    }
                    capture.captureScreen("set-entry-$name-${mode.name.lowercase()}-$scale.png")
                }
            }
        }
    }
}
