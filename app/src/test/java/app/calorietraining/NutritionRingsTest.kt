package app.calorietraining

import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class NutritionRingsTest {
    @get:Rule val ui = createComposeRule()

    private fun entry(kcal: Int, protein: String = "98", meal: Meal = Meal.BREAKFAST) =
        FoodEntry(kcal.toLong(), "Блюдо $kcal", kcal.toString(), "", kcal.toBigDecimal(),
            meal = meal, macros = Macros(protein = protein))

    private fun show(goals: DailyGoals, rows: List<FoodEntry> = listOf(entry(1536)), day: LocalDate = LocalDate.now(), fontScale: Float = 1f) {
        ui.setContent { DiaryTheme(ThemeMode.LIGHT) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                FoodContent(FoodUiState(day = day, rows = rows, goals = goals, loaded = true), {})
            }
        } }
    }

    @Test fun fractionsRespectMissingValuesAndReportOverflow() {
        val partial = ringState(1536.toBigDecimal(), 2200)!!
        assertEquals(0.698f, partial.fraction, 0.001f)
        assertNull(partial.over)
        val over = ringState(2500.toBigDecimal(), 2200)!!
        assertEquals(1.136f, over.fraction, 0.001f)
        assertEquals(300, over.over)
        assertTrue(over.known)
        assertEquals(RingState(0f, null, false), ringState(null, 140))
        assertNull(ringState(1536.toBigDecimal(), null))
    }

    @Test fun fractionsExtendThroughTwoTurnsIncludingZeroGoals() {
        assertEquals(1.097f, ringState(79.toBigDecimal(), 72)!!.fraction, 0.001f)
        assertEquals(7, ringState(79.toBigDecimal(), 72)!!.over)
        assertEquals(RingState(1.5f, 50, true), ringState(150.toBigDecimal(), 100))
        assertEquals(RingState(2f, 150, true), ringState(250.toBigDecimal(), 100))
        assertEquals(RingState(1f, null, true), ringState(0.toBigDecimal(), 0))
        assertEquals(RingState(2f, 5, true), ringState(5.toBigDecimal(), 0))
    }

    @Test fun todayShowsTotalsTargetsAndRemainingCalories() {
        show(DailyGoals(2200, MacroGoals(protein = 140)))
        for (label in listOf("1\u00a0536", " / 2\u00a0200", "98 / 140 г", "осталось 664 ккал", "Изменить цель")) {
            ui.onNodeWithText(label).assertIsDisplayed()
        }
        ui.onNodeWithContentDescription("Калории 1536 из 2200", substring = true).assertIsDisplayed()
    }

    @Test fun pastDayShowsShortfallAndAllowsEditing() {
        show(DailyGoals(2200), day = LocalDate.now().minusDays(1))
        ui.onNodeWithText("недобор 664 ккал").assertIsDisplayed()
        ui.onNodeWithText("Изменить цель").performClick()
        ui.onNodeWithText("Дневная цель").assertIsDisplayed()
        ui.onNodeWithText("Задать дневную цель").assertDoesNotExist()
    }

    @Test fun excessIsReported() {
        show(DailyGoals(2000), listOf(entry(2300)))
        ui.onNodeWithText("сверх 300 ккал").assertIsDisplayed()
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun lightThemeUsesCoralForCalorieOverflow() =
        checkOverflowColors(ThemeMode.LIGHT, 0xFF2B6E5C.toInt(), 0xFFB22D4D.toInt())

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun darkThemeUsesAmberForCalorieOverflow() =
        checkOverflowColors(ThemeMode.DARK, 0xFFA6DCC8.toInt(), 0xFFFFC067.toInt())

    private fun checkOverflowColors(mode: ThemeMode, baseColor: Int, overflowColor: Int) {
        val calories = mutableIntStateOf(2500)
        val screen = ui.setScreenshotContent(mode) {
            NutritionCard(calories.intValue.toBigDecimal(), Macros(), DailyGoals(2000), hasEntries = true, today = true) {}
        }
        val ring = ui.onNodeWithTag("nutrition-calorie-ring")
        val center = ring.fetchSemanticsNode().boundsInRoot.center
        val radius = with(ui.density) { 36.dp.toPx() }
        fun pixel(bitmap: android.graphics.Bitmap, angle: Double): Int = bitmap.getPixel(
            (center.x + cos(angle) * radius).roundToInt(),
            (center.y + sin(angle) * radius).roundToInt(),
        )
        val quarter = screen.captureScreen("calorie-overflow-${mode.name.lowercase()}-quarter.png")
        try {
            assertEquals("Дуга сверх цели", overflowColor, pixel(quarter, -Math.PI / 4))
            assertEquals("Участок кольца после дуги", baseColor, pixel(quarter, Math.PI / 4))
        } finally {
            quarter.recycle()
        }

        ui.runOnIdle { calories.intValue = 4500 }
        ui.onNodeWithText("сверх 2\u00a0500 ккал").assertIsDisplayed()
        val full = screen.captureScreen("calorie-overflow-${mode.name.lowercase()}-full.png")
        try {
            assertEquals("Замкнутый второй оборот", overflowColor, pixel(full, Math.PI))
        } finally {
            full.recycle()
        }
    }

    @Test fun withoutGoalsOnlyLegendAppears() {
        show(DailyGoals())
        ui.onNodeWithTag("nutrition-calorie-ring").assertDoesNotExist()
        ui.onNodeWithText("1\u00a0536").assertIsDisplayed()
        ui.onAllNodesWithTag("nutrition-macro-progress").assertCountEquals(0)
        ui.onNodeWithText("Задать дневную цель").performClick()
        ui.onNodeWithText("Дневная цель").assertIsDisplayed()
    }

    @Test fun blankProteinOfEntryCountsAsZero() {
        show(DailyGoals(macros = MacroGoals(protein = 140)), listOf(entry(520), entry(730, "")))
        ui.onNodeWithText("98 / 140 г").assertIsDisplayed()
        ui.onNodeWithText("Прочерк означает, что для итога не хватает данных").assertDoesNotExist()
    }

    @Test fun dayWithoutEntriesShowsDashAndExplanation() {
        show(DailyGoals(macros = MacroGoals(protein = 140)), emptyList())
        ui.onNodeWithText("— / 140 г").assertIsDisplayed()
        ui.onNodeWithText("Прочерк означает, что для итога не хватает данных").assertIsDisplayed()
        ui.onNodeWithContentDescription("нет данных", substring = true).assertExists()
    }

    private val sample = entry(1362).copy(macros = Macros("51", "51", "175"))
    private val sampleGoals = DailyGoals(1880, MacroGoals(130, 50, 300))

    @Test fun caloriesHaveOneRingAndMacrosHaveBars() {
        show(sampleGoals, listOf(sample))
        ui.onAllNodesWithTag("nutrition-calorie-ring").assertCountEquals(1)
        ui.onNodeWithTag("nutrition-calorie-ring")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(1362f / 1880f, 0f..1f)))
        ui.onAllNodesWithTag("nutrition-macro-progress").assertCountEquals(3)
        for (text in listOf("1 362", " / 1 880", "осталось 518 ккал", "51 / 130 г", "+1", "175 / 300 г")) {
            ui.onNodeWithText(text).assertIsDisplayed()
        }
    }

    @Config(qualifiers = "ru-rRU-w393dp-h850dp")
    @Test fun macroExcessStaysBelowAlignedBarsWhenTotalsDiffer() {
        val food = entry(2772).copy(macros = Macros("166", "83", "338"))
        show(DailyGoals(1910, MacroGoals(138, 65, 193)), listOf(food))

        val indicators = ui.onAllNodesWithTag("nutrition-macro-progress").fetchSemanticsNodes()
        // Material 3 расширяет область доступности. Здесь нужны границы самой полоски.
        val bars = ui.runOnIdle { indicators.map { it.layoutInfo.coordinates.boundsInRoot() } }
        assertEquals(3, bars.size)
        assertEquals("Полоски БЖУ на одной высоте", 1, bars.map { it.top }.distinct().size)
        for ((bar, label) in bars.zip(listOf("+28", "+18", "+145"))) {
            val excess = ui.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$label ниже своей полоски", excess.top >= bar.bottom)
            assertTrue("$label в том же столбце", excess.left >= bar.left && excess.right <= bar.right)
        }
    }

    @Test fun largerFontStacksMacroLabelsWithoutClipping() {
        show(sampleGoals, listOf(sample), fontScale = 1.5f)
        val bounds = listOf("Белки", "Жиры", "Углеводы").map {
            ui.onNodeWithText(it).assertIsDisplayed().getUnclippedBoundsInRoot()
        }
        assertEquals(1, bounds.map { it.left }.distinct().size)
        assertTrue(bounds.zipWithNext().all { (first, next) -> first.bottom <= next.top })
    }

    @Test fun mealHeaderRoundsHalfUp() {
        show(DailyGoals(), listOf(entry(788).copy(calories = "787.81".toBigDecimal()),
            entry(789, meal = Meal.LUNCH).copy(calories = "788.50".toBigDecimal())))
        for (total in listOf("788 ккал", "789 ккал")) {
            ui.onAllNodesWithText(total).assertCountEquals(2)
        }
    }

    @Test fun bothMealsHaveTotalsAndCopyActions() {
        show(DailyGoals(), listOf(entry(520), entry(730, meal = Meal.LUNCH)))
        for (label in listOf("Завтрак", "Обед")) ui.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        for (label in listOf("520 ккал", "730 ккал")) ui.onAllNodesWithText(label)[0].performScrollTo().assertIsDisplayed()
        ui.onAllNodesWithText("Повторить").assertCountEquals(2)
    }
}
