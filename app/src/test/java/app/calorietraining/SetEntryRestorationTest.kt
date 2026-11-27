package app.calorietraining

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class SetEntryRestorationTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    private fun await(text: String) {
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun input(label: String) =
        ui.onNode((hasText(label) or hasContentDescription(label)) and hasSetTextAction())

    @Test fun recreationKeepsTheDraftAndBackDiscardsIt() {
        val app = ui.activity.application
        val day = LocalDate.now()
        FoodStore(app).use { store ->
            val id = store.newWorkout(day)
            store.saveSet(id, SetDraft(exercise = "Тяга", reps = "8"), planned = true)
        }
        ui.onNode(hasText("Тренировки") and isSelectable()).performClick()
        await("Тренировка")
        ui.onNodeWithText("Тренировка").performClick()
        await("Добавить упражнение")
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Добавить упражнение"))
        ui.onNodeWithText("Добавить упражнение").performClick()
        input("Название упражнения").performTextReplacement("Тестовое упражнение")
        input("Вес, кг").performTextReplacement("61,25")
        input("Повторы").performTextReplacement("12")

        ui.activityRule.scenario.recreate()
        await("Новое упражнение")
        mapOf("Название упражнения" to "Тестовое упражнение", "Вес, кг" to "61,25", "Повторы" to "12")
            .forEach { (label, value) ->
                assertEquals(value, input(label).fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
            }
        ui.onNodeWithContentDescription("Назад").performScrollTo().performClick()
        await("Добавить упражнение")
        FoodStore(app).use { store ->
            assertEquals("Тяга", store.workouts(day).single().sets.single().exercise)
        }
    }
}
