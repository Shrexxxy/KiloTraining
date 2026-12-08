package app.calorietraining

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

/** Готовит запуск камеры и отдаёт функцию «открыть»; в тестах подменяется, чтобы не трогать настоящую камеру. */
internal typealias ScanLauncher = @Composable (onResult: (String?) -> Unit) -> (() -> Unit)

internal val LocalScanLauncher = staticCompositionLocalOf<ScanLauncher> { { onResult -> systemScanLauncher(onResult) } }

@Composable
private fun systemScanLauncher(onResult: (String?) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ScanContract()) { onResult(it.contents) }
    return {
        launcher.launch(ScanOptions().setDesiredBarcodeFormats(listOf("EAN_8", "EAN_13", "UPC_A", "UPC_E", "ITF"))
            .setBeepEnabled(false).setOrientationLocked(true).setPrompt("Наведите камеру на штрихкод"))
    }
}

private enum class ScanStep {
    START, REQUESTING, RETRY, RETRYING, SETTINGS, OPENED;

    val showManualEntry get() = this == RETRY || this == RETRYING || this == SETTINGS
}

/** Запрашивает доступ и возвращает true, пока вместо экрана питания показан ручной ввод. */
@Composable
internal fun ScanCamera(busy: Boolean, onEvent: (FoodEvent) -> Unit): Boolean {
    val activity = checkNotNull(LocalActivity.current)
    val permission = Manifest.permission.CAMERA
    val preferences = activity.getSharedPreferences("camera_permission", Context.MODE_PRIVATE)
    val open = LocalScanLauncher.current { code ->
        onEvent(when {
            code == null -> FoodEvent.Close
            validBarcode(code) -> FoodEvent.Barcode(code)
            else -> FoodEvent.BadBarcode
        })
    }
    var step by rememberSaveable { mutableStateOf(ScanStep.START) }
    var pausedDuringRequest by rememberSaveable { mutableStateOf(false) }
    fun hasPermission() = activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    fun openCamera() {
        if (step == ScanStep.OPENED) return
        step = ScanStep.OPENED
        preferences.edit().remove("denied").apply()
        open()
    }

    fun openSettings() {
        activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${activity.packageName}".toUri()))
    }

    val permissionContract = remember { ActivityResultContracts.RequestPermission() }
    val request = rememberLauncherForActivityResult(permissionContract) { granted ->
        if (granted && hasPermission()) {
            openCamera()
        } else {
            val alreadyDenied = preferences.getBoolean("denied", false)
            val showRationale = activity.shouldShowRequestPermissionRationale(permission)
            val pressedByUser = step == ScanStep.RETRYING
            step = if (showRationale || (pausedDuringRequest && !alreadyDenied)) {
                ScanStep.RETRY
            } else {
                ScanStep.SETTINGS
            }
            preferences.edit().putBoolean("denied", true).apply()
            // Система ответила отказом без окна (запрет выставлен вне приложения): нажатие не должно пропасть.
            if (pressedByUser && !pausedDuringRequest && step == ScanStep.SETTINGS) openSettings()
        }
    }
    fun launchPermissionRequest(nextStep: ScanStep) {
        pausedDuringRequest = false
        step = nextStep
        request.launch(permission)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        // Системный диалог ставит Activity на паузу, а автоматический отказ — нет.
        if (step == ScanStep.REQUESTING || step == ScanStep.RETRYING) pausedDuringRequest = true
    }
    LaunchedEffect(Unit) {
        if (step == ScanStep.START) {
            if (hasPermission()) openCamera()
            else launchPermissionRequest(ScanStep.REQUESTING)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!busy && step.showManualEntry && hasPermission()) openCamera()
    }

    if (!step.showManualEntry) return false
    val settings = step == ScanStep.SETTINGS
    CameraDeniedScreen(
        settings = settings,
        enabled = !busy && step != ScanStep.RETRYING,
        onBack = { onEvent(FoodEvent.Close) },
        onPermission = {
            if (settings) {
                openSettings()
            } else if (step == ScanStep.RETRY) {
                launchPermissionRequest(ScanStep.RETRYING)
            }
        },
        onBarcode = { onEvent(FoodEvent.Barcode(it)) },
    )
    return true
}

@Composable
private fun CameraDeniedScreen(
    settings: Boolean,
    enabled: Boolean,
    onBack: () -> Unit,
    onPermission: () -> Unit,
    onBarcode: (String) -> Unit,
) {
    var barcode by rememberSaveable { mutableStateOf("") }
    var invalid by rememberSaveable { mutableStateOf(false) }
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).imePadding().padding(horizontal = 20.dp)) {
            ScreenHeader("Нет доступа к камере", onBack = onBack, backEnabled = enabled)
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Чтобы сканировать штрихкод, разрешите приложению доступ к камере. Можно ввести цифры штрихкода вручную")
                Button(onClick = onPermission, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                    Text(if (settings) "Открыть настройки" else "Разрешить доступ")
                }
                DiaryTextField(
                    value = barcode,
                    onValueChange = { value ->
                        val digits = value.filter { it in '0'..'9' }
                        if (barcode != digits) invalid = false
                        barcode = digits
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    label = { Text("Штрихкод") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = invalid,
                    supportingText = if (invalid) {
                        { Text("Проверьте цифры штрихкода") }
                    } else null,
                )
                OutlinedButton(
                    onClick = {
                        invalid = !validBarcode(barcode)
                        if (!invalid) onBarcode(barcode)
                    },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                ) { Text("Найти") }
            }
        }
    }
}
