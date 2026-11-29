package app.calorietraining

import android.graphics.Color as PixelColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.LocalDate
import kotlin.math.abs
import org.junit.Assert.assertTrue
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
class DiaryNavigationFrostTest {
    @get:Rule val ui = createComposeRule()

    private val panel get() = ui.onNodeWithTag("diary-navigation").fetchSemanticsNode().boundsInRoot

    @Test fun darkCapsuleHidesHighContrastBackground() = checkCapsule(ThemeMode.DARK, "dark")
    @Test fun lightCapsuleHidesHighContrastBackground() = checkCapsule(ThemeMode.LIGHT, "light")

    private fun checkCapsule(mode: ThemeMode, name: String) {
        val backdrop = mutableStateOf(Color.Black)
        val screen = ui.setScreenshotContent(mode) {
            Box(Modifier.fillMaxSize().background(backdrop.value)) {
                DiaryNavigationBar("Питание", WorkoutState(), modifier = Modifier.align(Alignment.BottomCenter)) {}
            }
        }
        val bounds = panel
        // Между двумя средними вкладками нет значков, подписей и блика у верхней кромки.
        val x = bounds.center.x.toInt()
        val y = bounds.center.y.toInt()
        val darkPixel = screen.captureScreen("nav-frost-$name-over-black.png").let {
            it.getPixel(x, y).also { _ -> it.recycle() }
        }
        ui.runOnIdle { backdrop.value = Color.White }
        val lightPixel = screen.captureScreen("nav-frost-$name-over-white.png").let {
            it.getPixel(x, y).also { _ -> it.recycle() }
        }
        val differences = listOf(PixelColor::red, PixelColor::green, PixelColor::blue)
            .map { channel -> abs(channel(darkPixel) - channel(lightPixel)) }
        assertTrue("Разница каналов $differences превышает 10 %", differences.all { it <= 25 })
    }

    @Test fun darkFoodUnderNavigation() = captureFood(ThemeMode.DARK, "dark")
    @Test fun lightFoodUnderNavigation() = captureFood(ThemeMode.LIGHT, "light")

    private fun captureFood(mode: ThemeMode, name: String) {
        val app = RuntimeEnvironment.getApplication()
        OnboardingSettings(app).skipped = true
        FoodStore(app).use { store ->
            Meal.entries.filter { it != Meal.UNSPECIFIED }.forEach { meal ->
                store.save(LocalDate.now(), FoodDraft(name = "Блюдо · ${meal.label}", energy = "100", meal = meal))
            }
        }
        val screen = ui.setScreenshotContent(mode) { DiaryApp(mode) {} }
        ui.onNode(hasText("Питание") and isSelectable()).performClick()
        val list = ui.onNode(hasScrollToIndexAction())
        val dinner = ui.onNodeWithText("Ужин")
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Блюдо · Завтрак").fetchSemanticsNodes().isNotEmpty() }
        list.performScrollToNode(hasText("Ужин"))
        fun dinnerButton() = ui.onAllNodesWithText("+ Добавить").fetchSemanticsNodes()
            .first { it.boundsInRoot.top >= dinner.fetchSemanticsNode().boundsInRoot.bottom }.boundsInRoot

        val target = panel
        val dy = dinnerButton().center.y - target.center.y
        list.performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> scroll(0f, dy) }
        val button = dinnerButton()
        assertTrue("Кнопка ужина должна быть под панелью: $button, панель $target",
            button.top >= target.top && button.bottom <= target.bottom)
        screen.captureScreen("nav-frost-food-$name.png").recycle()
    }
}
