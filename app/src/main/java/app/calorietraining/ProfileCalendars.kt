package app.calorietraining

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.math.RoundingMode.HALF_UP
import kotlin.math.abs

@Composable
internal fun ProfileDeficitCalendar(period: ProfilePeriod, data: ProfileCalendarStats, page: (Int) -> Unit, onOpenHistory: (() -> Unit)?) {
    val days = remember(data.deficitDays) { data.deficitDays.associateBy(DeficitDay::day) }
    val totals = remember(data.deficitDays) { data.deficitDays.totals() }
    val today = data.stats.end
    val deficit = totals.deficit
    ProfileBlock("Итог за период") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(deficit?.let { "${it.balanceAmount()} ккал" } ?: "—", style = MaterialTheme.typography.titleLarge,
                color = deficit?.let { balanceColor(it) } ?: MaterialTheme.colorScheme.onSurface)
            totals.fatGrams?.let { ChipValue(fatEstimate(it), LocalNutrientColors.current.fat) }
        }
        if (deficit != null) ChartLabel("от поддержания")
        GoalDeltaText(totals.goalDelta)
        if (today == data.window.start && period == ProfilePeriod.WEEK) ChartLabel("Итог появится завтра")
    }
    Spacer(Modifier.height(12.dp))
    ProfileBlock("Календарь дефицита") {
        PeriodCalendar(period, data.window, today, Modifier.testTag("deficit-calendar"), onPage = page) { date ->
            DeficitCalendarCell(date, today, days[date])
        }
        CalendarLegend(
            "дефицит" to balanceColor(1.toBigDecimal()),
            "выше цели" to LocalNutrientColors.current.fat,
            "профицит" to balanceColor((-1).toBigDecimal()),
            "нет данных" to MaterialTheme.colorScheme.surfaceContainerHighest,
        )
        if (onOpenHistory != null) TextButton(onClick = onOpenHistory) { Text("Дефицит по дням") }
    }
}

internal fun fatEstimate(grams: Int): String {
    val magnitude = abs(grams)
    val sign = if (grams < 0) "+" else ""
    val amount = if (magnitude < 1000) "$magnitude г"
        else "${magnitude.toBigDecimal().movePointLeft(3).setScale(1, HALF_UP).display()} кг"
    return "≈ $sign$amount жира"
}

@Composable
internal fun ProfileProteinCalendar(period: ProfilePeriod, data: ProfileCalendarStats, page: (Int) -> Unit) {
    val days = remember(data.deficitDays) { data.deficitDays.associateBy(DeficitDay::day) }
    val totals = remember(data.deficitDays) { data.deficitDays.totals() }
    val color = LocalNutrientColors.current.protein
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    val below = lerp(empty, color, .30f)
    val today = data.stats.end
    ProfileBlock("Белок в норме") {
        Text(if (totals.proteinDays == 0) "—" else "${totals.proteinMet} из ${totals.proteinDays} дней",
            style = MaterialTheme.typography.titleLarge, color = if (totals.proteinDays == 0) Color.Unspecified else color)
        PeriodCalendar(period, data.window, today, onPage = page) { date ->
            val day = days[date]
            val goal = day?.proteinGoal
            when {
                date == today -> PeriodCalendarCell("день не завершён", Color.Transparent)
                day?.eaten == null -> PeriodCalendarCell("нет записей еды", empty)
                goal == null -> PeriodCalendarCell("норма белка неизвестна", empty)
                day.proteinGrams >= goal.toBigDecimal() -> PeriodCalendarCell("белок в норме", color)
                else -> PeriodCalendarCell("белка меньше нормы", below)
            }
        }
        CalendarLegend("норма" to color, "меньше нормы" to below, "нет данных" to empty)
    }
}

@Composable
internal fun ProfileWeightCalendar(
    period: ProfilePeriod, data: ProfileCalendarStats, records: List<Measurement>, page: (Int) -> Unit,
) {
    val weights = remember(records) {
        records.mapNotNull { m -> m.weight.amount()?.let { m.day to it } }.toMap()
    }
    val today = data.stats.end
    val color = LocalNutrientColors.current.fat
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    if (weights.size >= 2) {
        val change = weights.values.first() - weights.values.last()
        val signed = when (change.signum()) {
            1 -> "+${change.display()}"
            -1 -> "−${change.abs().display()}"
            else -> "0"
        }
        ChipValue("$signed кг", balanceColor(change.negate()))
    }
    PeriodCalendar(period, data.window, today, onPage = page) { date ->
        val value = weights[date]
        val fill = when {
            value != null -> color
            date == today -> Color.Transparent
            else -> empty
        }
        PeriodCalendarCell(value?.let { "вес ${it.display()} кг" } ?: "вес не записан", fill)
    }
    CalendarLegend("день взвешивания" to color, "нет веса" to empty)
}

@Composable
internal fun ProfileWorkoutCalendar(period: ProfilePeriod, data: ProfileCalendarStats, page: (Int) -> Unit) {
    val today = data.stats.end
    val color = diaryAccents(LocalDiaryDark.current, training = true).workout
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    PeriodCalendar(period, data.window, today, onPage = page) { date ->
        val count = data.series.workoutDays[date] ?: 0
        PeriodCalendarCell(workoutDayStatus(count), when {
            count > 0 -> color
            date == today -> Color.Transparent
            else -> empty
        })
    }
    CalendarLegend("была тренировка" to color, "нет тренировок" to empty)
}

internal fun workoutDayStatus(count: Int): String = when {
    count == 0 -> "тренировок нет"
    count % 100 in 11..14 -> "$count тренировок"
    count % 10 == 1 -> "$count тренировка"
    count % 10 in 2..4 -> "$count тренировки"
    else -> "$count тренировок"
}

@Composable
private fun ChipValue(value: String, color: Color) {
    Text(value, Modifier.background(color.copy(alpha = .14f), RoundedCornerShape(12.dp))
        .padding(horizontal = 10.dp, vertical = 5.dp), color = color, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun CalendarLegend(vararg entries: Pair<String, Color>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((label, color) in entries) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(color, CircleShape))
                ChartLabel(label)
            }
        }
    }
}
