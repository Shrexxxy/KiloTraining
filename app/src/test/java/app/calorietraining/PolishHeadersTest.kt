package app.calorietraining

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.robolectric.RuntimeEnvironment
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class PolishHeadersTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    // Масштаб шрифта из других тестов одного процесса не должен попадать в замеры.
    @Before fun resetFontScale() = RuntimeEnvironment.setFontScale(1f)

    private fun open(tab: String) {
        ui.awaitUntil(10_000) { ui.onAllNodes(hasText(tab) and isSelectable()).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasText(tab) and isSelectable()).performClick()
        ui.awaitUntil(10_000) { ui.onAllNodes(hasText(tab) and !isSelectable()).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun titleTop(tab: String): Float {
        open(tab)
        return ui.onAllNodes(hasText(tab) and !isSelectable()).onFirst().fetchSemanticsNode().boundsInRoot.top
    }

    private val toToday get() = ui.onNode(hasText("К сегодня") and hasClickAction())

    private fun yesterday(): Float {
        val today = LocalDate.now()
        ui.awaitLoadedBreakfastTop(today)
        ui.onNodeWithContentDescription("Предыдущий день").assertIsEnabled().performClick()
        return ui.awaitLoadedBreakfastTop(today.minusDays(1))
    }

    @Test fun titlesOfFourTabsShareTop() {
        val home = titleTop("Главная")
        val food = titleTop("Питание")
        val workout = titleTop("Тренировки")
        val profile = titleTop("Профиль")
        val dp = ui.density.density
        assertEquals("Главная и Питание", food, home, dp)
        assertEquals("Тренировки и Питание", food, workout, dp)
        assertEquals("Профиль и Питание", food, profile, dp)
    }

    @Test fun titlesOfFourTabsShareLeft() {
        fun left(tab: String): Float {
            titleTop(tab)
            return ui.onAllNodes(hasText(tab) and !isSelectable()).onFirst().fetchSemanticsNode().boundsInRoot.left
        }
        val home = left("Главная")
        val food = left("Питание")
        val workout = left("Тренировки")
        val profile = left("Профиль")
        val dp = ui.density.density
        assertEquals("Главная и Питание", food, home, dp)
        assertEquals("Тренировки и Питание", food, workout, dp)
        assertEquals("Профиль и Питание", food, profile, dp)
    }

    @Test fun profileSettingsOpensFromTitleRow() {
        open("Профиль")
        val title = ui.onNode(hasText("Профиль") and !isSelectable()).fetchSemanticsNode().boundsInRoot
        val settings = ui.onNodeWithContentDescription("Настройки").assertIsDisplayed()
        val button = settings.fetchSemanticsNode().boundsInRoot
        assertEquals(title.center.y, button.center.y, ui.density.density)
        assertTrue(button.center.x > title.center.x)
        settings.performClick()
        ui.onNodeWithText("Настройки").assertIsDisplayed()
    }

    @Test fun firstProfileCardStartsBelowTitle() {
        open("Профиль")
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Мои данные").fetchSemanticsNodes().isNotEmpty() }
        val title = ui.onNode(hasText("Профиль") and !isSelectable()).fetchSemanticsNode().boundsInRoot
        val card = ui.onNode(hasTestTag("glass-card") and hasAnyDescendant(hasText("Мои данные")))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(card.top >= title.bottom)
    }

    @Config(sdk = [30, 35])
    @Test fun noTodayButtonOnToday() {
        open("Питание")
        ui.awaitLoadedBreakfastTop(LocalDate.now())
        toToday.assertDoesNotExist()
    }

    @Config(sdk = [30, 35])
    @Test fun todayButtonSitsBeforeRecipesInTheTitleRow() {
        open("Питание")
        checkTodayButtonLayoutAndReturn()
    }

    @Config(sdk = [30, 35])
    @Test fun todayButtonKeepsLayoutAndReturnsWithDailyGoal() {
        open("Питание")
        yesterday()
        ui.onNodeWithText("Задать дневную цель").performClick()
        ui.onNodeWithText("Ккал в день").performTextReplacement("2200")
        ui.onNodeWithText("Сохранить").performClick()
        ui.awaitUntil(10_000) { ui.onNodeWithText("Изменить цель").isDisplayed() }

        toToday.performClick()
        ui.awaitLoadedBreakfastTop(LocalDate.now())
        ui.onNodeWithText("Изменить цель").assertIsDisplayed()
        checkTodayButtonLayoutAndReturn()
    }

    private fun checkTodayButtonLayoutAndReturn() {
        val today = LocalDate.now()
        val before = ui.awaitLoadedBreakfastTop(today)
        val title = ui.onAllNodes(hasText("Питание") and !isSelectable()).onFirst().fetchSemanticsNode().boundsInRoot
        val recipes = ui.onNode(hasText("Рецепты") and hasClickAction())
        val recipesToday = recipes.fetchSemanticsNode().boundsInRoot
        val header = ui.onNodeWithTag("nutrition-header").fetchSemanticsNode().boundsInRoot
        assertEquals("Рецепты выровнены по правому краю", header.right, recipesToday.right, 1f)
        assertTrue("Рецепты справа от заголовка", recipesToday.left > title.right)
        val beforeReturning = yesterday()
        toToday.assertIsDisplayed()
        val button = toToday.fetchSemanticsNode().boundsInRoot
        val recipesYesterday = recipes.fetchSemanticsNode().boundsInRoot
        assertEquals("Кнопка в строке рецептов", recipesYesterday.center.y, button.center.y, 1f)
        assertTrue("Кнопка слева от рецептов", button.right <= recipesYesterday.left)
        assertEquals(recipesToday, recipes.fetchSemanticsNode().boundsInRoot)
        assertEquals("Положение завтрака на предыдущем дне", before, beforeReturning, 1f)
        toToday.performClick()
        assertEquals("Положение завтрака после возврата", before, ui.awaitLoadedBreakfastTop(today), 1f)
        toToday.assertDoesNotExist()
    }

    @Config(sdk = [30, 35])
    @Test fun todayButtonReturnsToToday() {
        open("Питание")
        yesterday()
        toToday.performClick()
        ui.awaitLoadedBreakfastTop(LocalDate.now())
        toToday.assertDoesNotExist()
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30, 35], qualifiers = "ru-rRU-w393dp-h850dp")
class PolishFoodHeaderLoadingTest {
    @get:Rule val ui = createComposeRule()

    @Test fun recipesStayEnabledAndOpenAfterPendingDayLoads() {
        RuntimeEnvironment.setFontScale(1f)
        val app = RuntimeEnvironment.getApplication()
        val today = LocalDate.now()
        val io = StandardTestDispatcher()
        ui.setScreenshotContent(ThemeMode.LIGHT) {
            val model: FoodViewModel = viewModel { FoodViewModel(app, io, { null }) { emptyList() } }
            FoodScreen(model = model)
        }
        ui.onNodeWithContentDescription("Выбрать дату, ${today.caption()}").assertIsDisplayed()
        io.scheduler.runCurrent()
        ui.awaitLoadedBreakfastTop(today)

        val recipes = ui.onNode(hasText("Рецепты") and hasClickAction())
        val initialBounds = recipes.assertIsEnabled().fetchSemanticsNode().boundsInRoot
        ui.onNodeWithContentDescription("Предыдущий день").performClick()
        assertEquals(initialBounds, recipes.assertIsEnabled().fetchSemanticsNode().boundsInRoot)
        recipes.performClick()
        ui.onNodeWithText("Мои рецепты").assertDoesNotExist()

        io.scheduler.runCurrent()
        ui.awaitLoadedBreakfastTop(today.minusDays(1))
        ui.waitForIdle()
        io.scheduler.runCurrent()
        ui.onNodeWithText("Мои рецепты").assertIsDisplayed()
    }

    @Test fun returnToTodayDoesNotMeasureYesterdayWhileTodayIsLoading() {
        RuntimeEnvironment.setFontScale(1f)
        val app = RuntimeEnvironment.getApplication()
        val today = LocalDate.now()
        val yesterday = today.minusDays(1)
        FoodStore(app).use { it.setGoals(today, DailyGoals(2200)) }
        val io = StandardTestDispatcher()
        val screen = ui.setScreenshotContent(ThemeMode.LIGHT) {
            val model: FoodViewModel = viewModel { FoodViewModel(app, io, { null }) { emptyList() } }
            FoodScreen(model = model)
        }

        val breakfast = ui.onNodeWithText("Завтрак")
        ui.awaitUntil(10_000) { ui.onNodeWithContentDescription("Выбрать дату, ${today.caption()}").isDisplayed() }
        breakfast.assertIsDisplayed()
        io.scheduler.runCurrent()
        val todayTop = ui.awaitLoadedBreakfastTop(today)
        ui.onNodeWithText("Изменить цель").assertIsDisplayed()

        ui.onNodeWithContentDescription("Предыдущий день").performClick()
        io.scheduler.runCurrent()
        val yesterdayTop = ui.awaitLoadedBreakfastTop(yesterday)
        assertTrue("Карточки цели занимают разную высоту", todayTop > yesterdayTop)

        val toToday = ui.onNode(hasText("К сегодня") and hasClickAction())
        toToday.performClick()
        ui.onNodeWithContentDescription("Выбрать дату, ${yesterday.caption()}").assertIsDisplayed()
        ui.onNodeWithText("Задать дневную цель").assertIsDisplayed()
        assertEquals(yesterdayTop, breakfast.fetchSemanticsNode().boundsInRoot.top, 1f)
        screen.captureScreen("food-header-return-pending.png").recycle()
        assertNull("Пока загружается сегодня, выборка не должна брать завтрак вчера", ui.loadedBreakfastTopOrNull(today))

        val header = ui.onNodeWithTag("nutrition-header")
        val headerBounds = header.fetchSemanticsNode().boundsInRoot
        ui.mainClock.autoAdvance = false
        try {
            io.scheduler.runCurrent()
            ui.runOnIdle { Snapshot.sendApplyNotifications() }
            repeat(2) { ui.mainClock.advanceTimeByFrame() }
            ui.onNodeWithContentDescription("Выбрать дату, ${today.caption()}").assertIsDisplayed()
            val sampleX = headerBounds.center.x.toInt()
            val sampleY = breakfast.fetchSemanticsNode().boundsInRoot.center.y.toInt()
            val fading = screen.captureScreen("food-header-return-fading.png").let {
                it.getPixel(sampleX, sampleY).also { _ -> it.recycle() }
            }
            assertEquals(headerBounds, header.fetchSemanticsNode().boundsInRoot)
            ui.mainClock.advanceTimeBy(200)
            val settled = screen.captureScreen("food-header-return-loaded.png").let {
                it.getPixel(sampleX, sampleY).also { _ -> it.recycle() }
            }
            assertNotEquals("Карточки изменяют прозрачность", fading, settled)
            assertEquals(headerBounds, header.fetchSemanticsNode().boundsInRoot)
        } finally {
            ui.mainClock.autoAdvance = true
        }
        assertEquals(todayTop, ui.awaitLoadedBreakfastTop(today), 1f)
        ui.onNodeWithText("Изменить цель").assertIsDisplayed()
        toToday.assertDoesNotExist()
    }
}

private fun ComposeContentTestRule.awaitLoadedBreakfastTop(day: LocalDate): Float {
    var top: Float? = null
    awaitUntil(30_000) {
        top = loadedBreakfastTopOrNull(day)
        top != null
    }
    return requireNotNull(top)
}

private fun ComposeContentTestRule.loadedBreakfastTopOrNull(day: LocalDate): Float? {
    // Пока читается новый день, в дереве остаются карточка и завтрак предыдущего дня.
    if (!onNodeWithContentDescription("Выбрать дату, ${day.caption()}").isDisplayed()) return null
    val header = onAllNodesWithTag("nutrition-header").fetchSemanticsNodes().singleOrNull()?.boundsInRoot
    val card = onAllNodesWithTag("nutrition-card").fetchSemanticsNodes().singleOrNull()?.boundsInRoot
    val breakfast = onAllNodesWithText("Завтрак").fetchSemanticsNodes().singleOrNull()?.boundsInRoot
    // При первой загрузке список может появиться раньше итогов и замера шапки.
    if (header == null || card == null || breakfast == null ||
        card.top < header.bottom || breakfast.top < card.bottom
    ) return null
    return breakfast.top
}
