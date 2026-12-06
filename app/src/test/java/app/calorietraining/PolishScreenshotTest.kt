package app.calorietraining

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.After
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
class PolishScreenshotTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createComposeRule()

    @After fun resetFontScale() = RuntimeEnvironment.setFontScale(1f)

    @Test fun weightDialogWholeDark() = weight("polish-weight-82-dark.png", "82,0", ThemeMode.DARK, 1f)
    @Test fun weightDialogDecimalLightLargeFont() = weight("polish-weight-819-light-font2.png", "81,9", ThemeMode.LIGHT, 2f)
    @Test fun homeDark() = home("polish-home-dark.png", ThemeMode.DARK, 1f)
    @Test fun homeLightLargeFont() = home("polish-home-light-font2.png", ThemeMode.LIGHT, 2f)
    @Test fun homeLight() = home("polish-home-light.png", ThemeMode.LIGHT, 1f)
    @Test fun homeDarkLargeFont() = home("polish-home-dark-font2.png", ThemeMode.DARK, 2f)
    @Test fun profileDark() = profile("polish-profile-dark.png", ThemeMode.DARK, 1f)
    @Test fun profileLight() = profile("polish-profile-light.png", ThemeMode.LIGHT, 1f)
    @Test fun profileDarkLargeFont() = profile("polish-profile-dark-font2.png", ThemeMode.DARK, 2f)
    @Test fun profileLightLargeFont() = profile("polish-profile-light-font2.png", ThemeMode.LIGHT, 2f)
    @Test fun foodYesterdayDark() = food("polish-food-yesterday-dark.png", ThemeMode.DARK, 1f)
    @Test fun foodYesterdayLightLargeFont() = food("polish-food-yesterday-light-font2.png", ThemeMode.LIGHT, 2f)

    @Test fun foodScrolledLight() = foodScrolled("polish-food-scrolled-light.png", ThemeMode.LIGHT)
    @Test fun foodScrolledDark() = foodScrolled("polish-food-scrolled-dark.png", ThemeMode.DARK)

    @Test fun workoutsLightLargeFont() {
        val screen = show(ThemeMode.LIGHT, 2f)
        ui.awaitUntil(10_000) { ui.onAllNodes(hasText("Тренировки") and isSelectable()).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasText("Тренировки") and isSelectable()).performClick()
        ui.awaitUntil(10_000) { ui.onAllNodes(hasText("Мои шаблоны")).fetchSemanticsNodes().isNotEmpty() }
        screen.captureScreen("polish-workouts-light-font2.png").recycle()
    }

    private fun show(mode: ThemeMode, fontScale: Float): ScreenCapture {
        RuntimeEnvironment.setFontScale(fontScale)
        FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            store.saveMeasurement(Measurement(LocalDate.now().minusDays(1), "82.4"))
        }
        return ui.setScreenshotContent(mode) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                DiaryApp(mode, {})
            }
        }
    }

    private fun weight(filename: String, value: String, mode: ThemeMode, fontScale: Float) {
        val screen = show(mode, fontScale)
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("82,4 кг").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Записать вес").performScrollTo().performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithTag("weight-readout").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("weight-readout").performTextReplacement(value)
        screen.captureScreen(filename, includeDialog = true).recycle()
    }

    private fun home(filename: String, mode: ThemeMode, fontScale: Float) {
        val screen = show(mode, fontScale)
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("82,4 кг").fetchSemanticsNodes().isNotEmpty() }
        screen.captureScreen(filename).recycle()
    }

    private fun profile(filename: String, mode: ThemeMode, fontScale: Float) {
        val screen = show(mode, fontScale)
        val tab = hasText("Профиль") and isSelectable()
        ui.awaitUntil(10_000) { ui.onAllNodes(tab).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(tab).performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Мои данные").fetchSemanticsNodes().isNotEmpty() }
        screen.captureScreen(filename).recycle()
    }

    private fun food(filename: String, mode: ThemeMode, fontScale: Float) {
        val screen = show(mode, fontScale)
        ui.awaitUntil(10_000) { ui.onAllNodes(hasText("Питание") and isSelectable()).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasText("Питание") and isSelectable()).performClick()
        // Смена дня до окончания загрузки может потеряться: нажимаем снова, пока дата не сменилась.
        val today = "Выбрать дату, ${LocalDate.now().caption()}"
        ui.awaitUntil(30_000) {
            if (ui.onAllNodes(hasText("К сегодня")).fetchSemanticsNodes().isEmpty() &&
                ui.onAllNodesWithContentDescription(today).fetchSemanticsNodes().isNotEmpty()) {
                ui.onAllNodes(hasContentDescription("Предыдущий день") and isEnabled()).fetchSemanticsNodes().firstOrNull()
                    ?.let { ui.onNodeWithContentDescription("Предыдущий день").performClick() }
            }
            ui.onAllNodes(hasText("К сегодня")).fetchSemanticsNodes().isNotEmpty()
        }
        val title = ui.onAllNodes(hasText("Питание") and !isSelectable()).onFirst().fetchSemanticsNode().boundsInRoot
        val recipes = ui.onNode(hasText("Рецепты") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val date = ui.onNodeWithContentDescription("Выбрать дату, ${LocalDate.now().minusDays(1).caption()}")
            .fetchSemanticsNode().boundsInRoot
        val button = ui.onNode(hasText("К сегодня") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        assertTrue("Заголовок и рецепты не пересекаются", !title.overlaps(recipes))
        val products = ui.onNode(hasText("Мои продукты") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        assertTrue("Заголовок и мои продукты не пересекаются", !title.overlaps(products))
        assertTrue("Кнопка возврата не налезает на рецепты и мои продукты", !button.overlaps(recipes) && !button.overlaps(products))
        assertTrue("Дата и кнопка возврата не пересекаются", !date.overlaps(button))
        screen.captureScreen(filename).recycle()
    }

    private fun foodScrolled(filename: String, mode: ThemeMode) {
        FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            Meal.entries.filter { it != Meal.UNSPECIFIED }.forEach { meal ->
                repeat(4) { i -> store.save(LocalDate.now(), FoodDraft(name = "${meal.label} $i", energy = "100", meal = meal)) }
            }
        }
        val screen = show(mode, 1f)
        ui.awaitUntil(10_000) { ui.onAllNodes(hasText("Питание") and isSelectable()).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasText("Питание") and isSelectable()).performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Завтрак 0").fetchSemanticsNodes().isNotEmpty() }
        ui.mealList().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) {
            it(0f, with(ui.density) { 300.dp.toPx() })
        }
        ui.waitForIdle()
        screen.captureScreen(filename).recycle()
    }
}
