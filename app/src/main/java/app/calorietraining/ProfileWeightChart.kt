package app.calorietraining

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate

internal data class ProfileWeightPoint(val day: LocalDate, val value: BigDecimal)

internal fun profileWeightPoints(records: List<Measurement>): List<ProfileWeightPoint> = records
    .mapNotNull { record -> record.weight.amount()?.takeIf { it.signum() > 0 }?.let { ProfileWeightPoint(record.day, it) } }
    .sortedBy(ProfileWeightPoint::day)

@Composable
internal fun ProfileWeightTrend(
    records: List<Measurement>,
    period: ProfilePeriod,
    onRecord: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val points = remember(records) { profileWeightPoints(records) }
    KiloCard(modifier.fillMaxWidth().testTag("profile-weight-trend")) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Динамика веса", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (points.isEmpty()) {
                Text("Нет замеров веса за выбранный период", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    Text("${points.last().value.display()} кг", style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold)
                    WeightChangeLabel(points, suffix = " за период")
                }
                WeightChartWithAxes(points, period)
            }
            OutlinedButton(onClick = onRecord, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Записать вес")
            }
        }
    }
}

@Composable
internal fun WeightChangeLabel(points: List<ProfileWeightPoint>, suffix: String = "") {
    if (points.size < 2) return
    val delta = points.last().value - points.first().value
    val color = if (delta.signum() > 0) balanceColor(delta.negate()) else LocalNutrientColors.current.kcal
    val text = "${delta.signedWeightChange()} кг$suffix"
    Text(text, Modifier.background(color.copy(alpha = .14f), RoundedCornerShape(8.dp))
        .padding(horizontal = 8.dp, vertical = 4.dp), color = color, style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun WeightChartWithAxes(points: List<ProfileWeightPoint>, period: ProfilePeriod) {
    val ticks = remember(points) { weightTicks(points) }
    val color = LocalNutrientColors.current.kcal
    val height = if (LocalDensity.current.fontScale >= 1.4f) 188.dp else 148.dp
    val first = points.first()
    val last = points.last()
    val change = if (points.size > 1) ", изменение ${(last.value - first.value).signedWeightChange()} кг" else ""
    val summary = "Вес, последнее ${last.value.display()} кг$change, точек ${points.size}, " +
        "${period.label}, ${first.day.format(profileChartDate)}–${last.day.format(profileChartDate)}"
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.height(height), verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End) {
            ticks.asReversed().forEach { tick ->
                ChartLabel(tick.setScale(1).toPlainString().replace('.', ','))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ProfileWeightPlot(points, color, Modifier.fillMaxWidth().height(height).chartDescription(summary), ticks)
            val span = last.day.toEpochDay() - first.day.toEpochDay()
            if (span == 0L) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { ChartLabel(first.day.format(profileChartDate)) }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    ChartLabel(first.day.format(profileChartDate))
                    if (span >= 2 && LocalDensity.current.fontScale < 1.4f) {
                        ChartLabel(first.day.plusDays(span / 2).format(profileChartDate))
                    }
                    ChartLabel(last.day.format(profileChartDate))
                }
            }
        }
    }
}

private fun BigDecimal.signedWeightChange(): String = when (signum()) {
    -1 -> "−${abs().display()}"
    1 -> "+${display()}"
    else -> "0"
}

private fun weightTicks(points: List<ProfileWeightPoint>): List<BigDecimal> {
    val minimum = points.minOf(ProfileWeightPoint::value)
    val maximum = points.maxOf(ProfileWeightPoint::value)
    val span = maximum - minimum
    val step = if (span <= BigDecimal("1.5")) BigDecimal("0.5") else span.divide(BigDecimal(4), 0, RoundingMode.CEILING)
    val lowerTick = minimum.divide(step, 0, RoundingMode.FLOOR) * step
    val lower = if (span.signum() == 0) lowerTick - step * BigDecimal(2) else lowerTick
    val upper = (maximum.divide(step, 0, RoundingMode.CEILING) * step).max(lower + step * BigDecimal(4))
    return generateSequence(lower) { it + step }.takeWhile { it <= upper }.toList()
}

@Composable
internal fun ProfileWeightPlot(
    points: List<ProfileWeightPoint>,
    color: Color,
    modifier: Modifier = Modifier,
    ticks: List<BigDecimal> = emptyList(),
) {
    if (points.isEmpty()) return
    val fractionPoints = remember(points, ticks) {
        val minimum = ticks.firstOrNull() ?: points.minOf(ProfileWeightPoint::value)
        val maximum = ticks.lastOrNull() ?: points.maxOf(ProfileWeightPoint::value)
        val span = maximum - minimum
        val firstDay = points.first().day.toEpochDay()
        val days = points.last().day.toEpochDay() - firstDay
        points.map { point ->
            val x = if (days == 0L) .5f else (point.day.toEpochDay() - firstDay).toFloat() / days
            val y = if (span.signum() == 0) .5f else (maximum - point.value).divide(span, MathContext.DECIMAL32).toFloat()
            Offset(x, y)
        }
    }
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val insetX = 4.dp.toPx()
        val insetY = if (ticks.isEmpty()) 6.dp.toPx() else 8.dp.toPx()
        val bottom = size.height - insetY
        val width = (size.width - 2 * insetX).coerceAtLeast(0f)
        val height = (bottom - insetY).coerceAtLeast(0f)
        ticks.forEachIndexed { index, _ ->
            val y = insetY + height * index / (ticks.size - 1)
            drawLine(grid, Offset(insetX, y), Offset(insetX + width, y), 1.dp.toPx())
        }
        val positions = fractionPoints.map { Offset(insetX + it.x * width, insetY + it.y * height) }
        val first = positions.first()
        val last = positions.last()
        if (positions.size > 1) {
            val line = Path().apply {
                moveTo(first.x, first.y)
                for ((from, to) in positions.zipWithNext()) {
                    // Горизонтальные касательные удерживают кривую между соседними замерами.
                    val middle = (from.x + to.x) / 2
                    cubicTo(middle, from.y, middle, to.y, to.x, to.y)
                }
            }
            val area = Path().apply {
                addPath(line)
                lineTo(last.x, bottom)
                lineTo(first.x, bottom)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = .19f), color.copy(alpha = .02f)), endY = bottom))
            drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            if (ticks.isNotEmpty()) drawCircle(color, 3.dp.toPx(), first)
        }
        drawCircle(color, 3.dp.toPx(), last)
    }
}

@Preview(locale = "ru", widthDp = 393)
@Composable
private fun ProfileWeightTrendPreview() {
    val records = listOf(Measurement(LocalDate.of(2026, 12, 11), "82,4"),
        Measurement(LocalDate.of(2026, 11, 26), "82,7"), Measurement(LocalDate.of(2026, 11, 12), "83"))
    DiaryTheme(ThemeMode.LIGHT) {
        DiaryBackground(profile = true) {
            ProfileWeightTrend(records, ProfilePeriod.DAYS_30, {}, Modifier.padding(16.dp))
        }
    }
}
