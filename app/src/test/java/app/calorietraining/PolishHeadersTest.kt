package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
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

    private fun ringsTop(): Float {
        // Приёмы пищи рисуются раньше строки цели и потом сдвигаются вниз: мерить только загруженный день.
        val loaded = hasText("Задать дневную цель") or hasText("Изменить цель")
        ui.awaitUntil(30_000) { ui.onAllNodes(loaded).fetchSemanticsNodes().isNotEmpty() }
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Завтрак").fetchSemanticsNodes().isNotEmpty() }
        return ui.onAllNodesWithText("Завтрак").onFirst().fetchSemanticsNode().boundsInRoot.top
    }

    private val toToday get() = ui.onNode(hasText("К сегодня") and hasClickAction())

    private fun yesterday() {
        // Карточка колец появляется после загрузки дня; до этого смена дня может потеряться.
        ui.awaitUntil(30_000) { ui.onAllNodesWithText("Задать дневную цель").fetchSemanticsNodes().isNotEmpty() }
        ui.awaitUntil(10_000) { ui.onAllNodes(hasContentDescription("Предыдущий день") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Предыдущий день").performClick()
        val label = LocalDate.now().minusDays(1).caption()
        ui.awaitUntil(10_000) { ui.onAllNodesWithContentDescription("Выбрать дату, $label").fetchSemanticsNodes().isNotEmpty() }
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
        ringsTop()
        toToday.assertDoesNotExist()
    }

    @Config(sdk = [30, 35])
    @Test fun todayButtonSitsInTitleRowAndKeepsLayout() {
        open("Питание")
        val before = ringsTop()
        val title = ui.onAllNodes(hasText("Питание") and !isSelectable()).onFirst().fetchSemanticsNode().boundsInRoot
        yesterday()
        toToday.assertIsDisplayed()
        val button = toToday.fetchSemanticsNode().boundsInRoot
        assertEquals("Кнопка в строке заголовка", title.center.y, button.center.y, 24.dp.value * ui.density.density)
        assertEquals("Кнопка справа", true, button.left > title.right)
        assertEquals(before, ringsTop(), 1f)
    }

    @Config(sdk = [30, 35])
    @Test fun todayButtonReturnsToToday() {
        open("Питание")
        yesterday()
        toToday.performClick()
        val label = LocalDate.now().caption()
        ui.awaitUntil(10_000) { ui.onAllNodesWithContentDescription("Выбрать дату, $label").fetchSemanticsNodes().isNotEmpty() }
        toToday.assertDoesNotExist()
    }
}
