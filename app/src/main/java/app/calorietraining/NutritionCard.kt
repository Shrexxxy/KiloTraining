package app.calorietraining

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.cos
import kotlin.math.sin

/** Доля заполнения кольца, превышение цели и наличие данных. */
data class RingState(val fraction: Float, val over: Int?, val known: Boolean)

/** Рассчитывает заполнение для показателя с заданной целью. */
fun ringState(total: BigDecimal?, goal: Int?): RingState? {
    if (goal == null) return null
    if (total == null) return RingState(0f, null, false)
    val target = goal.toBigDecimal()
    // Превышение меньше грамма после округления не считается превышением
    val excess = (total - target).setScale(0, RoundingMode.HALF_UP).takeIf { it.signum() > 0 }
    val fraction = if (goal == 0) {
        if (excess == null) 1f else 2f
    } else {
        total.divide(target, MathContext.DECIMAL64).toFloat().coerceIn(0f, 2f)
    }
    return RingState(fraction, excess?.min(Int.MAX_VALUE.toBigDecimal())?.toInt(), true)
}

internal fun BigDecimal.ringNumber(grouped: Boolean = true): String {
    val digits = setScale(0, RoundingMode.HALF_UP).toPlainString()
    return if (grouped) digits.reversed().chunked(3).joinToString("\u00a0").reversed() else digits
}

internal fun calorieGoalStatus(calories: BigDecimal, goal: Int, today: Boolean, grouped: Boolean = true): String {
    val remaining = goal.toBigDecimal() - calories
    val amount = remaining.abs().ringNumber(grouped)
    return when {
        remaining.signum() == 0 -> "цель выполнена"
        remaining.signum() < 0 -> "сверх $amount ккал"
        today -> "осталось $amount ккал"
        else -> "недобор $amount ккал"
    }
}

private data class MacroMetric(val name: String, val total: BigDecimal?, val goal: Int?, val color: Color) {
    val progress = ringState(total, goal)
    val totalText = total?.ringNumber() ?: "—"
    val amountText = goal?.let { "$totalText / ${it.toBigDecimal().ringNumber()} г" } ?: "$totalText г"
}

/** Показывает итоги питания и прогресс по целям выбранного дня. */
@Composable
internal fun NutritionCard(
    calories: BigDecimal, macros: Macros, goals: DailyGoals, hasEntries: Boolean,
    today: Boolean, edit: () -> Unit
) {
    val colors = LocalNutrientColors.current
    val metrics = listOf(
        MacroMetric("Белки", macros.protein.amount(), goals.macros.protein, colors.protein),
        MacroMetric("Жиры", macros.fat.amount(), goals.macros.fat, colors.fat),
        MacroMetric("Углеводы", macros.carbs.amount(), goals.macros.carbs, colors.carbs),
    ).filter { it.total != null || it.goal != null }
    val largeFont = LocalDensity.current.fontScale >= 1.5f
    Column(Modifier.fillMaxWidth().testTag("nutrition-card"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (hasEntries || goals.kcal != null) {
            val calorieSummary: @Composable (Modifier) -> Unit = { modifier ->
                CalorieSummary(calories, goals.kcal, today, colors.kcal, modifier)
            }
            if (largeFont) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    goals.kcal?.let { CalorieRing(calories, it, colors.kcal) }
                    calorieSummary(Modifier.fillMaxWidth())
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    goals.kcal?.let { CalorieRing(calories, it, colors.kcal) }
                    calorieSummary(Modifier.weight(1f))
                }
            }
        }
        if (metrics.isNotEmpty()) {
            if (largeFont) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    metrics.forEach { MacroProgress(it, Modifier.fillMaxWidth()) }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MacroRow(metrics) { MetricLabel(it.name, it.color) }
                    MacroRow(metrics) { Text(it.amountText, style = MaterialTheme.typography.labelLarge) }
                    if (metrics.any { it.progress != null }) MacroRow(metrics) { MacroBar(it) }
                    if (metrics.any { it.progress?.over != null }) MacroRow(metrics) { MacroExcess(it) }
                }
            }
        }
        if (metrics.any { it.total == null }) Text("Прочерк означает, что для итога не хватает данных",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = edit) {
            Text(if (goals == DailyGoals()) "Задать дневную цель" else "Изменить цель")
        }
    }
}

@Composable
private fun CalorieSummary(calories: BigDecimal, goal: Int?, today: Boolean, color: Color, modifier: Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier) {
        MetricLabel("Калории", color)
        FlowRow {
            Text(calories.ringNumber(), Modifier.alignByBaseline(), style = MaterialTheme.typography.headlineMedium)
            if (goal != null) {
                Text(" / ${goal.toBigDecimal().ringNumber()}", Modifier.alignByBaseline(),
                    color = muted, style = MaterialTheme.typography.titleSmall)
            }
        }
        if (goal != null) Text(calorieGoalStatus(calories, goal, today),
            style = MaterialTheme.typography.bodySmall, color = muted)
    }
}

@Composable
private fun MacroRow(metrics: List<MacroMetric>, content: @Composable (MacroMetric) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        metrics.forEach { metric -> Box(Modifier.weight(1f)) { content(metric) } }
    }
}

@Composable
private fun MacroProgress(metric: MacroMetric, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MetricLabel(metric.name, metric.color)
        Text(metric.amountText, style = MaterialTheme.typography.labelLarge)
        MacroBar(metric)
        MacroExcess(metric)
    }
}

@Composable
private fun MacroBar(metric: MacroMetric) {
    val state = metric.progress ?: return
    val total = if (metric.total != null) metric.totalText else "нет данных"
    val goal = "${metric.name} $total из ${metric.goal} г"
    val description = state.over?.let { "$goal, сверх ${it.toBigDecimal().ringNumber()} г" } ?: goal
    LinearProgressIndicator(
        progress = { state.fraction.coerceAtMost(1f) },
        modifier = Modifier.fillMaxWidth().height(5.dp).testTag("nutrition-macro-progress")
            .semantics { contentDescription = description },
        color = metric.color, trackColor = MaterialTheme.colorScheme.outlineVariant,
        strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {},
    )
}

@Composable
private fun MacroExcess(metric: MacroMetric) {
    val excess = metric.progress?.over ?: return
    Text("+${excess.toBigDecimal().ringNumber()}", color = metric.color, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun MetricLabel(name: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        NutrientDot(color)
        Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun NutrientDot(color: Color) {
    Spacer(Modifier.size(8.dp).background(color, CircleShape))
}

@Composable
private fun CalorieRing(calories: BigDecimal, goal: Int, color: Color) {
    val fraction = requireNotNull(ringState(calories, goal)).fraction
    val overflowColor = if (LocalDiaryDark.current) Color(0xFFFFC067) else Color(0xFFB22D4D)
    val description = "Калории ${calories.ringNumber(false)} из $goal ккал"
    Canvas(Modifier.size(88.dp).testTag("nutrition-calorie-ring").semantics {
        contentDescription = description
        progressBarRangeInfo = ProgressBarRangeInfo(fraction.coerceAtMost(1f), 0f..1f)
    }) {
        val stroke = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
        val overflowStroke = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
        val inset = stroke.width / 2 + 3.dp.toPx()
        val radius = size.minDimension / 2 - inset
        drawCircle(color.copy(alpha = 0.22f), radius, style = stroke)
        val topLeft = Offset(inset, inset)
        val diameter = Size(radius * 2, radius * 2)
        if (fraction >= 1f) drawCircle(color, radius, style = stroke)
        else if (fraction > 0f) drawArc(color, -90f, fraction * 360f, false,
            topLeft, diameter, style = stroke)
        if (fraction > 1f) {
            val sweep = (fraction - 1f) * 360f
            val end = sweep - 90f
            val radians = Math.toRadians(end.toDouble())
            val tip = center + Offset(cos(radians).toFloat(), sin(radians).toFloat()) * radius
            val shadowCenter = tip + Offset(-sin(radians).toFloat(), cos(radians).toFloat()) * 2.dp.toPx()
            val shadowRadius = 8.dp.toPx()
            if (fraction == 2f) drawCircle(overflowColor, radius, style = overflowStroke)
            drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = .72f), Color.Transparent),
                shadowCenter, shadowRadius), shadowRadius, shadowCenter)
            // На полном обороте последние градусы закрывают тень с одной стороны стыка.
            val visibleSweep = if (fraction == 2f) 18f else sweep
            drawArc(overflowColor, end - visibleSweep, visibleSweep, false,
                topLeft, diameter, style = overflowStroke)
        }
    }
}
