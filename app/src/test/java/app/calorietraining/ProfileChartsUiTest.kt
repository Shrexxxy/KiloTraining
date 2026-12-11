package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.LocalDate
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
class ProfileChartsUiTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createComposeRule()

    @Test fun currentPeriodHasDateCaption() {
        openProfile("NUTRITION")
        ui.onNodeWithText("30 дней").assertIsDisplayed()
        val end = LocalDate.now()
        val format = java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")
        val start = end.minusDays(29)
        val startLabel = if (start.year == end.year) start.format(format).take(5) else start.format(format)
        ui.onNodeWithText("$startLabel–${end.format(format)}").assertIsDisplayed()
    }

    @Test fun yearsReplaceAllTime() {
        openProfile("NUTRITION")
        ui.onNodeWithText("Год").assertIsDisplayed()
        ui.onNodeWithText("Всё время").assertDoesNotExist()
    }

    @Test fun weekCaloriesExposeAverageAndStrictlyAboveGoalDays() {
        val monday = LocalDate.of(2026, 12, 7)
        FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            seedProfileCalories(store, monday)
        }
        openProfile("NUTRITION", WorkoutTestClock().apply { set("2026-12-13T19:11:00") })
        ui.onNodeWithText("7 дней").performClick()
        val chart = hasContentDescription("среднее 2067 ккал", substring = true, ignoreCase = true) and
            hasContentDescription("выше цели 1 день", substring = true, ignoreCase = true)
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("Калории по дням"))
        ui.awaitUntil(10_000) { ui.onAllNodes(chart).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(chart).assertExists()
        ui.onNodeWithText("В СРЕДНЕМ ЗА ДЕНЬ").assertDoesNotExist()
    }

    @Test fun personalDataExposeBmiAndRetainGoalAction() {
        val today = LocalDate.now()
        FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            store.saveOnboarding(
                UserProfile(Sex.MALE, today.year - 32, 182, ActivityLevel.LIGHT, GoalKind.MAINTAIN),
                Measurement(today.minusDays(1), "90"), DailyGoals(2200)
            )
            store.saveMeasurement(Measurement(today, "82"))
        }
        openProfile("PERSONAL")
        ui.onNode(
            hasContentDescription("ИМТ", substring = true) and hasContentDescription("24,8", substring = true)
        ).assertExists()
        ui.onNodeWithText("Пересчитать цель").assertExists()
        ui.onNodeWithText("Пол").assertDoesNotExist()
    }

    @Test fun emptyProfileOffersEntriesInsteadOfCharts() {
        openProfile()
        val invitations = mapOf(
            "NUTRITION" to listOf(
                "Добавь запись питания.", "Добавь БЖУ к записям питания.",
                "Добавь записи для сравнения периодов.", "Добавь время еды.",
            ),
            "WEIGHT" to listOf("Нет замеров веса за выбранный период"),
            "WORKOUTS" to listOf("Добавь тренировку.", "Добавь рабочий подход жима лёжа."),
        )
        for ((section, labels) in invitations) {
            ui.openProfileSection(section)
            for (invitation in labels) {
                val matcher = hasText(invitation, substring = true, ignoreCase = true)
                ui.onNodeWithTag("profile-detail-list").performScrollToNode(matcher)
                ui.onAllNodes(matcher).onFirst().assertExists()
                ui.onNodeWithContentDescription("График", substring = true).assertDoesNotExist()
            }
            ui.headerBack()
        }
    }

    private fun openProfile(section: String? = null, clock: java.time.Clock = java.time.Clock.systemDefaultZone()) {
        ui.setContent { DiaryTheme(ThemeMode.DARK) { DiaryApp(ThemeMode.DARK, clock, {}) } }
        ui.onNode(hasText("Профиль") and isSelectable()).performClick()
        ui.awaitUntil(10_000) { ui.onNodeWithTag("profile-overview").isDisplayed() }
        section?.let { ui.openProfileSection(it) }
    }
}

internal fun seedProfileCalories(store: FoodStore, monday: LocalDate) {
    store.setGoals(monday, DailyGoals(2200))
    store.setGoals(monday.plusDays(2), DailyGoals(2000))
    for ((offset, kcal) in listOf(0L to "1800", 2L to "2400", 4L to "2000")) {
        store.save(monday.plusDays(offset), FoodDraft(name = "Обед", energy = kcal))
    }
}
