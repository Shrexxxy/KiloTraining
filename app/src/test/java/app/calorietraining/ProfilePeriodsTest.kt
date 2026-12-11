package app.calorietraining

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.LocalDate
import org.junit.Assert.*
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
class ProfilePeriodsTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createComposeRule()
    private val today = LocalDate.of(2026, 12, 7)
    private val clock = WorkoutTestClock().apply { set("2026-12-07T19:11:00") }
    private val app get() = RuntimeEnvironment.getApplication()
    private val list get() = ui.onNode(hasScrollToIndexAction())
    private val previous get() = ui.onNodeWithContentDescription("Предыдущий период")
    private val next get() = ui.onNodeWithContentDescription("Следующий период")

    @Test fun captionsAndWeekPagingStopAtFirstRecord() {
        FoodStore(app).use { it.saveMeasurement(Measurement(LocalDate.of(2026, 11, 20), fat = "20")) }
        show()
        tab("Профиль").performClick()
        waitFor("Дефицит")
        waitFor("08.11–07.12.2026")
        next.assertIsNotEnabled()
        choose("7 дней", "07.12–13.12.2026")
        previous.performClick()
        waitFor("30.11–06.12.2026")
        next.assertIsEnabled().performClick()
        waitFor("07.12–13.12.2026")
        next.assertIsNotEnabled()
        for (caption in listOf("30.11–06.12.2026", "23.11–29.11.2026", "16.11–22.11.2026")) {
            previous.performClick()
            waitFor(caption)
        }
        previous.assertIsNotEnabled()
        choose("Год", "2026")
        tab("Главная").performClick()
        tab("Профиль").performClick()
        waitFor("2026")
        ui.onNodeWithText("Год").assertIsSelected()
    }

    @Test fun emptyProfileDisablesPagingAndShowsEmptyCalendars() {
        show()
        tab("Профиль").performClick()
        waitFor("Дефицит")
        waitFor("08.11–07.12.2026")
        previous.assertIsNotEnabled()
        next.assertIsNotEnabled()
        scrollTo("Дефицит")
        ui.onAllNodesWithText("—").onFirst().assertExists()
        val calendar = hasAnyAncestor(hasTestTag("deficit-calendar"))
        val dateFormat = java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale.forLanguageTag("ru"))
        for (offset in 1L..29L) {
            val label = today.minusDays(offset).format(dateFormat)
            ui.onNode(calendar and hasContentDescription("$label, нет записей еды")).assertExists()
        }
        ui.onNode(calendar and hasContentDescription("7 декабря, сегодня, день не завершён")).assertExists()
        for (offset in 1L..6L) {
            val label = today.plusDays(offset).format(dateFormat)
            ui.onNode(calendar and hasContentDescription("$label, будущий день")).assertExists()
        }
    }

    @Test fun swipeUsesSameThirtyDayStepAsPreviousButton() {
        FoodStore(app).use { it.save(today.minusDays(50), FoodDraft(name = "Обед", energy = "650")) }
        show()
        tab("Профиль").performClick()
        waitFor("Дефицит")
        waitFor("08.11–07.12.2026")
        scrollTo("Дефицит")
        ui.onNodeWithTag("deficit-calendar").performTouchInput { swipeRight() }
        list.performScrollToIndex(0)
        waitFor("09.10–07.11.2026")
        next.assertIsEnabled()
        previous.assertIsNotEnabled()
    }

    @Test fun yearShowsMiniMonthsAndComparesWithPreviousYear() {
        FoodStore(app).use { store ->
            for (day in listOf(today.withMonth(3), today.withMonth(11), today.minusYears(1))) {
                store.save(day, FoodDraft(name = "Обед", energy = "1900"))
            }
        }
        show()
        tab("Профиль").performClick()
        waitFor("Дефицит")
        waitFor("08.11–07.12.2026")
        choose("Год", "2026")
        scrollTo("Дефицит")
        val calendar = hasAnyAncestor(hasTestTag("deficit-calendar"))
        for (month in listOf("янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")) {
            ui.onAllNodes(calendar and hasText(month)).assertCountEquals(1)
        }
        ui.onAllNodes(calendar and hasContentDescription("31 декабря, будущий день")).assertCountEquals(1)
        scrollTo("Калории по месяцам")
        ui.onNodeWithText("Калории по месяцам").assertIsDisplayed()
        scrollTo("Сравнение периодов")
        ui.onNodeWithText("Было · 2025 / стало · 2026").assertExists()
    }

    @Test fun weekCardResetsPeriodAndScrollsToDeficit() {
        show()
        tab("Профиль").performClick()
        waitFor("Дефицит")
        waitFor("08.11–07.12.2026")
        choose("Год", "2026")
        tab("Главная").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithContentDescription("Статистика: дефицит").fetchSemanticsNodes().isNotEmpty() }
        // Без прокрутки до конца кнопка оказывается под плавающей навигацией, и нажатие попадает во вкладку.
        ui.onNode(hasScrollAction()).performTouchInput { swipeUp(); swipeUp() }
        ui.onNodeWithContentDescription("Статистика: дефицит").performClick()
        tab("Профиль").assertIsSelected()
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

    @Test fun selectedPeriodUsesFinishedDeficitProteinAndWorkoutAndDatedWeights() {
        val expected = FoodStore(app).use { store ->
            val start = today.minusDays(6)
            store.saveOnboarding(UserProfile(Sex.MALE, 2001, 182, ActivityLevel.LIGHT, GoalKind.LOSE),
                Measurement(start.minusDays(1), "82"), DailyGoals(2200, MacroGoals(protein = 120)))
            for (i in 0L..4L) {
                val day = start.plusDays(i)
                store.save(day, FoodDraft(name = "Обед", energy = if (i == 4L) "3000" else "2000",
                    macros = Macros(protein = if (i < 3) "120" else "100")))
            }
            store.save(today, FoodDraft(name = "Сегодня", energy = "15000", macros = Macros(protein = "120")))
            store.saveMeasurement(Measurement(today.minusDays(5), "82"))
            store.saveMeasurement(Measurement(today.minusDays(3), fat = "20"))
            store.saveMeasurement(Measurement(today.minusDays(2), "81.4"))
            store.saveMeasurement(Measurement(today, "81.4"))
            for (day in listOf(today.minusDays(5), today.minusDays(2), today)) {
                store.saveSet(store.newWorkout(day), SetDraft(exercise = "Присед", reps = "10"))
            }
            val live = store.newWorkout(today.atTime(19, 0), live = true)
            store.saveSet(live, SetDraft(exercise = "Присед", reps = "10"))
            val result = store.profileStats(ProfilePeriod.DAYS_30, 0, today)
            val deficit = result.deficitDays
            assertEquals(4, deficit.count { (it.deficit?.signum() ?: 0) > 0 })
            assertEquals(1, deficit.count { (it.deficit?.signum() ?: 0) < 0 })
            assertEquals(3, deficit.totals().proteinMet)
            assertEquals(5, deficit.totals().proteinDays)
            assertFalse(deficit.any { it.day == today })
            assertEquals(3, result.current.workouts)
            val reference = store.deficitHistory(today).days.filter { it.day in start..<today }
            val total = reference.totals().deficit
            assertEquals(total, deficit.totals().deficit)
            reference
        }
        val screen = show()
        tab("Профиль").performClick()
        waitFor("Дефицит")
        waitFor("08.11–07.12.2026")
        scrollTo("Дефицит")
        val deficitCalendar = hasAnyAncestor(hasTestTag("deficit-calendar"))
        for (day in expected) {
            val value = day.deficit
            val state = when {
                value == null -> "нет записей еды"
                value.signum() > 0 -> "дефицит ${value.ringNumber()} ккал"
                else -> "профицит ${value.abs().ringNumber()} ккал"
            }
            ui.onNode(deficitCalendar and hasContentDescription("${day.day.dayOfMonth} декабря, $state")).assertExists()
        }
        ui.onNodeWithText("${expected.totals().deficit!!.balanceAmount()} ккал").assertExists()
        scrollTo("Белок в норме")
        ui.onNodeWithText("3 из 5 дней").assertExists()
        scrollTo("Мои замеры")
        ui.onNodeWithText("−0,6 кг").assertExists()
        ui.onNodeWithContentDescription("2 декабря, вес 82 кг").assertExists()
        ui.onNodeWithContentDescription("4 декабря, вес не записан").assertExists()
        ui.onNodeWithContentDescription("5 декабря, вес 81,4 кг").assertExists()
        scrollToCell("7 декабря, сегодня, вес 81,4 кг")
        val weightFill = cellPixels(screen, "profile-weight-today.png", listOf("7 декабря, сегодня, вес 81,4 кг"))
        assertTrue(hasFill(0xFF9A6A00.toInt(), weightFill.single()))

        val workoutCells = listOf("2 декабря, 1 тренировка", "5 декабря, 1 тренировка", "7 декабря, сегодня, 1 тренировка")
        scrollToCell(workoutCells.last())
        val workoutColor = diaryAccents(dark = false, training = true).workout.toArgb()
        val workoutFill = cellPixels(screen, "profile-workout-cells.png", workoutCells + "6 декабря, тренировок нет")
        assertEquals(3, workoutFill.count { hasFill(workoutColor, it) })
        assertTrue(workoutFill.take(3).all { hasFill(workoutColor, it) })
    }

    @Test fun deficitCalendarShowsThreeColorsAndOverageFromTheGoal() {
        FoodStore(app).use { store ->
            store.saveOnboarding(UserProfile(Sex.MALE, 2001, 182, ActivityLevel.LIGHT, GoalKind.LOSE),
                Measurement(today.minusDays(10), "82"), DailyGoals(1910))
            for ((daysAgo, calories) in listOf(3L to 1610, 2L to 2313, 1L to 2700)) {
                store.save(today.minusDays(daysAgo), FoodDraft(name = "Обед", energy = calories.toString()))
            }
            store.save(today, FoodDraft(name = "Сегодня", energy = "15000"))
        }
        val screen = show()
        tab("Профиль").performClick()
        waitFor("Дефицит")
        scrollTo("Дефицит")
        ui.onNodeWithText("Перебор цели: +893 ккал").assertExists()
        ui.onNodeWithText("выше цели").assertExists()
        val cells = listOf("4 декабря, дефицит 917 ккал", "5 декабря, выше цели, дефицит 214 ккал",
            "6 декабря, профицит 173 ккал")
        scrollToCell(cells.last())
        val fills = cellPixels(screen, "profile-deficit-goal-cells.png", cells)
        val expected = listOf(0xFF2B6E5C.toInt(), 0xFF9A6A00.toInt(), 0xFFAD4D30.toInt())
        assertTrue(expected.zip(fills).all { (color, pixel) -> hasFill(color, pixel) })
    }

    @Test fun deficitCalendarShowsSavingsBelowTheGoal() {
        FoodStore(app).use { store ->
            store.saveOnboarding(UserProfile(Sex.MALE, 2001, 182, ActivityLevel.LIGHT, GoalKind.LOSE),
                Measurement(today.minusDays(10), "82"), DailyGoals(1910))
            store.save(today.minusDays(1), FoodDraft(name = "Обед", energy = "1460"))
        }
        show()
        tab("Профиль").performClick()
        waitFor("Дефицит")
        scrollTo("Дефицит")
        ui.onNodeWithText("Запас от цели: 450 ккал").assertExists()
    }

    @Test fun deficitHistoryReturnsToTheSelectedWeekWithEitherBackAction() {
        FoodStore(app).use { store ->
            store.saveOnboarding(UserProfile(Sex.MALE, 2001, 182, ActivityLevel.LIGHT, GoalKind.LOSE),
                Measurement(today.minusDays(10), "82"), DailyGoals(1910))
            store.save(today.minusDays(1), FoodDraft(name = "Обед", energy = "1460"))
        }
        lateinit var backDispatcher: OnBackPressedDispatcher
        ui.setScreenshotContent(ThemeMode.LIGHT) {
            backDispatcher = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            DiaryApp(ThemeMode.LIGHT, clock, {})
        }
        tab("Профиль").performClick()
        waitFor("Дефицит")
        waitFor("08.11–07.12.2026")
        choose("7 дней", "07.12–13.12.2026")
        previous.performClick()
        val selectedWeek = "30.11–06.12.2026"
        waitFor(selectedWeek)

        fun openHistory() {
            val action = hasText("Дефицит по дням") and hasClickAction()
            list.performScrollToNode(action)
            val button = ui.onNode(action).assertIsDisplayed()
            val navigation = ui.onNodeWithTag("diary-navigation").fetchSemanticsNode().boundsInWindow
            val inset = button.fetchSemanticsNode().boundsInWindow.bottom - navigation.top
            if (inset > 0) list.performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> scroll(0f, inset + 1f) }
            button.performClick()
            ui.onNodeWithText("Дефицит по дням").assertIsDisplayed()
            waitFor("Запас от цели: 450 ккал")
            ui.onNodeWithContentDescription("От цели −450 ккал").assertExists()
        }

        openHistory()
        ui.headerBack()
        waitFor(selectedWeek)
        ui.onNodeWithText("7 дней").assertIsSelected()

        openHistory()
        ui.runOnIdle { backDispatcher.onBackPressed() }
        waitFor(selectedWeek)
        ui.onNodeWithText("7 дней").assertIsSelected()
        tab("Профиль").assertIsSelected()
    }

    private fun scrollToCell(description: String) {
        list.performScrollToNode(hasContentDescription(description))
        val cell = ui.onNodeWithContentDescription(description)
        val navigation = ui.onNodeWithTag("diary-navigation").fetchSemanticsNode().boundsInWindow
        val inset = cell.fetchSemanticsNode().boundsInWindow.bottom - navigation.top
        if (inset > 0) list.performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            scroll(0f, inset + 1f)
        }
        ui.awaitUntil(10_000) {
            cell.isDisplayed() && cell.fetchSemanticsNode().boundsInWindow.bottom <= navigation.top
        }
    }

    private fun hasFill(expected: Int, actual: Int) = listOf(0, 8, 16).all { shift ->
        val expectedChannel = expected shr shift and 0xFF
        val actualChannel = actual shr shift and 0xFF
        kotlin.math.abs(expectedChannel - actualChannel) <= 3
    }

    private fun cellPixels(screen: ScreenCapture, filename: String, descriptions: List<String>): List<Int> {
        val shot = screen.captureScreen(filename)
        try {
            return descriptions.map { description ->
                val cell = ui.onNodeWithContentDescription(description).assertIsDisplayed().fetchSemanticsNode()
                val center = cell.boundsInWindow.center
                shot.getPixel(center.x.toInt(), center.y.toInt())
            }
        } finally {
            shot.recycle()
        }
    }

    private fun tab(title: String) = ui.onNode(hasText(title) and isSelectable())

    private fun show() = ui.setScreenshotContent(ThemeMode.LIGHT) { DiaryApp(ThemeMode.LIGHT, clock, {}) }

    private fun waitFor(caption: String) {
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(caption).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun choose(title: String, caption: String) {
        ui.onNodeWithText(title).performClick()
        waitFor(caption)
    }

    private fun scrollTo(title: String) = list.performScrollToNode(hasText(title))
}
