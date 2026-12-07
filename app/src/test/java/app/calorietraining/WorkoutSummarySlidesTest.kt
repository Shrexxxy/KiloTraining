package app.calorietraining

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class WorkoutSummarySlidesTest {
    @get:Rule val ui = createComposeRule()

    private val inDialog = hasAnyAncestor(isDialog())

    private fun openSummary() {
        val today = LocalDate.parse("2026-12-07")
        val clock = WorkoutTestClock().apply { set(today.atTime(20, 0).toString()) }
        val workouts = FoodStore(RuntimeEnvironment.getApplication(), clock = clock).use { store ->
            val past = store.fixture("Грудь и руки", "2026-12-01T18:00")
            val current = store.fixture("Грудь и руки", "2026-12-07T18:00")
            store.saveSet(past, SetDraft(exercise = "Сгибание рук молотком", weight = "20", reps = "8"))
            store.saveSet(current, SetDraft(exercise = "Сгибание рук молотком", weight = "24", reps = "8"))
            store.workouts()
        }
        val state = WorkoutState(list = workouts, opened = workouts.first().id, clock = clock)
        ui.setContent { MaterialTheme { WorkoutContent(state, {}) } }
        ui.awaitUntil(5_000) { ui.onAllNodesWithText("Итоги").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Итоги").performClick()
        ui.awaitUntil(5_000) { ui.onAllNodesWithText("Тренировка завершена").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun goTo(page: Int, heading: String) {
        ui.onNodeWithContentDescription("Страница $page из 4").performClick()
        ui.awaitUntil(5_000) { ui.onAllNodes(inDialog and hasText(heading)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun zoomRoundTrip(caption: String, close: () -> Unit) {
        openSummary()
        ui.onNodeWithText(caption).performClick()
        ui.awaitUntil(5_000) { ui.onAllNodesWithContentDescription("$caption, крупно").fetchSemanticsNodes().isNotEmpty() }
        close()
        ui.waitForIdle()
        ui.onAllNodesWithContentDescription("$caption, крупно").assertCountEquals(0)
        ui.onNodeWithText("Тренировка завершена").assertIsDisplayed()
    }

    @Test fun frontZoomClosesWithBack() = zoomRoundTrip("Спереди") { ui.onNodeWithText("Назад").performClick() }

    @Test fun backZoomClosesWithBack() = zoomRoundTrip("Сзади") { ui.onNodeWithText("Назад").performClick() }

    @Test fun zoomClosesWithCross() = zoomRoundTrip("Спереди") {
        ui.onNodeWithContentDescription("Закрыть вид").performClick()
    }

    @Test fun musclesTakeHalfOfSlide() {
        openSummary()
        val pager = ui.onNodeWithTag("summary-pager").getBoundsInRoot()
        val figures = ui.onAllNodesWithTag("muscle-figure-full").onLast().getBoundsInRoot()
        val pagerHeight = pager.bottom - pager.top
        val figuresHeight = figures.bottom - figures.top
        assertTrue("схемы $figuresHeight меньше половины слайда $pagerHeight", figuresHeight * 2 >= pagerHeight)
    }

    @Test fun recordKeepsWeightAndRepetitionsTogether() {
        openSummary()
        goTo(3, "Общий объём")
        ui.onAllNodes(inDialog and hasText("24\u00A0кг\u00A0×\u00A08", substring = true)).assertCountEquals(1)
        ui.onAllNodes(inDialog and hasText("Сгибание рук молотком", substring = true)).assertCountEquals(1)
    }

    @Test fun everySlideHasWorkoutBackdrop() {
        openSummary()
        ui.onNodeWithTag("summary-backdrop").assertExists()
        listOf(2 to "По сравнению с прошлым разом", 3 to "Общий объём", 4 to "Что дальше").forEach { (page, heading) ->
            goTo(page, heading)
            ui.onNodeWithTag("summary-backdrop").assertExists()
        }
    }

    @Test fun nextSlideActionsAreLarge() {
        openSummary()
        goTo(4, "Что дальше")
        listOf("Сохранить как шаблон", "Повторить в другой день").forEach { title ->
            val bounds = ui.onNode(inDialog and hasText(title)).assertIsDisplayed().getBoundsInRoot()
            ui.onNodeWithTag("summary-action-$title").getBoundsInRoot().let {
                assertTrue("карточка «$title» ${it.bottom - it.top} ниже 88 dp", it.bottom - it.top >= 88.dp)
            }
            assertTrue(bounds.right > bounds.left)
        }
    }
}
