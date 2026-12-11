package app.calorietraining

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import java.time.LocalDate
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
class ProfileSectionsTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createComposeRule()
    private val today = LocalDate.of(2026, 12, 11)
    private val clock = WorkoutTestClock().apply { set("2026-12-11T19:11:00") }
    private lateinit var backDispatcher: OnBackPressedDispatcher

    @Test fun weightTileOpensItsOwnScreen() {
        seed()
        show()
        openProfile()
        ui.onNodeWithText("Вес и замеры").assertIsDisplayed().performClick()
        ui.awaitUntil(10_000) { ui.onNodeWithTag("profile-weight-trend").isDisplayed() }
        ui.onNodeWithText("Динамика веса").assertIsDisplayed()
        ui.onNodeWithText("7 дней").assertIsDisplayed()
        ui.onNodeWithTag("diary-navigation").assertDoesNotExist()
    }

    @Test fun overviewOpensEverySectionAndPersonalDataHaveNoPeriod() {
        seed()
        show()
        openProfile()
        for ((key, title, inside) in listOf(
            Triple("WEIGHT", "Вес и замеры", "Динамика веса"),
            Triple("DEFICIT", "Дефицит", "Дефицит по дням"),
            Triple("NUTRITION", "Питание", "Калории по дням"),
            Triple("WORKOUTS", "Тренировки", "Сравнение периодов"),
            Triple("PERSONAL", "Мои данные", "Пересчитать цель"),
        )) {
            ui.onNodeWithTag("profile-tile-$key").assertTextContains(title)
            ui.openProfileSection(key)
            ui.onNodeWithTag("diary-navigation").assertDoesNotExist()
            ui.onNodeWithTag("profile-detail-list").performScrollToNode(hasText(inside))
            ui.onNodeWithText(inside).assertIsDisplayed()
            if (key == "PERSONAL") ui.onNodeWithTag("profile-period-controls").assertDoesNotExist()
            else ui.onNodeWithTag("profile-period-controls").assertIsDisplayed()
            ui.headerBack()
            ui.onNodeWithTag("profile-overview").assertIsDisplayed()
        }
    }

    @Test fun periodControlsRemainAtSamePositionAfterScrolling() {
        seed()
        val screen = show()
        openProfile()
        ui.openProfileSection("WEIGHT")
        val controls = ui.onNodeWithTag("profile-period-controls")
        val initial = controls.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        ui.onNodeWithTag("profile-weight-trend").assertIsDisplayed()
        val weightChart = hasContentDescription("График. Вес,", substring = true)
        ui.onNode(weightChart and hasContentDescription("точек 10", substring = true)).assertExists()
        val details = ui.onNodeWithTag("profile-detail-list")
        details.performScrollToNode(hasText("История всех замеров"))
        ui.onNodeWithText("История всех замеров").assertIsDisplayed()
        assertEquals(initial, controls.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        ui.onNodeWithText("30 дней").assertIsSelected()
        ui.onNodeWithText("7 дней").assertIsDisplayed().performClick()
        waitForSelection("7 дней")
        ui.onNodeWithText("07.12–13.12.2026").assertIsDisplayed()
        screen.captureScreen("profile-sections-weight-pinned-light.png").recycle()
        details.performScrollToIndex(0)
        ui.onNode(weightChart and hasContentDescription("точек 5", substring = true)).assertExists()
    }

    @Test fun samePeriodSurvivesNavigationAndBothBackActions() {
        seed()
        show()
        openProfile()
        ui.openProfileSection("WEIGHT")
        ui.onNodeWithText("Год").performClick()
        waitForSelection("Год")
        ui.headerBack()
        ui.openProfileSection("DEFICIT")
        ui.onNodeWithText("Год").assertIsDisplayed().assertIsSelected()
        ui.runOnIdle { backDispatcher.onBackPressed() }
        ui.onNodeWithTag("profile-overview").assertIsDisplayed()
        ui.openProfileSection("WORKOUTS")
        ui.onNodeWithText("Год").assertIsSelected()
    }

    @Test fun deletedWeightDoesNotReappearInPersonalData() {
        FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            store.saveOnboarding(UserProfile(Sex.MALE, 1995, 176, ActivityLevel.LIGHT, GoalKind.LOSE),
                Measurement(today, "82,4"), DailyGoals(2060))
        }
        show()
        openProfile()
        ui.openProfileSection("WEIGHT")
        ui.awaitUntil(10_000) { ui.onNodeWithText("Записать вес").isDisplayed() }
        ui.onNodeWithText("Записать вес").performClick()
        ui.onNodeWithText("Удалить замер").performScrollTo().performClick()
        ui.onNodeWithText("Удалить", substring = false).performClick()
        ui.awaitUntil(10_000) { ui.onNodeWithText("Нет замеров веса за выбранный период").isDisplayed() }
        ui.headerBack()
        ui.openProfileSection("PERSONAL")
        ui.onNodeWithText("ИМТ", substring = true).assertDoesNotExist()
        ui.onNodeWithText("82,4 кг").assertDoesNotExist()
    }

    @Test fun largeFontKeepsTilesAndPeriodControlsReachable() {
        seed()
        val screen = show(ThemeMode.DARK, fontScale = 2f)
        openProfile()
        ui.awaitUntil(10_000) { ui.onNodeWithTag("profile-weight-preview", useUnmergedTree = true).isDisplayed() }
        val weight = ui.onNodeWithTag("profile-tile-WEIGHT").assertIsDisplayed()
        val deficit = ui.onNodeWithTag("profile-tile-DEFICIT")
        val weightBounds = weight.fetchSemanticsNode().boundsInRoot
        assertEquals(weightBounds.left, deficit.fetchSemanticsNode().boundsInRoot.left, 1f)
        screen.captureScreen("profile-sections-overview-large-dark.png").recycle()
        ui.openProfileSection("WEIGHT")
        ui.onNodeWithTag("profile-period-controls").assertIsDisplayed()
        ui.onNodeWithText("Год").assertIsDisplayed().performClick()
        waitForSelection("Год")
        screen.captureScreen("profile-sections-weight-large-dark.png").recycle()
    }

    @Test fun normalOverviewKeepsFourTilesAndUsesSavedWeight() {
        seed()
        val screen = show()
        openProfile()
        val weight = ui.onNodeWithTag("profile-tile-WEIGHT").assertIsDisplayed()
        val deficit = ui.onNodeWithTag("profile-tile-DEFICIT").assertIsDisplayed()
        ui.onNodeWithTag("profile-tile-NUTRITION").assertIsDisplayed()
        ui.onNodeWithTag("profile-tile-WORKOUTS").assertIsDisplayed()
        assertEquals(weight.fetchSemanticsNode().boundsInRoot.top, deficit.fetchSemanticsNode().boundsInRoot.top, 1f)
        val currentWeight = hasAnyAncestor(hasTestTag("profile-tile-WEIGHT")) and hasText("82,4 кг", substring = true)
        ui.awaitUntil(10_000) { ui.onAllNodes(currentWeight, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(currentWeight, useUnmergedTree = true).assertIsDisplayed()
        screen.captureScreen("profile-sections-overview-light.png").recycle()
        ui.openProfileSection("WEIGHT")
        ui.onNodeWithTag("profile-weight-trend").assertIsDisplayed()
        screen.captureScreen("profile-sections-weight-light.png").recycle()
    }

    private fun seed() {
        FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            store.saveOnboarding(
                UserProfile(Sex.MALE, 1995, 176, ActivityLevel.LIGHT, GoalKind.LOSE),
                Measurement(today.minusDays(25), "83"), DailyGoals(2060, MacroGoals(protein = 120)),
            )
            val weights = listOf("82,5", "82,6", "82,6", "82,5", "82,7", "82,8", "82,7", "82,9")
            for ((index, weight) in weights.withIndex()) {
                val offset = index + 1L
                store.saveMeasurement(Measurement(today.minusDays(offset), weight, "20"))
                store.save(today.minusDays(offset), FoodDraft(name = "Обед", energy = "1900", macros = Macros(protein = "120")))
            }
            store.saveMeasurement(Measurement(today, "82,4", "20"))
            store.saveSet(store.newWorkout(today.minusDays(1)), SetDraft(exercise = "Присед", weight = "60", reps = "8"))
        }
    }

    private fun show(mode: ThemeMode = ThemeMode.LIGHT, fontScale: Float = 1f) = ui.setScreenshotContent(mode) {
        backDispatcher = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            DiaryApp(mode, clock, {})
        }
    }

    private fun openProfile() {
        ui.onNode(hasText("Профиль") and isSelectable()).performClick()
        ui.awaitUntil(10_000) { ui.onNodeWithTag("profile-overview").isDisplayed() }
    }

    private fun waitForSelection(period: String) {
        ui.awaitUntil(10_000) { ui.onAllNodes(hasText(period) and isSelected()).fetchSemanticsNodes().isNotEmpty() }
    }
}

internal fun ComposeTestRule.openProfileSection(section: String) {
    val tag = "profile-tile-$section"
    awaitUntil(10_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    val tile = onNodeWithTag(tag)
    if (!tile.isDisplayed()) tile.performScrollTo()
    tile.assertIsDisplayed().assertHasClickAction().performClick()
    val detail = onNodeWithTag("profile-detail-list")
    awaitUntil(10_000) { detail.isDisplayed() && detail.fetchSemanticsNode().children.isNotEmpty() }
}
