package app.calorietraining

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class HomePolishLayoutTest {
    private val today get() = LocalDate.now()

    @get:Rule(order = 0)
    val seed = object : TestWatcher() {
        override fun starting(description: Description) {
            val app = RuntimeEnvironment.getApplication()
            OnboardingSettings(app).skipped = true
            FoodStore(app).use { store ->
                if (description.methodName.startsWith("home")) {
                    store.saveMeasurement(Measurement(today.minusDays(1), "82.4"))
                } else {
                    store.setGoals(today, DailyGoals(kcal = 2000))
                    Meal.entries.filter { it != Meal.UNSPECIFIED }.forEach { meal ->
                        repeat(4) { i -> store.save(today, FoodDraft(name = "${meal.label} $i", energy = "100", meal = meal)) }
                    }
                }
            }
        }
    }

    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    private fun waitFor(matcher: SemanticsMatcher) {
        ui.awaitUntil(10_000) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun dp(value: Float) = with(ui.density) { value.toDp().value }

    private fun button(label: String) =
        ui.onNode(hasText(label) and hasClickAction()).performScrollTo().fetchSemanticsNode().boundsInRoot

    private fun homeButtons(): Map<String, androidx.compose.ui.geometry.Rect> {
        waitFor(hasText("82,4 кг"))
        waitFor(hasText("Начать тренировку") and isEnabled())
        return listOf("Записать вес", "Начать тренировку", "Добавить приём пищи").associateWith(::button)
    }

    @Test fun homeButtonsHaveEqualWidthOfTheCardContent() {
        val buttons = homeButtons()
        val widths = buttons.values.map { dp(it.width) }
        widths.forEach { assertEquals(widths.first(), it, 1f) }
        val card = ui.onAllNodesWithTag("glass-card").fetchSemanticsNodes()
            .first { it.boundsInRoot.left <= buttons.getValue("Записать вес").left }.boundsInRoot
        // Кнопка не уже карточки больше, чем на внутренние отступы.
        assertTrue("кнопка ${widths.first()} dp, карточка ${dp(card.width)} dp", dp(card.width) - widths.first() <= 34f)
        assertTrue(widths.first() > 250f)
    }

    @Test fun homeButtonContentIsCentered() {
        val buttons = homeButtons()
        val offsets = buttons.map { (label, box) ->
            val text = ui.onNode(hasText(label) and hasAnyAncestor(hasClickAction()), useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            // Значок слева от текста: если значок с зазором и текст лежат по центру кнопки, разность
            // отступов равна ширине значка с зазором, и она одинакова у всех кнопок.
            label to dp(text.left - box.left) - dp(box.right - text.right)
        }
        offsets.forEach { assertEquals("отступы $offsets", offsets.first().second, it.second, 2f) }
        assertTrue("значок с зазором: $offsets", offsets.all { it.second in 17f..32f })
    }

    private fun openNutrition() {
        ui.onNode(hasText("Питание") and isSelectable()).performClick()
        waitFor(hasText("Завтрак 0"))
        waitFor(hasTestTag("nutrition-rings"))
        ui.waitForIdle()
    }

    private val header get() = ui.onNodeWithTag("nutrition-header")
    private fun ringsCardTop() = ui.onAllNodesWithTag("glass-card").fetchSemanticsNodes()
        .first { n -> n.boundsInRoot.height > 0 }.boundsInRoot.top

    @Test fun nutritionListStartsBelowTheHeaderBySixteen() {
        openNutrition()
        val headerBottom = header.fetchSemanticsNode().boundsInRoot.bottom
        val card = ui.onNode(hasTestTag("glass-card") and hasAnyDescendant(hasTestTag("nutrition-rings")))
            .fetchSemanticsNode().boundsInRoot
        assertEquals(16f, dp(card.top - headerBottom), 2f)
    }

    @Test fun nutritionListScrollsUnderTheHeader() {
        openNutrition()
        val headerBottom = header.fetchSemanticsNode().boundsInRoot.bottom
        val list = ui.onNode(hasScrollToIndexAction())
        val delta = with(ui.density) { 300.dp.toPx() }
        ui.runOnIdle { }
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, delta) }
        ui.waitForIdle()
        val first = ui.onAllNodes(hasText("Завтрак 0")).fetchSemanticsNodes().firstOrNull()
        val card = ui.onAllNodes(hasTestTag("glass-card")).fetchSemanticsNodes().minOf { it.boundsInRoot.top }
        assertTrue("верх элемента $card ниже низа шапки $headerBottom", card < headerBottom)
        header.assertIsDisplayed()
        ui.onNode(hasText("Питание") and !isSelectable()).assertIsDisplayed()
        ui.onNode(hasContentDescription("Выбрать дату", substring = true)).assertIsDisplayed()
        assertTrue(first == null || first.boundsInRoot.top >= 0f)
    }

    @Test fun nutritionHeaderStaysClickableAfterScrolling() {
        openNutrition()
        ui.onNode(hasScrollToIndexAction()).performSemanticsAction(SemanticsActions.ScrollBy) {
            it(0f, with(ui.density) { 300.dp.toPx() })
        }
        ui.waitForIdle()
        ui.onNode(hasContentDescription("Предыдущий день")).performClick()
        val toToday = hasText("К сегодня") and hasClickAction()
        waitFor(toToday)
        ui.onNode(toToday).performClick()
        ui.awaitUntil(10_000) { ui.onAllNodes(hasText("К сегодня")).fetchSemanticsNodes().isEmpty() }
        waitFor(hasText("Завтрак 0"))
    }
}
