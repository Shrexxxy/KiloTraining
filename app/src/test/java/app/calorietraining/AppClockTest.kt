package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

/** Часы приложения заданы на дату, не совпадающую с системной: всё поведение должно идти от них. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class AppClockTest {
    @get:Rule val ui = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Moscow")
    private val today = LocalDate.of(2026, 3, 10)
    private val clock = Clock.fixed(today.atTime(12, 34).atZone(zone).toInstant(), zone)

    @Test fun foodTabOpensOnTheDayOfTheAppClock() {
        OnboardingSettings(app).skipped = true
        ui.setContent { DiaryTheme(ThemeMode.DARK) { DiaryApp(ThemeMode.DARK, clock, {}) } }
        ui.onNode(hasText("Питание") and isSelectable()).performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Вт, 10 марта").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun onboardingSavesMeasurementAndGoalOnTheDayOfTheAppClock() {
        ui.setContent { DiaryTheme(ThemeMode.DARK) { DiaryApp(ThemeMode.DARK, clock, {}) } }
        ui.onNodeWithText("Поддерживать вес").performClick()
        ui.onNodeWithText("Далее").performClick()
        ui.onNodeWithText("Мужской").performClick()
        field("Год рождения").performTextInput("1996")
        field("Рост, см").performTextInput("180")
        ui.onNodeWithText("Далее").performClick()
        field("Вес, кг").performTextInput("80")
        ui.onNodeWithText("Далее").performClick()
        ui.onNodeWithText("3–5 тренировок").performClick()
        ui.onNodeWithText("Далее").performClick()
        ui.onNodeWithText("Сохранить цель").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodes(hasText("Главная") and isSelectable()).fetchSemanticsNodes().isNotEmpty() }
        FoodStore(app, clock = clock).use { store ->
            assertEquals(listOf(today.toString()), store.row("SELECT day FROM measurement"))
            assertEquals(listOf(today.toString()), store.row("SELECT start_day FROM goal"))
        }
    }

    @Test fun weightGoalChecksDirectionAgainstTheWeightOfTheClockDay() {
        FoodStore(app, clock = clock).use { store ->
            val profile = UserProfile(Sex.MALE, 1996, 180, ActivityLevel.MODERATE, GoalKind.GAIN)
            store.saveOnboarding(profile, Measurement(today.minusDays(5), "79"), DailyGoals())
            // Для часов это запись из будущего, для системной даты — последняя.
            store.saveWeight(today.plusDays(2), "85")
            store.setWeightGoal("82", GoalKind.GAIN)
            assertEquals("82", store.row("SELECT target_weight FROM user_profile").single())
            assertThrows(android.database.SQLException::class.java) { store.setWeightGoal("78", GoalKind.GAIN) }
        }
    }

    @Test fun newMealTimeComesFromTheAppClock() {
        val model = FoodViewModel(app, Dispatchers.IO, { null }, clock) { emptyList() }
        ui.setContent {
            CompositionLocalProvider(LocalDiaryNavigationClearance provides DiaryNavigationClearance) {
                FoodContent(model.uiState.collectAsState().value, model::onEvent, onDaySwipe = model::swipeDay)
            }
        }
        ui.awaitUntil(10_000) { model.uiState.value.let { it.loaded && !it.busy } }
        ui.runOnIdle { model.onEvent(FoodEvent.Edit(FoodDraft(name = "Каша", energy = "100"))) }
        assertEquals("12:34", model.uiState.value.draft?.mealTime)
    }

    @Test fun mealTimeIsEmptyForAnotherDay() {
        assertEquals("12:34", defaultMealTime(today, clock))
        assertEquals("", defaultMealTime(today.minusDays(1), clock))
        assertEquals("", defaultMealTime(today.plusDays(1), clock))
    }

    @Test fun repeatingTodaysMealOffersTomorrowOfTheAppClock() {
        FoodStore(app, clock = clock).use { it.save(today, FoodDraft(name = "Овсянка", energy = "210", meal = Meal.BREAKFAST)) }
        val model = FoodViewModel(app, Dispatchers.IO, { null }, clock) { emptyList() }
        ui.setContent {
            CompositionLocalProvider(LocalDiaryNavigationClearance provides DiaryNavigationClearance) {
                FoodContent(model.uiState.collectAsState().value, model::onEvent, onDaySwipe = model::swipeDay)
            }
        }
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Повторить").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Повторить").performClick()
        ui.onNodeWithText("Добавить на завтра").assertIsDisplayed()
        ui.onNodeWithText("Завтра").assertIsSelected()
    }

    @Test fun backupFileNameUsesTheDateOfTheAppClock() {
        assertEquals("diary-2026-03-10.json", backupFileName(clock))
    }

    private fun field(label: String) = ui.onNode(hasSetTextAction() and hasText(label))
}
