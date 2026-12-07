package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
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
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class FoodRepeatDateTest {
    @get:Rule val ui = createComposeRule()

    private val today = LocalDate.now()
    private val tomorrow = today.plusDays(1)
    private val app get() = RuntimeEnvironment.getApplication()
    private val calories = BigDecimal("210")
    private val dish = "Овсянка"

    @Test fun confirmLabelFollowsChipsAndDateSelector() {
        val (_, screen) = showFood(today)
        openRepeat()
        ui.onNodeWithText("Добавить на завтра").assertIsDisplayed()
        ui.onNodeWithText("Завтра").assertIsSelected()
        screen.captureScreen("food-repeat-date-tomorrow.png", includeDialog = true).recycle()

        ui.onNodeWithText("Сегодня").performClick().assertIsSelected()
        ui.onNodeWithText("Добавить на сегодня").assertIsDisplayed()
        ui.onNodeWithText("Записи будут добавлены в этот же день повторно.").assertIsDisplayed()

        val next = ui.onNode(hasContentDescription("Следующий день") and hasAnyAncestor(isDialog()))
        repeat(2) { next.performClick() }
        val date = today.plusDays(2)
        ui.onNodeWithText("Добавить на ${shortDate(date)}").assertIsDisplayed()
        ui.onNodeWithText("Сегодня").assertIsNotSelected()
        ui.onNodeWithText("Завтра").assertIsNotSelected()
    }

    @Test fun copyingKeepsTheDiaryOnTheSourceAndRefreshesTheDestinationPreview() {
        val (model, screen) = showFood(today)
        openRepeat()
        confirm()
        ui.awaitUntil(10_000) { !model.uiState.value.busy }

        assertEquals(today, model.uiState.value.day)
        ui.onNodeWithText(today.caption()).assertIsDisplayed()
        assertEquals(listOf(dish), model.uiState.value.rows.map { it.name })
        FoodStore(app).use { store ->
            val copied = store.entries(tomorrow).single()
            assertEquals(Meal.BREAKFAST, copied.meal)
            assertEquals(0, copied.calories.compareTo(calories))
        }
        val notice = ui.onNodeWithText("Добавлено на завтра, ${shortDate(tomorrow)}")
        ui.awaitUntil(10_000) { notice.isDisplayed() }
        screen.captureScreen("food-repeat-date-confirmation.png").recycle()

        ui.awaitUntil(10_000) {
            model.uiState.value.dayPreviews[tomorrow]?.rows?.singleOrNull()?.calories?.compareTo(calories) == 0
        }
    }

    @Test fun openingTheCopiedMealShowsTheDestination() {
        val (model, _) = showFood(today)
        openRepeat()
        confirm()
        val open = ui.onNodeWithText("Открыть")
        ui.awaitUntil(10_000) { !model.uiState.value.busy && open.isDisplayed() }
        open.performClick()
        ui.awaitUntil(10_000) {
            model.uiState.value.let { it.day == tomorrow && !it.busy } &&
                ui.onNodeWithText(tomorrow.caption()).isDisplayed()
        }
        ui.onNodeWithText(dish).assertIsDisplayed()
        assertEquals(0, model.uiState.value.rows.single().calories.compareTo(calories))
        ui.onAllNodesWithText("210 ккал").onFirst().assertIsDisplayed()
    }

    @Test fun copyingDoesNotShowTheNoticeAgainAfterLeavingTheTab() {
        val foodVisible = mutableStateOf(true)
        showFood(today) { foodVisible.value }
        openRepeat()
        confirm()
        val noticeText = "Добавлено на завтра, ${shortDate(tomorrow)}"
        val notice = ui.onNodeWithText(noticeText)
        ui.awaitUntil(10_000) { notice.isDisplayed() }
        ui.onAllNodesWithText(noticeText).assertCountEquals(1)

        ui.runOnIdle { foodVisible.value = false }
        notice.assertDoesNotExist()
        ui.runOnIdle { foodVisible.value = true }
        ui.waitForIdle()
        ui.onNodeWithText("Повторить").assertIsDisplayed()
        // Повторное уведомление появилось бы через кадр-другой, поэтому часы идут шагами, а не одним прыжком.
        repeat(24) {
            ui.mainClock.advanceTimeBy(500)
            ui.waitForIdle()
            ui.onAllNodesWithText(noticeText).assertCountEquals(0)
        }
    }

    @Test fun copyingFromYesterdayDefaultsToToday() {
        showFood(today.minusDays(1))
        openRepeat()
        ui.onNodeWithText("Добавить на сегодня").assertIsDisplayed()
        ui.onNodeWithText("Сегодня").assertIsSelected()
        ui.onNodeWithText("Записи будут добавлены в этот же день повторно.").assertDoesNotExist()
    }

    private fun showFood(day: LocalDate, visible: () -> Boolean = { true }): Pair<FoodViewModel, ScreenCapture> {
        FoodStore(app).use { it.save(day, FoodDraft(name = dish, energy = "210", meal = Meal.BREAKFAST)) }
        val model = FoodViewModel(app, Dispatchers.IO, { null }) { emptyList() }
        val screen = ui.setScreenshotContent {
            CompositionLocalProvider(LocalDiaryNavigationClearance provides DiaryNavigationClearance) {
                if (visible()) {
                    FoodContent(model.uiState.collectAsState().value, model::onEvent, onDaySwipe = model::swipeDay)
                }
            }
        }
        ui.awaitUntil(10_000) {
            model.uiState.value.let { it.loaded && !it.busy && it.dayPreviews.size == 4 }
        }
        if (day != today) ui.runOnIdle { model.onEvent(FoodEvent.Day(day)) }
        ui.awaitUntil(10_000) {
            model.uiState.value.let { it.day == day && !it.busy } &&
                ui.onNodeWithText("Повторить").isDisplayed()
        }
        return model to screen
    }

    private fun openRepeat() = ui.onNodeWithText("Повторить").performClick()

    private fun confirm() = ui.onNode(hasText("Добавить", substring = true) and hasClickAction() and
        hasAnyAncestor(isDialog())).performClick()

    private fun shortDate(date: LocalDate): String {
        val pattern = if (date.year == today.year) "d MMM" else "d MMM yyyy"
        return date.format(DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag("ru")))
    }
}
