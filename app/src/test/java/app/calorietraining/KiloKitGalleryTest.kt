package app.calorietraining

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.ceil

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp-mdpi")
class KiloKitGalleryTest(sectionName: String, modeName: String) {
    private val section = KiloKitSection.valueOf(sectionName)
    private val mode = ThemeMode.valueOf(modeName)
    @get:Rule val ui = createComposeRule()

    @Test fun captureSection() {
        val screen = ui.setScreenshotContent(mode) {
            Box(Modifier.testTag("gallery-sample").padding(16.dp)) {
                KiloKitSectionContent(section)
            }
        }
        ui.onNodeWithText(section.title).assertIsDisplayed()
        val menu = section == KiloKitSection.Menu
        val height = if (menu) {
            ui.onNodeWithText("Открыть меню").performClick()
            ui.onNodeWithTag("kilo-menu").assertIsDisplayed()
            340
        } else {
            ceil(ui.onNodeWithTag("gallery-sample").fetchSemanticsNode().boundsInWindow.bottom).toInt()
        }
        val name = "${section.name.lowercase()}-${mode.name.lowercase()}.png"
        File("build/screenshots/kilo-kit").mkdirs()
        val shot = screen.captureScreen("kilo-kit/$name", includePopups = menu, heightPx = height)
        try {
            assertEquals(393, shot.width)
        } finally {
            shot.recycle()
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}, {1}")
        fun cases(): List<Array<Any>> = KiloKitSection.entries.flatMap { section ->
            listOf(ThemeMode.DARK, ThemeMode.LIGHT).map { mode -> arrayOf<Any>(section.name, mode.name) }
        }
    }
}
