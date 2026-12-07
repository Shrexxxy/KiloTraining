package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class CopiedMealNoticeRecreationTest {
    @get:Rule val ui = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Moscow")
    private val today = LocalDate.of(2026, 3, 10)
    private val clock = Clock.fixed(today.atTime(12, 0).atZone(zone).toInstant(), zone)
    private val notice = "Добавлено на завтра, 11 мар."

    @Test fun noticeIsShownOnceAndNotAgainAfterRecreation() {
        FoodStore(app, clock = clock).use { it.save(today, FoodDraft(name = "Овсянка", energy = "210", meal = Meal.BREAKFAST)) }
        val model = FoodViewModel(app, Dispatchers.IO, { null }, clock) { emptyList() }
        val restored = StateRestorationTester(ui)
        restored.setContent {
            CompositionLocalProvider(LocalDiaryNavigationClearance provides DiaryNavigationClearance) {
                FoodContent(model.uiState.collectAsState().value, model::onEvent, onDaySwipe = model::swipeDay)
            }
        }
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Повторить").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Повторить").performClick()
        ui.onNode(hasText("Добавить", substring = true) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(notice).fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithText(notice).assertCountEquals(1)

        restored.emulateSavedInstanceStateRestore()
        ui.waitForIdle()
        repeat(24) {
            ui.mainClock.advanceTimeBy(500)
            ui.waitForIdle()
            ui.onAllNodesWithText(notice).assertCountEquals(0)
        }
    }
}
