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
class LiquidScreenshotTest {
    @get:Rule val ui = createComposeRule()
    private lateinit var screen: ScreenCapture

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


    private fun awaitText(text: String) =
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun shot(name: String, mode: ThemeMode, training: Boolean = false, content: @Composable () -> Unit) {
        screen = ui.setScreenshotContent(mode, training, content)
        ui.waitForIdle()
        screen.captureScreen("liquid-$name-${if (mode == ThemeMode.DARK) "dark" else "light"}.png")
    }

    @Test fun liveWorkout() = shot("live", ThemeMode.DARK, true) { WorkoutContent(WorkoutState(list = listOf(live), opened = live.id, clock = clock), {}) }
    @Test fun liveWorkoutLight() = shot("live", ThemeMode.LIGHT, true) { WorkoutContent(WorkoutState(list = listOf(live), opened = live.id, clock = clock), {}) }
    @Test fun feed() = shot("feed", ThemeMode.DARK, true) { WorkoutContent(WorkoutState(list = listOf(past), clock = clock), {}) }
    @Test fun feedLight() = shot("feed", ThemeMode.LIGHT, true) { WorkoutContent(WorkoutState(list = listOf(past), clock = clock), {}) }

    private fun home(mode: ThemeMode) {
        shot("home", mode) { DiaryBackground(home = true) { HomeScreen(app, WorkoutState(list = listOf(live), clock = clock), {}, { _, _ -> }, {}) } }
    }
    @Test fun homeDark() = home(ThemeMode.DARK)
    @Test fun homeLight() = home(ThemeMode.LIGHT)

    private fun food(name: String, mode: ThemeMode, state: FoodUiState) =
        shot(name, mode) { DiaryBackground(food = true) { FoodContent(state, {}) } }
    private val editor = FoodUiState(draft = FoodDraft(name = "Сырок", energy = "100", weighted = true), loaded = true)
    private val repeat = FoodUiState(draft = FoodDraft(name = "Сырок", energy = "100", weighted = true, grams = "100"), portionDay = today, loaded = true)
    private val recipe = FoodUiState(recipes = emptyList(), recipe = Recipe(name = "Суп"), loaded = true)
    @Test fun editorDark() = food("editor", ThemeMode.DARK, editor)
    @Test fun editorLight() = food("editor", ThemeMode.LIGHT, editor)
    @Test fun repeatDark() = food("repeat", ThemeMode.DARK, repeat)
    @Test fun repeatLight() = food("repeat", ThemeMode.LIGHT, repeat)
    @Test fun recipeDark() = food("recipe", ThemeMode.DARK, recipe)
    @Test fun recipeLight() = food("recipe", ThemeMode.LIGHT, recipe)
    @Test fun scannerDark() = food("scanner", ThemeMode.DARK, FoodUiState(scanning = true))
    @Test fun scannerLight() = food("scanner", ThemeMode.LIGHT, FoodUiState(scanning = true))

    private fun product(mode: ThemeMode) {
        screen = ui.setScreenshotContent(mode) {
            DiaryBackground(food = true) {
                MyProductsScreen(listOf(MyProduct(id = 1, name = "Сырок", weighted = true, energy = "410")), {}, {}, {})
            }
        }
        ui.onNodeWithText("Сырок").performClick()
        awaitText("Удалить")
        screen.captureScreen("liquid-product-${if (mode == ThemeMode.DARK) "dark" else "light"}.png")
    }
    @Test fun productDark() = product(ThemeMode.DARK)
    @Test fun productLight() = product(ThemeMode.LIGHT)

    private fun onboarding(mode: ThemeMode) =
        shot("onboarding", mode) { OnboardingScreen(OnboardingData(null, null, false), { _, _, _ -> }, {}, {}, {}) }
    @Test fun onboardingDark() = onboarding(ThemeMode.DARK)
    @Test fun onboardingLight() = onboarding(ThemeMode.LIGHT)

    private fun measurement(mode: ThemeMode) {
        FoodStore(app).use { it.saveMeasurement(Measurement(today, "82")) }
        val model = ProfileViewModel(app)
        screen = ui.setScreenshotContent(mode) { DiaryBackground(profile = true) { ProfileScreen(model, {}) } }
        ui.awaitUntil(10_000) { model.uiState.value.stats != null }
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("Записать % жира"))
        ui.onNodeWithText("Записать % жира").performClick()
        awaitText("Жир, %")
        screen.captureScreen("liquid-measurement-${if (mode == ThemeMode.DARK) "dark" else "light"}.png")
    }
    @Test fun measurementDark() = measurement(ThemeMode.DARK)
    @Test fun measurementLight() = measurement(ThemeMode.LIGHT)
}
