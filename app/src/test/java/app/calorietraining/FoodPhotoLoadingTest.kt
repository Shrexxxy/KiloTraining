package app.calorietraining

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class FoodPhotoLoadingTest {
    @get:Rule val ui = createComposeRule()
    @get:Rule val files = TemporaryFolder()

    private val photo = hasContentDescription("Фото блюда")
    private val meals = listOf(Meal.BREAKFAST, Meal.LUNCH, Meal.DINNER)

    @Before fun clearPhotoCache() {
        VenuePhotoCache.clear()
    }

    @Test fun backgroundMemoryTrimClearsPhotosAndAllowsReload() {
        val file = photoFile()
        val key = VenuePhotoCache.Key(file.path, 44, 44)
        kotlinx.coroutines.runBlocking { requireNotNull(VenuePhotoCache.load(key)) }
        val before = VenuePhotoCache.decodes
        assertTrue(VenuePhotoCache.usedBytes > 0)
        org.robolectric.Robolectric.buildActivity(MainActivity::class.java).get()
            .onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        assertEquals(0, VenuePhotoCache.usedBytes)
        kotlinx.coroutines.runBlocking { requireNotNull(VenuePhotoCache.load(key)) }
        assertEquals(before + 1, VenuePhotoCache.decodes)
    }

    @Test fun newThumbnailUsesCachedPhotoWithoutDecoding() {
        val file = photoFile()
        val initialDecodes = VenuePhotoCache.decodes
        val generation = mutableIntStateOf(0)
        val fallbackFrames = mutableListOf<Int>()
        ui.setContent {
            DiaryTheme(ThemeMode.DARK) {
                val current = generation.intValue
                key(current) {
                    VenueThumbnail(file.path, 44.dp, description = "Фото блюда") {
                        SideEffect { fallbackFrames += current }
                    }
                }
            }
        }
        awaitPhoto(photo)
        val before = VenuePhotoCache.decodes
        assertEquals(initialDecodes + 1, before)
        ui.runOnIdle { generation.intValue++ }
        ui.onNode(photo).assertIsDisplayed()
        ui.runOnIdle { assertTrue("Вторая миниатюра показала заглушку", 1 !in fallbackFrames) }
        assertEquals(before, VenuePhotoCache.decodes)
    }

    @Test fun thumbnailKeepsSizeDuringLoad() {
        val file = photoFile()
        val placeholderSizes = mutableListOf<IntSize>()
        ui.setContent {
            DiaryTheme(ThemeMode.DARK) {
                VenueThumbnail(file.path, 96.dp, 72.dp, description = "Фото блюда",
                    fallback = { Box(Modifier.fillMaxSize().onSizeChanged { placeholderSizes += it }) })
            }
        }
        awaitPhoto(photo)
        val image = ui.onNode(photo)
        image.assertWidthIsEqualTo(96.dp).assertHeightIsEqualTo(72.dp)
        assertEquals(image.fetchSemanticsNode().size, placeholderSizes.first())
    }

    @Config(qualifiers = "ru-rRU-w360dp-h530dp")
    @Test fun scrollingKeepsMealHeightsAndShowsPhotosOnReturn() {
        val state = foodState(photoFile(), 6)
        ui.setContent { DiaryTheme(ThemeMode.DARK) { FoodContent(state, {}) } }
        val heights = meals.mapIndexed { index, meal ->
            ui.mealList().performScrollToIndex(index + 2)
            awaitPhoto(firstPhoto(meal))
            height(meal)
        }
        ui.onNode(firstPhoto(Meal.BREAKFAST), useUnmergedTree = true).assertDoesNotExist()
        val before = VenuePhotoCache.decodes
        meals.indices.reversed().forEach { index ->
            val meal = meals[index]
            ui.mealList().performScrollToIndex(index + 2)
            ui.onNode(firstPhoto(meal), useUnmergedTree = true).assertIsDisplayed()
            assertEquals(heights[index], height(meal))
        }
        assertEquals(before, VenuePhotoCache.decodes)
    }

    @Test fun brokenAndMissingPhotosKeepPlaceholderSize() {
        val broken = files.newFile().apply { writeText("битое фото") }
        val missing = File(files.root, "missing.png")
        ui.setContent {
            DiaryTheme(ThemeMode.DARK) {
                Column {
                    listOf(broken, missing).forEach { file ->
                        VenueThumbnail(file.path, 44.dp, description = "Фото блюда") {
                            Box(Modifier.fillMaxSize().testTag(file.name))
                        }
                    }
                }
            }
        }
        listOf(broken, missing).forEach {
            ui.onNodeWithTag(it.name).assertWidthIsEqualTo(44.dp).assertHeightIsEqualTo(44.dp)
        }
        ui.onNode(photo).assertDoesNotExist()
    }

    @Test fun thumbnailCacheHasByteBudgetAndDownsamples() {
        val file = photoFile()
        val initialBytes = VenuePhotoCache.usedBytes
        ui.setContent {
            DiaryTheme(ThemeMode.DARK) { VenueThumbnail(file.path, 44.dp, description = "Фото блюда") }
        }
        awaitPhoto(photo)
        val target = ui.onNode(photo).fetchSemanticsNode().size.width
        val bitmap = requireNotNull(VenuePhotoCache.cached(VenuePhotoCache.Key(file.path, target, target)))
        assertEquals((Runtime.getRuntime().maxMemory() / 16).coerceAtMost(Int.MAX_VALUE.toLong()),
            VenuePhotoCache.maxBytes.toLong())
        assertEquals(bitmap.allocationByteCount, VenuePhotoCache.usedBytes - initialBytes)
        assertTrue("${bitmap.width} × ${bitmap.height}, цель $target", bitmap.width < target * 2 && bitmap.height < target * 2)
    }

    @Test fun deletedCachedPhotoReturnsToSameSizePlaceholder() {
        val file = photoFile()
        val generation = mutableIntStateOf(0)
        ui.setContent {
            DiaryTheme(ThemeMode.DARK) {
                key(generation.intValue) {
                    VenueThumbnail(file.path, 44.dp, description = "Фото блюда") {
                        Box(Modifier.fillMaxSize().testTag("замена фото"))
                    }
                }
            }
        }
        awaitPhoto(photo)
        assertTrue(file.delete())
        ui.runOnIdle { generation.intValue++ }
        val placeholder = ui.onNodeWithTag("замена фото")
        ui.awaitUntil(10_000) { placeholder.isDisplayed() }
        placeholder.assertWidthIsEqualTo(44.dp).assertHeightIsEqualTo(44.dp)
        ui.onNode(photo).assertDoesNotExist()
    }

    @Config(qualifiers = "ru-rRU-w360dp-h1200dp")
    @Test fun nutritionWithPhotosDark() = capture(ThemeMode.DARK)

    @Config(qualifiers = "ru-rRU-w360dp-h1200dp")
    @Test fun nutritionWithPhotosLight() = capture(ThemeMode.LIGHT)

    private fun capture(mode: ThemeMode) {
        val state = foodState(photoFile(), 1)
        val screen = ui.setScreenshotContent(mode) { DiaryBackground(food = true) { FoodContent(state, {}) } }
        meals.forEach { awaitPhoto(firstPhoto(it)) }
        screen.captureScreen("nutrition-photos-${mode.name.lowercase()}.png")
    }

    private fun awaitPhoto(matcher: SemanticsMatcher) {
        ui.awaitUntil(10_000) { ui.onNode(matcher, useUnmergedTree = true).isDisplayed() }
    }

    private fun firstPhoto(meal: Meal) = photo and hasAnyAncestor(hasAnyDescendant(hasText(dishName(meal, 0))) and hasClickAction())

    private fun height(meal: Meal) = ui.onNode(
        hasTestTag("glass-card") and hasAnyDescendant(hasText(meal.label)), useUnmergedTree = true,
    ).fetchSemanticsNode().size.height

    private fun dishName(meal: Meal, row: Int) = when (meal) {
        Meal.BREAKFAST -> "Овсянка с ягодами"
        Meal.LUNCH -> "Салат с овощами"
        else -> "Рис с овощами"
    } + if (row == 0) "" else " ${row + 1}"

    private fun foodState(file: File, rowsPerMeal: Int) = FoodUiState(
        loaded = true,
        goals = DailyGoals(2200, MacroGoals(140, 70, 250)),
        rows = meals.flatMapIndexed { index, meal ->
            List(rowsPerMeal) { row ->
                FoodEntry((index * rowsPerMeal + row + 1).toLong(), dishName(meal, row), "240", "",
                    240.toBigDecimal(), meal, macros = Macros("12", "8", "30"), photoPath = file.path)
            }
        },
    )

    private fun photoFile() = files.newFile("dish.png").apply {
        val bitmap = Bitmap.createBitmap(768, 768, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun circle(x: Int, y: Int, radius: Int, color: Int) {
            paint.color = color
            canvas.drawCircle(x.toFloat(), y.toFloat(), radius.toFloat(), paint)
        }
        canvas.drawColor(Color.rgb(112, 81, 58))
        circle(384, 384, 340, Color.rgb(235, 226, 211))
        circle(384, 384, 255, Color.rgb(103, 136, 73))
        repeat(19) { index ->
            circle(204 + index * 59 % 360, 204 + index * 83 % 350, 32,
                if (index % 2 == 0) Color.rgb(214, 79, 47) else Color.rgb(241, 205, 120))
        }
        outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
    }
}
