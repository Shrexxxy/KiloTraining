package app.calorietraining

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.LocalDate
import org.junit.Assert.*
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
class WeightGoalFlowTest {
    @get:Rule val ui = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val today get() = LocalDate.now()
    private val goals = DailyGoals(2500, MacroGoals(139, 66, 0))

    @Test fun dailyGoalKeepsInputWhileLoading() {
        val state = mutableStateOf(FoodUiState(day = today, loaded = true, goals = goals))
        ui.setScreenshotContent { FoodContent(state.value, {}) }
        openDialog()
        val kcal = ui.onNode(hasSetTextAction() and hasText("Ккал в день"))
        val save = ui.onNodeWithText("Сохранить")
        val disable = ui.onNodeWithText("Отключить цель")
        kcal.performTextReplacement("1800")
        save.assertIsEnabled()

        ui.runOnIdle { state.value = state.value.copy(busy = true) }
        ui.onNodeWithText("Дневная цель").assertIsDisplayed()
        kcal.assertTextContains("1800")
        save.assertIsNotEnabled()
        disable.assertIsNotEnabled()
        ui.onNodeWithText("Отмена").assertIsEnabled()

        ui.runOnIdle { state.value = state.value.copy(busy = false) }
        ui.onNodeWithText("Дневная цель").assertIsDisplayed()
        kcal.assertTextContains("1800")
        save.assertIsEnabled()
        disable.assertIsEnabled()
    }

    @Test fun targetIsGlobalAndCanBeClearedIndependently() {
        seed("78")
        val screen = launch(ThemeMode.LIGHT)
        await("Цель примерно к", substring = true).performScrollTo().assertIsDisplayed()
        for (caption in listOf("Старт", "Текущий", "Цель", "90 кг", "82 кг", "78 кг", "−8 кг")) {
            ui.onNodeWithText(caption).assertExists()
        }
        for (age in listOf(70L, 35L, 1L)) ui.onNodeWithText(today.minusDays(age).caption()).assertDoesNotExist()
        screen.captureScreen("weight-goal-home-light.png").recycle()

        tab("Питание")
        await("Изменить цель")
        ui.onNodeWithContentDescription("Предыдущий день").performClick()
        ui.awaitUntil(10_000) {
            ui.onNodeWithContentDescription("Выбрать дату, ${today.minusDays(1).caption()}").isDisplayed()
        }
        openDialog()
        target().assertTextContains("78")
        target().performTextReplacement("301")
        ui.onNodeWithText("Сохранить").assertIsNotEnabled()
        target().performTextReplacement("79,5")
        screen.captureScreen("weight-goal-daily-light.png", includeDialog = true).recycle()
        ui.onNodeWithText("Сохранить").performClick()
        awaitDatabase { it.targetWeight() == "79.5" }

        openDialog()
        target().assertTextContains("79,5")
        target().performTextReplacement("80")
        ui.onNodeWithText("Отмена").performClick()
        openDialog()
        target().assertTextContains("79,5")
        ui.onNodeWithText("Отключить цель").performScrollTo().performClick()
        awaitDatabase { it.goalsFor(today.minusDays(1)) == DailyGoals() }
        FoodStore(app).use {
            assertEquals("79.5", it.targetWeight())
            assertEquals(goals, it.goalsFor(today))
        }

        openDialog(hasGoal = false)
        target().assertTextContains("79,5")
        ui.onNodeWithText("Очистить целевой вес").performScrollTo().performClick()
        ui.onNodeWithText("Сохранить").performClick()
        awaitDatabase { it.targetWeight() == null }
        openDialog(hasGoal = false)
        target().assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.EditableText, androidx.compose.ui.text.AnnotatedString("")))
        ui.onNodeWithText("Отмена").performClick()
        tab("Главная")
        await("82 кг").performScrollTo()
        ui.awaitUntil(10_000) { !ui.onNodeWithText("Цель примерно к", substring = true).isDisplayed() }
        screen.captureScreen("weight-goal-home-no-target-light.png").recycle()
    }

    @Test fun showsTargetAndGoalEditorInDarkTheme() {
        seed("78")
        val screen = launch(ThemeMode.DARK)
        await("Цель примерно к", substring = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("78 кг").assertIsDisplayed()
        screen.captureScreen("weight-goal-home-dark.png").recycle()

        tab("Питание")
        openDialog()
        target().assertTextContains("78")
        screen.captureScreen("weight-goal-daily-dark.png", includeDialog = true).recycle()
    }

    @Test fun dailyGoalsWithoutQuestionnaireDoNotCreateProfile() {
        OnboardingSettings(app).skipped = true
        FoodStore(app).use { it.setGoals(today, goals) }
        launch(ThemeMode.LIGHT)
        tab("Питание")
        openDialog()
        target().assertDoesNotExist()
        ui.onNode(hasSetTextAction() and hasText("Ккал в день")).performTextReplacement("2100")
        ui.onNodeWithText("Сохранить").performClick()
        awaitDatabase { it.goalsFor(today).kcal == 2100 }
        FoodStore(app).use { assertNull(it.onboardingData(today).profile) }
    }

    @Test fun applyRecommendationChangesTodaysGoalInFoodTab() {
        seed("78", anchorWeight = "82")
        FoodStore(app).use { store ->
            repeat(25) { offset ->
                store.save(today.minusDays(offset + 1L), FoodDraft(name = "Обед", energy = "2300"))
            }
        }
        launch(ThemeMode.LIGHT)
        await("−100 ккал в день").performScrollTo().assertIsDisplayed()
        FoodStore(app).use { assertEquals(goals, it.goalsFor(today)) }
        await("Применить").performScrollTo().performClick()
        awaitDatabase { it.goalsFor(today) == goals.copy(kcal = 2400) }
        ui.awaitUntil(10_000) { !ui.onNodeWithText("Применить").isDisplayed() }
        tab("Питание")
        openDialog()
        ui.onNode(hasSetTextAction() and hasText("Ккал в день")).assertTextContains("2400")
    }

    @Test fun dailyGoalChecksLatestMeasuredWeightAndCanSwitchDirection() {
        seed("78")
        FoodStore(app).use { it.saveWeight(today, "91") }
        val screen = launch(ThemeMode.LIGHT)
        tab("Питание")
        await("Изменить цель")
        FoodStore(app).use { it.saveWeight(today, "82") }
        openDialog()
        target().performTextReplacement("90")

        ui.onNodeWithText("Сохранить").assertIsNotEnabled()
        ui.onNodeWithText(directionError).performScrollTo().assertIsDisplayed()
        screen.captureScreen("weight-goal-direction-dialog.png", includeDialog = true).recycle()
        ui.onNodeWithText("Сменить цель на «Набрать массу»").performScrollTo().performClick()
        ui.onNodeWithText(directionError).assertDoesNotExist()
        target().assertTextContains("90")
        ui.onNodeWithText("Сохранить").assertIsEnabled().performClick()
        awaitDatabase { it.userProfile()?.let { profile -> profile.kind == GoalKind.GAIN && profile.targetWeight == "90" } == true }
        FoodStore(app).use { assertEquals(goals, it.goalsFor(today)) }
        tab("Главная")
        await("Цель примерно к", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun dailyGoalAllowsTargetWithoutMeasurements() {
        seed("78")
        FoodStore(app).use { it.writableDatabase.delete("measurement", null, null) }
        launch(ThemeMode.LIGHT)
        tab("Питание")
        openDialog()
        target().performTextReplacement("90")

        ui.onNodeWithText(directionError).assertDoesNotExist()
        ui.onNodeWithText("Сохранить").assertIsEnabled().performClick()
        awaitDatabase { it.targetWeight() == "90" }
    }

    @Test fun legacyConflictShowsWarningWithoutChangingProfile() {
        val profile = UserProfile(Sex.MALE, 1996, 180, ActivityLevel.MODERATE, GoalKind.LOSE, targetWeight = "90")
        FoodStore(app).use { it.saveOnboarding(profile, Measurement(today, "82"), goals) }
        val screen = launch(ThemeMode.LIGHT)
        ui.awaitUntil(10_000) { ui.onAllNodesWithTag("weight-current").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("weight-current").performScrollTo()
        ui.onNodeWithText("Цель примерно к", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Цель не совпадает с направлением").assertIsDisplayed()
        screen.captureScreen("weight-goal-direction-home.png").recycle()

        tab("Питание")
        openDialog()
        ui.onNodeWithText(directionError).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Сохранить").assertIsNotEnabled()
        ui.onNodeWithText("Отмена").performClick()
        FoodStore(app).use {
            assertEquals(profile, it.userProfile())
            assertEquals(Measurement(today, "82"), it.measurementOn(today))
            assertEquals(goals, it.goalsFor(today))
        }
    }

    private val directionError = "Для цели «Похудеть» целевой вес должен быть меньше текущего (82 кг)"

    private fun seed(target: String, anchorWeight: String = "87") {
        FoodStore(app).use { store ->
            store.saveOnboarding(UserProfile(Sex.MALE, 1996, 180, ActivityLevel.MODERATE, GoalKind.LOSE,
                targetWeight = target), Measurement(today.minusDays(70), "90"), goals)
            store.saveWeight(today.minusDays(35), anchorWeight)
            store.saveWeight(today.minusDays(1), "82")
            store.saveWeight(today.plusDays(2), "76")
            store.setGoals(today, goals)
        }
    }

    private fun openDialog(hasGoal: Boolean = true) {
        await(if (hasGoal) "Изменить цель" else "Задать дневную цель").performClick()
        await("Дневная цель").assertIsDisplayed()
    }

    private fun target() = ui.onNode(hasSetTextAction() and hasText("Целевой вес, кг"))

    private fun FoodStore.targetWeight() = row("SELECT target_weight FROM user_profile").single()

    private fun launch(mode: ThemeMode) = ui.setScreenshotContent(mode) { DiaryApp(mode, {}) }

    private fun tab(title: String) = ui.onNode(hasText(title) and isSelectable()).performClick()

    private fun await(text: String, substring: Boolean = false): SemanticsNodeInteraction {
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty() }
        return ui.onNodeWithText(text, substring)
    }

    private fun awaitDatabase(condition: (FoodStore) -> Boolean) =
        ui.awaitUntil(10_000) { FoodStore(app).use(condition) }
}
