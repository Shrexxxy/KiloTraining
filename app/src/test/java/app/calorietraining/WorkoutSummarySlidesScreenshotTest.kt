package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class WorkoutSummarySlidesScreenshotTest {
    @get:Rule val ui = createComposeRule()

    @Test fun darkSlides() = capture(ThemeMode.DARK)
    @Test fun lightSlides() = capture(ThemeMode.LIGHT)

    private fun capture(mode: ThemeMode) {
        val suffix = mode.name.lowercase()
        val workouts = FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            for ((week, weight) in listOf(3L to "16", 2L to "18", 1L to "20", 0L to "24")) {
                val id = store.fixture("Грудь и руки", java.time.LocalDateTime.parse("2026-12-07T18:00").minusWeeks(week).toString())
                store.saveSet(id, SetDraft(exercise = "Сгибание рук молотком", weight = weight, reps = "8"))
                store.saveSet(id, SetDraft(exercise = "Жим штанги лёжа", weight = "60", reps = (10 + week).toString()))
            }
            store.workouts()
        }
        val state = WorkoutState(list = workouts, opened = workouts.first().id)
        val screen = ui.setScreenshotContent(mode, training = true) { WorkoutContent(state, {}) }
        ui.awaitUntil(5_000) { ui.onAllNodesWithText("Итоги").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Итоги").performClick()
        listOf("Тренировка завершена", "По сравнению с прошлым разом", "Общий объём", "Что дальше").forEachIndexed { index, title ->
            ui.awaitUntil(5_000) { ui.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
            ui.waitForIdle()
            screen.captureScreen("slides-083-${index + 1}-$suffix.png", includeDialog = true).recycle()
            if (index < 3) ui.onNodeWithText("Дальше").performClick()
        }
        ui.onNodeWithContentDescription("Страница 1 из 4").performClick()
        ui.awaitUntil(5_000) { ui.onAllNodesWithText("Спереди").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Спереди").performClick()
        ui.awaitUntil(5_000) { ui.onAllNodesWithContentDescription("Спереди, крупно").fetchSemanticsNodes().isNotEmpty() }
        screen.captureScreen("slides-083-front-zoom-$suffix.png", includeDialog = true).recycle()
    }
}
