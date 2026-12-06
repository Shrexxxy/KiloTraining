package app.calorietraining

import android.app.Application
import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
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
import java.util.concurrent.CountDownLatch

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class WorkoutFlowTest {
    @get:Rule val ui = createComposeRule()
    private val app = RuntimeEnvironment.getApplication()
    private val clock = WorkoutTestClock()

    private fun show(model: WorkoutViewModel = WorkoutViewModel(app, clock)) {
        ui.setContent { MaterialTheme { WorkoutContent(model.uiState.collectAsState().value, model::event) } }
        ui.awaitUntil(10_000) {
            !model.uiState.value.busy
        }
    }

    private fun awaitActiveWorkoutCard(): SemanticsNodeInteraction {
        val card = ui.onNodeWithTag("active-workout-card")
        ui.awaitUntil(5_000) { card.isDisplayed() }
        return card
    }

    private fun await(text: String): SemanticsNodeInteraction {
        ui.awaitUntil(5_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        return ui.onNodeWithText(text)
    }

    private fun reveal(text: String): SemanticsNodeInteraction {
        val list = hasScrollToIndexAction()
        ui.awaitUntil(5_000) { ui.onAllNodes(list).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(list).performScrollToNode(hasText(text))
        return ui.onNode(hasText(text) and hasAnyAncestor(list))
    }

    private fun selectCalendarDay(day: String) {
        ui.onNodeWithText(", $day ноября 2026", substring = true).performClick()
        ui.onNodeWithText("Выбрать").performClick()
    }

    private fun fixtureList() = FoodStore(app).use { store ->
        store.fixture("Старая", "2026-11-20")
        store.fixture("Записанная", "2026-11-21T18:00")
        store.fixture("Живая", "2026-11-23T19:05", live = true)
    }

    @Test fun allWorkoutsAreNewestFirstAndLegacyDateHasNoTime() {
        fixtureList()
        show()
        val newest = reveal("Живая").fetchSemanticsNode().boundsInRoot.top
        val recorded = ui.onNodeWithText("Записанная").fetchSemanticsNode().boundsInRoot.top
        assertTrue(newest < recorded)
        reveal("Записанная").assertIsDisplayed()
        val middle = ui.onNodeWithText("Записанная").fetchSemanticsNode().boundsInRoot.top
        val oldest = ui.onNodeWithText("Старая").fetchSemanticsNode().boundsInRoot.top
        assertTrue(middle < oldest)
        reveal("Старая").assert(hasContentDescription(LocalDate.parse("2026-11-20").caption()))
        ui.onNodeWithText("00:00", substring = true).assertDoesNotExist()
    }

    @Test fun startCreatesLiveWorkoutAndOnlyOneCanRun() {
        clock.set("2026-11-23T18:42:31")
        show()
        ui.onNodeWithText("Добавить прошедшую тренировку").assertIsEnabled()
        ui.onNodeWithText("Начать тренировку").performClick()
        ui.onNodeWithText("Без шаблона").performClick()
        await("Завершить тренировку")
        ui.onNodeWithText("0:00").assertIsDisplayed()
        FoodStore(app).use { store ->
            assertEquals(listOf("2026-11-23", "2026-11-23T18:42:31", "1", null),
                store.row("SELECT day,started_at,live,finished_at FROM workout"))
        }
        ui.headerBack()
        awaitActiveWorkoutCard().assertIsDisplayed()
        ui.onNodeWithText("Идёт тренировка").assertIsDisplayed()
        ui.onNodeWithText("Добавить прошедшую тренировку").assertDoesNotExist()
        ui.onNodeWithText("Начать тренировку").assertDoesNotExist()
    }

    @Test fun templateWorkoutTimerStartsAtZero() {
        clock.set("2026-11-23T18:42:31")
        FoodStore(app).use { store ->
            val source = store.newWorkout(LocalDate.parse("2026-11-20"))
            store.saveSet(source, SetDraft(exercise = "Жим", weight = "60", reps = "8"))
            store.saveTemplate(source, "Верх А")
        }
        show()
        ui.onNodeWithText("Начать тренировку").performClick()
        ui.onNodeWithText("Верх А").performClick()
        await("Завершить тренировку")
        ui.onNodeWithText("0:00").assertIsDisplayed()
        FoodStore(app).use { store ->
            assertEquals(listOf("2026-11-23T18:42:31"), store.row("SELECT started_at FROM workout WHERE live=1"))
        }
    }

    @Test fun legacyStartShowsMinuteAndTimerWithoutRewritingStoredTime() {
        clock.set("2026-11-23T19:00:31")
        val id = FoodStore(app).use { it.fixture("Силовая", "2026-11-23T18:42", live = true) }
        show()
        awaitActiveWorkoutCard().performClick()
        await("18:31").assertIsDisplayed()
        ui.onNodeWithContentDescription("Действия тренировки").performClick()
        ui.onNodeWithText("18:42").assertIsDisplayed()
        FoodStore(app, clock = clock).use { store ->
            assertEquals(listOf("2026-11-23T18:42"), store.row("SELECT started_at FROM workout WHERE id=$id"))
            store.finishWorkout(id)
            assertEquals(listOf("2026-11-23T18:42", "19"),
                store.row("SELECT started_at,minutes FROM workout WHERE id=$id"))
        }
    }

    @Test fun manualStartEditStoresMinutesAndDisplaysTheSelectedTime() {
        val id = FoodStore(app).use { it.fixture("Силовая", "2026-11-21T18:42:31") }
        val model = WorkoutViewModel(app, clock)
        show(model)
        reveal("Силовая").performClick()
        reveal("Начало").assertIsDisplayed()
        ui.onNodeWithText("18:42").assertExists()
        ui.onNodeWithText("18:42:31", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Начало").performClick()
        ui.onNodeWithText("Часы").performTextReplacement("17")
        ui.onNodeWithText("Минуты").performTextReplacement("05")
        ui.onNodeWithText("Сохранить").performClick()
        await("17:05").assertIsDisplayed()
        FoodStore(app).use { store ->
            assertEquals(listOf("2026-11-21T17:05"), store.row("SELECT started_at FROM workout WHERE id=$id"))
        }
    }

    @Test fun recordingUsesSelectedPastDateAndTime() {
        show()
        ui.onNodeWithText("Добавить прошедшую тренировку").performClick()
        ui.onNodeWithText("Дата").performClick()
        selectCalendarDay("21")
        ui.onNodeWithText("Часы").performTextReplacement("18")
        ui.onNodeWithText("Минуты").performTextReplacement("00")
        ui.onNodeWithText("Записать").performClick()
        await("Добавить упражнение")
        FoodStore(app).use { store ->
            assertEquals(listOf("2026-11-21", "2026-11-21T18:00", "0"),
                store.row("SELECT day,started_at,live FROM workout"))
        }
    }

    @Test fun liveWorkoutShowsRestAcrossExercisesAndCompletes() {
        val id = FoodStore(app, clock = clock).use { store ->
            val session = store.fixture("Силовая", "2026-11-23T19:05", live = true)
            val bench = SetDraft(group = "bench", exercise = "Жим штанги лёжа", weight = "40", reps = "10")
            clock.set("2026-11-23T19:10:00")
            store.saveSet(session, bench)
            clock.set("2026-11-23T19:12:30")
            store.saveSet(session, SetDraft(group = "row", exercise = "Тяга", weight = "45", reps = "9"))
            clock.set("2026-11-23T19:15:00")
            store.saveSet(session, bench.copy(weight = "60", reps = "8"))
            session
        }
        clock.set("2026-11-23T19:16:40")
        show()
        awaitActiveWorkoutCard().performClick()
        ui.onNodeWithText("1:40").assertIsDisplayed()
        reveal("Тяга").assertIsDisplayed()
        val row = ui.onNodeWithText("Тяга").fetchSemanticsNode().boundsInRoot.top
        val bench = ui.onNode(hasText("Жим штанги лёжа") and hasAnyAncestor(hasScrollToIndexAction()))
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(row < bench)
        ui.onNodeWithText("Тяга").performClick()
        reveal("Жим штанги лёжа").assertIsDisplayed()
        assertEquals(2, ui.onAllNodesWithText("отдых 2:30").fetchSemanticsNodes().size)
        val first = ui.onNodeWithText("40 кг × 10").fetchSemanticsNode().boundsInRoot
        val second = ui.onNodeWithText("60 кг × 8").fetchSemanticsNode().boundsInRoot
        assertTrue(first.top < second.top || first.top == second.top && first.left < second.left)
        clock.set("2026-11-23T20:01:00")
        reveal("Завершить тренировку").performClick()
        ui.onNodeWithText("Завершить").performClick()
        ui.awaitUntil(5_000) { ui.onAllNodesWithText("Завершить тренировку").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("rest-ring").assertDoesNotExist()
        FoodStore(app).use { store ->
            assertEquals(listOf("2026-11-23T20:01", "56"),
                store.row("SELECT finished_at,minutes FROM workout WHERE id=$id"))
        }
    }

    @Test fun staleLiveWorkoutFinishesOnOpeningTab() {
        val id = FoodStore(app).use { store ->
            val session = store.fixture("Вчерашняя", "2026-11-23T19:05", live = true)
            store.fixtureSet(session, "bench", "Жим", "60", "8", "2026-11-23T19:15:00")
            session
        }
        clock.set("2026-11-23T22:20:00")
        show()
        ui.onNodeWithText("Идёт тренировка", substring = true).assertDoesNotExist()
        FoodStore(app).use { store ->
            assertEquals(listOf("2026-11-23T19:15", "10"),
                store.row("SELECT finished_at,minutes FROM workout WHERE id=$id"))
        }
    }

    @Test fun creationAndEditingHaveDistinctActionsAndNewSetInheritsValues() {
        val id = FoodStore(app).use { store ->
            val id = store.fixture("Силовая", "2026-11-20")
            store.fixtureSet(id, "bench", "Жим штанги лёжа", "55", "9", null)
            id
        }
        val model = loadedModel()
        show(model)
        reveal("Силовая").performClick()
        await("Редактировать").performClick()
        reveal("Добавить упражнение").performClick()
        await("Новое упражнение").assertIsDisplayed()
        ui.onNodeWithText("Удалить подход").assertDoesNotExist()
        ui.onNodeWithContentDescription("Выбрать из каталога").performClick()
        await("Каталог упражнений").assertIsDisplayed()
        ui.headerBack()
        await("Новое упражнение").assertIsDisplayed()
        ui.onNodeWithText("Название упражнения").performTextInput("Жим штанги лёжа")
        ui.onNodeWithContentDescription("Вес, кг").performTextReplacement("60")
        ui.onNodeWithContentDescription("Повторы").performTextReplacement("12")
        ui.onNodeWithText("Сохранить изменения").assertDoesNotExist()
        saveSetWhileHeld(model, "Записать подход", "Добавить в план")
        reveal("60 кг × 12").performClick()
        await("Изменить подход").assertIsDisplayed()
        ui.onNodeWithText("Удалить подход").assertExists()
        ui.onNodeWithText("Записать подход").assertDoesNotExist()
        ui.onNodeWithContentDescription("Повторы").performTextReplacement("8")
        saveSetWhileHeld(model, "Сохранить изменения", "Вернуть в план")
        reveal("60 кг × 8").assertIsDisplayed()
        reveal("+ записать").performClick()
        await("Новый подход · Жим штанги лёжа").assertIsDisplayed()
        ui.onNode(hasSetTextAction() and hasText("60")).assertExists()
        ui.onNode(hasSetTextAction() and hasText("8")).assertExists()
        saveSetWhileHeld(model, "Записать подход", "Добавить в план")
        FoodStore(app).use { store ->
            assertEquals(listOf("3", "2"), store.row(
                "SELECT count(*), sum(weight=60 AND reps=8 AND planned=0) FROM lifting WHERE session=$id"
            ))
        }
    }

    private fun saveSetWhileHeld(model: WorkoutViewModel, primary: String, secondary: String) {
        duringLoad(model) {
            await(primary).assertIsEnabled().performClick()
            ui.awaitUntil(5_000) { model.uiState.value.busy }
            await(primary).assertIsNotEnabled()
            await(secondary).assertIsNotEnabled()
            ui.runOnIdle { model.event(WorkoutEvent.Save(planned = true)) }
        }
        ui.awaitUntil(10_000) {
            val state = model.uiState.value
            !state.busy && state.draft == null && state.editing == state.opened
        }
        await("Готово")
    }

    @Test fun returnToPlanClearsTimestampAndCompleteRecordsClockTime() {
        val id = FoodStore(app).use { store ->
            val session = store.fixture("Силовая", "2026-11-23T19:05", live = true)
            store.fixtureSet(session, "bench", "Жим", "60", "8", "2026-11-23T19:10:00")
            session
        }
        clock.set("2026-11-23T19:12:30")
        show()
        awaitActiveWorkoutCard().performClick()
        reveal("60 кг × 8").performClick()
        ui.onNodeWithContentDescription("Повторы").performTextReplacement("7")
        ui.onNodeWithText("Сохранить изменения").assertIsDisplayed().performClick()
        await("+ Добавить упражнение")
        reveal("60 кг × 7").assertIsDisplayed()
        FoodStore(app).use { store ->
            assertEquals(listOf("0", "2026-11-23T19:10:00"), store.row("SELECT planned,done_at FROM lifting WHERE session=$id"))
        }
        reveal("60 кг × 7").performClick()
        ui.onNodeWithText("Вернуть в план").assertIsDisplayed().performClick()
        await("Засчитать")
        FoodStore(app).use { store ->
            assertEquals(listOf("1", null), store.row("SELECT planned,done_at FROM lifting WHERE session=$id"))
        }
        ui.onNodeWithText("Засчитать").assertIsDisplayed().performClick()
        ui.awaitUntil(5_000) { ui.onAllNodesWithText("Засчитать").fetchSemanticsNodes().isEmpty() }
        FoodStore(app).use { store ->
            assertEquals(listOf("0", "2026-11-23T19:12:30"), store.row("SELECT planned,done_at FROM lifting WHERE session=$id"))
        }
    }

    @Test fun feedHasNoJumpToDateButton() {
        fixtureList()
        show()
        ui.onNodeWithText("Записанная").assertIsDisplayed()
        ui.onNodeWithText("К дате").assertDoesNotExist()
    }

    private fun loadedModel(): WorkoutViewModel = WorkoutViewModel(GatedApplication(app), clock).also(::awaitLoaded)

    private fun awaitLoaded(model: WorkoutViewModel) {
        ui.awaitUntil(10_000) { !model.uiState.value.busy }
    }

    private fun duringLoad(
        model: WorkoutViewModel,
        change: (FoodStore.() -> Unit)? = null,
        action: FoodStore.() -> Unit,
    ) {
        FoodStore(app).use { store ->
            val held = model.getApplication<GatedApplication>()
            val gate = CountDownLatch(1)
            held.gate = gate
            try {
                change?.invoke(store)
                store.action()
                assertTrue(model.uiState.value.busy)
            } finally {
                held.gate = null
                gate.countDown()
            }
        }
    }

    private fun recorded(title: String = "Силовая"): Long =
        FoodStore(app).use { it.fixture(title, "2026-11-20") }

    @Test fun opensDuringRefreshAndKeepsSelectionWithFreshRows() {
        val id = recorded()
        val model = loadedModel()
        duringLoad(model, { fixture("Добавленная", "2026-11-21") }) {
            model.event(WorkoutEvent.Refresh)
            model.event(WorkoutEvent.Open(id))
            assertEquals(id, model.uiState.value.opened)
        }
        awaitLoaded(model)
        assertEquals(id, model.uiState.value.opened)
        assertTrue(model.uiState.value.list.any { it.title == "Добавленная" })
    }

    @Test fun goesBackDuringRefreshAndStaysOnList() {
        val id = recorded()
        val model = loadedModel()
        model.event(WorkoutEvent.Open(id))
        duringLoad(model) {
            model.event(WorkoutEvent.Refresh)
            model.event(WorkoutEvent.BackToList)
            assertNull(model.uiState.value.opened)
        }
        awaitLoaded(model)
        assertNull(model.uiState.value.opened)
    }

    @Test fun lastTransitionDuringRefreshWins() {
        val first = recorded()
        val second = recorded("Вторая")
        val model = loadedModel()
        duringLoad(model) {
            model.event(WorkoutEvent.Refresh)
            model.event(WorkoutEvent.Open(first))
            model.event(WorkoutEvent.BackToList)
            model.event(WorkoutEvent.Open(second))
            assertEquals(second, model.uiState.value.opened)
        }
        awaitLoaded(model)
        assertEquals(second, model.uiState.value.opened)
    }

    @Test fun openingPreviousWorkoutTakesPriorityOverNewLiveWorkout() {
        val id = recorded()
        val model = loadedModel()
        duringLoad(model) {
            model.event(WorkoutEvent.StartLive)
            model.event(WorkoutEvent.Open(id))
            assertEquals(id, model.uiState.value.opened)
        }
        awaitLoaded(model)
        assertEquals(id, model.uiState.value.opened)
        assertEquals(1, model.uiState.value.list.count { it.active })
        assertEquals(2, model.uiState.value.list.size)
    }

    @Test fun startingLiveWorkoutWithoutNavigationOpensIt() {
        val model = loadedModel()
        duringLoad(model) { model.event(WorkoutEvent.StartLive) }
        awaitLoaded(model)
        assertEquals(model.uiState.value.list.single { it.active }.id, model.uiState.value.opened)
    }

    @Test fun writesDuringLoadAreDropped() {
        val id = recorded()
        val model = loadedModel()
        duringLoad(model) {
            model.event(WorkoutEvent.StartLive)
            model.event(WorkoutEvent.Remove(id))
            model.event(WorkoutEvent.StartLive)
        }
        awaitLoaded(model)
        FoodStore(app).use { store ->
            assertEquals(listOf("2", "1", "1"), store.row(
                "SELECT count(*), sum(live), sum(id=$id) FROM workout"
            ))
        }
    }

    @Test fun refreshErrorKeepsOpenedWorkoutAndNextRefreshClearsError() {
        val id = recorded()
        val model = loadedModel()
        ui.setContent { MaterialTheme { WorkoutContent(model.uiState.collectAsState().value, model::event) } }
        duringLoad(model, { writableDatabase.execSQL("ALTER TABLE workout RENAME TO unavailable_workout") }) {
            model.event(WorkoutEvent.Refresh)
            model.event(WorkoutEvent.Open(id))
        }
        try {
            awaitLoaded(model)
            assertEquals(id, model.uiState.value.opened)
            await("Не удалось открыть или сохранить тренировку").assertIsDisplayed()
        } finally {
            FoodStore(app).use {
                it.writableDatabase.execSQL("ALTER TABLE unavailable_workout RENAME TO workout")
            }
        }
        model.event(WorkoutEvent.Refresh)
        awaitLoaded(model)
        assertEquals(id, model.uiState.value.opened)
        ui.onNodeWithText("Не удалось открыть или сохранить тренировку").assertDoesNotExist()
    }

    @Test fun workoutRemovedDuringRefreshClosesWhenRowsArrive() {
        val id = recorded()
        val model = loadedModel()
        duringLoad(model) {
            model.event(WorkoutEvent.Refresh)
            model.event(WorkoutEvent.Open(id))
            writableDatabase.delete("workout", "id=?", arrayOf(id.toString()))
            assertEquals(id, model.uiState.value.opened)
        }
        awaitLoaded(model)
        assertNull(model.uiState.value.opened)
        assertTrue(model.uiState.value.list.isEmpty())
        assertNull(model.uiState.value.error)
    }

    @Test fun diaryOpensWorkoutDuringTabRefreshAndReturnsToFeedDuringRefresh() {
        val id = recorded()
        FoodStore(app).use { it.fixtureSet(id, "bench", "Жим", "60", "8", null) }
        val model = loadedModel()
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
        val workouts = ui.onNode(hasText("Тренировки") and isSelectable())
        duringLoad(model) {
            workouts.performClick()
            ui.awaitUntil(10_000) { model.uiState.value.busy }
            reveal("Силовая").performClick()
            ui.onNodeWithText("Редактировать").assertIsDisplayed()
        }
        awaitLoaded(model)
        ui.onNodeWithText("Редактировать").assertIsDisplayed()
        duringLoad(model) {
            ui.runOnIdle { model.event(WorkoutEvent.Refresh) }
            ui.headerBack()
            await("Добавить прошедшую тренировку").assertIsDisplayed()
        }
        awaitLoaded(model)
        workouts.performClick()
        awaitLoaded(model)
        reveal("Силовая").assertIsDisplayed()
        ui.onNodeWithText("Добавить упражнение").assertDoesNotExist()
    }

    /** Держит открытие базы моделью, не блокируя саму базу. */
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
