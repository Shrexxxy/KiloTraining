package app.calorietraining

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowActivity
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class ScanCameraTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val app get() = RuntimeEnvironment.getApplication()
    private var launches = 0
    private var deliver: ((String?) -> Unit)? = null
    private val title = "Добавить · Обед"

    private val events = mutableListOf<FoodEvent>()
    private val outlines = mutableListOf<Boolean>()
    private lateinit var screenshot: ScreenCapture

    private fun showAddFood(granted: Boolean = true, theme: State<ThemeMode>? = null): FoodViewModel {
        if (granted) ui.grantCameraPermission()
        val model = FoodViewModel(app)
        val content: @Composable () -> Unit = {
            CompositionLocalProvider(LocalScanLauncher provides { onResult ->
                deliver = onResult
                ({ launches++ })
            }) {
                val state by model.uiState.collectAsState()
                FoodContent(state, { event ->
                    events += event
                    model.onEvent(event)
                })
            }
        }
        if (theme == null) ui.setContent(content)
        else screenshot = ui.setScreenshotContent({ theme.value }, content = content)
        ui.awaitUntil(10_000) { model.uiState.value.loaded }
        model.onEvent(FoodEvent.AddInMeal(Meal.LUNCH))
        ui.awaitUntil(10_000) { ui.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
        return model
    }

    @Test fun firstDenialShowsManualEntry() {
        val theme = mutableStateOf(ThemeMode.LIGHT)
        showAddFood(granted = false, theme = theme)
        denyFirstRequest(rationale = false)
        ui.onNodeWithText("Чтобы сканировать штрихкод, разрешите приложению доступ к камере. Можно ввести цифры штрихкода вручную")
            .assertIsDisplayed()
        ui.onNodeWithContentDescription("Назад").assertIsDisplayed().assertHasClickAction()
        ui.onNodeWithText("Разрешить доступ").assertIsDisplayed()
        barcodeField().assertIsDisplayed()
        val light = captureButtonFills(dark = false)
        ui.runOnIdle { theme.value = ThemeMode.DARK }
        val dark = captureButtonFills(dark = true)
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithText(title).assertIsDisplayed()
        assertEquals("Заливка кнопок доступа и поиска в светлой теме", listOf(true, false), light)
        assertEquals("Заливка кнопок доступа и поиска в тёмной теме", listOf(true, false), dark)
        assertEquals("Контур кнопки поиска в светлой и тёмной темах", listOf(true, true), outlines)
    }

    @Test fun denialWithoutDialogImmediatelyOffersSettings() {
        showAddFood(granted = false)
        val preferences = app.getSharedPreferences("camera_permission", Activity.MODE_PRIVATE)
        assertTrue(!preferences.contains("denied"))

        ui.onNodeWithContentDescription("Сканировать штрихкод").performClick()
        respond(permissionRequest().requestCode, granted = false, rationale = false)

        ui.onNodeWithText("Открыть настройки").assertIsDisplayed()
        assertTrue(preferences.getBoolean("denied", false))
        assertEquals(0, launches)
    }

    @Test fun firstDenialInDialogWithRationaleOffersRetry() {
        showAddFood(granted = false)
        denyFirstRequest(rationale = true)
        ui.onNodeWithText("Разрешить доступ").assertIsDisplayed().assertHasClickAction()
    }

    @Test fun validManualBarcodeOpensProductFromTheSameLookup() {
        val code = "4607001771159"
        FoodStore(app).use { it.saveMyProduct(MyProduct(name = "Йогурт", barcode = code, energy = "120")) }
        val model = showAddFood(granted = false)
        denyFirstRequest()
        barcodeField().performTextInput(code)
        ui.onNodeWithText("Найти").performClick()
        ui.awaitUntil(10_000) { !model.uiState.value.scanning && model.uiState.value.draft?.barcode == code }
        assertEquals(listOf(FoodEvent.Barcode(code)), events.filterIsInstance<FoodEvent.Barcode>())
        assertEquals(code, model.uiState.value.draft?.barcode)
        assertTrue(model.uiState.value.portionDay != null)
        ui.onNodeWithText("Вес порции, г").assertIsDisplayed()
        ui.onNodeWithText("Йогурт").assertIsDisplayed()
        assertEquals(0, launches)
    }

    @Test fun invalidManualBarcodeShowsInlineErrorWithoutSendingEvent() {
        val model = showAddFood(granted = false)
        denyFirstRequest()
        val before = events.toList()
        barcodeField().performTextInput("123")
        ui.onNodeWithText("Найти").performClick()
        ui.onNodeWithText("Проверьте цифры штрихкода").assertIsDisplayed()
        assertEquals(before, events)
        assertTrue(model.uiState.value.scanning)
        barcodeField().performTextReplacement("1234")
        ui.onNodeWithText("Проверьте цифры штрихкода").assertDoesNotExist()
    }

    @Test fun permanentDenialOpensAppSettingsAndChecksPermissionOnReturn() {
        showAddFood(granted = false)
        val first = denyFirstRequest()
        ui.onNodeWithText("Разрешить доступ").performClick()
        val second = permissionRequest()
        assertNotSame(first, second)
        denyInDialog(second.requestCode, rationale = false)
        ui.onNodeWithText("Открыть настройки").assertIsDisplayed().performClick()
        val intent = requireNotNull(shadowOf(app).nextStartedActivity)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
        assertEquals("package:" + app.packageName, intent.dataString)
        assertEquals(0, launches)

        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        ui.onNodeWithText("Открыть настройки").assertIsDisplayed()
        assertEquals(0, launches)

        ui.onNodeWithText("Открыть настройки").performClick()
        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        ui.grantCameraPermission()
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        ui.awaitUntil(10_000) { launches == 1 }
        ui.onNodeWithText("Нет доступа к камере").assertDoesNotExist()
    }

    @Test fun retryRequestsPermissionAndOpensCameraOnceGranted() {
        showAddFood(granted = false)
        val first = denyFirstRequest()
        ui.onNodeWithText("Разрешить доступ").performClick()
        val second = permissionRequest()
        assertNotSame(first, second)
        respond(second.requestCode, granted = true)
        ui.awaitUntil(10_000) { launches == 1 }
        ui.onNodeWithText("Нет доступа к камере").assertDoesNotExist()
        assertEquals(1, launches)
    }

    @Test fun retryWithoutSystemDialogOpensAppSettings() {
        showAddFood(granted = false)
        denyFirstRequest()
        startedActions()
        ui.onNodeWithText("Разрешить доступ").performClick()
        // Отказ без окна: разрешение запрещено навсегда вне приложения, система отвечает сразу.
        respond(permissionRequest().requestCode, granted = false, rationale = false)

        assertTrue("Нажатие не открыло настройки", startedActions().contains(Settings.ACTION_APPLICATION_DETAILS_SETTINGS))
        assertEquals(0, launches)
    }

    @Test fun retryWithoutDeniedFlagAndSystemDialogOpensAppSettings() {
        showAddFood(granted = false)
        denyFirstRequest()
        app.getSharedPreferences("camera_permission", Activity.MODE_PRIVATE).edit().remove("denied").commit()
        startedActions()
        ui.onNodeWithText("Разрешить доступ").performClick()
        respond(permissionRequest().requestCode, granted = false, rationale = false)

        assertTrue("Нажатие не открыло настройки", startedActions().contains(Settings.ACTION_APPLICATION_DETAILS_SETTINGS))
    }

    @Test fun retryWithSystemDialogKeepsRetryAndDoesNotOpenSettings() {
        showAddFood(granted = false)
        denyFirstRequest()
        startedActions()
        ui.onNodeWithText("Разрешить доступ").performClick()
        denyInDialog(permissionRequest().requestCode, rationale = true)

        ui.onNodeWithText("Разрешить доступ").assertIsDisplayed()
        assertTrue(!startedActions().contains(Settings.ACTION_APPLICATION_DETAILS_SETTINGS))
    }
    /** Действия всех запущенных с прошлого вызова активностей; очередь при этом сбрасывается. */
    private fun startedActions() = generateSequence { shadowOf(app).nextStartedActivity }.mapNotNull { it.action }.toList()

    private fun barcodeField() = ui.onNode(hasText("Штрихкод") and hasSetTextAction())

    private fun captureButtonFills(dark: Boolean): List<Boolean> {
        val suffix = if (dark) "dark" else "light"
        val primary = diaryColorScheme(dark).primary.toArgb()
        val shot = screenshot.captureScreen("scan-camera-denied-$suffix.png")
        try {
            outlines += hasOutline(shot, "Найти", primary)
            return listOf("Разрешить доступ", "Найти").map { label ->
                buttonInterior(shot, label) == primary
            }
        } finally {
            shot.recycle()
        }
    }

    private fun hasOutline(shot: Bitmap, label: String, color: Int): Boolean {
        val bounds = ui.onNode(hasText(label) and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val left = bounds.left.toInt()
        return (left - 2..left + 6).any {
            val pixel = shot.getPixel(it, bounds.center.y.toInt())
            listOf(16, 8, 0).all { shift -> Math.abs((pixel shr shift and 0xFF) - (color shr shift and 0xFF)) <= 32 }
        }
    }

    private fun buttonInterior(shot: Bitmap, label: String): Int {
        val bounds = ui.onNode(hasText(label) and hasClickAction()).fetchSemanticsNode().boundsInRoot
        return shot.getPixel((bounds.left + bounds.width / 4).toInt(), bounds.center.y.toInt())
    }

    private fun permissionRequest(): ShadowActivity.PermissionsRequest {
        ui.waitForIdle()
        return requireNotNull(shadowOf(ui.activity).lastRequestedPermission) { "Не запрошен доступ к камере" }.also {
            assertEquals(listOf(Manifest.permission.CAMERA), it.requestedPermissions.toList())
        }
    }

    private fun denyFirstRequest(rationale: Boolean = true): ShadowActivity.PermissionsRequest {
        ui.onNodeWithContentDescription("Сканировать штрихкод").performClick()
        val first = permissionRequest()
        assertEquals(0, launches)
        denyInDialog(first.requestCode, rationale)
        ui.onNodeWithText("Нет доступа к камере").assertIsDisplayed()
        return first
    }

    private fun denyInDialog(requestCode: Int, rationale: Boolean) {
        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        respond(requestCode, granted = false, rationale = rationale)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    private fun respond(requestCode: Int, granted: Boolean, rationale: Boolean = false) {
        if (granted) ui.grantCameraPermission()
        ui.runOnUiThread {
            shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(Manifest.permission.CAMERA, rationale)
            val result = Intent()
                .putExtra("android.content.pm.extra.REQUEST_PERMISSIONS_NAMES", arrayOf(Manifest.permission.CAMERA))
                .putExtra("android.content.pm.extra.REQUEST_PERMISSIONS_RESULTS",
                    intArrayOf(if (granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED))
            // Системный результат снимает в Activity блокировку следующего запроса разрешения.
            shadowOf(ui.activity).internalCallDispatchActivityResult(
                "@android:requestPermissions:", requestCode, Activity.RESULT_OK, result,
            )
        }
    }

    private fun scan() {
        ui.onNodeWithContentDescription("Сканировать штрихкод").performClick()
        ui.awaitUntil(10_000) { launches == 1 }
        ui.waitForIdle()
    }

    @Test fun barcodeButtonOpensCameraAtOnce() {
        showAddFood()
        scan()
        assertEquals(1, launches)
        ui.onNodeWithText("Нет доступа к камере").assertDoesNotExist()
        ui.onNodeWithText("Цифры штрихкода").assertDoesNotExist()
        ui.onNodeWithText("Открыть камеру").assertDoesNotExist()
        ui.onNodeWithText("Штрихкод продукта").assertDoesNotExist()
    }

    @Test fun closedCameraReturnsToAddFoodSilently() {
        val model = showAddFood()
        scan()
        ui.runOnIdle { requireNotNull(deliver)(null) }
        ui.awaitUntil(10_000) { !model.uiState.value.scanning }
        ui.onNodeWithText(title).assertIsDisplayed()
        ui.onNodeWithText("Нужен штрихкод с упаковки").assertDoesNotExist()
        assertEquals(1, launches)
        assertEquals(null, model.uiState.value.error)
        FoodStore(app).use { assertEquals(emptyList<FoodEntry>(), it.entries(java.time.LocalDate.now())) }
    }

    @Test fun notProductCodeReturnsWithMessage() {
        val model = showAddFood()
        scan()
        ui.runOnIdle { requireNotNull(deliver)("123") }
        ui.awaitUntil(10_000) { !model.uiState.value.scanning }
        ui.onNodeWithText(title).assertIsDisplayed()
        ui.onNodeWithText("Нужен штрихкод с упаковки").assertIsDisplayed()
        assertEquals(1, launches)
    }

    @Test fun recipeIngredientScanOpensCameraAtOnce() {
        ui.grantCameraPermission()
        val state = mutableStateOf(FoodUiState(recipe = Recipe(name = "Суп"), draft = FoodDraft(weighted = true)))
        ui.setContent {
            CompositionLocalProvider(LocalScanLauncher provides { onResult ->
                deliver = onResult
                ({ launches++ })
            }) {
                FoodContent(state.value, { if (it == FoodEvent.Scan) state.value = state.value.copy(scanning = true) })
            }
        }
        ui.onNodeWithText("Сканировать штрихкод").performClick()
        ui.awaitUntil(10_000) { launches == 1 }
        assertNotNull(deliver)
        ui.onNodeWithText("Цифры штрихкода").assertDoesNotExist()
    }
}
