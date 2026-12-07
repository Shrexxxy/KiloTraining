package app.calorietraining

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.activity.ComponentDialog
import org.robolectric.shadows.ShadowDialog
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.CountDownLatch

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class WorkoutStatusTest {
    @get:Rule val ui = createComposeRule()
    private val app = RuntimeEnvironment.getApplication()
    private val clock = WorkoutTestClock()

    private fun show(): WorkoutViewModel {
        val model = WorkoutViewModel(app, clock)
        ui.setContent { MaterialTheme { WorkoutContent(model.uiState.collectAsState().value, model::event) } }
        awaitLoaded(model)
        return model
    }

    private fun awaitLoaded(model: WorkoutViewModel) = ui.awaitUntil(10_000) { !model.uiState.value.busy }

    private fun await(text: String, substring: Boolean = false): SemanticsNodeInteraction {
        ui.awaitUntil(5_000) { ui.onAllNodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty() }
        return ui.onNodeWithText(text, substring)
    }

    private fun reveal(text: String): SemanticsNodeInteraction {
        val list = hasScrollToIndexAction()
        ui.awaitUntil(5_000) { ui.onAllNodes(list).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(list).performScrollToNode(hasText(text))
        return ui.onNodeWithText(text)
    }

    private fun exists(text: String, substring: Boolean = false) =
        ui.onAllNodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty()

    /** Завершённая: не идущая, с выполненным подходом и без плановых. */
    private fun completed(title: String = "Готовая", withPlanned: Boolean = false, finished: Boolean = false): Long =
        FoodStore(app, clock = clock).use { store ->
            val id = store.fixture(title, "2026-11-20T18:00")
            store.fixtureSet(id, "bench", "Жим штанги лёжа", "60", "8", null)
            if (withPlanned) store.saveSet(id, SetDraft(group = "row", exercise = "Тяга", weight = "40", reps = "10"), planned = true)
            if (finished) store.writableDatabase.execSQL(
                "UPDATE workout SET finished_at='2026-11-20T19:00', minutes=60 WHERE id=$id")
            id
        }

    private fun addSet(name: String, weight: String, reps: String, active: Boolean = false) {
        reveal(if (active) "+ Добавить упражнение" else "Добавить упражнение").performClick()
        ui.onNodeWithText("Название упражнения").performTextInput(name)
        ui.onNodeWithContentDescription("Вес, кг").performTextInput(weight)
        ui.onNodeWithContentDescription("Повторы").performTextInput(reps)
        ui.onNodeWithText("Записать подход").assertIsDisplayed().performClick()
    }

    private fun openFromFeed(title: String) {
        await(title).performClick()
    }

    @Test fun feedShowsStatusOfEachWorkout() {
        FoodStore(app, clock = clock).use { store ->
            store.fixture("Идущая", "2026-11-23T19:00", live = true)
            completed("Готовая")
            val plan = store.fixture("Плановая", "2026-11-19T18:00")
            store.saveSet(plan, SetDraft(group = "g", exercise = "Жим", weight = "50", reps = "8"), planned = true)
            store.fixture("Пустая", "2026-11-18T18:00")
        }
        show()
        await("Идёт тренировка").assertIsDisplayed()
        ui.onAllNodesWithText("Идущая").assertCountEquals(1)
        reveal("Готовая").assert(hasContentDescription("· Завершена", substring = true))
        reveal("Плановая").assert(hasText("План")).assert(hasContentDescription("· План", substring = true))
        reveal("Пустая").assertIsDisplayed()
    }

    @Test fun completedWorkoutOpensForViewingAndEditsOnRequest() {
        completed()
        show()
        openFromFeed("Готовая")
        await("Редактировать").assertIsDisplayed()
        await("· Завершена", substring = true).assertIsDisplayed()
        ui.onNodeWithText("Добавить упражнение").assertDoesNotExist()
        ui.onNodeWithText("Засчитать").assertDoesNotExist()
        reveal("60 кг × 8").assertHasNoClickAction()
        ui.onNodeWithText("+ записать").assertDoesNotExist()
        ui.onNodeWithText("Редактировать").performClick()
        reveal("Добавить упражнение").assertIsDisplayed()
        reveal("60 кг × 8").assertHasClickAction()
        reveal("+ записать").assertIsDisplayed()
        ui.onNodeWithText("Готово").assertIsDisplayed()
        ui.onNodeWithText("Редактировать").assertDoesNotExist()
        ui.onNodeWithText("Готово").performClick()
        await("Редактировать")
        ui.onNodeWithText("Добавить упражнение").assertDoesNotExist()
        reveal("60 кг × 8").assertHasNoClickAction()
    }

    @Test fun viewingOffersActionsWithoutEnteringSetEdit() {
        val id = FoodStore(app, clock = clock).use { store ->
            val id = store.fixture("Готовая", "2026-11-20T18:00")
            store.saveSet(id, SetDraft(group = "bench", exercise = "Жим штанги лёжа", weight = "60", reps = "8"), planned = true)
            id
        }
        val gated = GatedApplication(app)
        val model = WorkoutViewModel(gated, clock)
        awaitLoaded(model)
        ui.setContent { MaterialTheme { WorkoutContent(model.uiState.collectAsState().value, model::event) } }
        FoodStore(app, clock = clock).use { store ->
            val setId = store.workouts().single().sets.single().id!!
            store.completeSet(id, setId)
            store.saveTemplate(id, "Верх А")
        }
        val gate = CountDownLatch(1)
        gated.gate = gate
        try {
            ui.runOnIdle { model.event(WorkoutEvent.Refresh) }
            openFromFeed("Готовая")
            assertTrue(model.uiState.value.busy)
            assertEquals(id, model.uiState.value.opened)
        } finally {
            gated.gate = null
            gate.countDown()
        }
        awaitLoaded(model)
        await("Редактировать").assertIsDisplayed()
        ui.onNodeWithText("Добавить упражнение").assertDoesNotExist()
        ui.onNode(hasText("Действия") and hasClickAction()).assertDoesNotExist()
        ui.onNodeWithContentDescription("Переименовать").assertIsDisplayed().assertHasClickAction()
        val list = ui.onNode(hasScrollToIndexAction())
        list.performScrollToKey("metrics")
        await("Итоги").assertIsDisplayed().assertHasClickAction()
        list.performScrollToKey("workout-times")
        for (row in listOf("Дата", "Начало", "Длительность")) {
            await(row).assertIsDisplayed().assertHasClickAction()
        }
        list.performScrollToKey("bench")
        await("60 кг × 8").assertIsDisplayed().assertHasNoClickAction()
        list.performScrollToKey("workout-actions")
        for (action in listOf("Повторить тренировку", "Сохранить как шаблон", "Обновить шаблон", "Удалить тренировку")) {
            await(action).assertIsDisplayed().assertHasClickAction()
        }
        assertNull(model.uiState.value.editing)
        assertNull(model.uiState.value.draft)
    }

    @Test fun editingSetOfFinishedWorkoutKeepsTimesAndShowsNoTimer() {
        val id = FoodStore(app, clock = clock).use { store ->
            val id = store.fixture("Силовая", "2026-11-23T17:00", live = true)
            store.fixtureSet(id, "bench", "Жим", "60", "8", "2026-11-23T17:10:00")
            store.writableDatabase.execSQL("UPDATE workout SET finished_at='2026-11-23T18:00', minutes=60 WHERE id=$id")
            id
        }
        val before = FoodStore(app).use {
            it.row("SELECT started_at,finished_at,minutes,(SELECT done_at FROM lifting WHERE session=$id) FROM workout WHERE id=$id")
        }
        show()
        openFromFeed("Силовая")
        await("Редактировать").performClick()
        reveal("60 кг × 8").performClick()
        ui.onNodeWithContentDescription("Повторы").performTextReplacement("7")
        ui.onNodeWithText("Сохранить изменения").assertIsDisplayed().performClick()
        await("Готово")
        reveal("60 кг × 7").assertIsDisplayed()
        ui.onNodeWithTag("rest-ring").assertDoesNotExist()
        FoodStore(app).use {
            assertEquals(before, it.row(
                "SELECT started_at,finished_at,minutes,(SELECT done_at FROM lifting WHERE session=$id) FROM workout WHERE id=$id"))
            assertEquals("7", it.row("SELECT reps FROM lifting WHERE session=$id")[0])
        }
    }

    @Test fun finishingLiveWorkoutOpensSlidesAndReturnsToTheSameWorkout() {
        show()
        ui.onNodeWithText("Начать тренировку").performClick()
        await("Без шаблона").performClick()
        addSet("Жим лёжа", "40", "12", active = true)
        reveal("Завершить тренировку").performClick()
        ui.onNodeWithText("Завершить").performClick()
        await("Тренировка завершена").assertIsDisplayed()
        for (page in listOf("По сравнению с прошлым разом", "Общий объём", "Что дальше")) {
            await("Дальше").performClick()
            await(page).assertIsDisplayed()
        }
        for (action in listOf("Сохранить как шаблон", "Повторить в другой день")) {
            val button = hasText(action) and hasAnyAncestor(isDialog()) and isEnabled()
            ui.awaitUntil(5_000) { ui.onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }
            ui.onNode(button).assertIsDisplayed()
        }
        ui.onNode(hasText("Готово") and hasAnyAncestor(isDialog())).performClick()
        await("Редактировать").assertIsDisplayed()
        ui.awaitUntil(5_000) { ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithText("Добавить упражнение").assertDoesNotExist()
        await("· Завершена", substring = true)
    }

    @Test fun finishingWorkoutListsNewExercisesBeforeTheComparison() {
        clock.set("2026-11-20T19:00:00")
        val row = "Тяга гантели одной рукой"
        val bench = "Жим штанги лёжа"
        val id = FoodStore(app, clock = clock).use { store ->
            val old = store.fixture("Прошлая", "2026-11-19T18:00")
            store.fixtureSet(old, "bench", bench, "40", "8", null)
            val live = store.fixture("Сегодня", "2026-11-20T18:00", live = true)
            store.fixtureSet(live, "bench", bench, "60", "8", null)
            store.fixtureSet(live, "row", row, "25", "10", null)
            live
        }
        val model = show()
        model.event(WorkoutEvent.Open(id))
        reveal("Завершить тренировку").performClick()
        ui.onNodeWithText("Завершить").performClick()
        await("Тренировка завершена")
        await("Дальше").performClick()
        await("По сравнению с прошлым разом")
        val badge = await("Впервые: $row")
        badge.assertIsDisplayed()
        ui.onNodeWithTag("summary-first-time").assertExists()
        val comparison = ui.onNode(hasText(bench) and hasAnyAncestor(isDialog()))
        comparison.assertIsDisplayed()
        assertTrue(badge.fetchSemanticsNode().boundsInWindow.top < comparison.fetchSemanticsNode().boundsInWindow.top)
        ui.onNode(hasText(row) and hasAnyAncestor(isDialog())).assertDoesNotExist()
        ui.onNodeWithText("В следующий раз здесь будет сравнение").assertDoesNotExist()
    }

    @Test fun allNewExercisesReplaceComparisonAndShortenLongList() {
        val names = listOf("Жим лёжа", "Тяга гантели", "Присед", "Подтягивания")
        val id = FoodStore(app, clock = clock).use { store ->
            store.fixture("Первая тренировка", "2026-11-20T18:00").also { id ->
                names.reversed().forEachIndexed { index, name ->
                    store.fixtureSet(id, "$index", name, "20", "8", null)
                }
            }
        }
        val model = show()
        model.event(WorkoutEvent.Open(id))
        reveal("Итоги").performClick()
        await("Тренировка завершена")
        await("Дальше").performClick()
        await("По сравнению с прошлым разом")
        await("Впервые: Жим лёжа, Тяга гантели, Присед …и ещё 1").assertIsDisplayed()
        ui.onNodeWithTag("summary-first-time").assertExists()
        ui.onNodeWithText("В следующий раз здесь будет сравнение").assertIsDisplayed()
        ui.onNodeWithText("0 лучше").assertDoesNotExist()
        ui.onNode(hasText("Подтягивания") and hasAnyAncestor(isDialog())).assertDoesNotExist()
    }

    @Test fun summaryPagesSwipeAndCloseBackToWorkout() {
        completed()
        val model = show()
        openFromFeed("Готовая")
        reveal("Итоги").performClick()
        await("Тренировка завершена").performTouchInput { swipeLeft() }
        await("По сравнению с прошлым разом").assertIsDisplayed()
        ui.onNodeWithContentDescription("Закрыть").performClick()
        await("Редактировать").assertIsDisplayed()
        await("Готовая").assertIsDisplayed()
        assertNotNull(model.uiState.value.opened)
        reveal("Итоги").performClick()
        await("Тренировка завершена").assertIsDisplayed()
        ui.runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        ui.awaitUntil(5_000) { !exists("Тренировка завершена") }
        await("Готовая").assertIsDisplayed()
    }

    @Test fun recordedWorkoutStaysInEditAfterFirstSetAndOpensViewingLater() {
        show()
        ui.onNodeWithText("Добавить прошедшую тренировку").performClick()
        ui.onNodeWithText("Дата").performClick()
        ui.onNodeWithText(", 21 ноября 2026", substring = true).performClick()
        ui.onNodeWithText("Выбрать").performClick()
        ui.onNodeWithText("Записать").performClick()
        await("Добавить упражнение").assertIsDisplayed()
        addSet("Жим лёжа", "40", "12")
        await("Готово").assertIsDisplayed()
        reveal("Добавить упражнение").assertIsDisplayed()
        ui.headerBack()
        openFromFeed("Тренировка")
        await("Редактировать").assertIsDisplayed()
        ui.onNodeWithText("Добавить упражнение").assertDoesNotExist()
        await("· Завершена", substring = true)
    }

    @Test fun repeatedWorkoutOpensAsPlanInEditAndBecomesCompletedKeepingEdit() {
        val id = completed()
        val model = show()
        ui.runOnIdle { model.event(WorkoutEvent.Repeat(id, LocalDate.now(clock))) }
        awaitLoaded(model)
        await("· План", substring = true).assertIsDisplayed()
        reveal("Добавить упражнение").assertIsDisplayed()
        reveal("Засчитать").performClick()
        await("· Завершена", substring = true).assertIsDisplayed()
        await("Готово").assertIsDisplayed()
        reveal("Добавить упражнение").assertIsDisplayed()
    }

    @Test fun completedWorkoutWithPlannedSetsOpensForViewing() {
        completed(withPlanned = true, finished = true)
        show()
        openFromFeed("Готовая")
        await("Редактировать").assertIsDisplayed()
        ui.onNodeWithText("Засчитать").assertDoesNotExist()
        ui.onNodeWithText("Добавить упражнение").assertDoesNotExist()
        await("· Завершена", substring = true)
    }

    @Test fun planOpensInEditAndEmptyWorkoutHasNoStatus() {
        FoodStore(app, clock = clock).use { store ->
            val plan = store.fixture("Плановая", "2026-11-19T18:00")
            store.saveSet(plan, SetDraft(group = "g", exercise = "Жим", weight = "50", reps = "8"), planned = true)
            store.fixture("Пустая", "2026-11-18T18:00")
        }
        show()
        openFromFeed("Плановая")
        reveal("Добавить упражнение").assertIsDisplayed()
        ui.onNodeWithText("Редактировать").assertDoesNotExist()
        ui.headerBack()
        openFromFeed("Пустая")
        reveal("Добавить упражнение").assertIsDisplayed()
        ui.onNodeWithText("Редактировать").assertDoesNotExist()
    }

    @Test fun deleteDialogCancelAndBackKeepWorkoutAndConfirmRemovesIt() {
        val id = completed()
        show()
        openFromFeed("Готовая")
        openDeleteDialog()
        ui.onNodeWithText("Подходы тоже удалятся. Отменить нельзя.").assertIsDisplayed()
        ui.onNodeWithText("Отмена").performClick()
        ui.awaitUntil(5_000) { !exists("Удалить тренировку?") }
        assertEquals("1", FoodStore(app).use { it.row("SELECT count(*) FROM workout WHERE id=$id")[0] })
        openDeleteDialog()
        ui.runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        ui.awaitUntil(5_000) { !exists("Удалить тренировку?") }
        assertEquals("1", FoodStore(app).use { it.row("SELECT count(*) FROM workout WHERE id=$id")[0] })
        openDeleteDialog()
        ui.onNodeWithText("Удалить").performClick()
        await("Добавить прошедшую тренировку")
        ui.onNodeWithText("Готовая").assertDoesNotExist()
        FoodStore(app).use {
            assertEquals(listOf("0", "0"), it.row("SELECT (SELECT count(*) FROM workout), (SELECT count(*) FROM lifting)"))
        }
    }

    private fun openDeleteDialog() {
        reveal("Удалить тренировку").performClick()
        await("Удалить тренировку?").assertIsDisplayed()
    }

    @Test fun setEditsOutsideEditAreIgnoredButWorkoutDetailsCanChange() {
        val id = completed(withPlanned = true, finished = true)
        val plannedId = FoodStore(app).use { it.row("SELECT id FROM lifting WHERE planned=1")[0]!!.toLong() }
        val snapshot = {
            FoodStore(app).use {
                it.row("SELECT title,day,started_at,finished_at,minutes,(SELECT count(*) FROM lifting),(SELECT sum(planned) FROM lifting) FROM workout")
            }
        }
        val before = snapshot()
        val model = WorkoutViewModel(app, clock)
        awaitLoaded(model)
        model.event(WorkoutEvent.Open(id))
        val set = SetDraft(id = plannedId, group = "row", exercise = "Тяга", weight = "40", reps = "10", planned = true)
        val rejected = listOf(
            WorkoutEvent.Edit(id, set), WorkoutEvent.Complete(id, plannedId),
            WorkoutEvent.Save(), WorkoutEvent.DeleteSet,
        )
        for (event in rejected) {
            model.event(event)
            assertFalse("$event не должно начинать запись", model.uiState.value.busy)
            assertNull("$event", model.uiState.value.draft)
        }
        awaitLoaded(model)
        assertEquals(before, snapshot())

        model.event(WorkoutEvent.StartEdit(id))
        model.event(WorkoutEvent.Rename(id, "Другое"))
        awaitLoaded(model)
        assertEquals("Другое", snapshot()[0])
        model.event(WorkoutEvent.StopEdit)
        model.event(WorkoutEvent.Rename(id, "Третье"))
        awaitLoaded(model)
        assertEquals("Третье", snapshot()[0])
    }

    @Test fun editToggleDuringLoadSurvivesIt() {
        val id = completed()
        val model = WorkoutViewModel(GatedApplication(app), clock)
        awaitLoaded(model)
        model.event(WorkoutEvent.Open(id))
        val gated = model.getApplication<GatedApplication>()
        val gate = CountDownLatch(1)
        gated.gate = gate
        try {
            model.event(WorkoutEvent.Refresh)
            assertTrue(model.uiState.value.busy)
            model.event(WorkoutEvent.StartEdit(id))
            assertEquals(id, model.uiState.value.editing)
        } finally {
            gated.gate = null
            gate.countDown()
        }
        awaitLoaded(model)
        assertEquals(id, model.uiState.value.editing)
        gate.let { gated.gate = CountDownLatch(1) }
        try {
            model.event(WorkoutEvent.Refresh)
            assertTrue(model.uiState.value.busy)
            model.event(WorkoutEvent.StopEdit)
            assertNull(model.uiState.value.editing)
        } finally {
            val held = gated.gate
            gated.gate = null
            held?.countDown()
        }
        awaitLoaded(model)
        assertNull(model.uiState.value.editing)
    }

    @Test fun deleteIsDisabledWhileBusyAndRemovesOnceAfterwards() {
        val id = completed()
        val model = WorkoutViewModel(GatedApplication(app), clock)
        awaitLoaded(model)
        ui.setContent { MaterialTheme { WorkoutContent(model.uiState.collectAsState().value, model::event) } }
        openFromFeed("Готовая")
        await("Редактировать").performClick()
        openDeleteDialog()
        val gated = model.getApplication<GatedApplication>()
        val gate = CountDownLatch(1)
        gated.gate = gate
        try {
            ui.runOnIdle { model.event(WorkoutEvent.Refresh) }
            ui.awaitUntil(5_000) { model.uiState.value.busy }
            ui.onNodeWithText("Удалить тренировку?").assertIsDisplayed()
            ui.onNodeWithText("Удалить").assertIsNotEnabled()
            ui.onNodeWithText("Удалить").performClick()
            assertEquals("1", FoodStore(app).use { it.row("SELECT count(*) FROM workout WHERE id=$id")[0] })
        } finally {
            gated.gate = null
            gate.countDown()
        }
        awaitLoaded(model)
        ui.onNodeWithText("Удалить тренировку?").assertIsDisplayed()
        ui.awaitUntil(5_000) { runCatching { ui.onNodeWithText("Удалить").assertIsEnabled() }.isSuccess }
        ui.onNodeWithText("Удалить").performClick()
        await("Добавить прошедшую тренировку")
        assertEquals("0", FoodStore(app).use { it.row("SELECT count(*) FROM workout")[0] })
    }

    @Test fun setStateIsClearedWhenEditEndsSoSaveAndDeleteCannotReachCompletedWorkout() {
        val id = completed()
        val setId = FoodStore(app).use { it.row("SELECT id FROM lifting")[0]!!.toLong() }
        val snapshot = { FoodStore(app).use { it.row("SELECT title,reps,(SELECT count(*) FROM lifting) FROM workout, lifting") } }
        val before = snapshot()
        val model = WorkoutViewModel(app, clock)
        awaitLoaded(model)
        model.event(WorkoutEvent.Open(id))
        model.event(WorkoutEvent.StartEdit(id))
        model.event(WorkoutEvent.Edit(id, SetDraft(id = setId, group = "bench", exercise = "Жим штанги лёжа", weight = "60", reps = "1")))
        assertNotNull(model.uiState.value.draft)
        model.event(WorkoutEvent.StopEdit)
        assertNull(model.uiState.value.session)
        assertNull(model.uiState.value.draft)
        model.event(WorkoutEvent.Save())
        model.event(WorkoutEvent.DeleteSet)
        assertFalse(model.uiState.value.busy)
        assertEquals(before, snapshot())
    }

    @Test fun leavingWorkoutResetsEdit() {
        val id = completed()
        val model = WorkoutViewModel(app, clock)
        awaitLoaded(model)
        model.event(WorkoutEvent.Open(id))
        model.event(WorkoutEvent.StartEdit(id))
        assertEquals(id, model.uiState.value.editing)
        model.event(WorkoutEvent.BackToList)
        awaitLoaded(model)
        assertNull(model.uiState.value.editing)
        model.event(WorkoutEvent.Open(id))
        assertNull(model.uiState.value.editing)
    }

    @Test fun tabTappedAgainReturnsFromWorkoutAndMusclesToFeed() {
        completed()
        OnboardingSettings(app).skipped = true
        ui.setContent { MaterialTheme { DiaryApp(ThemeMode.DARK) {} } }
        val tab = hasText("Тренировки") and isSelectable()
        ui.onNode(tab).performClick()
        openFromFeed("Готовая")
        await("Редактировать")
        ui.onNode(tab).performClick()
        await("Добавить прошедшую тренировку")

        openFromFeed("Готовая")
        await("Редактировать")
        reveal("Жим штанги лёжа")
        ui.onNodeWithContentDescription("Мышцы и техника").performClick()
        ui.onNode(tab).performClick()
        await("Добавить прошедшую тренировку")

        openFromFeed("Готовая")
        await("Редактировать")
        ui.onNodeWithContentDescription("Назад").performClick()
        await("Добавить прошедшую тренировку")
        ui.onNodeWithText("Упражнения").assertDoesNotExist()
    }

    @Test fun tabTappedDuringLoadReturnsToFeed() {
        completed()
        val gated = GatedApplication(app)
        val model = WorkoutViewModel(gated, clock)
        awaitLoaded(model)
        val owner = object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
        ViewModelProvider(owner, viewModelFactory { initializer { model } })
            .get("workout-0", WorkoutViewModel::class.java)
        OnboardingSettings(app).skipped = true
        ui.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                MaterialTheme { DiaryApp(ThemeMode.DARK) {} }
            }
        }
        val tab = hasText("Тренировки") and isSelectable()
        ui.onNode(tab).performClick()
        awaitLoaded(model)
        openFromFeed("Готовая")
        await("Редактировать")
        awaitLoaded(model)
        val gate = CountDownLatch(1)
        gated.gate = gate
        try {
            ui.runOnIdle { model.event(WorkoutEvent.Refresh) }
            assertTrue(model.uiState.value.busy)
            ui.onNode(tab).performClick()
            assertNull(model.uiState.value.opened)
        } finally {
            gated.gate = null
            gate.countDown()
        }
        awaitLoaded(model)
        await("Добавить прошедшую тренировку")
        assertNull(model.uiState.value.opened)
    }

    @Test fun setFormIsDroppedByLeavingToFeed() {
        val id = completed()
        val model = WorkoutViewModel(app, clock)
        awaitLoaded(model)
        model.event(WorkoutEvent.Open(id))
        model.event(WorkoutEvent.StartEdit(id))
        model.event(WorkoutEvent.Edit(id, SetDraft(exercise = "Жим", weight = "1", reps = "2")))
        assertNotNull(model.uiState.value.draft)
        model.event(WorkoutEvent.BackToList)
        assertNull(model.uiState.value.draft)
        assertNull(model.uiState.value.session)
        assertNull(model.uiState.value.opened)
    }

    private fun musclesRights(scale: Float): List<Float> {
        val names = listOf("Жим штанги лёжа", exerciseCatalog.maxBy { it.name.length }.name, "Присед",
            "Очень длинное название собственного упражнения для проверки переноса строки")
        ui.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                MaterialTheme {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        names.forEach { name ->
                            ExerciseCard(listOf(SetDraft(1, name, name, "60", "8")), emptyMap(), "Сегодня", {}, edit = {})
                        }
                    }
                }
            }
        }
        val buttons = ui.onAllNodes(hasContentDescription("Мышцы упражнения") or hasContentDescription("Мышцы и техника"))
        assertEquals(names.size, buttons.fetchSemanticsNodes().size)
        return buttons.fetchSemanticsNodes().map { it.positionInRoot.x + it.size.width }
    }

    @Test fun muscleIconSitsAtSameRightEdgeAtNormalFont() {
        val rights = musclesRights(1f)
        assertTrue("Правые края $rights", rights.max() - rights.min() <= 1f)
    }

    @Test fun muscleIconSitsAtSameRightEdgeAtLargeFont() {
        val rights = musclesRights(2f)
        assertTrue("Правые края $rights", rights.max() - rights.min() <= 1f)
    }

    private class GatedApplication(base: Context) : Application() {
        @Volatile var gate: CountDownLatch? = null

        init {
            attachBaseContext(base)
        }

        override fun getDatabasePath(name: String): File {
            gate?.await()
            return super.getDatabasePath(name)
        }
    }
}
