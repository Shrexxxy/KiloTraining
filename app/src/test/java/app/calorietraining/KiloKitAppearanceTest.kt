package app.calorietraining

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import org.robolectric.RuntimeEnvironment
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.roundToInt
import android.graphics.Color as Pixel

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp-mdpi")
class KiloKitAppearanceTest {
    @get:Rule val ui = createComposeRule()
    private val start = LocalDateTime.parse("2026-11-30T18:00")
    private val bench = SetDraft(2, "bench", "Жим штанги лёжа", "60", "8", doneAt = start.plusMinutes(5))
    private val squat = SetDraft(1, "squat", "Приседания со штангой", "60", "5", doneAt = start.plusMinutes(3))
    private val workout = Workout(1, listOf(squat, bench, bench.copy(id = 3, planned = true, doneAt = null)),
        "Силовая", null, day = start.toLocalDate(), startedAt = start, live = true)
    private val templates = WorkoutState(templates = listOf(
        WorkoutTemplate(1, "Силовая А", listOf(bench)),
        WorkoutTemplate(2, "Силовая Б", listOf(squat)),
    ))

    @Test fun activeCardsDark() = activeCards(ThemeMode.DARK)
    @Test fun activeCardsLight() = activeCards(ThemeMode.LIGHT)
    @Test fun startTemplatesDark() = templateCards(ThemeMode.DARK, library = false)
    @Test fun startTemplatesLight() = templateCards(ThemeMode.LIGHT, library = false)
    @Test fun libraryDark() = templateCards(ThemeMode.DARK, library = true)
    @Test fun libraryLight() = templateCards(ThemeMode.LIGHT, library = true)
    @Test fun comparisonDark() = comparison(ThemeMode.DARK)
    @Test fun comparisonLight() = comparison(ThemeMode.LIGHT)
    @Test fun menuDark() = menu(ThemeMode.DARK)
    @Test fun menuLight() = menu(ThemeMode.LIGHT)

    private fun activeCards(mode: ThemeMode) {
        var page by mutableIntStateOf(0)
        val clock = WorkoutTestClock().apply { set("2026-11-30T18:10") }
        val home = HomeData().apply { nutrition = HomeNutrition(420.toBigDecimal(), Macros(), DailyGoals(2000)) }
        val screen = ui.setScreenshotContent(mode, training = true) {
            when (page) {
                0 -> WorkoutContent(WorkoutState(list = listOf(workout), opened = workout.id, clock = clock), {})
                1 -> HomeScreen(RuntimeEnvironment.getApplication(), WorkoutState(clock = clock),
                    openNutrition = {}, addFood = { _, _ -> }, openWorkout = {}, home = home)
            }
        }
        val expanded = card(bench.exercise)
        val collapsed = card(squat.exercise)
        val shot = screen.captureScreen("kilo-active-${mode.suffix}.png")
        ui.onNodeWithContentDescription("Действия тренировки").performClick()
        ui.onNodeWithTag("kilo-menu").assertIsDisplayed()
        screen.captureScreen("kilo-active-menu-${mode.suffix}.png", includePopups = true).recycle()
        ui.runOnIdle { page = 2 }
        val background = screen.captureScreen("kilo-training-background-${mode.suffix}.png")
        try {
            val expandedFill = assertCard(shot, expanded, mode) { x, y -> background.getPixel(x, y) }
            val collapsedFill = assertCard(shot, collapsed, mode) { x, y -> background.getPixel(x, y) }
            assertPixel("Развёрнутая и свёрнутая карточки", expandedFill, collapsedFill, 5)
            // Общая подложка позволяет сравнить полупрозрачную заливку на разных экранах.
            ui.runOnIdle { page = 1 }
            val homeBounds = card("Сегодня")
            val homeShot = screen.captureScreen("kilo-home-card-${mode.suffix}.png")
            try {
                val homeFill = assertCard(homeShot, homeBounds, mode) { x, y -> background.getPixel(x, y) }
                assertPixel("Карточки тренировки и Главной", homeFill, expandedFill, 5)
            } finally {
                homeShot.recycle()
            }
        } finally {
            shot.recycle()
            background.recycle()
        }
    }

    private fun templateCards(mode: ThemeMode, library: Boolean) {
        var backdrop = 0
        val screen = ui.setScreenshotContent(mode, training = true) {
            backdrop = MaterialTheme.colorScheme.surfaceContainerLow.toArgb()
            if (library) {
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    WorkoutTemplateLibrary(templates, {}, {})
                }
            } else WorkoutStartSheet(templates, {}, {})
        }
        val first = card("Силовая А", dialog = !library)
        val second = card("Силовая Б", dialog = !library)
        val name = if (library) "library" else "start-sheet"
        val shot = screen.captureScreen("kilo-$name-${mode.suffix}.png", includeDialog = !library)
        try {
            for (bounds in listOf(first, second)) {
                assertCard(shot, bounds, mode) { _, y ->
                    if (library) shot.getPixel(shot.width - 1, y) else backdrop
                }
            }
        } finally {
            shot.recycle()
        }
    }

    private fun comparison(mode: ThemeMode) {
        var open by mutableStateOf(false)
        val previous = PreviousExercise(workout.day.minusDays(7), listOf(PreviousSet("55", "8")))
        val result = compareExercise(bench.exercise, listOf(bench), previous)
        val summary = WorkoutSummaryData(listOf(result), emptyList(), muscleLoad(listOf(workout), workout.day) { null },
            listOf(workout), emptyList())
        val screen = ui.setScreenshotContent(mode, training = true) {
            if (open) WorkoutSummaryDialog(workout, summary, workout.day, {}, {}, {})
        }
        val background = screen.captureScreen("kilo-comparison-reference-${mode.suffix}.png")
        ui.runOnIdle { open = true }
        ui.onNodeWithContentDescription("Страница 2 из 4").performClick()
        ui.onNodeWithText("По сравнению с прошлым разом").assertIsDisplayed()
        ui.onNodeWithText("Сегодня").assertIsDisplayed()
        val bounds = card(bench.exercise, dialog = true)
        val shot = screen.captureScreen("kilo-comparison-${mode.suffix}.png", includeDialog = true)
        try {
            val x = shot.width - 8
            val y = shot.height / 4
            assertNotEquals("Цвет фона", Pixel.BLACK, shot.getPixel(x, y))
            assertPixel("Фон слайда сравнения", background.getPixel(x, y), shot.getPixel(x, y), 12)
            assertCard(shot, bounds, mode) { cx, cy -> background.getPixel(cx, cy) }
        } finally {
            shot.recycle()
            background.recycle()
        }
    }

    private fun menu(mode: ThemeMode) {
        val clicks = mutableListOf<Int>()
        var canRepeat by mutableStateOf(false)
        var canSave by mutableStateOf(false)
        var error = 0
        val screen = ui.setScreenshotContent(mode, training = true) {
            error = MaterialTheme.colorScheme.error.toArgb()
            ActiveWorkoutMenu("18:00", canRepeat, canSave,
                { clicks += 0 }, { clicks += 1 }, { clicks += 2 }, { clicks += 3 })
        }
        val labels = listOf("Дата и время", "Повторить тренировку", "Сохранить как шаблон", "Удалить тренировку")
        fun openMenu() = ui.onNodeWithContentDescription("Действия тренировки").performClick()
        openMenu()
        ui.onNodeWithTag("kilo-menu").assertIsDisplayed()
        ui.onNodeWithText("18:00").assertIsDisplayed()
        val items = labels.map { ui.onNodeWithText(it) }
        val bounds = items.map {
            it.assertIsDisplayed().getUnclippedBoundsInRoot().also { rect ->
                assertTrue("Высота пункта ${(rect.bottom - rect.top)}", (rect.bottom - rect.top).value >= 48)
            }
        }
        assertTrue(bounds.zipWithNext().all { (first, next) -> first.bottom <= next.top })
        items[1].assertIsNotEnabled()
        items[2].assertIsNotEnabled()
        val shot = screen.captureScreen("kilo-menu-${mode.suffix}.png", includePopups = true)
        try {
            val pixels = IntArray(shot.width * shot.height)
            shot.getPixels(pixels, 0, shot.width, 0, 0, shot.width, shot.height)
            assertTrue("Цвет опасного пункта", pixels.count { it == error } >= 8)
        } finally {
            shot.recycle()
        }
        items[0].performClick()
        ui.runOnIdle { canRepeat = true; canSave = true }
        for (index in 1..3) {
            openMenu()
            items[index].assertIsEnabled().performClick()
        }
        assertEquals(listOf(0, 1, 2, 3), clicks)
        ui.onNodeWithTag("kilo-menu").assertDoesNotExist()
    }

    private fun card(title: String, dialog: Boolean = false): Rect {
        val selector = hasTestTag("glass-card") and hasAnyDescendant(hasText(title))
        val bounds = ui.onNode(selector, useUnmergedTree = true).fetchSemanticsNode()
        // В окне диалога начало координат может отличаться от начала экрана.
        return if (dialog) bounds.boundsInRoot else bounds.boundsInWindow
    }

    private fun assertCard(shot: Bitmap, bounds: Rect, mode: ThemeMode, background: (Int, Int) -> Int): Int {
        val x = bounds.center.x.roundToInt()
        val edge = bounds.top.roundToInt()
        val y = edge + 2
        val pixel = shot.getPixel(x, y)
        val fill = (if (mode == ThemeMode.DARK) Color(0xFF181C1C) else Color.White).copy(alpha = .82f)
        val expected = fill.compositeOver(Color(background(x, y))).toArgb()
        assertPixel("Край карточки", pixel, shot.getPixel(x, edge), 7)
        assertPixel("Заливка карточки", expected, pixel, 5)
        return pixel
    }

    private fun assertPixel(label: String, expected: Int, actual: Int, tolerance: Int) {
        val channels = listOf(Pixel::red, Pixel::green, Pixel::blue)
        assertTrue("$label: ожидался %08X, получен %08X".format(expected, actual),
            channels.all { abs(it(expected) - it(actual)) <= tolerance })
    }

    private val ThemeMode.suffix get() = name.lowercase()
}
