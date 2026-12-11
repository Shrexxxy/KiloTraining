package app.calorietraining

import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.StringWriter
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class OnboardingFlowTest {
    @get:Rule val ui = createComposeRule()
    private val context get() = RuntimeEnvironment.getApplication()
    private val today get() = LocalDate.now()
    private val birthYear get() = (today.year - 30).toString()
    private val goals = DailyGoals(2760, MacroGoals(128, 64, 418))
    private val instance = mutableIntStateOf(0)
    private lateinit var screen: ScreenCapture

    @Test fun firstStepButtonsHaveVerticalSpacing() = checkFirstStep(ThemeMode.DARK)
    @Test fun firstStepButtonsHaveVerticalSpacingLight() = checkFirstStep(ThemeMode.LIGHT)

    private fun checkFirstStep(mode: ThemeMode) {
        launch(mode)
        val next = ui.onNodeWithText("Далее").getUnclippedBoundsInRoot()
        val back = ui.onNodeWithText("Назад").getUnclippedBoundsInRoot()
        assertTrue(back.top - next.bottom >= androidx.compose.ui.unit.Dp(12f))
        screen.captureScreen("onboarding-spacing-${mode.name.lowercase()}.png").recycle()
    }

    @Test fun savesCalculatedGoalAndTodaysMeasurement() {
        launch()
        screen.captureScreen("onboarding-goal-dark.png")
        completeQuestionnaire()
        ui.onNode(hasText("2 760 ккал") or hasText("2\u00a0760 ккал") or hasText("2\u202f760 ккал")).assertIsDisplayed()
        screen.captureScreen("onboarding-result-dark.png")
        click("Сохранить цель")
        ui.awaitUntil(10_000) { ui.onAllNodes(hasText("Главная") and isSelectable()).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasText("Главная") and isSelectable()).assertIsSelected()
        FoodStore(context).use { store ->
            assertEquals(goals, store.goalsFor(today))
            store.readableDatabase.rawQuery("SELECT weight, fat FROM measurement WHERE day=?",
                arrayOf(today.toString())).use {
                assertTrue(it.moveToFirst())
                assertEquals(80.0, it.getString(0).toDouble(), 0.0)
                assertEquals("", it.getString(1))
            }
        }
    }

    @Test fun remembersSkipAfterDiaryIsRecreated() {
        launch()
        ui.onNodeWithText("Ваша цель").assertIsDisplayed()
        click("Пропустить")
        ui.onNodeWithText("Ваша цель").assertDoesNotExist()
        ui.runOnIdle { instance.intValue++ }
        ui.onNodeWithText("Ваша цель").assertDoesNotExist()
        ui.onNode(hasText("Главная") and isSelectable()).assertIsSelected()
    }

    @Test fun existingGoalSuppressesOnboardingWithoutProfile() {
        FoodStore(context).use { it.setGoals(today, goals) }
        launch()
        ui.onNodeWithText("Ваша цель").assertDoesNotExist()
        ui.onNode(hasText("Главная") and isSelectable()).assertIsSelected()
    }

    @Test fun restoredGoalSuppressesOnboarding() {
        val backup = StringWriter()
        FoodStore(context, "backup-source").use {
            it.setGoals(today.plusDays(1), goals)
            it.exportDiary(backup)
        }
        FoodStore(context, "backup-staged").use { staged ->
            staged.readBackup(backup.toString().reader())
            FoodStore(context).use { it.replaceFrom(staged) }
        }
        launch()
        ui.onNodeWithText("Ваша цель").assertDoesNotExist()
        ui.onNode(hasText("Главная") and isSelectable()).assertIsSelected()
    }

    @Test fun manualGoalCanBeCancelledAndSavedWithProfile() {
        launch()
        completeQuestionnaire()
        click("Изменить вручную")
        field("Ккал в день").assertTextContains("2760")
        click("Отмена")
        ui.onNodeWithText("Сохранить цель").assertIsDisplayed()
        click("Изменить вручную")
        field("Ккал в день").performTextReplacement("2500")
        click("Сохранить")
        ui.awaitUntil(10_000) { ui.onAllNodes(hasText("Главная") and isSelectable()).fetchSemanticsNodes().isNotEmpty() }
        FoodStore(context).use {
            assertEquals(DailyGoals(2500, MacroGoals(128, 64, 418)), it.goalsFor(today))
            val data = it.onboardingData(today)
            assertEquals(GoalKind.MAINTAIN, data.profile?.kind)
            assertEquals(Measurement(today, "80"), data.measurement)
        }
    }

    @Test fun opensPrefilledQuestionnaireFromProfile() {
        FoodStore(context).use { store ->
            store.setGoals(today, goals)
            store.saveMeasurement(Measurement(today, "80", "15"))
            store.writableDatabase.execSQL(
                "INSERT INTO user_profile (id,sex,birth_year,height_cm,activity,goal_kind,updated_at) VALUES (1,'MALE',?,180,'MODERATE','MAINTAIN','2026-11-23T10:15:00Z')",
                arrayOf(birthYear)
            )
        }
        launch()
        ui.onNodeWithText("Ваша цель").assertDoesNotExist()
        click("Профиль")
        ui.onNodeWithTag("profile-tile-PERSONAL").performScrollTo().performClick()
        ui.onNodeWithText("Мои данные").assertIsDisplayed()
        screen.captureScreen("profile-mydata-dark.png")
        click("Пересчитать цель")
        ui.onNodeWithText("Ваша цель").assertIsDisplayed()
        click("Далее")
        field("Год рождения").assertTextContains(birthYear)
        field("Рост, см").assertTextContains("180")
        click("Далее")
        field("Вес, кг").assertTextContains("80")
        field("% жира").assertTextContains("15")
        click("Далее")
        ui.onNodeWithText("Далее").assertIsEnabled()
    }

    @Test fun invalidHeightBlocksProgressAndExplainsRange() {
        launch()
        enterHeight("90")
        ui.onNodeWithText("Далее").assertIsNotEnabled()
        ui.onNodeWithText("120–230", substring = true).assertIsDisplayed()
    }

    @Test fun heightOf300ShowsErrorAndBothStepsUseTaggedFields() {
        launch()
        enterHeight("300")
        ui.onNodeWithText("120–230", substring = true).assertIsDisplayed()
        ui.onNodeWithText("Далее").assertIsNotEnabled()
        val missingTag = hasSetTextAction() and !hasTestTag("diary-field")
        val untaggedHeightFields = ui.onAllNodes(missingTag, useUnmergedTree = true).fetchSemanticsNodes().size
        field("Рост, см").performTextReplacement("180")
        click("Далее")
        field("Вес, кг").assertExists()
        ui.onAllNodes(missingTag, useUnmergedTree = true).assertCountEquals(0)
        assertEquals(0, untaggedHeightFields)
    }

    @Test fun rendersResultInLightTheme() {
        launch(ThemeMode.LIGHT)
        completeQuestionnaire()
        ui.onNodeWithText("Сохранить цель").assertIsDisplayed()
        screen.captureScreen("onboarding-result-light.png")
    }

    @Test fun rendersGoalStepInLightTheme() {
        launch(ThemeMode.LIGHT)
        ui.onNodeWithText("Ваша цель").assertIsDisplayed()
        screen.captureScreen("onboarding-goal-light.png")
    }

    @Test fun savesOptionalTargetInLightTheme() = checkOptionalTarget(ThemeMode.LIGHT)

    @Test fun savesOptionalTargetInDarkTheme() = checkOptionalTarget(ThemeMode.DARK)

    @Test fun conflictingTargetBlocksOnboarding() {
        enterConflictingTarget()

        ui.onNodeWithText("Далее").assertIsNotEnabled()
        ui.onNodeWithText(directionError).performScrollTo().assertIsDisplayed()
        screen.captureScreen("weight-goal-direction-onboarding.png").recycle()
    }

    @Test fun switchesGoalWithoutChangingTarget() {
        enterConflictingTarget()

        ui.onNodeWithText("Сменить цель на «Набрать массу»").performScrollTo().performClick()
        ui.onNodeWithText(directionError).assertDoesNotExist()
        ui.onNodeWithText("Далее").assertIsEnabled()
        field("Целевой вес, кг").assertTextContains("90")
        click("Назад")
        click("Назад")
        ui.onNode(hasText("Набрать массу") and isSelectable()).assertIsSelected()
    }

    private val directionError = "Для цели «Похудеть» целевой вес должен быть меньше текущего (82 кг)"

    private fun enterConflictingTarget() {
        launch()
        enterHeight("180", goal = "Похудеть")
        click("Далее")
        field("Вес, кг").performTextReplacement("82")
        field("Целевой вес, кг").performTextReplacement("90")
    }

    private fun checkOptionalTarget(mode: ThemeMode) {
        launch(mode)
        enterHeight("180")
        click("Далее")
        field("Вес, кг").performTextReplacement("82")
        val target = field("Целевой вес, кг")
        ui.awaitUntil(10_000) { target.isDisplayed() }
        for (invalid in listOf("0", "NaN", "301")) {
            target.performTextReplacement(invalid)
            ui.onNodeWithText("Далее").assertIsNotEnabled()
        }
        target.performTextReplacement("81,5")
        screen.captureScreen("weight-goal-onboarding-${mode.name.lowercase()}.png").recycle()
        click("Далее")
        click("3–5 тренировок")
        click("Далее")
        click("Сохранить цель")
        ui.awaitUntil(10_000) { ui.onAllNodes(hasText("Главная") and isSelectable()).fetchSemanticsNodes().isNotEmpty() }
        FoodStore(context).use { store ->
            assertEquals("81.5", store.row("SELECT target_weight FROM user_profile").single())
        }
    }

    private fun launch(mode: ThemeMode = ThemeMode.DARK) {
        screen = ui.setScreenshotContent(mode) {
            key(instance.intValue) { DiaryApp(mode, {}) }
        }
    }

    private fun completeQuestionnaire() {
        enterHeight("180")
        click("Далее")
        field("Вес, кг").performTextInput("80")
        click("Далее")
        click("3–5 тренировок")
        click("Далее")
    }

    private fun enterHeight(height: String, goal: String = "Поддерживать вес") {
        ui.onNodeWithText("Ваша цель").assertIsDisplayed()
        click(goal)
        click("Далее")
        click("Мужской")
        field("Год рождения").performTextInput(birthYear)
        field("Рост, см").performTextInput(height)
    }

    private fun click(text: String) = ui.onNodeWithText(text).performClick()

    private fun field(label: String) = ui.onNode(hasSetTextAction() and hasText(label))
}
