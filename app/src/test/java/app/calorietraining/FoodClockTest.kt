package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.math.BigDecimal
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class FoodClockTest {
    @get:Rule val ui = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Moscow")
    private val clock = Clock.fixed(LocalDate.of(2026, 3, 10).atTime(12, 0).atZone(zone).toInstant(), zone)
    private val today = LocalDate.of(2026, 3, 10)

    @Test fun diaryOpensOnTheDayOfTheAppClock() {
        val model = show()
        assertEquals(today, model.uiState.value.day)
        assertEquals(today, model.uiState.value.today)
        ui.onNodeWithText("Вт, 10 марта").assertIsDisplayed()
    }

    @Test fun todayButtonReturnsToTheDayOfTheAppClock() {
        val model = show()
        val yesterday = today.minusDays(1)
        ui.runOnIdle { model.onEvent(FoodEvent.Day(yesterday)) }
        ui.awaitUntil(10_000) { model.uiState.value.let { it.day == yesterday && !it.busy } }
        ui.onNodeWithText("К сегодня").performClick()
        ui.awaitUntil(10_000) { model.uiState.value.let { it.day == today && !it.busy } }
        ui.onNodeWithText("Вт, 10 марта").assertIsDisplayed()
    }

    @Test fun goalWeightIgnoresMeasurementsFromTheFuture() {
        FoodStore(app, clock = clock).use { store ->
            val profile = UserProfile(Sex.MALE, 1996, 180, ActivityLevel.MODERATE, GoalKind.LOSE, targetWeight = "70")
            store.saveOnboarding(profile, Measurement(today.minusDays(1), "79"), DailyGoals())
            store.saveWeight(today.plusDays(1), "85")
        }
        val model = show()
        assertEquals(0, BigDecimal("79").compareTo(model.uiState.value.latestWeight))
    }

    private fun show(): FoodViewModel {
        val model = FoodViewModel(app, Dispatchers.IO, { null }, clock) { emptyList() }
        ui.setContent {
            CompositionLocalProvider(LocalDiaryNavigationClearance provides DiaryNavigationClearance) {
                FoodContent(model.uiState.collectAsState().value, model::onEvent, onDaySwipe = model::swipeDay)
            }
        }
        ui.awaitUntil(10_000) { model.uiState.value.let { it.loaded && !it.busy } }
        return model
    }
}
