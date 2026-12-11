package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class ProfileHistoryStyleTest {
    @get:Rule val ui = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val today = LocalDate.of(2026, 12, 7)
    private val exercise = "Жим штанги лёжа"
    private lateinit var screen: ScreenCapture

    @Test fun comparisonShowsSeparatePeriodsAndDifference() {
        profile(ThemeMode.DARK)
        ui.openProfileSection("WORKOUTS")
        ui.onNodeWithTag("profile-detail-list").performScrollToNode(hasText("Сравнение периодов"))
        ui.onNodeWithText("Было · 09.10–07.11.2026 / стало · 08.11–07.12.2026").assertExists()
        ui.onNodeWithContentDescription("Тренировки, было 1, стало 3, разница +2", substring = true).assertExists()
        ui.onAllNodesWithText("→", substring = true).assertCountEquals(0)
        screen.captureScreen("profile-dark.png")
    }

    @Test fun profileShowsWorkoutTilesAndTodayInNutrition() {
        profile(ThemeMode.LIGHT)
        screen.captureScreen("profile-light.png").recycle()
        ui.openProfileSection("WORKOUTS")
        val list = ui.onNodeWithTag("profile-detail-list")
        val workoutChart = hasContentDescription("Тренировки по неделям, занятий 3", substring = true)
        list.performScrollToNode(workoutChart)
        ui.onNode(workoutChart).assertIsDisplayed()
        for ((label, value) in listOf("ПОДХОДОВ" to "4",
            "ПОВТОРЕНИЙ" to "32", "ОБЪЁМ" to "1\u00a0920 кг")) {
            val metric = hasText(value) and hasAnySibling(hasText(label))
            list.performScrollToNode(metric)
            ui.onNodeWithText(label).assertIsDisplayed()
            ui.onNode(metric).assertIsDisplayed()
        }
        ui.headerBack()
        ui.openProfileSection("NUTRITION")
        list.performScrollToNode(hasText("Сегодня: 1\u00a0536 ккал"))
        ui.onNodeWithText("Сегодня: 1\u00a0536 ккал").assertIsDisplayed()
        ui.onNodeWithText("Питание сегодня").assertDoesNotExist()
    }



    private fun profile(mode: ThemeMode) {
        FoodStore(app).use { store ->
            listOf(0L, 1L, 3L, 31L).forEach { offset ->
                val session = store.newWorkout(today.minusDays(offset))
                store.saveSet(session, SetDraft(exercise = exercise, weight = "60", reps = "8"))
                if (offset == 0L) store.saveSet(session, SetDraft(exercise = exercise, weight = "60", reps = "8"))
            }
            store.save(today, FoodDraft(name = "Обед", weighted = false, energy = "1536",
                mealTime = "13:00", macros = Macros(protein = "90")))
            store.saveMeasurement(Measurement(today, "82", "21"))
            store.saveMeasurement(Measurement(today.minusDays(5), "83", "22"))
        }
        val model = ProfileViewModel(app, WorkoutTestClock().apply { set("2026-12-07T19:11:00") })
        screen = ui.setScreenshotContent(mode) {
            DiaryBackground(profile = true) { ProfileScreen(model, {}) }
        }
        ui.awaitUntil(timeoutMillis = 10_000) { model.uiState.value.stats != null }
        ui.waitForIdle()
    }


}
