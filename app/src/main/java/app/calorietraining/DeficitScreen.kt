package app.calorietraining

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import kotlin.math.roundToInt

@Composable
internal fun WeekCard(history: DeficitHistory, openQuestionnaire: () -> Unit, openHistory: () -> Unit) {
    val week = history.week
    GlassCard(MaterialTheme.colorScheme.outlineVariant, Modifier.fillMaxWidth(),
        onClick = if (history.hasProfileAndWeight) openHistory else openQuestionnaire) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Неделя", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            when {
                !history.hasProfileAndWeight -> Text("Заполните анкету и вес, чтобы считать дефицит")
                week.foodDays == 0 -> Text("За неделю нет записей еды")
                else -> DeficitSummary(week, compact = true)
            }
            week.workoutCalories?.let { Text("Тренировки ≈ ${it.toBigDecimal().kcalText()}, уже учтены в норме",
                style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
internal fun DeficitScreen(history: DeficitHistory?, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).safeDrawingPadding()) {
        ScreenHeader("Дефицит по дням", onBack)
        if (history != null) LazyColumn(
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                GlassCard(MaterialTheme.colorScheme.outlineVariant, Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("7 дней", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        DeficitSummary(history.week)
                        HorizontalDivider()
                        Text("30 дней", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        DeficitSummary(history.month)
                    }
                }
            }
            items(history.days, key = { it.day.toEpochDay() }) { day -> DeficitRow(day) }
        }
    }
}

@Composable
private fun DeficitSummary(totals: DeficitTotals, compact: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val deficit = totals.deficit
        Text(when {
            totals.foodDays == 0 -> "Нет записей еды"
            deficit == null -> "Дефицит неизвестен"
            deficit.signum() > 0 -> "Дефицит ${deficit.kcalText()}"
            else -> "Профицит ${deficit.abs().kcalText()}"
        }, fontWeight = FontWeight.SemiBold)
        totals.fatGrams?.let { Text("Жира ушло ≈ ${it.toBigDecimal().ringNumber()} г") }
        Text(if (compact) "Белок в норме ${totals.proteinMet} из ${totals.proteinDays} дней"
            else "Норма белка выполнена ${totals.proteinMet} из ${totals.proteinDays} дней",
            style = MaterialTheme.typography.bodySmall)
        Text("Всего белка ${totals.proteinGrams.display()} г", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun DeficitRow(day: DeficitDay) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(day.day.caption(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (day.eaten == null) Text("нет записей", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DeficitCell("Съедено", day.eaten?.ringNumber())
            DeficitCell("Поддержание", day.maintenance?.toBigDecimal()?.ringNumber(), weight = 1.2f)
            DeficitCell("Дефицит", day.deficit?.let {
                val sign = if (it.signum() < 0) "−" else "+"
                "$sign${it.abs().ringNumber()}"
            })
            DeficitCell("Тренировка", day.workoutCalories?.let { "≈ ${it.roundToInt()}" })
        }
        HorizontalDivider(Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun RowScope.DeficitCell(label: String, value: String?, weight: Float = 1f) {
    Box(Modifier.weight(weight)) {
        if (value != null) Column(Modifier.clearAndSetSemantics { contentDescription = "$label $value ккал" }) {
            Text(label, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("$value\u00a0ккал", style = MaterialTheme.typography.bodySmall)
        } else if (label == "Поддержание") {
            Text("Поддержание неизвестно", style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun BigDecimal.kcalText() = "${ringNumber()} ккал"
