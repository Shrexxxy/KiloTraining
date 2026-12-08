package app.calorietraining
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class MvpScreenTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()
    fun node(t: String) = ui.onNodeWithText(t)
    fun waitText(t: String) {
        try { ui.awaitUntil(10000) { ui.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() } }
        catch (e: ComposeTimeoutException) { throw AssertionError("Missing $t: " + ui.onRoot().printToString(),e) }
    }

    @Test fun scannerLaunchLocksOrientation() {
        node("Питание").performClick()
        waitText("Завтрак")
        ui.addInMeal(Meal.BREAKFAST)
        ui.grantCameraPermission()
        ui.onNodeWithContentDescription("Сканировать штрихкод").performClick()
        ui.awaitUntil(10_000) { org.robolectric.Shadows.shadowOf(ui.activity).peekNextStartedActivityForResult() != null }
        val intent = org.robolectric.Shadows.shadowOf(ui.activity).nextStartedActivityForResult.intent
        org.junit.Assert.assertTrue(intent.getBooleanExtra("SCAN_ORIENTATION_LOCKED", false))
    }

    @Test fun scannerActivityDeclaresPortraitOrientation() {
        val component = android.content.ComponentName(ui.activity, com.journeyapps.barcodescanner.CaptureActivity::class.java)
        val info = ui.activity.packageManager.getActivityInfo(component, 0)
        org.junit.Assert.assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, info.screenOrientation)
    }

    @Test fun opensScanner() {
        node("Питание").performClick()
        waitText("Завтрак")
        ui.addInMeal(Meal.BREAKFAST)
        ui.grantCameraPermission()
        ui.onNodeWithContentDescription("Сканировать штрихкод").performClick()
        ui.awaitUntil(10_000) { org.robolectric.Shadows.shadowOf(ui.activity).peekNextStartedActivityForResult() != null }
        val started = org.robolectric.Shadows.shadowOf(ui.activity).nextStartedActivityForResult
        org.junit.Assert.assertTrue(started.intent.component!!.className.contains("CaptureActivity"))
        node("Цифры штрихкода").assertDoesNotExist()
        node("Открыть камеру").assertDoesNotExist()
    }
    @Test fun scanCallbackAddsCachedPortion() {
        node("Питание").performClick()
        waitText("Завтрак")
        FoodStore(ui.activity.application).use { it.cacheProduct("12345678",Product("Йогурт","120")) }
        ui.addInMeal(Meal.BREAKFAST)
        ui.grantCameraPermission()
        ui.onNodeWithContentDescription("Сканировать штрихкод").performClick()
        ui.deliverScan("12345678")
        waitText("Вес порции, г")
        node("Вес порции, г").performTextInput("75")
        node("Добавить").performClick()
        node("Сохранить").performClick()
        waitText("90")
    }

    @Test fun savesAndEditsSet() {
        ui.onNode(hasText("Тренировки") and isSelectable()).performClick()
        val start = hasText("Начать тренировку") and isEnabled()
        ui.awaitUntil(10_000) { ui.onAllNodes(start).fetchSemanticsNodes().isNotEmpty() }
        node("Начать тренировку").performClick()
        node("Без шаблона").performClick()
        waitText("+ Добавить упражнение")
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("+ Добавить упражнение"))
        node("+ Добавить упражнение").performClick()
        node("Название упражнения").performTextInput("Жим лёжа")
        ui.onNodeWithContentDescription("Вес, кг").performTextInput("40")
        ui.onNodeWithContentDescription("Повторы").performTextInput("12")
        node("Записать подход").assertIsDisplayed().performClick()
        waitText("40 кг × 12")
        node("40 кг × 12").performClick()
        ui.onNodeWithContentDescription("Повторы").performTextReplacement("9")
        node("Сохранить изменения").assertIsDisplayed().performClick()
        waitText("40 кг × 9")
    }
}
