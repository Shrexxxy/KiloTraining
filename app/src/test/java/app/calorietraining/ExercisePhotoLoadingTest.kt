package app.calorietraining

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.util.TypedValue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import java.io.InputStream
import java.time.LocalDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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

    private class GatedPhotoContext(
        base: Context,
        resource: Int,
        requested: CountDownLatch,
        release: CountDownLatch,
    ) : ContextWrapper(base) {
        @Suppress("DEPRECATION")
        private val gatedResources = object : Resources(base.assets, base.resources.displayMetrics, base.resources.configuration) {
            override fun openRawResource(id: Int, value: TypedValue): InputStream {
                if (id == resource) {
                    requested.countDown()
                    check(release.await(30, TimeUnit.SECONDS))
                }
                return base.resources.openRawResource(id, value)
            }
        }

        override fun getResources(): Resources = gatedResources
    }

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
        val exercise = exerciseCatalog.first()
        val neighbor = ui.onNodeWithText(exerciseCatalog[1].name, useUnmergedTree = true)
        val row = hasParent(hasAnyDescendant(hasText(exercise.name)))
        val placeholder = ui.onNode(row and hasTestTag("photoPlaceholder"), useUnmergedTree = true)
        val loaded = row and hasTestTag("exercisePhoto")
        val photo = ui.onNode(loaded, useUnmergedTree = true)
        val requested = CountDownLatch(1)
        val release = CountDownLatch(1)
        val width = (84 * density).roundToInt()
        val height = (66 * density).roundToInt()
        assertNull(ExercisePhotoCache.cached(exercise.second, width, height))

        try {
            val screen = ui.setScreenshotContent(ThemeMode.DARK, training = true) {
                val base = LocalContext.current
                val gated = remember(base) { GatedPhotoContext(base, exercise.second, requested, release) }
                CompositionLocalProvider(LocalContext provides gated) { ExercisePicker({}, {}) }
            }

            ui.awaitUntil(10_000) { requested.count == 0L }
            // Соседние фото могут загрузиться раньше, пока первая строка ещё показывает заглушку.
            ui.awaitUntil(10_000) { loadedPhotos() > 0 && placeholders() == 1 }
            ui.onNodeWithText(exercise.name).assertExists()
            // Сохраняем геометрию из одного снимка дерева до замены узла.
            val pending = placeholder.fetchSemanticsNode()
            assertEquals(width, pending.size.width)
            assertEquals(height, pending.size.height)
            val placeholderBounds = pending.boundsInRoot
            val neighborBounds = neighbor.fetchSemanticsNode().boundsInRoot
            photo.assertDoesNotExist()
            release.countDown()

            ui.awaitUntil(10_000) {
                placeholders() == 0 && ui.onAllNodes(loaded, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(placeholderBounds, photo.assertWidthIsEqualTo(84.dp).assertHeightIsEqualTo(66.dp)
                .fetchSemanticsNode().boundsInRoot)
            assertEquals(neighborBounds, neighbor.fetchSemanticsNode().boundsInRoot)
            placeholder.assertDoesNotExist()
            screen.captureScreen("catalog-first-photo-loaded.png").recycle()
        } finally {
            release.countDown()
        }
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
                Column(Modifier.padding(8.dp)) { ExerciseCard(sets, emptyMap(), "Сегодня", onMuscles = {}) {} }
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
                names.forEachIndexed { i, _ -> ExerciseCard(listOf(sets[i]), emptyMap(), "Сегодня", onMuscles = {}) {} }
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
