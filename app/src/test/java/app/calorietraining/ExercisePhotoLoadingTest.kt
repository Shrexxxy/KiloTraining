package app.calorietraining

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h900dp")
class ExercisePhotoLoadingTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createComposeRule()

    private val context get() = RuntimeEnvironment.getApplication()
    private val density get() = context.resources.displayMetrics.density

    @Before fun clearCache() = ExercisePhotoCache.clear()

    private fun bounds(resource: Int): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, resource, options)
        return options.outWidth to options.outHeight
    }

    private fun loadedPhotos() = ui.onAllNodesWithTag("exercisePhoto", useUnmergedTree = true).fetchSemanticsNodes().size
    private fun placeholders() = ui.onAllNodesWithTag("photoPlaceholder", useUnmergedTree = true).fetchSemanticsNodes().size

    @Test fun f1_decodedBitmapIsScaledToTarget() {
        val tall = exerciseCatalog.first { bounds(it.first) == 850 to 1275 }.first
        val width = (84 * density).toInt()
        val height = (66 * density).toInt()
        val bitmap = ExercisePhotoCache.load(context, tall, width, height)!!
        assertTrue("${bitmap.width}x${bitmap.height}", bitmap.width <= width * 2 && bitmap.height <= height * 2)
        assertTrue(bitmap.width < 850 && bitmap.height < 1275)
    }

    @Test fun f2_secondLoadComesFromCache() {
        val resource = exerciseCatalog.first().first
        val before = ExercisePhotoCache.decodes
        val one = ExercisePhotoCache.load(context, resource, 220, 173)!!
        assertEquals(before + 1, ExercisePhotoCache.decodes)
        val two = ExercisePhotoCache.load(context, resource, 220, 173)!!
        assertEquals(before + 1, ExercisePhotoCache.decodes)
        assertTrue(one === two)
        ExercisePhotoCache.load(context, resource, 126, 126)
        assertEquals(before + 2, ExercisePhotoCache.decodes)
    }

    @Test fun f3_catalogShowsFirstFrameWithSameSizePlaceholders() {
        ui.setContent { DiaryTheme(ThemeMode.DARK) { ExercisePicker({}, {}) } }
        ui.onNodeWithText(exerciseCatalog.first().name).assertExists()
        // Размер берём из того же снимка дерева: заглушку может сменить фото между поиском и замером.
        ui.onAllNodesWithTag("photoPlaceholder", useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.let {
            assertEquals((84 * density).roundToInt(), it.size.width)
            assertEquals((66 * density).roundToInt(), it.size.height)
        }
        ui.awaitUntil(10_000) { loadedPhotos() > 0 }
        ui.onAllNodesWithTag("exercisePhoto", useUnmergedTree = true)[0].assertWidthIsEqualTo(84.dp).assertHeightIsEqualTo(66.dp)
    }

    @Test fun f4_scrollToEndAndBackLoadsVisiblePhotos() {
        ui.setContent { DiaryTheme(ThemeMode.DARK) { ExercisePicker({}, {}) } }
        val list = ui.onNode(hasScrollToIndexAction())
        val last = exerciseCatalog.last().name
        list.performScrollToNode(hasText(last))
        ui.awaitUntil(10_000) { loadedPhotos() > 0 && placeholders() == 0 }
        ui.onNodeWithText(last).assertExists()
        list.performScrollToNode(hasText(exerciseCatalog.first().name))
        ui.awaitUntil(10_000) { loadedPhotos() > 0 && placeholders() == 0 }
        ui.onNodeWithText(exerciseCatalog.first().name).assertExists()
    }

    @Test fun f5_workoutCardUsesSmallLoadedPhoto() {
        val bench = "Жим штанги лёжа"
        val start = LocalDateTime.parse("2026-11-23T19:00:00")
        val sets = listOf(SetDraft(1, "A", bench, "40", "10", doneAt = start.plusMinutes(1)))
        ui.setContent {
            DiaryTheme(ThemeMode.DARK) {
                Column(Modifier.padding(8.dp)) { ExerciseCard(sets, emptyMap(), onMuscles = {}) {} }
            }
        }
        ui.awaitUntil(10_000) { loadedPhotos() == 1 }
        ui.onNodeWithTag("exercisePhoto", useUnmergedTree = true).assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
        val photo = photoForExercise(bench)!!
        val size = (48 * density).toInt()
        val before = ExercisePhotoCache.decodes
        val bitmap = ExercisePhotoCache.load(context, photo.second, size, size)!!
        assertEquals(before, ExercisePhotoCache.decodes)
        assertTrue(bitmap.width <= size * 2 && bitmap.height <= size * 2)
    }

    @Test fun f6_viewerKeepsFullQualityFrames() {
        val photo = exerciseCatalog.first()
        val (width, height) = bounds(photo.first)
        ui.setContent { DiaryTheme(ThemeMode.DARK) { ExercisePhotoViewer(photo, 0, {}) {} } }
        ui.onNodeWithContentDescription("Фото: ${photo.name}, кадр 1").assertExists()
        ui.onAllNodesWithTag("exercisePhoto", useUnmergedTree = true).assertCountEquals(0)
        assertTrue(width >= 750 && height >= 500)
    }

    @Test fun f7_screenshots() {
        val screen = ui.setScreenshotContent(training = true) {
            ExercisePicker({}, {}, Modifier.padding(horizontal = 20.dp))
        }
        ui.awaitUntil(10_000) { loadedPhotos() > 0 && placeholders() == 0 }
        screen.captureScreen("perf-catalog-dark.png")
        assertTrue(loadedPhotos() > 0)
    }

    @Test fun f7_workoutScreenshot() {
        val start = LocalDateTime.parse("2026-11-23T19:00:00")
        val names = listOf("Жим штанги лёжа", "Приседания со штангой", "Подтягивания")
        val sets = names.mapIndexed { i, n -> SetDraft(i + 1L, "G$i", n, "40", "10", doneAt = start.plusMinutes(i + 1L)) }
        val screen = ui.setScreenshotContent(training = true) {
            Column(Modifier.padding(12.dp)) {
                names.forEachIndexed { i, _ -> ExerciseCard(listOf(sets[i]), emptyMap(), onMuscles = {}) {} }
            }
        }
        ui.awaitUntil(10_000) { loadedPhotos() == 3 }
        screen.captureScreen("perf-workout-dark.png")
    }

    @Test fun changedResourceLoadsNewPhoto() {
        val first = exerciseCatalog[0].first
        val second = exerciseCatalog[1].first
        var resource by mutableStateOf(first)
        ui.setContent { DiaryTheme(ThemeMode.DARK) { ExerciseListPhoto(resource, 84.dp, 66.dp) } }
        val width = (84 * density).roundToInt()
        val height = (66 * density).roundToInt()
        ui.awaitUntil(10_000) { ExercisePhotoCache.cached(first, width, height) != null }
        resource = second
        ui.awaitUntil(10_000) { ExercisePhotoCache.cached(second, width, height) != null }
        ui.awaitUntil(10_000) { loadedPhotos() == 1 && placeholders() == 0 }
    }

    @Test fun undecodableResourceGivesNullAndIsNotCached() {
        val broken = R.drawable.ic_close
        val before = ExercisePhotoCache.decodes
        assertNull(ExercisePhotoCache.load(context, broken, 100, 100))
        assertNull(ExercisePhotoCache.cached(broken, 100, 100))
        assertEquals(before, ExercisePhotoCache.decodes)
        ui.setContent { DiaryTheme(ThemeMode.DARK) { ExerciseListPhoto(broken, 84.dp, 66.dp) } }
        ui.waitForIdle()
        assertEquals(1, placeholders())
    }
}
