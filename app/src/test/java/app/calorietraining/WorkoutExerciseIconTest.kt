package app.calorietraining

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp-xhdpi")
class WorkoutExerciseIconTest {
    @get:Rule val ui = createComposeRule()

    private val examples = mapOf(
        "Жим штанги лёжа" to "bench_press",
        "Тяга горизонтального блока" to "seated_row",
        "Отжимания на брусьях на грудь" to "chest_dip",
        "Выпады с гантелями" to "walking_lunge",
        "Подъём штанги на бицепс" to "bicep_curl",
        "Подъём гантелей на бицепс поочерёдно" to "bicep_curl",
        "Разводка гантелей на наклонной скамье" to "incline_cable_fly",
        "Выпады со штангой" to "reverse_lunge",
        "Разведение ног в тренажёре" to "hip_abduction_machine",
        "Жим в тренажёре на плечи" to "machine_shoulder_press",
        "Сведение рук в тренажёре" to "pec_deck",
        "Тяга вертикального блока" to "wide_grip_lat_pulldown",
    )
    private val customName = "Моё упражнение"

    @Test fun allCanonicalExercisesResolveByNameToPackagedDrawables() {
        val app = RuntimeEnvironment.getApplication()
        assertEquals(80, exerciseCatalog.size)
        val illustrations = exerciseCatalog.asReversed().map { exercise ->
            val resource = requireNotNull(workoutExerciseIconResource(exercise.name)) { exercise.name }
            assertEquals("drawable", app.resources.getResourceTypeName(resource))
            assertTrue(app.getDrawable(resource)!!.intrinsicWidth > 0)
            resource
        }
        assertEquals(79, illustrations.toSet().size)
        for ((name, slug) in examples) {
            val resource = requireNotNull(workoutExerciseIconResource(name))
            assertEquals("wg_$slug", app.resources.getResourceEntryName(resource))
        }
        assertEquals(workoutExerciseIconResource("Жим штанги лёжа"), workoutExerciseIconResource("  ЖИМ ШТАНГИ ЛЕЖА "))
        for (name in listOf(customName, "", "   ", "Жим штанги", "Отведение ноги в кроссовере")) {
            assertNull(workoutExerciseIconResource(name))
        }
    }

    @Test fun lightThemeUsesReadableTintWithTransparentBackgroundOffline() =
        checkAppearance(ThemeMode.LIGHT, "workout-guide-icons-light.png")

    @Test fun darkThemeUsesReadableTintWithTransparentBackgroundOffline() =
        checkAppearance(ThemeMode.DARK, "workout-guide-icons-dark.png")

    private fun checkAppearance(theme: ThemeMode, file: String) {
        val app = RuntimeEnvironment.getApplication()
        val connectivity = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        shadowOf(connectivity).setActiveNetworkInfo(null)
        assertNull(connectivity.activeNetwork)

        val names = examples.keys + customName + ""
        var tint = 0
        var background = 0
        val screen = ui.setScreenshotContent(theme, training = true) {
            tint = MaterialTheme.colorScheme.onSurface.toArgb()
            val surface = MaterialTheme.colorScheme.surface
            background = surface.toArgb()
            Column(Modifier.fillMaxWidth().background(surface).padding(16.dp)) {
                for (name in names) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WorkoutExerciseIcon(name)
                        Text(name.ifBlank { "Пустое название" })
                    }
                }
            }
        }
        val descriptions = names.map { it.ifBlank { "Упражнение" } }
        ui.awaitUntil(5_000) {
            descriptions.all { ui.onAllNodesWithContentDescription(it).fetchSemanticsNodes().size == 1 }
        }
        val bitmap = screen.captureScreen(file, heightPx = (620 * app.resources.displayMetrics.density).toInt())
        for (description in descriptions) {
            val node = ui.onNodeWithContentDescription(description)
                .assertIsDisplayed().assertWidthIsEqualTo(40.dp).assertHeightIsEqualTo(40.dp)
            val bounds = node.fetchSemanticsNode().boundsInRoot
            val left = bounds.left.toInt()
            val top = bounds.top.toInt()
            val width = bounds.width.toInt()
            val height = bounds.height.toInt()
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, left, top, width, height)
            assertTrue("Цвет темы должен быть контрастным", ColorUtils.calculateContrast(tint, background) >= 3.0)
            assertEquals("Прозрачный угол для $description", background, pixels.first())
            assertTrue(
                "Контраст иллюстрации для $description",
                pixels.count { ColorUtils.calculateContrast(it, background) >= 3.0 } >= 3,
            )
        }
    }
}
