package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class PortionHintTest {
    @get:Rule val ui = createComposeRule()

    private val weightHint = "Введите вес порции"
    private val timeError = "Введите время в формате ЧЧ:ММ"

    private fun show(draft: FoodDraft) {
        val day = LocalDate.of(2026, 3, 10)
        ui.setContent {
            CompositionLocalProvider(LocalDiaryNavigationClearance provides DiaryNavigationClearance) {
                FoodContent(FoodUiState(day = day, today = day, loaded = true, draft = draft, portionDay = day), {})
            }
        }
    }

    private fun dish(grams: String, time: String) =
        FoodDraft(name = "Овсянка", weighted = true, energy = "370", grams = grams, mealTime = time)

    @Test fun wrongTimeWithValidWeightShowsOnlyTheTimeError() {
        show(dish(grams = "150", time = "99:99"))
        ui.onNodeWithText(timeError).assertIsDisplayed()
        ui.onNodeWithText(weightHint).assertDoesNotExist()
        ui.onNodeWithText("Сохранить").assertIsNotEnabled()
    }

    @Test fun missingWeightAsksForTheWeight() {
        show(dish(grams = "", time = "12:30"))
        ui.onNodeWithText(weightHint).assertIsDisplayed()
        ui.onNodeWithText(timeError).assertDoesNotExist()
    }

    @Test fun wrongTimeWithMissingWeightShowsBothOwnTexts() {
        show(dish(grams = "", time = "99:99"))
        ui.onNodeWithText(weightHint).assertIsDisplayed()
        ui.onNodeWithText(timeError).assertIsDisplayed()
    }

    @Test fun wrongEnergyDoesNotAskForTheWeight() {
        show(dish(grams = "150", time = "12:30").copy(energy = ""))
        ui.onNodeWithText("Укажите калорийность на 100 г").assertIsDisplayed()
        ui.onNodeWithText(weightHint).assertDoesNotExist()
    }
}
