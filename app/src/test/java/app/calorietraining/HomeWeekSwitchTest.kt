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

    @Test fun thisWeekIsSelectedByDefault() {
        showHome()
        waitFor(hasText("За неделю нет записей еды"))
        ui.onNodeWithText("Эта неделя").assertIsSelected()
        ui.onNodeWithText("Прошлая неделя").assertIsNotSelected()
        ui.onAllNodesWithText("07.12–13.12", useUnmergedTree = true).assertCountEquals(2)
    }

    @Test fun lastWeekShowsPreviousWeekOnBothCards() {
        seedProfile()
        FoodStore(app).use {
            it.meal(monday.minusDays(5), 1717)
            it.meal(monday.plusDays(1), 2000)
            it.completedWorkout(monday.minusDays(5))
            it.completedWorkout(monday.plusDays(1))
        }
        showHome()
        waitFor(hasText("−527 ккал"))
        ui.awaitUntil(10_000) {
            ui.onAllNodes(hasContentDescription("08.12, 1 тренировка"), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        ui.onNodeWithText("Прошлая неделя").performClick()
        ui.onNodeWithText("Прошлая неделя").assertIsSelected()
        waitFor(hasText("−810 ккал"))
        ui.awaitUntil(10_000) {
            ui.onAllNodes(hasContentDescription("02.12, 1 тренировка"), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        ui.onAllNodesWithText("30.11–06.12", useUnmergedTree = true).assertCountEquals(2)
        ui.onNodeWithText("на прошлой неделе", useUnmergedTree = true).assertExists()
        ui.onNodeWithContentDescription("02.12, 1 тренировка", useUnmergedTree = true).assertExists()
        ui.onNodeWithContentDescription("02.12, дефицит −810 ккал", useUnmergedTree = true).assertExists()
        ui.onAllNodesWithContentDescription("08.12", substring = true, useUnmergedTree = true).assertCountEquals(0)
        ui.onNodeWithText("−527 ккал").assertDoesNotExist()
        for (marker in listOf("сегодня", "будущий день", "день не завершён")) {
            ui.onAllNodes(hasContentDescription(marker, substring = true), useUnmergedTree = true).assertCountEquals(0)
        }
    }

    @Test fun lastWeekButtonOpensProfileOnLastWeekWindow() {
        showHome()
        waitFor(hasText("За неделю нет записей еды"))
        ui.onNodeWithText("Прошлая неделя").performClick()
        waitFor(hasText("30.11–06.12", substring = true))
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

    @Test fun thisWeekButtonOpensProfileOnCurrentWeek() {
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

    @Test fun lastWeekChoiceSurvivesSwitchingTabs() {
        showHome()
        waitFor(hasText("За неделю нет записей еды"))
        ui.onNodeWithText("Прошлая неделя").performClick()
        waitFor(hasText("30.11–06.12", substring = true))
        tab("Питание").performClick()
        waitFor(hasText("Завтрак"))
        tab("Главная").performClick()
        waitFor(hasText("За неделю нет записей еды"))
        ui.onNodeWithText("Прошлая неделя").assertIsSelected()
        ui.onAllNodesWithText("30.11–06.12", useUnmergedTree = true).assertCountEquals(2)
    }

    @Test fun snapshotsOfBothWeeks() {
        seedProfile()
        FoodStore(app).use {
            it.meal(monday.minusDays(5), 1717)
            it.meal(monday.plusDays(1), 2000)
            it.completedWorkout(monday.minusDays(5))
            it.completedWorkout(monday.plusDays(1))
        }
        val screen = showHome()
        waitFor(hasText("−527 ккал"))
        screen.captureScreen("home-week-switch-this.png").recycle()
        ui.onNodeWithText("Прошлая неделя").performClick()
        waitFor(hasText("−810 ккал"))
        screen.captureScreen("home-week-switch-last.png").recycle()
    }

    @Test fun lastWorkoutLineIsHiddenOnLastWeek() {
        seedProfile()
        FoodStore(app).use { it.completedWorkout(monday.plusDays(1)) }
        showHome()
        waitFor(hasText("на этой неделе"))
        ui.onNode(hasText("Последняя тренировка", substring = true), useUnmergedTree = true).assertExists()
        ui.onNodeWithText("Прошлая неделя").performClick()
        waitFor(hasText("на прошлой неделе"))
        ui.onAllNodes(hasText("Последняя тренировка", substring = true), useUnmergedTree = true).assertCountEquals(0)
        ui.onNodeWithText("Эта неделя").performClick()
        waitFor(hasText("Последняя тренировка", substring = true))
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
