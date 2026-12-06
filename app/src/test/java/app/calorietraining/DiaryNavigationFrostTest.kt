package app.calorietraining

import android.graphics.Color as PixelColor
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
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

    @Config(sdk = [30])
    @Test fun darkCapsuleHidesHighContrastBackground() = checkCapsule(ThemeMode.DARK, "dark")
    @Config(sdk = [30])
    @Test fun lightCapsuleHidesHighContrastBackground() = checkCapsule(ThemeMode.LIGHT, "light")

    @Test fun darkCapsuleTransmitsBackground() = checkModernCapsule(ThemeMode.DARK)
    @Test fun lightCapsuleTransmitsBackground() = checkModernCapsule(ThemeMode.LIGHT)
    @Config(sdk = [31, 35])
    @Test fun darkCapsuleBlursStripes() = checkModernCapsule(ThemeMode.DARK, stripes = true)
    @Test fun lightCapsuleBlursStripes() = checkModernCapsule(ThemeMode.LIGHT, stripes = true)

    private fun checkModernCapsule(mode: ThemeMode, stripes: Boolean = false) {
        val backdrop = mutableStateOf(Color.Black)
        val screen = ui.setScreenshotContent(mode) {
            val source = checkNotNull(rememberFrostedBackdrop())
            Box(Modifier.fillMaxSize()) {
                Box(source.recording.fillMaxSize().drawBehind {
                    drawRect(backdrop.value)
                    if (stripes) {
                        val width = 8.dp.toPx()
                        for (i in 0 until (size.width / width).toInt() step 2) {
                            drawRect(Color.White, Offset(i * width, 0f), Size(width, size.height))
                        }
                    }
                })
                DiaryNavigationBar(
                    "Питание", WorkoutState(), modifier = Modifier.align(Alignment.BottomCenter), backdrop = source,
                ) {}
            }
        }
        val bounds = panel
        val width = 8.dp.value * ui.density.density
        val stripe = (bounds.center.x / width).toInt()
        val x = ((stripe + .5f) * width).toInt()
        val y = bounds.center.y.toInt()
        val name = "nav-glass-${mode.name}-${Build.VERSION.SDK_INT}"
        val first = screen.captureScreen("$name-${if (stripes) "stripes" else "black"}.png", hardware = true)
        val a = first.getPixel(x, y)
        val b = if (stripes) first.getPixel(((stripe + 1.5f) * width).toInt(), y) else {
            ui.runOnIdle { backdrop.value = Color.White }
            screen.captureScreen("$name-white.png", hardware = true).let {
                it.getPixel(x, y).also { _ -> it.recycle() }
            }
        }
        first.recycle()
        val difference = channelDifference(a, b)
        assertTrue("Разница каналов: $difference", if (stripes) difference <= 25 else difference >= 39)
    }

    private fun channelDifference(a: Int, b: Int): Int =
        listOf(PixelColor::red, PixelColor::green, PixelColor::blue).maxOf { abs(it(a) - it(b)) }

    @Config(sdk = [30, 35])
    @Test fun foodOutsideNavigation() {
        val app = RuntimeEnvironment.getApplication()
        val sdk = Build.VERSION.SDK_INT
        OnboardingSettings(app).skipped = true
        val day = LocalDate.now()
        val rows = FoodStore(app).use { store ->
            repeat(30) { store.save(day, FoodDraft(name = "Блюдо $it", energy = "100", meal = Meal.BREAKFAST)) }
            store.entries(day)
        }
        val showNavigation = mutableStateOf(true)
        val screen = ui.setScreenshotContent(ThemeMode.DARK) {
            if (showNavigation.value) DiaryApp(ThemeMode.DARK) {}
            else DiaryBackground(food = true) {
                CompositionLocalProvider(LocalDiaryNavigationClearance provides DiaryNavigationClearance) {
                    FoodContent(FoodUiState(day = day, rows = rows, loaded = true), {})
                }
            }
        }
        ui.onNode(hasText("Питание") and isSelectable()).performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Блюдо 0").fetchSemanticsNodes().isNotEmpty() }
        fun positionList() = ui.mealList().performScrollToIndex(2)
        positionList()
        val bounds = panel
        val withMenu = screen.captureScreen("nav-glass-$sdk-outside-with.png", hardware = sdk >= 31)
        ui.runOnIdle { showNavigation.value = false }
        positionList()
        val withoutMenu = screen.captureScreen("nav-glass-$sdk-outside-without.png", hardware = sdk >= 31)
        val above = (bounds.top - 8.dp.value * ui.density.density).toInt()
        val difference = (bounds.left.toInt() until bounds.right.toInt()).maxOf { x ->
            channelDifference(withMenu.getPixel(x, above), withoutMenu.getPixel(x, above))
        }
        val beside = (bounds.left - 10.dp.value * ui.density.density).toInt()
        val sideDifference = channelDifference(
            withMenu.getPixel(beside, bounds.center.y.toInt()), withoutMenu.getPixel(beside, bounds.center.y.toInt()),
        )
        withMenu.recycle()
        withoutMenu.recycle()
        assertTrue("Разница над меню: $difference, сбоку: $sideDifference",
            if (sdk == 30) difference > 7 else difference <= 7 && sideDifference <= 7)
    }

    @Config(sdk = [31, 35])
    @Test fun darkFoodHeaderHidesCard() = checkFoodHeader(ThemeMode.DARK, legacy = false)
    @Test fun lightFoodHeaderHidesCard() = checkFoodHeader(ThemeMode.LIGHT, legacy = false)
    @Config(sdk = [30])
    @Test fun legacyFoodHeaderHidesCard() = checkFoodHeader(ThemeMode.DARK, legacy = true)

    private fun checkFoodHeader(mode: ThemeMode, legacy: Boolean) {
        val day = LocalDate.now()
        val rows = FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            repeat(8) { store.save(day, FoodDraft(name = "Блюдо $it", energy = "100", meal = Meal.BREAKFAST)) }
            store.entries(day)
        }
        val showFood = mutableStateOf(true)
        val screen = ui.setScreenshotContent(mode) {
            DiaryBackground(food = true) {
                if (showFood.value) FoodContent(FoodUiState(day = day, rows = rows, loaded = true), {})
            }
        }
        val header = ui.onNodeWithTag("nutrition-header").fetchSemanticsNode().boundsInRoot
        val name = "nav-glass-header-${mode.name}-${Build.VERSION.SDK_INT}"
        val x = (header.right - 100.dp.value * ui.density.density).toInt()
        val y = (header.bottom - 8.dp.value * ui.density.density).toInt()
        val before = if (legacy) screen.captureScreen("$name-rest.png") else null
        val list = ui.mealList()
        fun scroll(dp: Int) = list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dp * ui.density.density) }
        scroll(340)
        val after = screen.captureScreen("$name-scroll.png", hardware = !legacy)
        val below = (header.bottom + 8.dp.value * ui.density.density).toInt()
        val shift = (24.dp.value * ui.density.density).toInt()
        scroll(-24)
        val reference = screen.captureScreen("$name-reference.png", hardware = !legacy)
        // Тот же участок карточки после сдвига находится вне прежней полосы затенения.
        val belowDifference = channelDifference(after.getPixel(x, below), reference.getPixel(x, below + shift))
        val background = before ?: run {
            ui.runOnIdle { showFood.value = false }
            screen.captureScreen("$name-background.png", hardware = true)
        }
        val difference = channelDifference(background.getPixel(x, y), after.getPixel(x, y))
        background.recycle()
        after.recycle()
        reference.recycle()
        val tolerance = if (legacy) 3 else (255 * .03f).toInt()
        assertTrue("Разница под шапкой: $difference", difference <= tolerance)
        assertTrue("Разница ниже шапки: $belowDifference", belowDifference > 7)
    }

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
        val list = ui.mealList()
        val dinner = ui.onNodeWithText("Ужин")
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Блюдо · Завтрак").fetchSemanticsNodes().isNotEmpty() }
        // Узел, уже попавший в область списка, не прокручивается, поэтому сначала уходим к последнему приёму.
        list.performScrollToNode(hasText("Перекус"))
        list.performScrollToNode(hasText("Ужин"))
        fun dinnerButton() = ui.onAllNodesWithText("+ Добавить").fetchSemanticsNodes()
            .first { it.boundsInRoot.top >= dinner.fetchSemanticsNode().boundsInRoot.bottom }.boundsInRoot

        val target = panel
        val dy = dinnerButton().center.y - target.center.y
        list.performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> scroll(0f, dy) }
        val button = dinnerButton()
        assertTrue("Кнопка ужина должна быть под панелью: $button, панель $target",
            button.top >= target.top && button.bottom <= target.bottom)
        screen.captureScreen("nav-frost-food-$name.png", hardware = true).recycle()
    }

    @Config(sdk = [30, 35])
    @Test fun darkTabs() = captureTabs(ThemeMode.DARK)

    @Config(sdk = [30, 35])
    @Test fun lightTabs() = captureTabs(ThemeMode.LIGHT)

    private fun captureTabs(mode: ThemeMode) {
        val app = RuntimeEnvironment.getApplication()
        OnboardingSettings(app).skipped = true
        FoodStore(app).use { store ->
            repeat(8) { store.save(LocalDate.now(), FoodDraft(name = "Блюдо $it", energy = "100", meal = Meal.BREAKFAST)) }
            store.save(LocalDate.now(), FoodDraft(name = "Ужин · блюдо", energy = "100", meal = Meal.DINNER))
        }
        val screen = ui.setScreenshotContent(mode) { DiaryApp(mode) {} }
        val tabs = listOf("Главная" to "home", "Питание" to "food", "Тренировки" to "training", "Профиль" to "profile")
        for ((tab, filename) in tabs) {
            val item = hasText(tab) and isSelectable()
            ui.onNode(item).performClick()
            ui.onNode(item).assertIsSelected()
            when (filename) {
                "home" -> ui.awaitUntil(10_000) {
                    ui.onAllNodesWithText("Добавить приём пищи").fetchSemanticsNodes().isNotEmpty()
                }
                "food" -> {
                    ui.awaitUntil(10_000) { ui.onAllNodesWithText("Блюдо 0").fetchSemanticsNodes().isNotEmpty() }
                    ui.mealList().performSemanticsAction(SemanticsActions.ScrollBy) {
                        it(0f, 340.dp.value * ui.density.density)
                    }
                }
                "training" -> ui.awaitUntil(10_000) {
                    ui.onAllNodes(hasText("Начать тренировку") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
                }
                "profile" -> ui.awaitUntil(10_000) {
                    ui.onAllNodesWithText("Калории по дням").fetchSemanticsNodes().isNotEmpty()
                }
            }
            val sdk = Build.VERSION.SDK_INT
            screen.captureScreen("nav-glass-$sdk-${mode.name.lowercase()}-$filename.png", hardware = sdk == 35).recycle()
        }
    }
}
