package app.calorietraining

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class FoodDaySwipeTest {
    @get:Rule val ui = createComposeRule()

    private val today = LocalDate.now(Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC))
    private val app get() = RuntimeEnvironment.getApplication()
    private val header get() = ui.onNodeWithTag("nutrition-header")
    private val meals get() = ui.mealList()

    @Test fun cardsFollowFingerWhileHeaderStaysStill() {
        openFood()
        val dish = ui.onNodeWithText("Сегодняшний завтрак")
        val dishLeft = dish.fetchSemanticsNode().boundsInRoot.left
        val headerBounds = header.fetchSemanticsNode().boundsInRoot
        meals.performTouchInput {
            down(center)
            moveTo(center + Offset(width * .24f, 0f), delayMillis = 300)
        }
        try {
            assertTrue(dish.fetchSemanticsNode().boundsInRoot.left > dishLeft + 20)
            ui.onNodeWithText("Вчерашний завтрак", useUnmergedTree = true).assertExists()
            assertEquals(headerBounds, header.fetchSemanticsNode().boundsInRoot)
            ui.onNodeWithText(today.caption()).assertIsDisplayed()
        } finally {
            ui.onRoot().performTouchInput { advanceEventTime(400); up() }
        }
        awaitDay(today, "Сегодняшний завтрак")
        assertEquals(dishLeft, dish.fetchSemanticsNode().boundsInRoot.left, 1f)
    }

    @Test fun horizontalSwipesChangeCaptionAndMealsInBothDirections() {
        val screen = openFood()
        meals.swipeDay()
        awaitDay(today.plusDays(1), "Завтрашний завтрак")
        screen.captureScreen("food-swipe-next-day.png").recycle()

        meals.swipeDay(forward = false, verticalFraction = .45f)
        awaitDay(today, "Сегодняшний завтрак")
        meals.swipeDay(forward = false, verticalFraction = .45f)
        awaitDay(today.minusDays(1), "Вчерашний завтрак")
        screen.captureScreen("food-swipe-previous-day.png").recycle()
    }

    @Test fun verticalSwipeScrollsMealsWithoutChangingDay() {
        openFood(longDay = true)
        meals.performTouchInput { swipeUp(durationMillis = 350) }
        ui.awaitUntil(10_000) {
            meals.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() > 0
        }
        ui.onNodeWithText(today.caption()).assertIsDisplayed()
    }

    @Test fun diagonalSwipeWithLittleHorizontalTravelKeepsDay() {
        openFood(longDay = true)
        meals.performTouchInput {
            swipe(Offset(width * .65f, height * .8f), Offset(width * .5f, height * .3f), 250)
        }
        ui.onNodeWithText(today.caption()).assertIsDisplayed()
    }

    @Test fun shortSwipeNeedsSpeedToChangeDay() {
        openFood()
        fun shortSwipe(duration: Long) = meals.performTouchInput {
            swipe(Offset(width * .6f, centerY), Offset(width * .4f, centerY), duration)
        }
        shortSwipe(400)
        ui.onNodeWithText(today.caption()).assertIsDisplayed()
        shortSwipe(48)
        awaitDay(today.plusDays(1), "Завтрашний завтрак")
    }

    @Test fun secondSwipeWaitsForFirstDayAndAdvancesExactlyOnce() {
        val io = GatedReads()
        openFood(io)
        val before = io.reads.get()
        io.pause = true
        try {
            meals.swipeDay()
            ui.awaitUntil(10_000) { io.reads.get() == before + 1 }
            awaitDay(today.plusDays(1), "Завтрашний завтрак")
            meals.swipeDay()
            ui.onNodeWithText(today.plusDays(1).caption()).assertIsDisplayed()
            assertEquals(before + 1, io.reads.get())

            io.first.countDown()
            ui.awaitUntil(10_000) { io.reads.get() == before + 2 }
            awaitDay(today.plusDays(2), "Завтрак через день")
            io.second.countDown()
            assertEquals(before + 2, io.reads.get())
        } finally {
            io.first.countDown()
            io.second.countDown()
        }
    }

    @Test fun horizontalChildScrollsWithoutChangingDay() {
        val day = mutableStateOf(today)
        val scroll = ScrollState(0)
        ui.setContent {
            DiaryTheme(ThemeMode.DARK) {
                FoodDayPager(day.value, { day.value = day.value.plusDays(it) }, Modifier.fillMaxWidth().height(80.dp)) { _, _ ->
                    Row(Modifier.fillMaxWidth().testTag("nested-food-row").horizontalScroll(scroll)) {
                        Box(Modifier.size(700.dp, 80.dp)) { Text("Строка") }
                    }
                }
            }
        }
        ui.onNodeWithTag("nested-food-row").swipeDay()
        ui.awaitUntil(10_000) { scroll.value > 0 }
        assertEquals(today, day.value)
    }

    @Test fun horizontalSwipesOnOtherTabsKeepTabAndFoodDay() {
        OnboardingSettings(app).skipped = true
        ui.setContent { DiaryTheme(ThemeMode.DARK) { DiaryApp(ThemeMode.DARK) {} } }
        val food = hasText("Питание") and isSelectable()
        ui.onNode(food).performClick()
        val day = LocalDate.now()
        ui.awaitUntil(10_000) {
            ui.onNodeWithText(day.caption()).isDisplayed() && ui.onNodeWithTag("nutrition-card").isDisplayed()
        }
        ui.onNodeWithContentDescription("Предыдущий день").performClick()
        val previous = day.minusDays(1)
        ui.awaitUntil(10_000) { ui.onNodeWithText(previous.caption()).isDisplayed() }

        for ((tab, ready) in listOf(
            "Главная" to "Добавить приём пищи",
            "Тренировки" to "Начать тренировку",
            "Профиль" to "Калории по дням",
        )) {
            val item = hasText(tab) and isSelectable()
            ui.onNode(item).performClick()
            ui.awaitUntil(10_000) { ui.onAllNodesWithText(ready).fetchSemanticsNodes().isNotEmpty() }
            ui.onNode(item).assertIsSelected()
            ui.onRoot().swipeDay(verticalFraction = .05f)
            ui.onNode(item).assertIsSelected()
            ui.onNode(food).performClick()
            ui.onNodeWithText(previous.caption()).assertIsDisplayed()
        }
    }

    private fun openFood(io: CoroutineDispatcher = Dispatchers.IO, longDay: Boolean = false): ScreenCapture {
        FoodStore(app).use { store ->
            fun add(day: LocalDate, name: String) {
                store.save(day, FoodDraft(name = name, energy = "100", meal = Meal.BREAKFAST))
            }
            add(today.minusDays(1), "Вчерашний завтрак")
            add(today, "Сегодняшний завтрак")
            add(today.plusDays(1), "Завтрашний завтрак")
            add(today.plusDays(2), "Завтрак через день")
            if (longDay) repeat(30) { add(today, "Блюдо ${it + 1}") }
        }
        val model = FoodViewModel(app, io, { null }) { emptyList() }
        val screen = ui.setScreenshotContent { FoodScreen(model = model) }
        ui.awaitUntil(10_000) { model.uiState.value.loaded }
        ui.runOnIdle { model.onEvent(FoodEvent.Day(today)) }
        ui.awaitUntil(10_000) { model.uiState.value.let { it.day == today && !it.busy && it.dayPreviews.size == 4 } }
        awaitDay(today, "Сегодняшний завтрак")
        return screen
    }

    private fun awaitDay(day: LocalDate, dish: String) = ui.awaitUntil(10_000) {
        ui.onNodeWithText(day.caption()).isDisplayed() && ui.onNodeWithText(dish).isDisplayed()
    }

    private fun SemanticsNodeInteraction.swipeDay(forward: Boolean = true, verticalFraction: Float = .5f) =
        performTouchInput {
            val left = Offset(width * .18f, height * verticalFraction)
            val right = Offset(width * .82f, height * verticalFraction)
            swipe(if (forward) right else left, if (forward) left else right, 350)
        }

    private class GatedReads : CoroutineDispatcher() {
        val reads = AtomicInteger()
        val first = CountDownLatch(1)
        val second = CountDownLatch(1)
        @Volatile var pause = false
        private val delayedReads = AtomicInteger()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            val gate = if (pause) when (delayedReads.incrementAndGet()) {
                1 -> first
                2 -> second
                else -> null
            } else null
            reads.incrementAndGet()
            Dispatchers.IO.dispatch(context) {
                check(gate?.await(45, TimeUnit.SECONDS) != false)
                block.run()
            }
        }
    }
}
