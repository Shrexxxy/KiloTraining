package app.calorietraining

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.printToString
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp", application = SlowReadApplication::class)
class HomeRecreationTest {
    private val releaseRead = CountDownLatch(1)

    @get:Rule(order = 0)
    val seed = object : TestWatcher() {
        override fun starting(description: Description) {
            val app = RuntimeEnvironment.getApplication()
            OnboardingSettings(app).skipped = true
            FoodStore(app).use { it.saveMeasurement(Measurement(LocalDate.now(), "82.4")) }
            SlowReadApplication.readGate = releaseRead
        }

        override fun finished(description: Description) {
            releaseRead.countDown()
            SlowReadApplication.readGate = null
        }
    }

    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    @Test fun loadBeforeRecreationShowsWeight() {
        awaitProgress()
        releaseRead.countDown()
        awaitWeight()
        ui.activityRule.scenario.recreate()
        awaitWeight()
    }

    @Test fun loadDuringRecreationShowsWeight() {
        awaitProgress()
        ui.activityRule.scenario.onActivity { activity ->
            activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    releaseRead.countDown()
                }
            })
        }
        ui.activityRule.scenario.recreate()
        awaitWeight()
    }

    @Test fun loadAfterRecreationShowsWeight() {
        releaseRead.countDown()
        awaitWeight()
        ui.onNodeWithText("Записать вес").performScrollTo().performClick()
        awaitReadout()
        repeat(2) { ui.onNodeWithContentDescription("Увеличить на 0,1").performClick() }

        val reload = CountDownLatch(1)
        SlowReadApplication.readGate = reload
        try {
            ui.activityRule.scenario.recreate()
            awaitProgress()
        } finally {
            reload.countDown()
        }
        awaitWeight()
        awaitReadout()
        assertEquals("82,6", ui.onNodeWithTag("weight-readout").fetchSemanticsNode()
            .config[SemanticsProperties.EditableText].text)
    }

    private fun awaitReadout() {
        ui.awaitUntil(10_000) { ui.onAllNodesWithTag("weight-readout").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun awaitProgress() {
        ui.awaitUntil(10_000) { ui.onNodeWithTag("loading").isDisplayed() }
    }

    private fun awaitWeight() {
        try {
            ui.awaitUntil(10_000) { ui.onAllNodesWithText("82,4 кг").fetchSemanticsNodes().isNotEmpty() }
        } catch (failure: ComposeTimeoutException) {
            println(ui.onNodeWithTag("diary-background").printToString())
            throw failure
        }
        ui.onNodeWithTag("loading").assertDoesNotExist()
    }
}
