package app.calorietraining

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class WorkoutSetCompareTest {
    @get:Rule val ui = createComposeRule()
    private val app = RuntimeEnvironment.getApplication()
    private val clock = WorkoutTestClock().apply { set("2026-11-30T19:00:00") }
    private val bench = "Жим штанги лёжа"
    private val pullups = "Подтягивания"
    private val start = LocalDateTime.parse("2026-11-30T18:00")

    private fun prev(vararg sets: PreviousSet) = PreviousExercise(LocalDate.parse("2026-11-27"), sets.toList())
    private fun p(weight: String, reps: String, warmup: Boolean = false) = PreviousSet(weight, reps, warmup)
    private fun t(id: Long, weight: String, reps: String, warmup: Boolean = false, planned: Boolean = false,
        exercise: String = bench, group: String = "g") =
        SetDraft(id, group, exercise, weight, reps, planned, warmup, if (planned) null else start.plusMinutes(id))

    // region logic

    @Test fun pairsWarmupWithWarmupAndWorkingWithWorking() {
        val rows = compareRows(listOf(t(1, "20", "25", warmup = true), t(2, "60", "10")),
            prev(p("20", "2", true), p("40", "10"), p("40", "10")))
        assertEquals(listOf("", "1", "2"), rows.map { it.label })
        assertEquals(listOf("20", "40", "40"), rows.map { it.previous?.weight })
        assertEquals(listOf(1L, 2L, null), rows.map { it.today?.id })
        assertEquals(listOf(false, false, true), rows.map { it.next })
        assertTrue(rows[0].warmup)
    }

    @Test fun unequalWarmupsDoNotShiftWorkingRows() {
        val rows = compareRows(listOf(t(1, "20", "10", warmup = true), t(2, "30", "10", warmup = true), t(3, "60", "5")),
            prev(p("20", "5", true), p("40", "8"), p("45", "8")))
        assertEquals(listOf("", "", "1", "2"), rows.map { it.label })
        assertEquals(listOf("20", null, "40", "45"), rows.map { it.previous?.weight })
        assertEquals(listOf(1L, 2L, 3L, null), rows.map { it.today?.id })
        assertEquals(3, rows.indexOfFirst { it.next })
    }

    @Test fun todayLongerThanHistoryGetsNextRowWithoutPrevious() {
        val rows = compareRows(listOf(t(1, "60", "10"), t(2, "60", "9")), prev(p("40", "10")))
        assertEquals(listOf("1", "2", "3"), rows.map { it.label })
        assertNull(rows[1].previous)
        assertNull(rows[2].previous)
        assertTrue(rows[2].next)
        assertEquals(1, rows.count { it.next })
    }

    @Test fun missingHistoryAndEmptyTodayStillOfferAddRow() {
        val rows = compareRows(emptyList(), null)
        assertEquals(1, rows.size)
        assertTrue(rows.single().next)
        assertNull(rows.single().previous)
        assertNull(rows.single().today)
    }

    @Test fun finishedWarmupsMoveNextToWorkingRowOfHistory() {
        val rows = compareRows(listOf(t(1, "20", "10", warmup = true)), prev(p("20", "5", true), p("40", "8")))
        assertEquals(listOf("", "1"), rows.map { it.label })
        assertEquals(1, rows.indexOfFirst { it.next })
    }

    @Test fun ownWeightKeepsBlankWeightAndPairs() {
        val rows = compareRows(listOf(t(1, "", "8"), t(2, "", "7")), prev(p("", "6"), p("", "5"), p("52", "6")))
        assertEquals(listOf("", ""), rows.take(2).map { it.today?.weight })
        assertEquals(listOf("", "", "52"), rows.map { it.previous?.weight })
        assertTrue(rows[2].next)
    }

    @Test fun plannedSetsOccupyRowButKeepPlanStatus() {
        val rows = compareRows(listOf(t(1, "60", "10"), t(2, "62,5", "8", planned = true)), prev(p("40", "10"), p("40", "10"), p("40", "9")))
        assertTrue(rows[1].today!!.planned)
        assertEquals(2, rows.indexOfFirst { it.next })
    }

    // endregion

    // region screen

    private fun workout(vararg sets: SetDraft, live: Boolean = true, finished: Boolean = false) = Workout(7, sets.toList(),
        day = start.toLocalDate(), startedAt = start, live = live, finishedAt = if (finished) start.plusHours(1) else null)

    private var event: WorkoutEvent? = null

    private fun show(workout: Workout, history: Map<String, PreviousExercise>, editing: Long? = null) {
        val state = WorkoutState(list = listOf(workout), opened = workout.id, editing = editing, clock = clock,
            history = WorkoutHistory(workout.id, workout.day, history, workout.sets.map { it.exercise }.toSet()))
        ui.setContent { MaterialTheme { WorkoutContent(state, { event = it }) } }
    }

    private fun reveal(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(matcher)
        return ui.onNode(matcher)
    }

    @Test fun cardShowsNumberWasTodayAndAddRow() {
        show(workout(t(1, "20", "25", warmup = true), t(2, "60", "10")),
            mapOf(bench to prev(p("20", "2", true), p("40", "10"), p("40", "10"))))
        reveal(hasText("+ записать")).assertIsDisplayed()
        ui.onAllNodesWithText("+ записать").assertCountEquals(1)
        ui.onNodeWithText("Было").assertExists()
        ui.onNodeWithTag("first-time-badge").assertDoesNotExist()
        ui.onNodeWithText("Сегодня").assertExists()
        ui.onAllNodesWithText("20 кг × 2").assertCountEquals(1)
        ui.onAllNodesWithText("40 кг × 10").assertCountEquals(2)
        ui.onNodeWithText("20 кг × 25").assertExists()
        ui.onNodeWithText("прошлый раз", substring = true).assertExists()
        ui.onNode(hasContentDescription("Подход 1: 20 кг × 25, разминка")).assertExists()
        ui.onNode(hasContentDescription("Подход 2: 60 кг × 10, выполнен")).assertExists()
        ui.onNodeWithTag("compare-row-2").assert(hasAnyDescendant(hasText("+ записать")))
        ui.onNodeWithTag("compare-row-0").assert(hasAnyDescendant(hasContentDescription("Разминка")))
    }

    @Test fun activeWorkoutKeepsTodayColumnAfterMidnight() {
        clock.set("2026-12-08T00:10")
        val started = LocalDateTime.parse("2026-12-07T23:40")
        val set = t(1, "60", "10").copy(doneAt = started.plusMinutes(25))
        show(Workout(7, listOf(set), day = started.toLocalDate(), startedAt = started, live = true), emptyMap())

        reveal(hasText("Сегодня")).assertIsDisplayed()
    }

    @Test fun finishedWorkoutFromYesterdayUsesDateColumn() {
        clock.set("2026-12-08T00:10")
        val started = LocalDateTime.parse("2026-12-07T23:40")
        val set = t(1, "60", "10").copy(doneAt = started.plusMinutes(10))
        show(Workout(7, listOf(set), day = started.toLocalDate(), startedAt = started,
            live = true, finishedAt = started.plusMinutes(15)), emptyMap())

        reveal(hasText("7 дек.")).assertIsDisplayed()
        ui.onNodeWithText("Сегодня").assertDoesNotExist()
    }

    @Test fun addRowRunsExistingAddAndKeepsTileEditing() {
        show(workout(t(1, "60", "10")), mapOf(bench to prev(p("40", "10"), p("40", "9"))))
        reveal(hasText("+ записать")).performClick()
        val add = event as WorkoutEvent.Edit
        assertEquals(7L, add.session)
        assertNull(add.draft.id)
        assertEquals("60", add.draft.weight)
        assertEquals("g", add.draft.group)
        reveal(hasContentDescription("Подход 1: 60 кг × 10, выполнен")).performClick()
        assertEquals(1L, (event as WorkoutEvent.Edit).draft.id)
    }

    @Test fun firstExerciseHasOnlyTodayColumn() {
        show(workout(t(1, "25", "10", exercise = "Тяга гантели одной рукой")), emptyMap())
        reveal(hasText("+ записать")).assertIsDisplayed()
        ui.onNodeWithText("25 кг × 10").assertExists()
        ui.onNodeWithText("Сегодня").assertExists()
        ui.onNodeWithText("Было").assertDoesNotExist()
        ui.onNodeWithText("—").assertDoesNotExist()
    }

    @Test fun eachWarmupRowUsesAnIconAndKeepsItsSpokenDescription() {
        show(workout(t(1, "20", "10", warmup = true), t(2, "30", "8", warmup = true),
            t(3, "60", "5")), emptyMap())
        reveal(hasText("60 кг × 5")).assertExists()
        ui.onAllNodesWithContentDescription("Разминка").assertCountEquals(2)
        ui.onNodeWithText("Р").assertDoesNotExist()
        ui.onNodeWithContentDescription("Подход 1: 20 кг × 10, разминка").assertExists()
        ui.onNodeWithContentDescription("Подход 2: 30 кг × 8, разминка").assertExists()
    }

    @Test fun recordingFirstSetShowsBadgeUntilCardIsCollapsed() {
        val today = FoodStore(app, clock = clock).use { store ->
            store.fixture("Сегодня", start.toString(), live = true).also { id ->
                store.saveSet(id, t(1, "20", "10", planned = true).copy(id = null), planned = true)
            }
        }
        val model = model()
        ui.setContent { MaterialTheme { WorkoutContent(model.uiState.collectAsState().value, model::event) } }
        ui.awaitUntil(10_000) { !model.uiState.value.busy }
        model.event(WorkoutEvent.Open(today))
        model.awaitHistory(today)
        reveal(hasText("+ записать")).assertIsDisplayed()
        ui.onNodeWithTag("first-time-badge").assertDoesNotExist()
        ui.onNodeWithText("+ записать").performClick()
        ui.awaitUntil(5_000) { ui.onAllNodesWithText("Записать подход").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Записать подход").performClick()
        ui.awaitUntil(10_000) { model.uiState.value.list.first { it.id == today }.sets.any { !it.planned } }
        reveal(hasText("Впервые! Новое упражнение в вашем дневнике")).assertIsDisplayed()
        ui.onNodeWithTag("first-time-badge").assertExists()
        reveal(hasText(bench)).performClick()
        ui.onNodeWithTag("first-time-badge").assertDoesNotExist()
    }

    @Test fun finishedFirstExerciseHasOnlyDatedColumnAndNoBadge() {
        clock.set("2026-12-06T19:00")
        val (first, later) = FoodStore(app, clock = clock).use { store ->
            val initial = store.fixture("Первая тренировка", "2026-12-05T18:00:31", live = true)
            store.finishWorkout(initial, LocalDateTime.parse("2026-12-05T18:30"))
            store.moveWorkout(initial, LocalDate.parse("2026-12-04"))
            val later = store.fixture("Повторная", "2026-12-06T18:00")
            store.saveSet(initial, t(1, "25", "10").copy(id = null))
            store.saveSet(later, t(2, "35", "8").copy(id = null))
            initial to later
        }
        val model = model()
        ui.setContent { MaterialTheme { WorkoutContent(model.uiState.collectAsState().value, model::event) } }
        ui.awaitUntil(10_000) { model.uiState.value.list.any { it.id == later } && !model.uiState.value.busy }
        reveal(hasText("Первая тренировка")).performClick()
        model.awaitHistory(first)
        reveal(hasText("25 кг × 10")).assertExists()
        ui.onNodeWithText("4 дек.").assertIsDisplayed()
        ui.onNodeWithText("Сегодня").assertDoesNotExist()
        ui.onNodeWithText("Было").assertDoesNotExist()
        ui.onNodeWithTag("compare-row-0").assert(!hasAnyDescendant(hasText("—")))
        ui.onNodeWithTag("first-time-badge").assertDoesNotExist()
    }

    @Test fun ownWeightIsShownWithExistingLabelNotZero() {
        show(workout(t(1, "", "8", exercise = pullups)), mapOf(pullups to prev(p("", "6"), p("52", "6"))))
        reveal(hasText("Свой вес × 6")).assertExists()
        ui.onNodeWithText("Свой вес × 8").assertExists()
        ui.onNodeWithText("0 кг ×", substring = true).assertDoesNotExist()
        ui.onNodeWithText("52 кг × 6").assertExists()
    }

    @Test fun viewingFinishedWorkoutShowsHistoryWithoutActions() {
        show(workout(t(1, "60", "10"), live = false, finished = true), mapOf(bench to prev(p("40", "10"), p("40", "9"))))
        reveal(hasText("40 кг × 9")).assertExists()
        ui.onNodeWithText("+ записать").assertDoesNotExist()
        ui.onNode(hasContentDescription("Подход 1: 60 кг × 10, выполнен")).performClick()
        assertNull(event)
    }

    @Test fun plannedSetIsNotCountedAsDoneInCard() {
        show(workout(t(1, "60", "10"), t(2, "62,5", "8", planned = true)), mapOf(bench to prev(p("40", "10"))))
        reveal(hasContentDescription("Подход 2: 62,5 кг × 8, в плане")).assertExists()
        ui.onNodeWithText("Следующий · $bench").assertExists()
        ui.onNodeWithTag("set-complete").assertExists()
        ui.onNodeWithTag("set-edit-planned").assertExists()
    }

    // endregion

    // region model

    private fun fixtureHistory(): Pair<Long, Long> = FoodStore(app, clock = clock).use { store ->
        val old = store.fixture("Прошлая", "2026-11-27T18:00")
        store.saveSet(old, SetDraft(group = "a", exercise = bench, weight = "20", reps = "2", warmup = true))
        store.saveSet(old, SetDraft(group = "a", exercise = bench, weight = "40", reps = "10"))
        store.saveSet(old, SetDraft(group = "b", exercise = pullups, weight = "", reps = "6"))
        store.saveSet(old, SetDraft(group = "c", exercise = "Присед", weight = "80", reps = "5"), planned = true)
        val today = store.fixture("Сегодня", "2026-11-30T18:00", live = true)
        store.saveSet(today, SetDraft(group = "x", exercise = bench, weight = "60", reps = "10"))
        old to today
    }

    private fun model(loader: (suspend (LocalDate, Long, List<String>) -> Map<String, PreviousExercise>)? = null) =
        WorkoutViewModel(app, clock, loader)

    private fun WorkoutViewModel.awaitHistory(session: Long) =
        ui.awaitUntil(10_000) { uiState.value.history?.session == session && !uiState.value.busy }

    @Test fun historyIsLoadedOncePerScreenForAllExercisesAndKeepsStoreRule() {
        val (old, today) = fixtureHistory()
        val m = model()
        ui.awaitUntil(10_000) { !m.uiState.value.busy }
        m.event(WorkoutEvent.Open(today))
        m.awaitHistory(today)
        val history = m.uiState.value.history!!.byExercise
        assertEquals(listOf("20", "40"), history.getValue(bench).sets.map { it.weight })
        assertEquals(LocalDate.parse("2026-11-27"), history.getValue(bench).day)
        assertTrue(history.getValue(bench).sets.first().warmup)
        assertFalse("Запланированные подходы прошлой тренировки не считаются", "Присед" in history)
        assertFalse(old == today)
    }

    @Test fun sameDaySessionsUseOnlyEarlierSessionAndFutureIsIgnored() {
        val (early, later, future) = FoodStore(app, clock = clock).use { store ->
            val a = store.fixture("Утро", "2026-11-30T08:00")
            store.saveSet(a, SetDraft(group = "a", exercise = bench, weight = "50", reps = "5"))
            val b = store.fixture("Вечер", "2026-11-30T18:00")
            store.saveSet(b, SetDraft(group = "b", exercise = bench, weight = "60", reps = "5"))
            val f = store.fixture("Завтра", "2026-12-01T18:00")
            store.saveSet(f, SetDraft(group = "f", exercise = bench, weight = "99", reps = "5"))
            Triple(a, b, f)
        }
        val m = model()
        ui.awaitUntil(10_000) { !m.uiState.value.busy }
        m.event(WorkoutEvent.Open(later))
        m.awaitHistory(later)
        assertEquals("50", m.uiState.value.history!!.byExercise.getValue(bench).sets.single().weight)
        m.event(WorkoutEvent.Open(early))
        m.awaitHistory(early)
        assertTrue(m.uiState.value.history!!.byExercise.isEmpty())
        m.event(WorkoutEvent.Open(future))
        m.awaitHistory(future)
        assertEquals("60", m.uiState.value.history!!.byExercise.getValue(bench).sets.single().weight)
    }

    @Test fun lateResultOfPreviousSessionDoesNotReplaceCurrent() {
        val (old, today) = fixtureHistory()
        val gate = CompletableDeferred<Unit>()
        val loader: suspend (LocalDate, Long, List<String>) -> Map<String, PreviousExercise> = { _, session, names ->
            if (session == old) gate.await()
            names.associateWith { prev(p(if (session == old) "111" else "222", "1")) }
        }
        val m = model(loader)
        ui.awaitUntil(10_000) { !m.uiState.value.busy }
        m.event(WorkoutEvent.Open(old))
        m.event(WorkoutEvent.Open(today))
        m.awaitHistory(today)
        gate.complete(Unit)
        ui.waitForIdle()
        ui.awaitUntil(5_000) { true }
        val history = m.uiState.value.history!!
        assertEquals(today, history.session)
        assertEquals("222", history.byExercise.getValue(bench).sets.single().weight)
    }

    @Test fun timerTicksDoNotReloadHistory() {
        val (_, today) = fixtureHistory()
        val calls = AtomicInteger()
        val m = model { _, _, names -> calls.incrementAndGet(); names.associateWith { prev(p("1", "1")) } }
        ui.awaitUntil(10_000) { !m.uiState.value.busy }
        ui.mainClock.autoAdvance = false
        ui.setContent { MaterialTheme { WorkoutContent(m.uiState.collectAsState().value, m::event) } }
        m.event(WorkoutEvent.Open(today))
        ui.mainClock.advanceTimeBy(100)
        m.awaitHistory(today)
        val before = calls.get()
        assertTrue(before >= 1)
        clock.set("2026-11-30T19:30:00")
        ui.mainClock.advanceTimeBy(6_000)
        ui.waitForIdle()
        assertEquals(before, calls.get())
    }

    @Test fun savingSetUpdatesRowAndMovesHighlight() {
        val (_, today) = fixtureHistory()
        val m = model()
        ui.setContent { MaterialTheme { WorkoutContent(m.uiState.collectAsState().value, m::event) } }
        ui.awaitUntil(10_000) { !m.uiState.value.busy }
        m.event(WorkoutEvent.Open(today))
        m.awaitHistory(today)
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("+ записать"))
        ui.onNodeWithTag("compare-row-1").assert(hasAnyDescendant(hasText("60 кг × 10")))
        ui.onNodeWithText("+ записать").performClick()
        ui.awaitUntil(5_000) { ui.onAllNodesWithText("Записать подход").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Вес, кг").performTextReplacement("65")
        ui.onNodeWithContentDescription("Повторы").performTextReplacement("8")
        ui.onNodeWithText("Записать подход").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("65 кг × 8").fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("+ записать"))
        ui.onNodeWithTag("compare-row-2").assert(hasAnyDescendant(hasText("65 кг × 8")))
        ui.onNodeWithTag("compare-row-3").assert(hasAnyDescendant(hasText("+ записать")))
    }

    @Test fun wasColumnStaysWhileHistoryLoadsAndWhenExerciseIsAdded() {
        val (_, today) = fixtureHistory()
        val squat = "Присед"
        val first = CompletableDeferred<Unit>()
        val second = CompletableDeferred<Unit>()
        val loader: suspend (LocalDate, Long, List<String>) -> Map<String, PreviousExercise> = { _, _, names ->
            (if (squat in names) second else first).await()
            names.filter { it == bench }.associateWith { prev(p("40", "10")) }
        }
        val m = model(loader)
        ui.setContent { MaterialTheme { WorkoutContent(m.uiState.collectAsState().value, m::event) } }
        ui.awaitUntil(10_000) { !m.uiState.value.busy }
        m.event(WorkoutEvent.Open(today))
        ui.onAllNodesWithText(bench)[0].assertExists()
        ui.onNodeWithText("Было").assertExists()
        ui.onNodeWithTag("first-time-badge").assertDoesNotExist()
        first.complete(Unit)
        m.awaitHistory(today)
        ui.onNodeWithText("Было").assertExists()
        m.event(WorkoutEvent.Edit(today, SetDraft(exercise = squat, weight = "50", reps = "5")))
        m.event(WorkoutEvent.Save())
        ui.awaitUntil(10_000) { m.uiState.value.list.first { it.id == today }.sets.any { it.exercise == squat } }
        ui.awaitUntil(10_000) { !m.uiState.value.busy }
        ui.waitForIdle()
        ui.onAllNodesWithText(bench)[0].assertExists()
        ui.onNodeWithText("Было").assertExists()
        ui.onNodeWithTag("first-time-badge").assertDoesNotExist()
        second.complete(Unit)
        ui.awaitUntil(10_000) { ui.onAllNodesWithTag("first-time-badge").fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithText("Было").assertCountEquals(0)
        m.event(WorkoutEvent.SetExerciseExpanded(today, "x", true))
        ui.awaitUntil(5_000) { ui.onAllNodesWithText("Было").fetchSemanticsNodes().size == 1 }
    }

    @Test fun exerciseWithoutLoadedHistoryIsNotFirstTime() {
        val history = WorkoutHistory(7, start.toLocalDate(), emptyMap(), loaded = emptySet())
        assertFalse(history.isNew(bench))
        assertTrue(history.copy(loaded = setOf(bench)).isNew(bench))
        assertFalse(history.copy(loaded = setOf(bench), byExercise = mapOf(bench to prev(p("40", "10")))).isNew(bench))
    }

    // endregion
}
