package app.calorietraining

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Карточка найденного по штрихкоду товара; для ненайденного открывается страница ввода с упаковки. */
@Composable
internal fun ScanResultCard(code: String, outcome: ScanOutcome) {
    val message = when (outcome) {
        ScanOutcome.PHONE -> "Сохранено на телефоне"
        ScanOutcome.SERVER -> "Найдено в вашей базе"
        ScanOutcome.CATALOG -> "Найдено в Open Food Facts"
        ScanOutcome.MISSING, ScanOutcome.NO_ENERGY, ScanOutcome.UNAVAILABLE -> return
    }
    GlassCard(MaterialTheme.colorScheme.onSurfaceVariant, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Штрихкод $code", style = MaterialTheme.typography.titleMedium)
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
