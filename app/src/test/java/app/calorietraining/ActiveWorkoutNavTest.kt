package app.calorietraining

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
class ActiveWorkoutNavTest {
    @get:Rule val ui = createComposeRule()

    private val app = RuntimeEnvironment.getApplication()
    private val clock = WorkoutTestClock().apply { set("2026-11-23T19:11:13") }
    private val start = LocalDateTime.parse("2026-11-23T19:05:00")

    private fun live(done: Int = 2, planned: Int = 0) = Workout(
        1,
        List(done) { SetDraft(it + 1L, "bench", "Жим лёжа", "60", "8", doneAt = start.plusMinutes(it + 1L)) } +
            List(planned) { SetDraft(done + it + 1L, "bench", "Жим лёжа", "60", "8", planned = true) },
        "Верх тела", day = start.toLocalDate(), startedAt = start, live = true,
    )

    private fun stateWith(vararg workouts: Workout) = WorkoutState(list = workouts.toList(), clock = clock)

    private fun tab(label: String) = ui.onNode(hasText(label) and isSelectable())

    private fun awaitText(text: String) =
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun homeContent(state: () -> WorkoutState, open: (Workout?) -> Unit = {}, withNav: Boolean = false): @androidx.compose.runtime.Composable () -> Unit = {
        DiaryBackground(home = true) {
            Column {
                Box(Modifier.weight(1f)) { HomeScreen(app, state(), {}, { _, _ -> }, open) }
                if (withNav) DiaryNavigationBar("Главная", state()) {}
            }
        }
    }

    private fun showHome(state: WorkoutState, open: (Workout?) -> Unit = {}) {
        val content = homeContent({ state }, open)
        ui.setContent { DiaryTheme(ThemeMode.DARK) { content() } }
    }

    @Test fun homeWithoutActiveWorkoutKeepsStartCard() {
        showHome(stateWith())
        ui.onNodeWithText("Начать тренировку").assertExists()
        ui.onNodeWithText("Идёт тренировка").assertDoesNotExist()
        ui.onNodeWithText("Продолжить").assertDoesNotExist()
    }

    @Test fun homeShowsActiveWorkoutInsideTrainingCardAfterWeight() {
        showHome(stateWith(live()))
        ui.onNodeWithText("Идёт тренировка").assertExists()
        ui.onNodeWithText("6 мин").assertExists()
        ui.onNodeWithText("2/2").assertExists()
        ui.onNodeWithText("Продолжить").assertExists()
        ui.onNodeWithText("Открыть").assertDoesNotExist()
        ui.onNodeWithText("Начать тренировку").assertDoesNotExist()
        listOf("Сегодня", "Вес", "Тренировка", "Дефицит").forEach { awaitText(it) }
        val cards = listOf("Сегодня", "Вес", "Тренировка", "Дефицит").map {
            ui.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y
        }
        assertTrue(cards.zipWithNext().all { (above, below) -> above < below })
        ui.onNodeWithText("Идёт тренировка", useUnmergedTree = true)
            .assert(hasAnyAncestor(hasAnyDescendant(hasText("Тренировка")) and hasTestTag("glass-card")))
    }

    @Test fun bannerCountsPlannedSetsInTotal() {
        showHome(stateWith(live(done = 1, planned = 2)))
        ui.onNodeWithText("1/3").assertExists()
    }

    @Test fun bannerShowsHoursAfterOneHour() {
        clock.set("2026-11-23T20:10:00")
        showHome(stateWith(live()))
        ui.onNodeWithText("1 ч 05 мин").assertExists()
    }

    @Test fun activeWorkoutBlockAndContinueOpenWorkoutWhileCardOpensProfile() {
        val opened = mutableListOf<Long?>()
        val anchors = mutableListOf<Pair<ProfileAnchor, Int>>()
        ui.setContent {
            DiaryTheme(ThemeMode.DARK) {
                DiaryBackground(home = true) {
                    HomeScreen(app, stateWith(live()), {}, { _, _ -> }, { opened += it?.id },
                        openProfile = { anchor, weeksBack -> anchors += anchor to weeksBack })
                }
            }
        }
        ui.onNodeWithText("Идёт тренировка", useUnmergedTree = true)
            .performScrollTo().performTouchInput { click() }
        assertEquals(listOf(1L), opened)
        assertTrue(anchors.isEmpty())

        ui.onNodeWithText("Продолжить").performScrollTo().assertHasClickAction().performTouchInput { click() }
        assertEquals(listOf(1L, 1L), opened)
        assertTrue(anchors.isEmpty())

        ui.onNodeWithContentDescription("Статистика: тренировки").performScrollTo().performClick()
        assertEquals(listOf(ProfileAnchor.WORKOUTS to 0), anchors)
        assertEquals(listOf(1L, 1L), opened)
    }

    private fun showNav(fontScale: Float = 1f, state: () -> WorkoutState) {
        ui.setContent {
            DiaryTheme(ThemeMode.DARK) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    DiaryNavigationBar("Главная", state()) {}
                }
            }
        }
    }

    @Test fun timerPulseRepeatsSmoothlyEveryTwoSeconds() {
        assertEquals(1f, pulseAlpha(0f), 0.01f)
        assertEquals(0.45f, pulseAlpha(1000f), 0.01f)
        assertEquals(1f, pulseAlpha(2000f), 0.01f)
        for (ms in 0 until 1000 step 100) {
            val start = ms.toFloat()
            assertTrue(pulseAlpha(start) > pulseAlpha(start + 100f))
            assertTrue(pulseAlpha(start + 1000f) < pulseAlpha(start + 1100f))
            assertEquals(pulseAlpha(start), pulseAlpha(start + 2000f), 0.01f)
        }
    }

    @Test fun navLabelWithoutActiveWorkout() {
        showNav { stateWith() }
        tab("Тренировки").assertExists()
        ui.onNodeWithTag("nav-workout-timer", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun navShowsTimerAndSpokenDescription() {
        showNav { stateWith(live()) }
        tab("6:13").assertExists()
        tab("Тренировки").assertDoesNotExist()
        ui.onNode(hasContentDescription("Тренировки, идёт 6 минут")).assertExists()
        ui.onNodeWithTag("nav-workout-timer", useUnmergedTree = true).assertTextEquals("6:13")
    }

    @Test fun navTimerTicksEverySecond() {
        ui.mainClock.autoAdvance = false
        showNav { stateWith(live()) }
        tab("6:13").assertExists()
        clock.set("2026-11-23T19:11:14")
        ui.mainClock.advanceTimeBy(1100)
        tab("6:14").assertExists()
    }

    @Test fun navTimerShowsHoursAfterOneHour() {
        clock.set("2026-11-23T20:07:05")
        showNav { stateWith(live()) }
        tab("1:02:05").assertExists()
    }

    @Test fun navAndHomeResetAfterFinish() {
        ui.mainClock.autoAdvance = false
        var state by mutableStateOf(stateWith(live()))
        val content = homeContent({ state }, withNav = true)
        ui.setContent { DiaryTheme(ThemeMode.DARK) { content() } }
        tab("6:13").assertExists()
        ui.onNodeWithText("Идёт тренировка").assertExists()
        state = stateWith(live().copy(finishedAt = start.plusMinutes(20)))
        ui.mainClock.advanceTimeBy(1000)
        tab("Тренировки").assertExists()
        ui.onNodeWithText("Идёт тренировка").assertDoesNotExist()
        ui.onNodeWithText("Продолжить").assertDoesNotExist()
    }

    private fun assertSingleLine(text: String) {
        val node = ui.onNode(hasText(text)).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
        assertEquals("Таймер $text должен занимать одну строку", 1, results.single().lineCount)
        val layout = results.single()
        assertTrue("Таймер $text не должен обрезаться по ширине", layout.size.width <= layout.layoutInput.constraints.maxWidth)
    }

    @Test fun navTimerFitsOneLineWithLargeFont() {
        clock.set("2026-11-23T20:07:05")
        showNav(fontScale = 2f) { stateWith(live()) }
        assertSingleLine("1:02:05")
    }

    @Test fun navTimerUsesWorkoutAccent() {
        val screen = ui.setScreenshotContent(ThemeMode.DARK) {
            DiaryNavigationBar("Главная", stateWith(live())) {}
        }
        ui.waitForIdle()
        val bounds = tab("6:13").fetchSemanticsNode().boundsInRoot
        val shot = screen.captureScreen("active-workout-timer-accent.png")
        val accent = diaryAccents(true, training = true).workout
        val near = (bounds.left.toInt() until bounds.right.toInt()).flatMap { x ->
            ((bounds.bottom - 24).toInt() until (bounds.bottom - 4).toInt()).map { y -> shot.getPixel(x, y) }
        }.count { px ->
            listOf(accent.red to android.graphics.Color.red(px), accent.green to android.graphics.Color.green(px),
                accent.blue to android.graphics.Color.blue(px)).all { (e, a) -> kotlin.math.abs(e * 255 - a) <= 8 }
        }
        assertTrue("Таймер должен быть цвета акцента тренировок", near > 0)
    }

    private fun shots(name: String, mode: ThemeMode, fontScale: Float) {
        val content = homeContent({ stateWith(live()) }, withNav = true)
        val screen = ui.setScreenshotContent(mode) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { content() }
        }
        awaitText("Продолжить")
        assertSingleLine("6:13")
        screen.captureScreen("active-workout-$name.png").recycle()
    }

    @Test fun screenshotDark() = shots("dark", ThemeMode.DARK, 1f)
    @Test fun screenshotLight() = shots("light", ThemeMode.LIGHT, 1f)
    @Test fun screenshotDarkLargeFont() = shots("dark-font2", ThemeMode.DARK, 2f)
    @Test fun screenshotLightLargeFont() = shots("light-font2", ThemeMode.LIGHT, 2f)

    @Suppress("UNCHECKED_CAST")
    @Test fun savedHistoryTabOpensHome() {
        OnboardingSettings(app).skipped = true
        val shown = mutableStateOf(true)
        var restored: Map<String, List<Any?>>? = null
        lateinit var registry: SaveableStateRegistry
        ui.setContent {
            // Без key: у него другой хеш позиции, и сохранённые значения не найдутся.
            if (shown.value) {
                registry = SaveableStateRegistry(restored) { true }
                CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
                    MaterialTheme { DiaryApp(ThemeMode.DARK) {} }
                }
            }
        }
        // Так вкладка хранилась, пока «История» была в меню.
        val saved = ui.runOnIdle { registry.performSave() }
        // Вкладка первой в списке сохранённых значений DiaryApp; реестр хранит сами состояния.
        val tabState = saved.values.map { it.firstOrNull() }.filterIsInstance<MutableState<*>>()
            .single { it.value == "Главная" } as MutableState<Any?>
        tabState.value = "История"
        restored = saved
        shown.value = false
        ui.waitForIdle()
        shown.value = true
        ui.waitForIdle()
        tab("Главная").assertIsSelected()
        ui.onAllNodes(isSelectable() and hasAnyAncestor(hasTestTag("diary-navigation"))).assertCountEquals(4)
    }
}
