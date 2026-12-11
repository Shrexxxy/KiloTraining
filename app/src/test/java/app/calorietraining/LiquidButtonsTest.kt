package app.calorietraining

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class LiquidButtonsTest {
    @get:Rule val ui = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication()
    private val today = LocalDate.now()
    private val start = LocalDateTime.parse("2026-11-23T19:05")
    private val bench = SetDraft(1, "bench", "Жим штанги лёжа", "60", "8", doneAt = start.plusMinutes(39))
    private val live = Workout(1, listOf(bench, bench.copy(id = 2, weight = "62,5", reps = "6", planned = true, doneAt = null)),
        "Грудь и трицепс", null, day = start.toLocalDate(), startedAt = start, live = true)
    private val past = Workout(2, listOf(bench), "Верх тела", 46, day = start.toLocalDate().minusDays(2),
        startedAt = start.minusDays(2), live = false)
    private val clock = WorkoutTestClock().apply { set("2026-11-23T19:47") }
    private val food = FoodDraft(name = "Сырок", energy = "100", weighted = true, grams = "100")

    private fun glass(text: String) = hasText(text) and hasClickAction()
    private fun style(value: GlassButtonStyle) =
        SemanticsMatcher("стиль $value") { GlassButtonStyleKey in it.config && it.config[GlassButtonStyleKey] == value }

    private fun show(mode: ThemeMode = ThemeMode.DARK, content: @Composable () -> Unit) =
        ui.setContent { DiaryTheme(mode) { content() } }

    private fun showFood(state: FoodUiState, event: (FoodEvent) -> Unit = {}) =
        show { DiaryBackground(food = true) { FoodContent(state, event) } }

    private fun showTraining(state: WorkoutState, event: (WorkoutEvent) -> Unit = {}) =
        show { DiaryBackground(training = true) { TrainingPalette { WorkoutContent(state, event) } } }

    private fun liquid(text: String) = ui.onNode(glass(text)).assert(style(GlassButtonStyle.Liquid))
    private fun smoky(text: String) = ui.onNode(glass(text)).assert(style(GlassButtonStyle.Smoky))
    private fun onlyLiquid() = ui.onAllNodes(style(GlassButtonStyle.Liquid)).assertCountEquals(1)

    private fun awaitText(text: String) =
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun showHome(workouts: WorkoutState) {
        show { DiaryBackground(home = true) { HomeScreen(app, workouts, {}, { _, _ -> }, {}) } }
        awaitText("Добавить приём пищи")
    }


    @Test fun liveWorkoutUsesPinnedCompleteAndEndOfListActions() {
        showTraining(WorkoutState(list = listOf(live), opened = live.id, clock = clock))
        ui.onNodeWithTag("set-complete").assertIsDisplayed().assertTextEquals("Засчитать")
        ui.onNodeWithTag("set-edit-planned").assertIsDisplayed().assertHasClickAction()
        val list = ui.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("+ Добавить упражнение"))
        ui.onNodeWithText("+ Добавить упражнение").assertIsDisplayed().assertHasClickAction()
        list.performScrollToNode(hasText("Завершить тренировку"))
        ui.onNodeWithText("Завершить тренировку").assertIsDisplayed().assertHasClickAction()
        ui.onNodeWithTag("set-complete").assertIsDisplayed()
    }

    @Test fun workoutFeedActionsHaveNoGlassStyles() {
        showTraining(WorkoutState(list = listOf(past), clock = clock))
        listOf("Начать тренировку", "Мои шаблоны", "Добавить прошедшую тренировку").forEach {
            ui.onNode(glass(it)).assertIsDisplayed().assertIsEnabled()
        }
        ui.onAllNodes(style(GlassButtonStyle.Liquid) or style(GlassButtonStyle.Smoky)).assertCountEquals(0)
    }

    @Test fun homeWithLiveWorkoutHasLiquidContinue() {
        showHome(WorkoutState(list = listOf(live), clock = clock))
        liquid("Продолжить")
        smoky("Добавить приём пищи")
        smoky("Записать вес")
        onlyLiquid()
    }

    @Test fun foodEditorHasLiquidSave() {
        showFood(FoodUiState(draft = FoodDraft(weighted = true), loaded = true))
        liquid("Сохранить")
        onlyLiquid()
    }

    @Test fun repeatFormHasLiquidSave() {
        showFood(FoodUiState(draft = food, portionDay = today, loaded = true))
        liquid("Сохранить")
        onlyLiquid()
    }

    @Test fun recipeHasLiquidSaveAndSmokyAddIngredient() {
        showFood(FoodUiState(recipes = emptyList(), recipe = Recipe(name = "Суп"), loaded = true))
        liquid("Сохранить рецепт")
        smoky("Добавить ингредиент")
        onlyLiquid()
    }

    @Test fun myProductHasLiquidSaveAndPlainRedDelete() {
        show {
            DiaryBackground(food = true) {
                MyProductsScreen(listOf(MyProduct(id = 1, name = "Сырок", weighted = true, energy = "410")), {}, {}, {})
            }
        }
        ui.onNodeWithText("Сырок").performClick()
        liquid("Сохранить")
        ui.onNode(glass("Удалить")).assertExists().assert(!SemanticsMatcher.keyIsDefined(GlassButtonStyleKey))
        onlyLiquid()
    }

    @Test fun bodyMeasurementHasLiquidSave() {
        openMeasurement()
        liquid("Сохранить замер")
        onlyLiquid()
    }

    @Test fun onboardingHasLiquidNextAndSmokyBack() {
        showOnboarding()
        liquid("Далее")
        smoky("Назад")
        onlyLiquid()
    }

    @Test fun scannedProductHasLiquidSave() {
        showFood(FoodUiState(draft = FoodDraft(weighted = true, barcode = "4607112814141"), scanOutcome = ScanOutcome.MISSING))
        liquid("Сохранить")
        onlyLiquid()
    }



    @Test fun homeWithoutLiveWorkoutHasNoLiquid() {
        showHome(WorkoutState(list = listOf(past), clock = clock))
        ui.onAllNodes(style(GlassButtonStyle.Liquid)).assertCountEquals(0)
        smoky("Добавить приём пищи")
        smoky("Записать вес")
    }



    @Test fun completeAndAddExerciseSendSameEvents() {
        val events = mutableListOf<WorkoutEvent>()
        showTraining(WorkoutState(list = listOf(live), opened = live.id, clock = clock)) { events += it }
        ui.onNode(hasTestTag("set-complete")).performClick()
        assertTrue(events.any { it is WorkoutEvent.Complete && it.session == live.id })
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("+ Добавить упражнение"))
        ui.onNodeWithText("+ Добавить упражнение").performClick()
        assertTrue(events.any { it is WorkoutEvent.Edit })
    }

    @Test fun completeIsDisabledWithoutSetId() {
        val planned = live.copy(sets = listOf(bench, bench.copy(id = null, planned = true, doneAt = null)))
        showTraining(WorkoutState(list = listOf(planned), opened = live.id, clock = clock))
        ui.onNode(hasTestTag("set-complete")).assertIsNotEnabled()
        ui.onNode(hasTestTag("set-edit-planned")).assertIsNotEnabled()
    }

    @Test fun saveFoodIsDisabledWithoutCaloriesAndSendsSaveOtherwise() {
        showFood(FoodUiState(draft = FoodDraft(weighted = true), loaded = true))
        ui.onNode(glass("Сохранить")).assertIsNotEnabled()
    }

    @Test fun saveFoodSendsSave() {
        val events = mutableListOf<FoodEvent>()
        showFood(FoodUiState(draft = food, loaded = true)) { events += it }
        ui.onNode(glass("Сохранить")).assertIsEnabled().performClick()
        assertTrue(events.any { it is FoodEvent.Save })
    }

    @Test fun repeatSaveSendsSave() {
        val events = mutableListOf<FoodEvent>()
        showFood(FoodUiState(draft = food, portionDay = today, loaded = true)) { events += it }
        ui.onNode(glass("Сохранить")).assertIsEnabled().performClick()
        assertTrue(events.any { it is FoodEvent.Save })
    }

    @Test fun recipeSaveIsDisabledUntilRecipeIsComplete() {
        val events = mutableListOf<FoodEvent>()
        showFood(FoodUiState(recipes = emptyList(), recipe = Recipe(name = "Суп"), loaded = true)) { events += it }
        ui.onNode(glass("Сохранить рецепт")).assertIsNotEnabled()
        ui.onNode(glass("Добавить ингредиент")).assertIsEnabled().performClick()
        assertTrue(events.any { it is FoodEvent.Ingredient && it.index == null })
    }

    @Test fun onboardingNextIsDisabledUntilAnswered() {
        showOnboarding()
        ui.onNode(glass("Далее")).assertIsNotEnabled()
        ui.onNode(glass("Назад")).assertIsEnabled()
    }

    @Test fun onboardingBackCallsBack() {
        var back = 0
        showOnboarding(onBack = { back++ })
        ui.onNode(glass("Назад")).performClick()
        assertEquals(1, back)
    }

    @Test fun measurementSaveIsEnabledWithFat() {
        openMeasurement()
        ui.onNode(glass("Сохранить замер")).assertIsNotEnabled()
        ui.onNode(hasSetTextAction()).performTextInput("19")
        ui.onNode(glass("Сохранить замер")).assertIsEnabled()
    }

    @Test fun scannedProductSaveNeedsNameAndEnergy() {
        val draft = FoodDraft(weighted = true, barcode = "4607112814141")
        showFood(FoodUiState(draft = draft, scanOutcome = ScanOutcome.MISSING))
        ui.onNode(glass("Сохранить")).assertIsNotEnabled()
    }


    private fun showOnboarding(onBack: () -> Unit = {}) =
        show { OnboardingScreen(OnboardingData(null, null, false), today, { _, _, _ -> }, {}, onBack, {}) }

    private fun openMeasurement() {
        FoodStore(app).use { it.saveMeasurement(Measurement(today, "82")) }
        val model = ProfileViewModel(app)
        show { DiaryBackground(profile = true) { ProfileScreen(model, {}) } }
        ui.awaitUntil(10_000) { model.uiState.value.stats != null }
        ui.openProfileSection("WEIGHT")
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("Записать % жира"))
        ui.onNodeWithText("Записать % жира").performClick()
        awaitText("Жир, %")
    }
}
