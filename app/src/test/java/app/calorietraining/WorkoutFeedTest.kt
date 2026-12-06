package app.calorietraining

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class WorkoutFeedTest {
    @get:Rule val ui = createComposeRule()
    private val date = LocalDate.of(2026, 11, 27)
    private val clock = WorkoutTestClock().apply { set("2026-11-27T18:42:07") }
    private val theme = mutableStateOf(ThemeMode.DARK)

    @Before fun resetFont() = RuntimeEnvironment.setFontScale(1f)

    @Test fun startButtonShowsOnlyItsTitle() {
        show(WorkoutState(clock = clock)) {}
        await("Начать тренировку").assertHasClickAction()
        ui.onNodeWithText("С нуля или по шаблону", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun pastRecordingUsesOneSecondaryButtonIncludingItsHint() {
        show(WorkoutState(clock = clock)) {}
        val label = "Добавить прошедшую тренировку"
        val explanation = "Внести в историю уже сделанную тренировку"
        val text = ui.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(diaryColorScheme(dark = true).onSurfaceVariant, layouts.single().layoutInput.style.color)
        val button = ui.onNodeWithContentDescription("$label. $explanation").assertHasClickAction()
        val hint = ui.onNodeWithText(explanation, useUnmergedTree = true).assertIsDisplayed()
        hint.assert(!hasClickAction())
        assertTrue(hint.fetchSemanticsNode().boundsInRoot.center in button.fetchSemanticsNode().boundsInRoot)
        hint.performTouchInput { click() }
        await("Записать тренировку").assertIsDisplayed()
    }

    @Test fun tappingActiveWorkoutLabelOpensWorkout() = tapActiveWorkoutText("Идёт тренировка")

    @Test fun tappingActiveWorkoutTimerOpensWorkout() = tapActiveWorkoutText("42:07")

    @Test fun activeWorkoutCardHasSingleAccessibleAction() {
        show(WorkoutState(list = listOf(liveWorkout()), clock = clock)) {}
        ui.onNodeWithText("Продолжить", useUnmergedTree = true).assertDoesNotExist()
        val description = "Открыть идущую тренировку. Живая тренировка. 42:07"
        ui.onNodeWithTag("active-workout-card")
            .assert(hasContentDescription(description))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertHasClickAction()
        ui.onAllNodes(hasAnyAncestor(hasTestTag("active-workout-card")) and hasClickAction(),
            useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun captureWorkoutControls393dp() = captureWorkoutControls(393)

    @Config(qualifiers = "ru-rRU-w320dp-h760dp")
    @Test fun captureWorkoutControls320dp() = captureWorkoutControls(320)

    private fun captureWorkoutControls(width: Int) {
        val workout = mutableStateOf<Workout?>(null)
        val screen = ui.setScreenshotContent({ theme.value }, training = true) {
            WorkoutContent(WorkoutState(list = listOfNotNull(workout.value), clock = clock), {})
        }
        for ((suffix, active) in listOf("start" to null, "active" to liveWorkout())) {
            for ((name, mode) in listOf("dark" to ThemeMode.DARK, "light" to ThemeMode.LIGHT)) {
                ui.runOnIdle {
                    workout.value = active
                    theme.value = mode
                }
                await(if (active == null) "Начать тренировку" else "Идёт тренировка")
                screen.captureScreen("workouts-controls-$suffix-$name-${width}dp.png").recycle()
            }
        }
    }

    private fun tapActiveWorkoutText(label: String) {
        val active = liveWorkout()
        val state = mutableStateOf(WorkoutState(list = listOf(active), clock = clock))
        ui.setContent { DiaryTheme(ThemeMode.DARK) {
            WorkoutContent(state.value, { event ->
                if (event == WorkoutEvent.Open(active.id)) state.value = state.value.copy(opened = active.id)
            })
        } }
        val target = ui.onNodeWithText(label, useUnmergedTree = true)
        ui.awaitUntil(10_000) { target.isDisplayed() }
        target.performTouchInput { click() }
        await("Завершить тренировку").assertIsDisplayed()
    }

    private fun liveWorkout() = Workout(1, emptyList(), "Живая тренировка",
        day = date, startedAt = date.atTime(18, 0), live = true)


    @Test fun startOptionsTemplateLibraryAndPastRecordingUseTheirExistingActions() {
        val template = WorkoutTemplate(3, "Верх А", listOf(set("Жим штанги лёжа")))
        val events = mutableListOf<WorkoutEvent>()
        show(WorkoutState(templates = listOf(template), clock = clock)) { events += it }

        await("Тренировок пока нет").assertIsDisplayed()
        await("Мои шаблоны").performClick()
        await("Верх А").assertIsDisplayed()
        ui.onNodeWithContentDescription("Назад").performClick()

        await("Начать тренировку").performClick()
        await("С чего начнём?").assertIsDisplayed()
        await("Без шаблона").performClick()
        assertEquals(WorkoutEvent.StartLive, events.last())

        await("Начать тренировку").performClick()
        await("Верх А").performClick()
        assertEquals(WorkoutEvent.StartTemplate(template.id), events.last())

        await("Добавить прошедшую тренировку").performClick()
        await("Записать тренировку").assertIsDisplayed()
        await("Дата").performClick()
        await("Выбрать").performClick()
        await("Часы").performTextReplacement("16")
        await("Минуты").performTextReplacement("25")
        await("Записать").performClick()
        assertEquals(WorkoutEvent.Record(date.atTime(16, 25)), events.last())
    }

    @Test fun historyCountsOnlyCompletedSetsAndOmitsUnknownMetrics() {
        val completed = Workout(1, List(21) { set("Жим штанги лёжа", "36,5") },
            "Спина и грудь", minutes = 108, day = date, startedAt = date.atTime(17, 0))
        val noDuration = Workout(2, List(24) { set("Подтягивания", "28") },
            "Руки", day = date.minusDays(5))
        val fromTemplate = Workout(3, List(5) { set("Планка") } +
            List(3) { set("Жим штанги лёжа", "300", planned = true) },
            "По шаблону", day = date.minusDays(7), finishedAt = date.minusDays(7).atTime(18, 30))
        val screen = show(WorkoutState(list = listOf(completed, noDuration, fromTemplate), clock = clock)) {}

        for ((title, metrics) in listOf(
            completed.title to "21 подход · 108 мин · 7,7 т",
            noDuration.title to "24 подхода · 6,7 т",
            fromTemplate.title to "5 подходов",
        )) {
            reveal(title).assert(hasText(metrics))
        }
        ui.onNodeWithText(" из ", substring = true).assertDoesNotExist()
        ui.onNodeWithText("—").assertDoesNotExist()
        ui.onNodeWithText("5/8").assertDoesNotExist()
        screen.captureScreen("workouts-feed-metrics-dark.png")
    }

    @Test fun activeWorkoutCountsDistinctExercises() {
        val workout = mutableStateOf(Workout(1, emptyList(), title = "Тренировка с 0", live = true))
        ui.setContent { DiaryTheme(ThemeMode.DARK) {
            WorkoutContent(WorkoutState(list = listOf(workout.value), clock = clock), {})
        } }
        val cases = listOf(
            0 to "Тренировка с 0",
            1 to "Тренировка с 1 · 1 упражнение",
            3 to "Тренировка с 3 · 3 упражнения",
            5 to "Тренировка с 5 · 5 упражнений",
            12 to "Тренировка с 12 · 12 упражнений",
            21 to "Тренировка с 21 · 21 упражнение",
        )
        val titles = cases.map { (count, _) ->
            val title = "Тренировка с $count"
            val sets = List(count * 2) { set("Упражнение ${it % count}") }
            ui.runOnIdle { workout.value = workout.value.copy(title = title, sets = sets) }
            val node = ui.onNodeWithText(title, substring = true, useUnmergedTree = true)
            ui.awaitUntil(10_000) { node.isDisplayed() }
            node.fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        }
        assertEquals(cases.map { it.second }, titles)
    }

    @Config(qualifiers = "ru-rRU-w320dp-h760dp")
    @Test fun activeWorkoutAppearsOnceTicksContinuesAndReturnsToHistoryAfterFinish() {
        val app = RuntimeEnvironment.getApplication()
        val active = FoodStore(app, clock = clock).use { store ->
            val past = store.fixture("Руки", "2026-11-22T15:00")
            repeat(2) { store.saveSet(past, set("Подтягивания")) }
            store.fixture("Живая тренировка", "2026-11-27T18:00", live = true).also {
                store.saveSet(it, set("Жим штанги лёжа", "60"))
            }
        }
        val model = WorkoutViewModel(app, clock)
        val screen = ui.setScreenshotContent({ theme.value }, training = true) {
            WorkoutContent(model.uiState.collectAsState().value, model::event)
        }
        await("Идёт тренировка").assertIsDisplayed()
        await("Живая тренировка · 1 упражнение").assertIsDisplayed()
        ui.onAllNodesWithText("Живая тренировка", substring = true).assertCountEquals(1)
        await("1 подход").assertIsDisplayed()
        await("42:07").assertIsDisplayed()
        await("Руки").assertHasClickAction()
        ui.onNodeWithText("Начать тренировку").assertDoesNotExist()
        ui.onNodeWithText("Добавить прошедшую тренировку").assertDoesNotExist()

        screen.captureScreen("workouts-feed-active-dark.png")
        ui.runOnIdle { theme.value = ThemeMode.LIGHT }
        screen.captureScreen("workouts-feed-active-light-narrow.png")

        clock.set("2026-11-27T18:42:08")
        ui.mainClock.advanceTimeBy(1_100)
        await("42:08").assertIsDisplayed()
        ui.onNodeWithTag("active-workout-card").performClick()
        ui.awaitUntil(10_000) { model.uiState.value.opened == active }
        reveal("Завершить тренировку").performClick()
        await("Завершить").performClick()
        await("Тренировка завершена").assertIsDisplayed()
        ui.onNodeWithContentDescription("Закрыть").performClick()
        ui.onNodeWithContentDescription("Назад").performClick()

        await("Начать тренировку").assertIsDisplayed()
        await("Добавить прошедшую тренировку").assertIsDisplayed()
        ui.onNodeWithText("Идёт тренировка").assertDoesNotExist()
        reveal("Живая тренировка").assertHasClickAction()
    }

    @Config(qualifiers = "ru-rRU-w320dp-h760dp")
    @Test fun sameDayHistoryKeepsOrderAndExposesExerciseIconsAndTheWholeRow() {
        val exercises = listOf("Жим штанги лёжа", "Моё упражнение", "Тяга горизонтального блока",
            "Отжимания на брусьях на грудь", "Подтягивания", "Планка", "Жим ногами", "Гоблет-присед")
        val newest = Workout(1, exercises.map { set(it, "30") }, "Спина и грудь",
            minutes = 42, day = date, startedAt = date.atTime(17, 0))
        val earlier = Workout(2, listOf(set("Моё упражнение")), "Руки",
            day = date, startedAt = date.atTime(10, 0))
        val older = Workout(3, listOf(set("Выпады с гантелями")), "Ноги", day = date.minusDays(1))
        val events = mutableListOf<WorkoutEvent>()
        val screen = show(WorkoutState(list = listOf(newest, earlier, older), clock = clock)) { events += it }

        val first = await("Спина и грудь").assertHasClickAction().fetchSemanticsNode().boundsInRoot
        val second = await("Руки").fetchSemanticsNode().boundsInRoot
        val third = await("Ноги").fetchSemanticsNode().boundsInRoot
        assertTrue(first.top < second.top && second.top < third.top)
        ui.onAllNodesWithText("27", useUnmergedTree = true).assertCountEquals(2)
        ui.onNodeWithText("26", useUnmergedTree = true).assertIsDisplayed()
        ui.onAllNodesWithContentDescription(date.caption(), substring = true, useUnmergedTree = true).assertCountEquals(2)

        val known = ui.onNodeWithContentDescription("Жим штанги лёжа", useUnmergedTree = true)
        val custom = ui.onAllNodesWithContentDescription("Моё упражнение", useUnmergedTree = true).onFirst()
        for (icon in listOf(known, custom)) {
            icon.assertIsDisplayed().assertWidthIsEqualTo(40.dp).assertHeightIsEqualTo(40.dp)
            assertTrue(icon.fetchSemanticsNode().boundsInRoot.right <= first.right)
        }
        ui.onNodeWithText("Планка").assertDoesNotExist()
        ui.onNodeWithContentDescription("Планка", useUnmergedTree = true).assertDoesNotExist()

        screen.captureScreen("workouts-feed-history-dark.png")
        ui.runOnIdle { theme.value = ThemeMode.LIGHT }
        screen.captureScreen("workouts-feed-history-light-narrow.png")
        await("Спина и грудь").performClick()
        assertEquals(listOf(WorkoutEvent.Open(newest.id)), events)
    }

    private fun set(name: String, weight: String = "", planned: Boolean = false) =
        SetDraft(exercise = name, weight = weight, reps = "10", planned = planned)

    private fun show(state: WorkoutState, event: (WorkoutEvent) -> Unit): ScreenCapture =
        ui.setScreenshotContent({ theme.value }, training = true) { WorkoutContent(state, event) }

    private fun await(text: String): SemanticsNodeInteraction {
        val node = ui.onNodeWithText(text)
        ui.awaitUntil(10_000) { node.isDisplayed() }
        return node
    }

    private fun reveal(title: String): SemanticsNodeInteraction {
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(title))
        return await(title)
    }
}
