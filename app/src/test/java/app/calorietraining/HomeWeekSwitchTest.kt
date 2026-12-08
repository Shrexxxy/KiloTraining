package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class HomeWeekSwitchTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val monday = LocalDate.of(2026, 12, 7)
    private val clock = WorkoutTestClock().apply { set("2026-12-09T19:11:00") }
    private val trainingButton = hasContentDescription("Статистика: тренировки")
    private val deficitButton = hasContentDescription("Статистика: дефицит")

    @Test fun trainingCardBodyDoesNotOpenProfileButButtonDoes() {
        showHome()
        waitFor(hasText("на этой неделе"))
        ui.onNodeWithText("на этой неделе", useUnmergedTree = true).performScrollTo().performTouchInput { click() }
        ui.waitForIdle()
        tab("Главная").assertIsSelected()
        ui.onNode(trainingButton).performScrollTo().performClick()
        tab("Профиль").assertIsSelected()
    }

    @Test fun deficitCardBodyDoesNotOpenProfileButButtonDoes() {
        seedProfile()
        FoodStore(app).use { it.meal(monday.plusDays(1), 1717) }
        showHome()
        waitFor(hasText("Белок в норме"))
        scrollToEnd()
        ui.onNodeWithText("Белок в норме", useUnmergedTree = true).performTouchInput { click() }
        ui.waitForIdle()
        tab("Главная").assertIsSelected()
        clickDeficitButton()
        tab("Профиль").assertIsSelected()
    }

    @Test fun buttonsKeepTouchTargetOfFortyEightDp() {
        showHome()
        waitFor(trainingButton)
        for (button in listOf(trainingButton, deficitButton)) {
            waitFor(button)
            val bounds = ui.onNode(button).performScrollTo().fetchSemanticsNode().boundsInRoot
            val density = ui.density.density
            assert(bounds.width / density >= 48f && bounds.height / density >= 48f) { "кнопка меньше 48 dp: $bounds" }
        }
    }

    @Test fun deficitCardIsNamedDeficitNotWeek() {
        showHome()
        waitFor(hasText("За неделю нет записей еды"))
        ui.onNodeWithText("Дефицит").assertExists()
        ui.onAllNodesWithText("Неделя").assertCountEquals(0)
    }

    @Test fun switchIsGoneOnMonday() = assertNoSwitch("2026-12-07")

    @Test fun switchIsGoneOnTuesday() = assertNoSwitch("2026-12-08")

    private fun assertNoSwitch(day: String) {
        clock.set("${day}T19:11:00")
        showHome()
        waitFor(hasText("За неделю нет записей еды"))
        ui.onAllNodesWithText("Эта неделя").assertCountEquals(0)
        ui.onAllNodesWithText("Прошлая неделя").assertCountEquals(0)
    }

    @Test fun mondayShowsLastWeekOnBothCardsWithoutSwitch() {
        clock.set("2026-12-07T19:11:00")
        seedProfile()
        FoodStore(app).use {
            it.meal(monday.minusDays(5), 1717)
            it.meal(monday, 3000)
            it.completedWorkout(monday.minusDays(4))
        }
        showHome()
        waitFor(hasText("−810 ккал"))
        ui.awaitUntil(10_000) {
            ui.onAllNodes(hasContentDescription("03.12, 1 тренировка"), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("30.11–06.12", useUnmergedTree = true).fetchSemanticsNodes().size == 2 }
        ui.onAllNodesWithText("30.11–06.12", useUnmergedTree = true).assertCountEquals(2)
        ui.onNodeWithText("на прошлой неделе", useUnmergedTree = true).assertExists()
        ui.onAllNodesWithText("Итог появится завтра").assertCountEquals(0)
        ui.onAllNodesWithText("Дефицит").assertCountEquals(1)
        ui.onNodeWithText("Итог недели").assertExists()
        ui.onAllNodesWithContentDescription("07.12", substring = true, useUnmergedTree = true).assertCountEquals(0)
        for (marker in listOf("сегодня", "будущий день", "день не завершён")) {
            ui.onAllNodes(hasContentDescription(marker, substring = true), useUnmergedTree = true).assertCountEquals(0)
        }
        ui.onAllNodes(hasText("Последняя тренировка", substring = true), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun tuesdayShowsCurrentWeekWithLastWorkoutLine() {
        clock.set("2026-12-08T19:11:00")
        seedProfile()
        FoodStore(app).use { it.completedWorkout(monday) }
        showHome()
        waitFor(hasText("на этой неделе"))
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("07.12–13.12", useUnmergedTree = true).fetchSemanticsNodes().size == 2 }
        ui.onAllNodesWithText("07.12–13.12", useUnmergedTree = true).assertCountEquals(2)
        ui.awaitUntil(10_000) {
            ui.onAllNodes(hasContentDescription("07.12, 1 тренировка"), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNode(hasText("Последняя тренировка", substring = true), useUnmergedTree = true).assertExists()
    }

    @Test fun totalCounterSitsOnTheRightOfTheSameRow() {
        FoodStore(app).use {
            it.completedWorkout(monday.minusDays(20))
            it.completedWorkout(monday.minusDays(10))
            it.completedWorkout(monday.minusDays(5))
            it.completedWorkout(monday.plusDays(1))
        }
        showHome()
        waitFor(hasText("всего"))
        val card = hasTestTag("glass-card") and hasAnyDescendant(hasText("Тренировка"))
        ui.onAllNodes(hasText("всего 4")).assertCountEquals(0)
        val total = ui.onNode(hasText("4") and hasAnyAncestor(card), useUnmergedTree = true)
        val week = ui.onNode(hasText("1") and hasAnyAncestor(card), useUnmergedTree = true)
        val caption = ui.onNode(hasText("всего") and hasAnyAncestor(card), useUnmergedTree = true)
        total.assertExists(); caption.assertExists()
        val cardBounds = ui.onAllNodes(card, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
        val totalBounds = total.fetchSemanticsNode().boundsInRoot
        val weekBounds = week.fetchSemanticsNode().boundsInRoot
        val density = ui.density.density
        assert(kotlin.math.abs(cardBounds.right - 16 * density - totalBounds.right) < 3 * density) {
            "число «всего» не у правого края: $totalBounds в $cardBounds"
        }
        assert(kotlin.math.abs(totalBounds.center.y - weekBounds.center.y) < 2 * density) {
            "числа не на одной строке: $totalBounds и $weekBounds"
        }
        assert(totalBounds.left > weekBounds.right) { "число «всего» должно быть правее числа недели" }
    }

    @Test fun mondayTrainingButtonOpensProfileOnLastWeekWindow() {
        clock.set("2026-12-07T19:11:00")
        showHome()
        waitFor(hasText("За неделю нет записей еды"))
        ui.onNode(trainingButton).performScrollTo().performClick()
        tab("Профиль").assertIsSelected()
        val list = ui.onNode(hasScrollToIndexAction())
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("нет тренировок").fetchSemanticsNodes().isNotEmpty() }
        list.performScrollToIndex(0)
        ui.onNodeWithText("7 дней").assertIsSelected()
        ui.onNodeWithText("30.11–06.12.2026").assertIsDisplayed()
    }

    @Test fun mondayDeficitButtonOpensProfileOnLastWeekWindow() {
        clock.set("2026-12-07T19:11:00")
        showHome()
        waitFor(hasText("За неделю нет записей еды"))
        clickDeficitButton()
        tab("Профиль").assertIsSelected()
        val list = ui.onNode(hasScrollToIndexAction())
        val myData = hasTestTag("glass-card") and hasAnyDescendant(hasText("Мои данные"))
        ui.awaitUntil(10_000) {
            ui.onNodeWithText("Дефицит").isDisplayed() &&
                !ui.onNode(myData, useUnmergedTree = true).isDisplayed() &&
                !ui.onNodeWithContentDescription("Настройки").isDisplayed()
        }
        list.performScrollToIndex(0)
        ui.onNodeWithText("7 дней").assertIsSelected()
        ui.onNodeWithText("30.11–06.12.2026").assertIsDisplayed()
    }

    @Test fun tuesdayButtonOpensProfileOnCurrentWeek() {
        clock.set("2026-12-08T19:11:00")
        showHome()
        waitFor(hasText("За неделю нет записей еды"))
        ui.onNode(trainingButton).performScrollTo().performClick()
        tab("Профиль").assertIsSelected()
        val list = ui.onNode(hasScrollToIndexAction())
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("нет тренировок").fetchSemanticsNodes().isNotEmpty() }
        list.performScrollToIndex(0)
        ui.onNodeWithText("7 дней").assertIsSelected()
        ui.onNodeWithText("07.12–13.12.2026").assertIsDisplayed()
    }

    @Test fun snapshotOfMonday() {
        seedProfile()
        FoodStore(app).use {
            it.meal(monday.minusDays(5), 1717)
            it.meal(monday.plusDays(1), 2000)
            it.completedWorkout(monday.minusDays(5))
            it.completedWorkout(monday.plusDays(1))
        }
        clock.set("2026-12-07T19:11:00")
        val screen = showHome()
        waitFor(hasText("−810 ккал"))
        screen.captureScreen("home-week-monday-086-monday.png").recycle()
    }

    @Test fun snapshotOfTuesday() {
        seedProfile()
        FoodStore(app).use {
            it.meal(monday, 1717)
            it.completedWorkout(monday)
        }
        clock.set("2026-12-08T19:11:00")
        val screen = showHome()
        waitFor(hasText("−810 ккал"))
        screen.captureScreen("home-week-monday-086-tuesday.png").recycle()
    }

    /** Без прокрутки до конца кнопка оказывается под плавающей навигацией, и нажатие попадает во вкладку. */
    private fun scrollToEnd() {
        ui.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(); swipeUp() }
    }

    private fun clickDeficitButton() {
        scrollToEnd()
        ui.onNode(deficitButton).performClick()
    }

    private fun showHome() = ui.setScreenshotContent(ThemeMode.LIGHT) { DiaryApp(ThemeMode.LIGHT, clock, {}) }

    private fun tab(title: String) = ui.onNode(hasText(title) and isSelectable())

    private fun waitFor(matcher: SemanticsMatcher) {
        ui.awaitUntil(10_000) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun seedProfile() {
        FoodStore(app).use {
            it.saveOnboarding(UserProfile(Sex.MALE, 2001, 182, ActivityLevel.LIGHT, GoalKind.LOSE),
                Measurement(monday.minusDays(40), "82"), DailyGoals(2150, MacroGoals(139, 66, 250)))
        }
    }

    private fun FoodStore.meal(day: LocalDate, calories: Int) {
        save(day, FoodDraft(name = "Обед", energy = calories.toString(), macros = Macros(protein = "150")))
    }

    private fun FoodStore.completedWorkout(day: LocalDate) {
        saveSet(newWorkout(day), SetDraft(exercise = "Присед", reps = "10"))
    }
}
