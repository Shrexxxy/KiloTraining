package app.calorietraining

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class GlassCardStyleTest {
    @get:Rule val ui = createComposeRule()
    private val red = Color(0xFFE53935)
    private val blue = Color(0xFF1E88E5)

    @Test fun neutralCardIgnoresAccentAndTintedCardUsesItDark() = assertAccentUse(ThemeMode.DARK)

    @Test fun neutralCardIgnoresAccentAndTintedCardUsesItLight() = assertAccentUse(ThemeMode.LIGHT)

    private fun assertAccentUse(mode: ThemeMode) {
        val (neutral, neutralAgain, tintedRed, tintedBlue) = pixels(mode, null,
            { NeutralGlassCard(card) {} }, { NeutralGlassCard(card) {} },
            { TintedGlassCard(red, card) {} }, { TintedGlassCard(blue, card) {} })
        assertEquals("Нейтральная карточка стабильна", neutral, neutralAgain)
        assertNotEquals("Край и заливка зависят от цвета", tintedRed, tintedBlue)
        assertNotEquals("Тонированная отличается от нейтральной", neutral, tintedRed)
    }

    @Test fun glassCardFollowsStyleFromEnum() {
        val (neutral, tinted, viaNeutral, viaTinted) = pixels(ThemeMode.DARK, null,
            { NeutralGlassCard(card) {} }, { TintedGlassCard(red, card) {} },
            { WithGlassCardStyle(GlassCardStyle.Neutral) { GlassCard(red, card) {} } },
            { WithGlassCardStyle(GlassCardStyle.Tinted) { GlassCard(red, card) {} } })
        assertEquals(neutral, viaNeutral)
        assertEquals(tinted, viaTinted)
    }

    @Test fun homeUsesNeutralCards() = assertScreenStyle(GlassScreen.Home, neutral = true)

    @Test fun foodUsesNeutralCards() = assertScreenStyle(GlassScreen.Food, neutral = true)

    @Test fun profileUsesNeutralCards() = assertScreenStyle(GlassScreen.Profile, neutral = true)

    @Test fun trainingUsesTintedCards() = assertScreenStyle(GlassScreen.Training, neutral = false)

    @Test fun scanResultUsesNeutralCardRegardlessOfInheritedStyle() {
        val (underNeutral, underTinted) = pixels(ThemeMode.DARK, null,
            { ScanResultCardInStyle(GlassCardStyle.Neutral) },
            { ScanResultCardInStyle(GlassCardStyle.Tinted) })
        assertEquals(underNeutral, underTinted)
    }

    @Test fun neutralCardSignatureDoesNotTakeAccent() {
        val glass = Class.forName("app.calorietraining.GlassKt")
        val neutral = glass.declaredMethods.single { it.name.substringBefore('-') == "NeutralGlassCard" }
        assertEquals(
            listOf(Modifier::class.java, Function0::class.java, Boolean::class.javaPrimitiveType, Function2::class.java),
            neutral.parameterTypes.takeWhile { it != Composer::class.java },
        )
    }

    @Composable
    private fun ScanResultCardInStyle(style: GlassCardStyle) {
        Box(Modifier.size(176.dp, 120.dp)) {
            WithGlassCardStyle(style) { ScanResultCard("1234567890123", ScanOutcome.PHONE) }
        }
    }

    private fun assertScreenStyle(screen: GlassScreen, neutral: Boolean) {
        val (explicitNeutral, explicitTinted, byBackground) = pixels(ThemeMode.LIGHT, screen,
            { NeutralGlassCard(card) {} }, { TintedGlassCard(red, card) {} }, { GlassCard(red, card) {} })
        assertEquals(if (neutral) explicitNeutral else explicitTinted, byBackground)
    }

    @Test fun clickDisabledAndSemanticsAreKept() {
        var clicks = 0
        ui.setScreenshotContent(ThemeMode.DARK) {
            Column {
                NeutralGlassCard(Modifier.size(100.dp), onClick = { clicks++ }) {}
                TintedGlassCard(red, Modifier.size(100.dp), onClick = { clicks += 10 }, enabled = false) {}
                TintedGlassCard(blue, Modifier.size(100.dp)) {}
            }
        }
        val cards = ui.onAllNodesWithTag("glass-card")
        cards.assertCountEquals(3)
        cards[0].assertHasClickAction().assertIsEnabled().performClick()
        cards[1].assertHasClickAction().assertIsNotEnabled()
        cards[2].assertHasNoClickAction()
        assertEquals(1, clicks)
    }

    private enum class GlassScreen { Home, Food, Profile, Training }

    private val card = Modifier.size(100.dp, 80.dp)

    private fun pixels(
        mode: ThemeMode,
        screen: GlassScreen?,
        vararg cards: @Composable () -> Unit,
    ): List<List<Int>> {
        val row = @Composable { Row { cards.forEach { it() } } }
        val captured = ui.setScreenshotContent(mode) {
            Box(Modifier.fillMaxSize().background(Color(0xFF202124)), contentAlignment = Alignment.Center) {
                if (screen == null) row() else DiaryBackground(
                    home = screen == GlassScreen.Home,
                    food = screen == GlassScreen.Food,
                    profile = screen == GlassScreen.Profile,
                    training = screen == GlassScreen.Training,
                ) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { row() } }
            }
        }
        val nodes = ui.onAllNodesWithTag("glass-card")
        ui.awaitUntil(5_000) { nodes.fetchSemanticsNodes().size == cards.size }
        val bitmap = captured.captureScreen("glass-card-style.png")
        return cards.indices.map { i ->
            val b = nodes[i].fetchSemanticsNode().boundsInRoot
            listOf(.5f to .5f, .1f to .5f, .5f to .06f, .9f to .5f).map { (x, y) ->
                bitmap.getPixel((b.left + b.width * x).roundToInt(), (b.top + b.height * y).roundToInt())
            } + bitmap.getPixel(b.center.x.roundToInt(), b.top.roundToInt() + 1)
        }
    }
}
