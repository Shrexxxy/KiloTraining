package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.LocalDate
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
class WeekDeficitScreenTest {
    @get:Rule val ui = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val today get() = LocalDate.now()

    @Test fun missingProfileOpensQuestionnaire() {
        OnboardingSettings(app).skipped = true
        show(ThemeMode.LIGHT)
        visible("Заполните анкету и вес, чтобы считать дефицит").performClick()
        ui.onNodeWithText("Ваша цель").assertIsDisplayed()
    }

    @Test fun emptyWeekStillOpensHistory() {
        seedProfile()
        show(ThemeMode.LIGHT)
        visible("За неделю нет записей еды").performClick()
        ui.onNodeWithText("Дефицит по дням").assertIsDisplayed()
    }

    @Test fun surplusHasNoFatEstimate() {
        seedProfile()
        FoodStore(app).use { it.save(today.minusDays(1), FoodDraft(name = "Обед", energy = "3000")) }
        show(ThemeMode.LIGHT)
        visible("Профицит 473 ккал")
        ui.onNodeWithText("Жира ушло", substring = true).assertDoesNotExist()
    }

    @Test fun historyAndScreenshotsLight() = history(ThemeMode.LIGHT, "light")

    @Test fun historyAndScreenshotsDark() = history(ThemeMode.DARK, "dark")

    private fun history(mode: ThemeMode, suffix: String) {
        seedProfile()
        FoodStore(app).use { store ->
            listOf(150, 120, 139, 140, 100, 160).forEachIndexed { index, protein ->
                store.save(today.minusDays(index + 1L), FoodDraft(name = "Обед", energy = "2200",
                    macros = Macros(protein = protein.toString())))
            }
            store.save(today.minusDays(30), FoodDraft(name = "Архивная запись", energy = "2000"))
            store.save(today, FoodDraft(name = "Сегодня", energy = "500"))
            val workout = store.newWorkout(today.minusDays(1))
            store.setDuration(workout, 100)
            repeat(33) { store.saveSet(workout, SetDraft(exercise = "Присед", reps = "10")) }
        }
        val screen = show(mode)
        val week = visible("Дефицит 1\u00a0962 ккал")
        ui.onNodeWithText("Белок в норме 4 из 6 дней").assertExists()
        ui.onNodeWithText("Тренировки ≈ 200 ккал, уже учтены в норме").assertExists()
        screen.captureScreen("week-home-$suffix.png")
        week.performClick()
        ui.onNodeWithText("Дефицит по дням").assertIsDisplayed()
        ui.onNodeWithText("7 дней").assertIsDisplayed()
        ui.onNodeWithText("30 дней").assertIsDisplayed()
        ui.onNodeWithText("Дефицит 1\u00a0962 ккал").assertIsDisplayed()
        ui.onNodeWithText("Дефицит 2\u00a0489 ккал").assertIsDisplayed()
        ui.onAllNodesWithContentDescription("Дефицит +327 ккал")[0].assertIsDisplayed()
        ui.onNodeWithContentDescription("Тренировка ≈ 203 ккал").assertIsDisplayed()
        screen.captureScreen("week-history-$suffix.png")
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(today.minusDays(30).caption()))
        ui.onNodeWithText(today.minusDays(30).caption()).assertIsDisplayed()
        ui.onNodeWithText(today.minusDays(31).caption()).assertDoesNotExist()
        ui.onNodeWithText(today.caption()).assertDoesNotExist()
        ui.headerBack()
        visible("Дефицит 1\u00a0962 ккал")
    }

    private fun seedProfile() {
        FoodStore(app).use {
            it.saveOnboarding(UserProfile(Sex.MALE, today.year - 25, 182, ActivityLevel.LIGHT, GoalKind.LOSE),
                Measurement(today.minusDays(30), "82"), DailyGoals(2150, MacroGoals(139, 66, 250)))
        }
    }

    private fun show(mode: ThemeMode) = ui.setScreenshotContent(mode) { DiaryApp(mode, {}) }

    private fun visible(text: String): SemanticsNodeInteraction {
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        return ui.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }
}
