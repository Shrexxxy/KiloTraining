package app.calorietraining

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
class WeekDeficitScreenTest {
    @get:Rule val ui = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val monday = LocalDate.of(2026, 12, 7)
    private var clock by mutableStateOf(clockAt(monday.plusDays(3)))
    private var renderHistory by mutableStateOf(false)
    private val profile = UserProfile(Sex.MALE, 2001, 182, ActivityLevel.LIGHT, GoalKind.LOSE)

    @Test fun mondayUsesLastWeekOnBothCards() {
        clock = clockAt(monday)
        show()
        visible("Дефицит")
        ui.onAllNodesWithText("30.11–06.12", useUnmergedTree = true).assertCountEquals(2)
        ui.onAllNodesWithText("07.12–13.12", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun mondayShowsFinishedLastWeekWithoutWaitingForTomorrow() {
        clock = clockAt(monday)
        seedProfile()
        FoodStore(app).use { it.meal(monday.minusDays(1), 1400) }
        show()
        visible("−1 127 ккал")
        ui.onAllNodesWithText("Итог появится завтра").assertCountEquals(0)
        ui.onNodeWithContentDescription("06.12, дефицит −1 127 ккал", useUnmergedTree = true).assertExists()
        for (marker in listOf("сегодня", "будущий день", "день не завершён")) {
            ui.onAllNodes(hasContentDescription(marker, substring = true), useUnmergedTree = true).assertCountEquals(0)
        }
    }

    @Test fun mondayDoesNotCountTodayInLastWeekAndTuesdayUsesMondayFood() {
        clock = clockAt(monday)
        seedProfile()
        FoodStore(app).use {
            it.meal(monday.minusDays(7), 1387)
            it.meal(monday, 3047)
            it.completedWorkout(monday.minusDays(7))
            it.completedWorkout(monday)
        }
        show()
        visible("−1 140 ккал")
        ui.onAllNodesWithText("30.11–06.12", useUnmergedTree = true).assertCountEquals(2)
        val training = hasAnyAncestor(hasTestTag("glass-card") and hasAnyDescendant(hasText("Тренировка")))
        ui.onNode(training and hasText("1"), useUnmergedTree = true).assertExists()
        ui.onNode(training and hasText("2"), useUnmergedTree = true).assertExists()
        ui.onNode(training and hasText("на прошлой неделе"), useUnmergedTree = true).assertExists()
        ui.onNodeWithContentDescription("30.11, 1 тренировка", useUnmergedTree = true).assertExists()
        ui.onNodeWithContentDescription("07.12, сегодня, 1 тренировка", useUnmergedTree = true).assertDoesNotExist()
        showHistory()
        ui.onNodeWithText("Дефицит по дням").assertIsDisplayed()
        ui.onNodeWithText("07.12–13.12").assertIsDisplayed()
        ui.headerBack()

        ui.runOnIdle { clock = clockAt(monday.plusDays(1)) }
        visible("+520 ккал")
        ui.onAllNodesWithText("07.12–13.12", useUnmergedTree = true).assertCountEquals(2)
        ui.onNode(training and hasText("на этой неделе"), useUnmergedTree = true).assertExists()
        ui.onNodeWithContentDescription("08.12, сегодня, день не завершён", useUnmergedTree = true).assertExists()
        ui.onNodeWithContentDescription("08.12, сегодня, тренировок нет", useUnmergedTree = true).assertExists()
    }

    @Test fun dayChangeMovesHomeBetweenWeeksWithoutRestart() {
        clock = clockAt(monday.minusDays(1))
        show()
        visible("Дефицит")
        ui.onAllNodesWithText("30.11–06.12", useUnmergedTree = true).assertCountEquals(2)
        ui.onNodeWithText("на этой неделе", useUnmergedTree = true).assertExists()
        ui.onNodeWithContentDescription("06.12, сегодня, тренировок нет", useUnmergedTree = true).assertExists()

        ui.runOnIdle { clock = clockAt(monday) }
        ui.awaitUntil(10_000) {
            ui.onAllNodesWithText("на прошлой неделе").fetchSemanticsNodes().isNotEmpty() &&
                ui.onAllNodesWithText("30.11–06.12", useUnmergedTree = true).fetchSemanticsNodes().size == 2
        }
        ui.onAllNodes(hasContentDescription("сегодня", substring = true), useUnmergedTree = true).assertCountEquals(0)

        ui.runOnIdle { clock = clockAt(monday.plusDays(1)) }
        ui.awaitUntil(10_000) {
            ui.onAllNodesWithText("на этой неделе").fetchSemanticsNodes().isNotEmpty() &&
                ui.onAllNodesWithText("07.12–13.12", useUnmergedTree = true).fetchSemanticsNodes().size == 2
        }
    }

    @Test fun weekTotalCaptionOnlyOnHomeCard() {
        seedProfile()
        FoodStore(app).use { it.meal(monday, 1717) }
        show()
        visible("Итог недели")
        ui.onAllNodesWithText("Дефицит").assertCountEquals(1)
        visible("−810 ккал")
        showHistory()
        ui.onNodeWithText("Дефицит по дням").assertIsDisplayed()
        ui.onAllNodesWithText("Итог недели").assertCountEquals(0)
        ui.onAllNodesWithText("Дефицит").onFirst().assertExists()
    }

    @Test fun surplusCaptionIsWeekTotalOnHomeAndSurplusInHistory() {
        seedProfile()
        FoodStore(app).use { it.meal(monday, 3527) }
        show()
        visible("Итог недели")
        visible("+1 000 ккал")
        ui.onAllNodesWithText("Профицит").assertCountEquals(0)
        ui.onAllNodesWithText("Дефицит").assertCountEquals(1)
        showHistory()
        ui.onAllNodesWithText("Профицит").onFirst().assertExists()
    }

    @Test fun mondayLight() = mondaySnapshot(ThemeMode.LIGHT)
    @Test fun mondayDark() = mondaySnapshot(ThemeMode.DARK)

    private fun mondaySnapshot(mode: ThemeMode) {
        clock = clockAt(monday)
        FoodStore(app).use { it.completedWorkout(monday) }
        val screen = show(mode)
        visible("За неделю нет записей еды")
        screen.captureScreen("home-week-monday-${mode.name.lowercase()}.png").recycle()
    }

    @Test fun futureWorkoutsCountOnlyWhenTheirDateArrives() {
        val today = LocalDate.now(clock)
        val tomorrow = today.plusDays(1)
        FoodStore(app).use {
            it.completedWorkout(today.minusDays(40))
            it.completedWorkout(today)
            it.completedWorkout(tomorrow)
            it.completedWorkout(tomorrow.plusWeeks(1))
        }
        val screen = show()
        visible("2")
        visible("1")
        ui.onNodeWithContentDescription("10.12, сегодня, 1 тренировка").assertExists()
        val trainingCard = hasTestTag("glass-card") and hasAnyDescendant(hasText("Тренировка"))
        ui.onNode(hasContentDescription("11.12, будущий день") and hasAnyAncestor(trainingCard),
            useUnmergedTree = true).assertExists()
        visible("Последняя тренировка: ${today.caption()}")
        screen.captureScreen("home-week-future-workout-before.png").recycle()

        ui.runOnIdle { clock = clockAt(tomorrow) }
        visible("3")
        visible("2")
        ui.onNodeWithContentDescription("11.12, сегодня, 1 тренировка").assertExists()
        visible("Последняя тренировка: ${tomorrow.caption()}")
        screen.captureScreen("home-week-future-workout-on-date.png").recycle()
    }

    @Test fun noProfileExplainsUnknownDeficitOnHomeAndInHistory() {
        FoodStore(app).use { it.meal(monday, 1400) }
        show()
        visible("Заполните анкету, чтобы считать дефицит")
        showHistory()
        ui.onNodeWithText("Дефицит по дням").assertIsDisplayed()
        ui.onNodeWithText("Заполните анкету, чтобы считать дефицит").assertIsDisplayed()
        ui.onNodeWithText("Нет данных о норме белка").assertIsDisplayed()
        ui.onNodeWithText("г жира", substring = true).assertDoesNotExist()
    }

    @Test fun emptyWeekExplainsMissingFoodOnHomeAndInHistory() {
        show()
        visible("За неделю нет записей еды")
        showHistory()
        ui.onNodeWithText("Дефицит по дням").assertIsDisplayed()
        ui.onNodeWithContentDescription("07.12, нет записей еды").assertIsDisplayed()
        ui.onNodeWithContentDescription("13.12, будущий день").assertIsDisplayed()
        ui.onAllNodesWithText("Нет записей о еде. День не учитывается в статистике.")
            .onFirst().assertIsDisplayed().assert(!hasClickAction())
    }

    @Test fun savesWeightAndUsesItWhenTheFoodDayIsFinished() {
        clock = clockAt(monday.plusDays(1))
        seedProfile(monday.plusDays(2))
        FoodStore(app).use {
            it.meal(monday, 2200)
            it.meal(monday.plusDays(1), 2200)
        }
        show()
        visible("Нужен вес за день записи еды или раньше")
        ui.onNodeWithContentDescription("07.12, дефицит неизвестен", useUnmergedTree = true).assertExists()
        visible("Записать вес").performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("82")
        ui.onNodeWithText("Сохранить").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("82 кг").fetchSemanticsNodes().isNotEmpty() }
        visible("Нужен вес за день записи еды или раньше")
        ui.runOnIdle { clock = clockAt(monday.plusDays(2)) }
        visible("−327 ккал")
        showHistory()
        ui.onNodeWithText("−327 ккал").assertIsDisplayed()
    }

    @Test fun balanceIsNeutralAndHasNoFatEstimate() {
        seedProfile()
        FoodStore(app).use { it.meal(monday, 2527) }
        show()
        visible("Итог недели")
        visible("0 ккал")
        ui.onNodeWithContentDescription("07.12, баланс, 0 ккал", useUnmergedTree = true).assertExists()
        ui.onNodeWithText("г жира", substring = true).assertDoesNotExist()
    }

    @Test fun questionnaireStillOpensFromProfile() {
        OnboardingSettings(app).skipped = true
        ui.setScreenshotContent(ThemeMode.LIGHT) { DiaryApp(ThemeMode.LIGHT, {}) }
        ui.onNode(hasText("Профиль") and isSelectable()).performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Дефицит").fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Пересчитать цель"))
        ui.onNodeWithText("Пересчитать цель").performClick()
        ui.awaitUntil(10_000) { ui.onNodeWithText("Ваша цель").isDisplayed() }
    }

    @Test fun deficitLight() = snapshotAndHistory(ThemeMode.LIGHT, "light", surplus = false)

    @Test fun deficitDark() = snapshotAndHistory(ThemeMode.DARK, "dark", surplus = false)

    @Test fun goalDifferenceUsesFinishedDaysAndShowsSignedDailyAmounts() {
        seedProfile(calorieGoal = 1910)
        FoodStore(app).use {
            it.meal(monday, 1610)
            it.meal(monday.plusDays(1), 2313)
            it.meal(LocalDate.now(clock), 15000)
        }
        show()
        visible("−1\u00a0131 ккал")
        visible("Перебор цели: +103 ккал")
        ui.onNodeWithContentDescription("07.12, дефицит −917 ккал", useUnmergedTree = true).assertExists()
        ui.onNodeWithContentDescription("08.12, выше цели, дефицит −214 ккал", useUnmergedTree = true).assertExists()

        showHistory()
        ui.onAllNodesWithText("Перебор цели: +103 ккал").assertCountEquals(2)
        val list = ui.onNode(hasScrollToIndexAction())
        for (amount in listOf("+403", "−300")) {
            val description = "От цели $amount ккал"
            list.performScrollToNode(hasContentDescription(description))
            ui.onNodeWithContentDescription(description).assertIsDisplayed()
        }
    }

    @Test fun homeAndHistoryShowSavingsBelowTheGoal() {
        seedProfile(calorieGoal = 1910)
        FoodStore(app).use { it.meal(monday, 1460) }
        show()
        visible("Запас от цели: 450 ккал")
        showHistory()
        ui.onAllNodesWithText("Запас от цели: 450 ккал").assertCountEquals(2)
    }

    @Test fun homeAndHistoryShowOverageEvenWhenBelowMaintenance() {
        seedProfile(calorieGoal = 1910)
        FoodStore(app).use { it.meal(monday, 2313) }
        show()
        visible("−214 ккал")
        visible("Перебор цели: +403 ккал")
        showHistory()
        ui.onAllNodesWithText("Перебор цели: +403 ккал").assertCountEquals(2)
    }

    @Test fun missingGoalKeepsDeficitWithoutGoalDifference() {
        seedProfile(calorieGoal = null)
        FoodStore(app).use { it.meal(monday, 2000) }
        show()
        visible("−527 ккал")
        ui.onNodeWithContentDescription("07.12, дефицит −527 ккал", useUnmergedTree = true).assertExists()
        ui.onNodeWithText("от цели", substring = true, ignoreCase = true).assertDoesNotExist()
        showHistory()
        ui.onNodeWithText("от цели", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test fun surplusLight() = snapshotAndHistory(ThemeMode.LIGHT, "light", surplus = true)

    @Test fun surplusDark() = snapshotAndHistory(ThemeMode.DARK, "dark", surplus = true)

    private fun snapshotAndHistory(mode: ThemeMode, suffix: String, surplus: Boolean) {
        seedProfile()
        val today = LocalDate.now(clock)
        FoodStore(app).use { store ->
            store.meal(monday, if (surplus) 3527 else 1717, 150)
            store.meal(monday.plusDays(1), 2197, 120)
            store.setGoals(monday.plusDays(2), DailyGoals())
            if (surplus) store.meal(monday.plusDays(2), 2377, 150)
            store.meal(today.minusDays(8), 2000)
            store.meal(today, 500)
            store.completedWorkout(today.minusDays(40))
            store.completedWorkout(monday, count = 33)
            store.completedWorkout(monday)
            store.completedWorkout(today)
            store.saveSet(store.newWorkout(monday.plusDays(2)), SetDraft(exercise = "Присед", reps = "10"), planned = true)
            val active = store.newWorkout(today.atTime(19, 5), live = true)
            store.saveSet(active, SetDraft(exercise = "Присед", reps = "10"))
        }
        val screen = show(mode)
        val weekValue = if (surplus) "+520 ккал" else "−1\u00a0140 ккал"
        visible(weekValue)
        ui.onNodeWithText(if (surplus) "≈ +70 г жира" else "≈ 150 г жира").assertExists()
        ui.onNodeWithText("1 из 2 дней").assertExists()
        ui.onNodeWithText("уже в норме").assertExists()
        ui.onNodeWithContentDescription(if (surplus) "07.12, профицит +1\u00a0000 ккал" else "07.12, дефицит −810 ккал",
            useUnmergedTree = true).assertExists()
        ui.onNodeWithContentDescription("10.12, сегодня, 1 тренировка", useUnmergedTree = true).assertExists()
        ui.onNodeWithContentDescription("07.12, 2 тренировки", useUnmergedTree = true).assertExists()
        ui.onNodeWithText("3").assertExists()
        ui.onNodeWithText("4").assertExists()
        ui.onNodeWithText("всего").assertExists()
        ui.onNodeWithText("Продолжить").assertIsDisplayed()
        val kind = if (surplus) "surplus" else "deficit"
        weekCard().performScrollTo().assertIsDisplayed()
        screen.captureScreen("home-week-$kind-$suffix.png").recycle()

        showHistory()
        ui.onNodeWithText("Дефицит по дням").assertIsDisplayed()
        ui.onNodeWithText("07.12–13.12").assertIsDisplayed()
        ui.onNodeWithText(weekValue).assertIsDisplayed()
        ui.onNodeWithText("30 дней").assertIsDisplayed()
        ui.onNodeWithText(if (surplus) "Дефицит 7 ккал" else "Дефицит 1\u00a0667 ккал").assertIsDisplayed()
        screen.captureScreen("home-week-history-$kind-$suffix.png").recycle()

        val list = ui.onNode(hasScrollToIndexAction())
        for (index in 1..30) {
            val caption = today.minusDays(index.toLong()).caption()
            list.performScrollToIndex(index)
            ui.onNodeWithText(caption).assertIsDisplayed()
        }
        ui.onNodeWithText(today.minusDays(31).caption()).assertDoesNotExist()
        ui.onNodeWithText(today.caption()).assertDoesNotExist()
    }

    private fun seedProfile(weightDay: LocalDate = monday.minusDays(40), calorieGoal: Int? = 2150) {
        FoodStore(app).use {
            it.saveOnboarding(profile, Measurement(weightDay, "82"), DailyGoals(calorieGoal, MacroGoals(139, 66, 250)))
        }
    }

    private fun FoodStore.meal(day: LocalDate, calories: Int, protein: Int = 150) {
        save(day, FoodDraft(name = "Обед", energy = calories.toString(), macros = Macros(protein = protein.toString())))
    }

    private fun FoodStore.completedWorkout(day: LocalDate, count: Int = 1) {
        val workout = newWorkout(day)
        repeat(count) { saveSet(workout, SetDraft(exercise = "Присед", reps = "10")) }
    }

    private fun clockAt(day: LocalDate) = WorkoutTestClock().apply { set("${day}T19:11:00") }

    private fun showWeekWithFood() {
        seedProfile()
        FoodStore(app).use { it.meal(monday, 1717) }
        show()
        weekCard().assertExists()
    }

    private fun showHistory() {
        ui.runOnIdle { renderHistory = true }
    }

    private fun weekCard() =
        ui.onNode(hasTestTag("glass-card") and hasAnyDescendant(hasContentDescription("Статистика: дефицит")), useUnmergedTree = true)

    private fun show(mode: ThemeMode = ThemeMode.LIGHT) = ui.setScreenshotContent(mode) {
        val sessions = remember { FoodStore(app).use { it.workouts() } }
        DiaryBackground(home = true) {
            if (renderHistory) {
                val history = remember(clock) { FoodStore(app).use { it.deficitHistory(LocalDate.now(clock)) } }
                DeficitScreen(history) { renderHistory = false }
            } else {
                HomeScreen(app, WorkoutState(list = sessions, clock = clock), {}, { _, _ -> }, {})
            }
        }
    }

    private fun visible(text: String): SemanticsNodeInteraction {
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        return ui.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }
}
