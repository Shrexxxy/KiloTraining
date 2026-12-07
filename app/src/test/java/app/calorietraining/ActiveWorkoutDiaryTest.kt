package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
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
class ActiveWorkoutDiaryTest {
    @get:Rule(order = 0) internal val skip = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    private val app = RuntimeEnvironment.getApplication()

    private fun tab(label: String) = ui.onNode(hasText(label) and isSelectable())

    private fun awaitText(text: String) =
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test fun continueOpensLiveWorkoutScreen() {
        FoodStore(app).use { it.fixture("Живая", LocalDateTime.now().minusMinutes(6).withNano(0).toString(), live = true) }
        // Приложение уже запущено до записи тренировки: возвращаемся на Главную, чтобы список перечитался.
        tab("Тренировки").performClick()
        tab("Главная").performClick()
        awaitText("Продолжить")
        // Выше навигации: иначе нажатие попадает во вкладку под кнопкой.
        ui.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(); swipeUp() }
        ui.onNodeWithText("Продолжить").performClick()
        awaitText("Завершить тренировку")
        ui.onNode(hasContentDescription("Тренировки, идёт", substring = true) and isSelectable()).assertIsSelected()
    }

    @Test fun diaryHasFourTabsWithoutHistory() {
        ui.onAllNodes(isSelectable() and hasAnyAncestor(hasTestTag("diary-navigation"))).assertCountEquals(4)
        val tabs = listOf("Главная", "Питание", "Тренировки", "Профиль")
        val positions = tabs.map { tab(it).fetchSemanticsNode().boundsInRoot.left }
        assertEquals(positions.sorted(), positions)
        tab("История").assertDoesNotExist()
    }

    @Test fun backFromWorkoutOpenedInFeedReturnsToFeed() {
        FoodStore(app).use { store ->
            val id = store.fixture("Готовая", "2026-11-20T18:00")
            store.fixtureSet(id, "bench", "Жим штанги лёжа", "60", "8", null)
        }
        tab("Тренировки").performClick()
        awaitText("Готовая")
        ui.onNodeWithText("Готовая").performClick()
        awaitText("Редактировать")
        ui.onNodeWithContentDescription("Назад").performClick()
        awaitText("Добавить прошедшую тренировку")
        tab("Тренировки").assertIsSelected()
    }
}
