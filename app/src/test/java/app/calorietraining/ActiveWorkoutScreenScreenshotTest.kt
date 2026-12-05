package app.calorietraining

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class ActiveWorkoutScreenScreenshotTest {
    @get:Rule val ui = createComposeRule()

    @Test fun dark() = capture(ThemeMode.DARK, "active-workout-screen-dark.png", pin = true)
    @Test fun light() = capture(ThemeMode.LIGHT, "active-workout-screen-light.png")
    @Test
    @Config(qualifiers = "ru-rRU-w360dp-h700dp")
    fun scrolledToEnd() = capture(ThemeMode.DARK, "active-workout-screen-end.png", end = true)
    @Test fun moreMenu() = capture(ThemeMode.LIGHT, "active-workout-screen-menu.png", menu = true)

    private fun capture(mode: ThemeMode, filename: String, pin: Boolean = false, end: Boolean = false, menu: Boolean = false) {
        val app = RuntimeEnvironment.getApplication()
        val clock = WorkoutTestClock().apply { set("2026-11-30T18:38:00") }
        val press = "Жим гантелей сидя"
        val front = "Подъём гантелей перед собой"
        val middle = "Подъём гантелей в стороны"
        val rear = "Разведение гантелей в наклоне"
        val (id, sets) = FoodStore(app, clock = clock).use { store ->
            val past = store.fixture("Плечи раньше", "2026-11-27T18:00")
            val current = store.fixture("Плечи", "2026-11-30T18:00", live = true)
            val history = mapOf(press to ("20" to "8"), front to ("10" to "12"),
                middle to ("8" to "12"), rear to ("8" to "15"))
            for ((exercise, values) in history) {
                repeat(3) { store.saveSet(past, SetDraft(group = exercise, exercise = exercise, weight = values.first, reps = values.second)) }
            }
            fun add(exercise: String, weight: String, reps: String, warmup: Boolean = false) =
                store.saveSet(current, SetDraft(group = exercise, exercise = exercise, weight = weight,
                    reps = reps, warmup = warmup), planned = true)
            repeat(4) { add(press, "24", "8") }
            repeat(3) { add(front, "12", "10") }
            add(middle, "6", "15", warmup = true)
            add(middle, "10", "12")
            add(middle, "10", "12")
            add(middle, "10", "10")
            repeat(3) { add(rear, "8", "15") }
            current to store.workouts(current).single().sets.take(9)
        }
        val model = WorkoutViewModel(app, clock)
        val shot = ui.setScreenshotContent(mode, training = true) {
            val state = model.uiState.collectAsState().value
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, 1f),
                LocalDiaryNavigationClearance provides DiaryNavigationClearance,
            ) {
                Box(Modifier.fillMaxSize()) {
                    WorkoutContent(state, model::event)
                    DiaryNavigationBar("Тренировки", state, modifier = Modifier.align(Alignment.BottomCenter)) {}
                }
            }
        }
        ui.awaitUntil(10_000) { !model.uiState.value.busy && model.uiState.value.list.isNotEmpty() }
        val recordedAt = (0..3).map { "2026-11-30T18:25:0$it" } +
            (0..2).map { "2026-11-30T18:32:0$it" } + listOf("2026-11-30T18:34:58", "2026-11-30T18:36:28")
        for ((index, set) in sets.withIndex()) {
            clock.set(recordedAt[index])
            ui.runOnIdle { model.event(WorkoutEvent.Complete(id, requireNotNull(set.id))) }
            ui.awaitUntil(10_000) { !model.uiState.value.busy }
        }
        clock.set("2026-11-30T18:38:00")
        ui.runOnIdle { model.event(WorkoutEvent.Open(id)) }
        ui.awaitUntil(10_000) { model.uiState.value.history?.session == id }
        if (pin) {
            val pinFront = hasContentDescription("Закрепить $front")
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(pinFront)
            ui.onNode(pinFront).performClick()
            ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        }
        if (end) ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Завершить тренировку"))
        if (menu) ui.onNodeWithContentDescription("Действия тренировки").performClick()
        shot.captureScreen(filename, includePopups = menu).recycle()
    }
}

