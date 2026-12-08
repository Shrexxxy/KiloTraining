package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Снимки главной: огонёк горит, серый, погас, окно восстановления и поздравление. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class StreakScreenshotTest {
    @get:Rule val ui = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Moscow")
    private fun d(day: Int) = LocalDate.of(2026, 12, day)
    private fun at(day: LocalDate): Clock = Clock.fixed(day.atTime(12, 0).atZone(zone).toInstant(), zone)

    private fun log(day: LocalDate) = FoodStore(app, clock = at(day)).use {
        it.save(day, FoodDraft(name = "Обед", energy = "800"))
    }

    private fun show(today: LocalDate): ScreenCapture {
        OnboardingSettings(app).skipped = true
        FoodStore(app, clock = at(today)).use { it.setGoals(today, DailyGoals(2120, MacroGoals(120, 70, 250))) }
        val screen = ui.setScreenshotContent(ThemeMode.DARK) { DiaryApp(ThemeMode.DARK, at(today), {}) }
        ui.awaitUntil(10_000) { ui.onAllNodesWithTag("streak-badge").fetchSemanticsNodes().isNotEmpty() }
        return screen
    }

    @Test fun lit() {
        log(d(6)); log(d(7)); log(d(8))
        show(d(8)).captureScreen("streak-lit-dark.png", heightPx = 700)
    }

    @Test fun gray() {
        log(d(5)); log(d(6)); log(d(7))
        show(d(8)).captureScreen("streak-gray-dark.png", heightPx = 700)
    }

    @Test fun dark() {
        log(d(4)); log(d(5))
        show(d(7)).captureScreen("streak-dark-dark.png", heightPx = 700)
    }

    @Test fun restoreWindow() {
        log(d(4)); log(d(5))
        val screen = show(d(7))
        ui.onNodeWithTag("streak-badge").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Восстановить").fetchSemanticsNodes().isNotEmpty() }
        screen.captureScreen("streak-restore-window-dark.png", includeDialog = true)
    }

    @Test fun congratulations() {
        for (day in 1..7) log(d(day))
        show(d(7)).captureScreen("streak-congrats-dark.png", heightPx = 700)
    }
}
