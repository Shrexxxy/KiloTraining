package app.calorietraining

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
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
class StreakHomeTest {
    @get:Rule val ui = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Moscow")
    private fun d(day: Int) = LocalDate.of(2026, 12, day)
    private fun at(day: LocalDate, hour: Int = 12): Clock = Clock.fixed(day.atTime(hour, 0).atZone(zone).toInstant(), zone)

    private fun log(day: LocalDate) = FoodStore(app, clock = at(day)).use {
        it.save(day, FoodDraft(name = "Еда", energy = "100"))
    }

    private fun show(today: LocalDate) {
        OnboardingSettings(app).skipped = true
        ui.setContent { DiaryTheme(ThemeMode.DARK) { DiaryApp(ThemeMode.DARK, at(today), {}) } }
        ui.awaitUntil(10_000) { ui.onAllNodesWithTag("streak-badge").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun description() = ui.onNodeWithTag("streak-badge").fetchSemanticsNode()
        .config[SemanticsProperties.ContentDescription].joinToString()

    @Test fun badgeInTodayHeaderShowsLitFireAndNumber() {
        log(d(7))
        log(d(8))
        show(d(8))
        ui.onNodeWithTag("streak-badge").assertIsDisplayed()
        ui.onNode(hasTestTag("streak-badge") and hasText("2")).assertIsDisplayed()
        assertTrue(description(), description().contains("горит"))
    }

    @Test fun badgeIsGrayUntilFirstEntryOfTheDay() {
        log(d(6))
        log(d(7))
        show(d(8))
        ui.onNode(hasTestTag("streak-badge") and hasText("2")).assertIsDisplayed()
        assertTrue(description(), description().contains("серый"))
    }

    @Test fun tappingDarkFireOpensRestoreWindowAndRestoreWorks() {
        log(d(5))
        show(d(7))
        assertTrue(description(), description().contains("погас"))
        ui.onNodeWithTag("streak-badge").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Восстановить").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Восстановителей: 3 (базовых 3, бонусных 0)").assertIsDisplayed()
        ui.onNodeWithText("Погас 7 декабря в 00:00").assertIsDisplayed()
        ui.onNodeWithText("Восстановить можно до 9 декабря 00:00").assertIsDisplayed()
        ui.onNodeWithText("Восстановить").assertIsEnabled().performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Восстановить").fetchSemanticsNodes().isEmpty() }
        ui.awaitUntil(10_000) { description().contains("серый") }
    }

    @Test fun litFireWindowHasNoRestoreButton() {
        log(d(8))
        show(d(8))
        ui.onNodeWithTag("streak-badge").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Восстановителей: 3 (базовых 3, бонусных 0)").fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithText("Восстановить").assertCountEquals(0)
    }

    @Test fun seventhDayShowsCongratulations() {
        for (day in 1..7) log(d(day))
        show(d(7))
        ui.onNodeWithTag("streak-congrats", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun failedStreakDoesNotHideTheRestOfHome() {
        FoodStore(app).use { it.writableDatabase.execSQL("DROP TABLE streak_event") }
        OnboardingSettings(app).skipped = true
        ui.setContent { DiaryTheme(ThemeMode.DARK) { DiaryApp(ThemeMode.DARK, at(d(8)), {}) } }
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Добавить приём пищи").fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithTag("streak-badge").assertCountEquals(0)
        ui.onAllNodesWithText("Не удалось загрузить сводку").assertCountEquals(0)
    }

    @Test fun badgeTouchTargetIs48dp() {
        log(d(8))
        show(d(8))
        val bounds = ui.onNodeWithTag("streak-badge").getBoundsInRoot()
        assertTrue(bounds.height.toString(), bounds.height >= 48.dp && bounds.width >= 48.dp)
    }

    @Test fun touchAtBottomEdgeOfBadgeOpensWindow() {
        log(d(8))
        show(d(8))
        ui.onNodeWithTag("streak-badge").performTouchInput { click(androidx.compose.ui.geometry.Offset(centerX, height - 2f)) }
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Закрыть").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun eighthDayHasNoCongratulations() {
        for (day in 1..8) log(d(day))
        show(d(8))
        ui.onAllNodesWithTag("streak-congrats", useUnmergedTree = true).assertCountEquals(0)
    }
}
