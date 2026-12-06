package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class KiloKitSettingsTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createComposeRule()

    @Test fun settingsOpensEveryGallerySection() {
        ui.setScreenshotContent { DiaryApp(ThemeMode.DARK, {}) }
        ui.onNode(hasText("Профиль") and isSelectable()).performClick()
        ui.onNodeWithContentDescription("Настройки").performClick()
        ui.onNodeWithText("Витрина элементов").performScrollTo().performClick()
        ui.onNodeWithText("Витрина элементов").assertIsDisplayed()
        for (title in listOf("Палитра", "Типографика", "Карточки", "Кнопки", "Поля", "Чипы", "Шапка", "Меню", "Фоны")) {
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(title))
            ui.onNodeWithText(title).assertIsDisplayed()
        }
        ui.onAllNodesWithContentDescription("Назад").onFirst().performClick()
        ui.onNodeWithText("Настройки").assertIsDisplayed()
    }
}
