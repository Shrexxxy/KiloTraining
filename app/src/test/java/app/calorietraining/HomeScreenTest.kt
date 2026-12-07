package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class HomeScreenTest {
    private val today get() = LocalDate.now()

    @get:Rule(order = 0)
    val seed = object : TestWatcher() {
        override fun starting(description: Description) {
            val app = RuntimeEnvironment.getApplication()
            OnboardingSettings(app).skipped = true
            FoodStore(app).use { store ->
                when (description.methodName) {
                    "nutritionSummaryOpensToday" -> {
                        store.save(today, FoodDraft(name = "Обед", energy = "1115"))
                        store.save(today.minusDays(1), FoodDraft(name = "Вчерашняя запись", energy = "400"))
                        store.setGoals(today, DailyGoals(kcal = 2120))
                    }
                    "nutritionWithoutGoal" -> store.save(today, FoodDraft(name = "Обед", energy = "500"))
                    "selectingLunchSavesFoodToLunchToday" -> {
                        store.save(today, FoodDraft(name = "Каша", energy = "300", meal = Meal.BREAKFAST))
                        store.save(today.minusDays(1), FoodDraft(name = "Вчерашний обед", energy = "600", meal = Meal.LUNCH))
                    }
                    "floatingNavigationHasMarginsAndLetsLastItemsScrollAboveIt" -> {
                        store.setGoals(today, DailyGoals(kcal = 2000))
                        repeat(8) { index ->
                            store.save(today, FoodDraft(name = "Продукт ${index + 1}", energy = "100", meal = Meal.BREAKFAST))
                        }
                        store.save(today, FoodDraft(name = "Последний перекус", energy = "100", meal = Meal.SNACK))
                    }
                    "showsAndRecordsWeight" -> {
                        store.saveMeasurement(Measurement(today.minusDays(2), "82"))
                        store.saveMeasurement(Measurement(today.minusDays(1), "82.4"))
                    }
                }
            }
        }
    }

    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    private fun text(value: String) = ui.onNodeWithText(value)
    private fun tab(value: String) = ui.onNode(hasText(value) and isSelectable())
    private fun trainingTab() = ui.onNode(hasContentDescription("Тренировки", substring = true) and isSelectable())
    /** Пока экран копии читает список копий, стрелка назад выключена, а клик по ней молча пропадает. */
    private fun awaitBackEnabled() {
        ui.awaitUntil(10_000) {
            ui.onAllNodes(hasContentDescription("Назад") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }
    private fun waitFor(matcher: SemanticsMatcher) {
        ui.awaitUntil(10_000) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }


    @Test fun trainingCardOpensProfileAtWorkouts() {
        waitFor(hasContentDescription("Статистика: тренировки"))
        ui.onNodeWithContentDescription("Статистика: тренировки").performScrollTo().performClick()
        tab("Профиль").assertIsSelected()
        val workouts = ui.onNode(hasText("Тренировки") and hasAnyAncestor(hasScrollToIndexAction()))
        ui.awaitUntil(10_000) { workouts.isDisplayed() && text("нет тренировок").isDisplayed() }
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        text("7 дней").assertIsSelected()
    }

    @Test fun yearAndOffsetSurviveActivityRecreation() {
        FoodStore(RuntimeEnvironment.getApplication()).use {
            it.saveMeasurement(Measurement(today.minusYears(1), "82"))
        }
        tab("Профиль").performClick()
        waitFor(hasText("Дефицит"))
        text("Год").performClick()
        waitFor(hasText(today.year.toString()))
        ui.onNodeWithContentDescription("Предыдущий период").assertIsEnabled().performClick()
        val previousYear = (today.year - 1).toString()
        waitFor(hasText(previousYear))
        ui.activityRule.scenario.recreate()
        waitFor(hasText(previousYear))
        text("Год").assertIsSelected()
    }

    @Test fun homeCardsArePresentOnFirstFrameAfterReturning() {
        val cards = listOf("Сегодня", "Вес", "Тренировка")
        cards.forEach { waitFor(hasText(it)) }
        waitFor(hasText("Начать тренировку") and isEnabled())
        val before = cards.map { text(it).fetchSemanticsNode().boundsInRoot }
        tab("Питание").performClick()
        waitFor(hasText("Завтрак"))
        ui.mainClock.autoAdvance = false
        try {
            tab("Главная").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            ui.runOnIdle { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
            ui.mainClock.advanceTimeByFrame()
            tab("Главная").assertIsSelected()
            assertEquals(before, cards.map { text(it).fetchSemanticsNode().boundsInRoot })
            ui.onNodeWithTag("loading").assertDoesNotExist()
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun nutritionSummaryHasStablePositionOnFirstFrameFromBothTabs() {
        val summary = ui.onNodeWithTag("nutrition-card")
        tab("Питание").performClick()
        waitFor(hasTestTag("nutrition-card"))
        val loadedTop = summary.fetchSemanticsNode().boundsInRoot.top
        for (source in listOf(tab("Главная"), tab("Тренировки"))) {
            source.performClick()
            source.assertIsSelected()
            ui.mainClock.autoAdvance = false
            try {
                tab("Питание").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                ui.runOnIdle { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
                ui.mainClock.advanceTimeByFrame()
                tab("Питание").assertIsSelected()
                assertEquals(loadedTop, summary.fetchSemanticsNode().boundsInRoot.top, 1f)
            } finally {
                ui.mainClock.autoAdvance = true
            }
        }
    }

    @Test fun homeUpdatesTodaysTotalAfterSavingFood() {
        waitFor(hasText("Сегодня"))
        ui.onNodeWithTag("home-add-meal").performScrollTo().performClick()
        text("Завтрак").performClick()
        waitFor(hasText("Добавить · Завтрак"))
        text("Новый продукт").performClick()
        text("На 100 г").performClick()
        text("Название").performTextInput("Суп")
        text("Вес порции, г").performTextInput("300")
        text("Ккал на 100 г").performTextInput("50")
        text("Сохранить").performClick()
        waitFor(hasContentDescription("Выбрать дату, ${today.caption()}"))
        tab("Главная").performClick()
        waitFor(hasText("150 ккал", substring = true))
    }

    @Test fun nutritionSummaryOpensToday() {
        tab("Питание").performClick()
        waitFor(hasText("Изменить цель"))
        ui.onNodeWithContentDescription("Предыдущий день").performClick()
        waitFor(hasText(today.minusDays(1).caption()))
        ui.mealList().performScrollToNode(hasText("Вчерашняя запись"))
        tab("Главная").performClick()
        waitFor(hasText("осталось 1005 ккал"))
        ui.mainClock.autoAdvance = false
        try {
            ui.onNode(hasText("осталось 1005 ккал") and hasClickAction())
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            ui.runOnIdle { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
            ui.mainClock.advanceTimeByFrame()
            ui.onNodeWithContentDescription("Выбрать дату, ${today.caption()}").assertIsDisplayed()
            text("Вчерашняя запись").assertDoesNotExist()
        } finally {
            ui.mainClock.autoAdvance = true
        }
        tab("Питание").assertIsSelected()
        waitFor(hasText("Изменить цель"))
        text("Вчерашняя запись").assertDoesNotExist()
    }

    @Test fun nutritionWithoutGoal() {
        waitFor(hasText("Задать цель"))
        ui.onNodeWithText("500 ккал", substring = true).assertIsDisplayed()
        text("Задать цель").performClick()
        tab("Питание").assertIsSelected()
    }

    @Test fun addFoodOpensNutrition() {
        waitFor(hasTestTag("home-add-meal"))
        text("Добавить еду").assertDoesNotExist()
        ui.onNode(hasTestTag("home-add-meal") and hasAnyAncestor(hasTestTag("glass-card")), useUnmergedTree = true)
            .performScrollTo().assertHasClickAction().performClick()
        text("Какой приём?").assertIsDisplayed()
        tab("Главная").assertIsSelected()
        Meal.entries.forEach { text(it.label).assertExists() }
        text("Завтрак").performClick()
        waitFor(hasText("Добавить · Завтрак"))
    }

    @Test fun selectingLunchSavesFoodToLunchToday() {
        tab("Питание").performClick()
        waitFor(hasText("Каша"))
        ui.onNodeWithContentDescription("Предыдущий день").performClick()
        waitFor(hasText(today.minusDays(1).caption()))
        tab("Главная").performClick()
        waitFor(hasTestTag("home-add-meal"))
        ui.onNodeWithTag("home-add-meal").performScrollTo().performClick()
        text("Обед").performClick()
        waitFor(hasText("Добавить · Обед"))
        text("Новый продукт").performClick()
        text("На 100 г").performClick()
        text("Название").performTextInput("Суп")
        text("Вес порции, г").performTextInput("300")
        text("Ккал на 100 г").performTextInput("50")
        text("Сохранить").performClick()
        waitFor(hasContentDescription("Выбрать дату, ${today.caption()}"))
        FoodStore(ui.activity).use { store ->
            assertEquals(Meal.LUNCH, store.entries(today).single { it.name == "Суп" }.meal)
        }
    }

    @Test fun showsAndRecordsWeight() {
        waitFor(hasText("82,4 кг"))
        text("82,4 кг").performScrollTo().assertIsDisplayed()
        text("+0,4 кг").assertIsDisplayed()
        text("Записать вес").performScrollTo().performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("81,9")
        text("Сохранить").performClick()
        waitFor(hasText("81,9 кг"))
        text("81,9 кг").assertIsDisplayed()
        FoodStore(ui.activity.application).use { store ->
            store.readableDatabase.rawQuery(
                "SELECT weight FROM measurement WHERE day = ?", arrayOf(today.toString())
            ).use { row ->
                assertTrue(row.moveToFirst())
                assertEquals(81.9, row.getString(0).replace(',', '.').toDouble(), 0.0)
            }
        }
    }

    @Test fun offersWeightEntryWithoutMeasurements() {
        waitFor(hasText("Вес ещё не записан"))
        text("Вес ещё не записан").performScrollTo().assertIsDisplayed()
        text("Записать вес").performScrollTo().assertIsDisplayed()
    }

    @Test fun startsAndReopensLiveWorkout() {
        waitFor(hasText("Начать тренировку") and isEnabled())
        text("Начать тренировку").performScrollTo().performClick()
        text("Без шаблона").performClick()
        trainingTab().assertIsSelected()
        waitFor(hasText("Завершить тренировку"))
        FoodStore(ui.activity.application).use { assertEquals(1, it.workouts(activeOnly = true).size) }
        tab("Главная").performClick()
        val live = hasText("Идёт тренировка")
        waitFor(live)
        ui.onNode(live).performScrollTo().assertIsDisplayed()
        text("Начать тренировку").assertDoesNotExist()
        // Выше навигации: иначе нажатие попадает во вкладку под кнопкой.
        ui.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(); swipeUp() }
        text("Продолжить").performClick()
        trainingTab().assertIsSelected()
        waitFor(hasText("Завершить тренировку"))

        tab("Главная").performClick()
        waitFor(live)
        ui.onNodeWithText("Идёт тренировка", useUnmergedTree = true)
            .performScrollTo().performTouchInput { click() }
        trainingTab().assertIsSelected()
        waitFor(hasText("Завершить тренировку"))
    }

    @Test fun floatingNavigationHasMarginsAndLetsLastItemsScrollAboveIt() {
        val panel = ui.onNodeWithTag("diary-navigation")
        val root = ui.onRoot().fetchSemanticsNode().boundsInRoot
        fun bounds() = panel.fetchSemanticsNode().boundsInRoot
        val side = with(ui.density) { 14.dp.toPx() }
        val bottom = with(ui.density) { 16.dp.toPx() }
        assertEquals(side, bounds().left - root.left, 1f)
        assertEquals(side, root.right - bounds().right, 1f)
        assertTrue(root.bottom - bounds().bottom >= bottom - 1f)

        for ((section, end) in listOf("Питание" to "Последний перекус", "Профиль" to "Когда я обычно ем")) {
            tab(section).performClick().assertIsSelected()
            if (section == "Питание") waitFor(hasText("Продукт 1"))
            else waitFor(hasText("Дефицит"))
            val list = if (section == "Питание") ui.mealList() else ui.onNode(hasScrollToIndexAction())
            list.performScrollToNode(hasText(end))
            val inset = text(end).fetchSemanticsNode().boundsInRoot.bottom - bounds().top
            if (inset > 0) list.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { scroll ->
                scroll(0f, inset + 1f)
            }
            text(end).assertIsDisplayed()
            assertTrue(text(end).fetchSemanticsNode().boundsInRoot.bottom <= bounds().top)
        }
        tab("Тренировки").performClick().assertIsSelected()
        tab("Главная").performClick().assertIsSelected()
    }

    private fun openSettingsAndBackup() {
        tab("Профиль").performClick()
        text("Оформление").assertDoesNotExist()
        text("Сервер продуктов").assertDoesNotExist()
        ui.onNodeWithContentDescription("Настройки").performClick()
        text("Оформление").assertIsDisplayed()
        text("Сервер продуктов").performScrollTo().assertIsDisplayed()
        text("Светлая").performScrollTo().performClick().assertIsSelected()
        assertEquals(ThemeMode.LIGHT, ThemeSettings(ui.activity).mode)
        text("Резервная копия").performScrollTo().performClick()
        text("Сохранить копию").assertIsDisplayed()
    }

    private fun backFromBackupAndSettings() {
        ui.headerBack()
        text("Оформление").assertExists()
        ui.headerBack()
        tab("Профиль").assertIsSelected()
    }

    @Test fun settingsMoveOutOfProfileAndOpenBackup() {
        openSettingsAndBackup()
        awaitBackEnabled()
        backFromBackupAndSettings()
    }

    @Config(application = SlowReadApplication::class)
    @Test fun backupBackStaysDisabledUntilServerCopiesLoad() {
        val gate = java.util.concurrent.CountDownLatch(1)
        SlowReadApplication.readGate = gate
        try {
            tab("Профиль").performClick()
            ui.onNodeWithContentDescription("Настройки").performClick()
            text("Резервная копия").performScrollTo().performClick()
            text("Сохранить копию").assertIsDisplayed()
            ui.onNodeWithContentDescription("Назад").assertIsNotEnabled()
        } finally {
            gate.countDown()
            SlowReadApplication.readGate = null
        }
        awaitBackEnabled()
        backFromBackupAndSettings()
    }

}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class HomeInitialLoadingTest {
    @get:Rule val ui = androidx.compose.ui.test.junit4.createComposeRule()

    @Test fun slowFirstLoadShowsProgress() {
        val releaseRead = java.util.concurrent.CountDownLatch(1)
        val app = object : android.app.Application() {
            init {
                attachBaseContext(RuntimeEnvironment.getApplication())
            }

            override fun getDatabasePath(name: String): java.io.File {
                check(releaseRead.await(15, java.util.concurrent.TimeUnit.SECONDS))
                return super.getDatabasePath(name)
            }
        }
        ui.mainClock.autoAdvance = false
        try {
            ui.setContent {
                DiaryTheme(ThemeMode.DARK) { HomeScreen(app, WorkoutState(), {}, { _, _ -> }, {}) }
            }
            ui.mainClock.advanceTimeBy(400)
            ui.onNodeWithTag("loading").assertIsDisplayed()
            ui.onNodeWithText("Сегодня").assertDoesNotExist()
        } finally {
            releaseRead.countDown()
            ui.mainClock.autoAdvance = true
        }
        ui.awaitUntil(10_000) { ui.onNodeWithText("Сегодня").isDisplayed() }
        ui.onNodeWithTag("loading").assertDoesNotExist()
    }
}
