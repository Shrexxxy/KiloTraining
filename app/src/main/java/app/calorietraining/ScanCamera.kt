package app.calorietraining

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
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

/** Открывает камеру один раз, пока включён режим сканирования, и передаёт результат в события питания. */
@Composable
internal fun ScanCamera(onEvent: (FoodEvent) -> Unit) {
    val open = LocalScanLauncher.current { code ->
        onEvent(when {
            code == null -> FoodEvent.Close
            validBarcode(code) -> FoodEvent.Barcode(code)
            else -> FoodEvent.BadBarcode
        })
    }
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened) {
            opened = true
            open()
        }
    }
}
