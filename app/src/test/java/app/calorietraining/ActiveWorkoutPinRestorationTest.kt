package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.time.LocalDateTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class ActiveWorkoutPinRestorationTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    private fun tapHomeWorkoutAction(label: String) {
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        val action = ui.onNodeWithText(label).performScrollTo()
        ui.onNode(hasScrollAction()).performTouchInput {
            swipeUp(startY = height * .78f, endY = height * .42f)
        }
        action.assertIsDisplayed().performClick()
    }

    @Test fun pinSurvivesTabsAndRecreationAndClearsAtEnd() {
        val front = "Подъём гантелей вперёд"
        FoodStore(ui.activity.application).use { store ->
            val start = LocalDateTime.now().minusMinutes(5).withNano(0)
            val session = store.fixture("Плечи", start.toString(), live = true)
            store.saveSet(session, SetDraft(group = "front", exercise = front, weight = "10", reps = "12"))
            store.saveSet(session, SetDraft(group = "middle", exercise = "Махи в стороны", weight = "8", reps = "10"), planned = true)
        }
        val training = ui.onNode((hasText("Тренировки") or hasContentDescription("Тренировки", substring = true)) and isSelectable())
        val home = ui.onNode(hasText("Главная") and isSelectable())
        val pin = ui.onNodeWithContentDescription("Закрепить $front")
        val unpin = ui.onNodeWithContentDescription("Открепить $front")
        training.performClick()
        home.performClick()
        tapHomeWorkoutAction("Продолжить")
        ui.awaitUntil(10_000) { ui.onAllNodesWithContentDescription("Закрепить $front").fetchSemanticsNodes().isNotEmpty() }
        pin.performClick()
        home.performClick()
        training.performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithContentDescription("Открепить $front").fetchSemanticsNodes().isNotEmpty() }
        ui.activityRule.scenario.recreate()
        ui.awaitUntil(10_000) { ui.onAllNodesWithContentDescription("Открепить $front").fetchSemanticsNodes().isNotEmpty() }
        unpin.assertIsDisplayed()

        val list = ui.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("Завершить тренировку"))
        ui.onNodeWithText("Завершить тренировку").performClick()
        ui.onNodeWithText("Завершить").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithContentDescription("Страница 1 из 4").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Закрыть").performClick()
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Начать тренировку").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Начать тренировку").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Без шаблона").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Без шаблона").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Завершить тренировку").fetchSemanticsNodes().isNotEmpty() }
        home.performClick()
        FoodStore(ui.activity.application).use { store ->
            val session = store.workouts(activeOnly = true).single()
            store.saveSet(session.id, SetDraft(group = "front", exercise = front, weight = "10", reps = "12"))
        }
        training.performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithContentDescription("Закрепить $front").fetchSemanticsNodes().isNotEmpty() }
        pin.assertIsDisplayed()
        unpin.assertDoesNotExist()
    }
}

