package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class WorkoutSummaryScreenshotTest {
    @get:Rule val ui = createComposeRule()

    @Test fun light() = capture(ThemeMode.LIGHT, 1f)
    @Test fun dark() = capture(ThemeMode.DARK, 1f)
    @Test fun lightLarge() = capture(ThemeMode.LIGHT, 2f)
    @Test fun darkLarge() = capture(ThemeMode.DARK, 2f)

    private fun capture(mode: ThemeMode, scale: Float) {
        val start = LocalDateTime.parse("2026-11-29T18:10")
        val sets = listOf(
            SetDraft(1, "bench", "Жим штанги лёжа", "60", "15"),
            SetDraft(2, "row", "Подъём гантелей на бицепс", "20", "8"),
        )
        val (workout, history) = FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            for (week in 3L downTo 0L) {
                val id = store.fixture("Грудь и руки", start.minusWeeks(week).toString())
                store.saveSet(id, sets[0].copy(id = null, reps = if (week == 0L) "15" else (11 - week).toString()))
                store.saveSet(id, sets[1].copy(id = null,
                    weight = if (week == 0L) "20" else "22", reps = if (week == 0L) "8" else "10"))
            }
            val history = store.workouts()
            history.first().copy(minutes = 58, finishedAt = start.plusMinutes(58)) to history
        }
        val screen = ui.setScreenshotContent(mode, training = true) {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                WorkoutContent(WorkoutState(list = listOf(workout) + history.drop(1), opened = workout.id), {})
            }
        }
        val suffix = "${mode.name.lowercase()}-${scale.toInt()}.png"
        ui.onNodeWithText("Итоги").assertIsDisplayed()
        ui.awaitUntil(5_000) { ui.onAllNodesWithText("1 лучше").fetchSemanticsNodes().isNotEmpty() }
        screen.captureScreen("summary-view-$suffix")
        ui.onNodeWithText("Итоги").performClick()
        listOf("Тренировка завершена", "По сравнению с прошлым разом", "Общий объём").forEachIndexed { page, title ->
            ui.awaitUntil(5_000) { ui.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText(title).assertIsDisplayed()
            ui.onNodeWithText("Дальше").assertIsDisplayed()
            if (page == 0) {
                ui.onNodeWithText("Вспомогательная").assertDoesNotExist()
                // Прокрутка до конца слайда: фигура целиком над закреплённой кнопкой.
                ui.onAllNodesWithTag("muscle-figure-full").onLast().performScrollTo()
                val figure = ui.onAllNodesWithTag("muscle-figure-full").onLast().fetchSemanticsNode().boundsInWindow
                val button = ui.onNodeWithText("Дальше").fetchSemanticsNode().boundsInWindow
                assertTrue("фигура ${figure.bottom} ниже кнопки ${button.top}", figure.bottom <= button.top)
                assertTrue("фигура ${figure.top} выше экрана", figure.top >= 0f)
            }
            screen.captureScreen("summary-${page + 1}-$suffix", includeDialog = true)
            if (page < 2) ui.onNodeWithText("Дальше").performClick()
        }
    }

    @Test
    @Config(qualifiers = "ru-rRU-w393dp-h850dp")
    fun mixedFirstTimeLight() = firstTimeComparison(ThemeMode.LIGHT, 393, mixed = true)

    @Test
    @Config(qualifiers = "ru-rRU-w393dp-h850dp")
    fun allFirstTimeDark() = firstTimeComparison(ThemeMode.DARK, 393, mixed = false)

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h800dp")
    fun mixedFirstTimeNarrowDark() = firstTimeComparison(ThemeMode.DARK, 320, mixed = true)

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h800dp")
    fun allFirstTimeNarrowLight() = firstTimeComparison(ThemeMode.LIGHT, 320, mixed = false)

    private fun firstTimeComparison(mode: ThemeMode, width: Int, mixed: Boolean) {
        val start = LocalDateTime.parse("2026-11-29T18:10")
        val bench = SetDraft(group = "bench", exercise = "Жим штанги лёжа", weight = "60", reps = "8")
        val row = SetDraft(group = "row", exercise = "Тяга гантели одной рукой", weight = "20", reps = "10")
        val history = FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            if (mixed) {
                val past = store.fixture("Прошлая", start.minusDays(2).toString())
                store.saveSet(past, bench.copy(weight = "50"))
            }
            val today = store.fixture("Спина и грудь", start.toString())
            store.saveSet(today, bench)
            store.saveSet(today, row)
            store.workouts()
        }
        val state = WorkoutState(list = history, opened = history.first().id)
        val screen = ui.setScreenshotContent(mode, training = true) { WorkoutContent(state, {}) }
        ui.onNodeWithText("Итоги").performClick()
        ui.awaitUntil(5_000) { ui.onAllNodesWithText("Тренировка завершена").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Дальше").performClick()
        ui.awaitUntil(5_000) { ui.onAllNodesWithTag("summary-first-time").fetchSemanticsNodes().isNotEmpty() }
        val title = if (mixed) "mixed" else "all"
        screen.captureScreen("first-time-summary-$title-$width-${mode.name.lowercase()}.png", includeDialog = true).recycle()
    }
}
