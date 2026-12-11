package app.calorietraining

import android.app.Application
import android.database.SQLException
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val dayMonth = DateTimeFormatter.ofPattern("dd.MM")
private val weekdays = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

internal fun CalendarWeek.dateRange(): String =
    "${monday.format(dayMonth)}–${dates.last().format(dayMonth)}"

@Composable
internal fun WeekCard(history: DeficitHistory, onOpen: () -> Unit) {
    KiloCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            WeekHeading("Дефицит", history.calendar.dateRange(), "Статистика: дефицит", onOpen)
            WeekOverview(history, home = true)
        }
    }
}

/** Заголовок карточки; кнопка-стрелка появляется, если задано [openDescription]. */
@Composable
internal fun WeekHeading(title: String, subtitle: String, openDescription: String? = null, onOpen: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.padding(end = 8.dp), style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (openDescription != null) KiloArrowButton(openDescription, onOpen)
        }
    }
}

@Composable
private fun WeekOverview(history: DeficitHistory, home: Boolean = false) {
    val week = history.week
    val scheme = MaterialTheme.colorScheme
    val nutrients = LocalNutrientColors.current
    val workoutColor = diaryAccents(LocalDiaryDark.current, training = true).workout
    val days = history.days.associateBy { it.day }
    val deficit = week.deficit

    if (deficit == null) {
        Text(when {
            week.foodDays == 0 -> "За неделю нет записей еды"
            !history.hasProfile -> "Заполните анкету, чтобы считать дефицит"
            else -> "Нужен вес за день записи еды или раньше"
        }, color = scheme.onSurfaceVariant)
    } else {
        WeekEnergy(deficit, week.fatGrams, if (home) "Итог недели" else deficit.balanceLabel())
    }
    GoalDeltaText(week.goalDelta)

    val calendar = history.calendar
    if (home) {
        PeriodCalendar(ProfilePeriod.WEEK, ProfileWindow(calendar.monday, calendar.dates.last()), calendar.today,
            shortDates = true) { date -> DeficitCalendarCell(date, calendar.today, days[date], signed = true) }
    } else {
        WeekCalendar(calendar, height = 22.dp) { date ->
            val cell = if (date > calendar.today) PeriodCalendarCell("будущий день", Color.Transparent)
                else DeficitCalendarCell(date, calendar.today, days[date], signed = true)
            WeekCalendarCell(cell.status, cell.color)
        }
    }

    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WeekTile("Белок в норме", nutrients.protein, Modifier.weight(1f)) {
            Text(if (week.proteinDays == 0) "Нет данных о норме белка"
                else "${week.proteinMet} из ${week.proteinDays} дней",
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                history.calendar.dates.forEach { date ->
                    val day = days[date]
                    val goal = day?.proteinGoal
                    val dot = when {
                        goal == null -> scheme.onSurfaceVariant.copy(alpha = .14f)
                        day.proteinGrams >= goal.toBigDecimal() -> nutrients.protein
                        else -> scheme.onSurfaceVariant.copy(alpha = .42f)
                    }
                    Box(Modifier.size(8.dp).background(dot, CircleShape))
                }
            }
        }
        WeekTile("Тренировки", workoutColor, Modifier.weight(1f)) {
            Text(week.workoutCalories?.let { "≈ ${it.toBigDecimal().kcalText()}" } ?: "Нет оценки",
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            if (week.workoutCalories != null) {
                Text("уже в норме", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekEnergy(deficit: BigDecimal, fatGrams: Int?, caption: String) {
    Column {
        Text(caption, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(buildAnnotatedString {
                append(deficit.balanceAmount())
                withStyle(SpanStyle(fontSize = MaterialTheme.typography.titleSmall.fontSize)) { append(" ккал") }
            }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = balanceColor(deficit))
            if (fatGrams != null) {
                val color = LocalNutrientColors.current.fat
                val sign = if (deficit.signum() < 0) "+" else ""
                Text("≈ $sign${abs(fatGrams)} г жира",
                    Modifier.background(color.copy(alpha = .16f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    color = color, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun WeekTile(title: String, accent: Color, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxHeight().background(accent.copy(alpha = .12f), RoundedCornerShape(14.dp)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(accent, CircleShape))
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
    }
}

private data class WeekCalendarCell(val status: String, val color: Color)

@Composable
private fun WeekCalendar(
    week: CalendarWeek,
    height: Dp,
    cell: @Composable (LocalDate) -> WeekCalendarCell,
) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        week.dates.forEachIndexed { index, date ->
            val today = date == week.today
            val (status, fill) = cell(date)
            val dateLabel = date.format(dayMonth)
            val description = if (today) "$dateLabel, сегодня, $status" else "$dateLabel, $status"
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}
                .clearAndSetSemantics { contentDescription = description },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Canvas(Modifier.fillMaxWidth().height(height)) {
                    drawRoundRect(fill, cornerRadius = CornerRadius(6.dp.toPx()))
                    if (today || date > week.today) {
                        val color = when {
                            !today -> scheme.outlineVariant
                            fill == Color.Transparent -> scheme.onSurfaceVariant
                            else -> scheme.surface
                        }
                        val width = (if (today) 2.dp else 1.dp).toPx()
                        val inset = width / 2
                        drawRoundRect(color, topLeft = Offset(inset, inset),
                            size = Size(size.width - width, size.height - width),
                            cornerRadius = CornerRadius(6.dp.toPx() - inset),
                            style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
                    }
                }
                Text(weekdays[index], style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun DeficitCalendarCell(date: LocalDate, today: LocalDate, day: DeficitDay?, signed: Boolean = false): PeriodCalendarCell {
    val scheme = MaterialTheme.colorScheme
    val value = day?.deficit
    return when {
        date == today -> PeriodCalendarCell("день не завершён", Color.Transparent)
        day?.eaten == null -> PeriodCalendarCell("нет записей еды", scheme.surfaceContainerHighest)
        value == null -> PeriodCalendarCell("дефицит неизвестен", scheme.surfaceContainerHighest)
        value.signum() == 0 -> PeriodCalendarCell("баланс, 0 ккал", scheme.outline)
        else -> {
            val amount = if (signed) value.balanceAmount() else value.abs().ringNumber()
            val aboveGoal = day.calorieGoal?.let { day.eaten > it.toBigDecimal() } == true
            if (value.signum() > 0 && aboveGoal) {
                PeriodCalendarCell("выше цели, дефицит $amount ккал", LocalNutrientColors.current.fat)
            } else {
                PeriodCalendarCell("${value.balanceLabel().lowercase()} $amount ккал", balanceColor(value))
            }
        }
    }
}

private fun BigDecimal.balanceLabel() = when (signum()) {
    1 -> "Дефицит"
    -1 -> "Профицит"
    else -> "Баланс"
}

internal fun BigDecimal.balanceAmount() = when (signum()) {
    1 -> "−${ringNumber()}"
    -1 -> "+${abs().ringNumber()}"
    else -> "0"
}

@Composable
internal fun balanceColor(deficit: BigDecimal): Color = when (deficit.signum()) {
    1 -> LocalNutrientColors.current.kcal
    -1 -> if (LocalDiaryDark.current) Color(0xFFF3A07A) else Color(0xFFAD4D30)
    else -> MaterialTheme.colorScheme.onSurface
}

@Composable
internal fun GoalDeltaText(goalDelta: BigDecimal?) {
    if (goalDelta == null) return
    val overage = goalDelta.signum() < 0
    Text(
        if (overage) "Перебор цели: +${goalDelta.abs().ringNumber()} ккал"
        else "Запас от цели: ${goalDelta.ringNumber()} ккал",
        color = if (overage) balanceColor(goalDelta) else LocalNutrientColors.current.kcal,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
internal fun DeficitHistoryScreen(app: Application, today: LocalDate, onBack: () -> Unit) {
    val result by produceState<Result<DeficitHistory>?>(null, app, today) {
        value = try {
            Result.success(withContext(Dispatchers.IO) { FoodStore(app).use { it.deficitHistory(today) } })
        } catch (error: SQLException) {
            Result.failure(error)
        }
    }
    DeficitScreen(result?.getOrNull(), loadFailed = result?.isFailure == true, onBack = onBack)
}

@Composable
internal fun DeficitScreen(history: DeficitHistory?, loadFailed: Boolean = false, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).safeDrawingPadding()) {
        ScreenHeader("Дефицит по дням", onBack)
        if (loadFailed) Text("Не удалось прочитать данные дефицита", color = MaterialTheme.colorScheme.error)
        DelayedProgress(history == null && !loadFailed)
        if (history != null) LazyColumn(
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                NeutralGlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        WeekHeading("Неделя", history.calendar.dateRange())
                        WeekOverview(history)
                        HorizontalDivider()
                        Text("30 дней", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        MonthDeficitSummary(history.month)
                    }
                }
            }
            items(history.days, key = { it.day.toEpochDay() }) { day -> DeficitRow(day) }
        }
    }
}

@Composable
private fun MonthDeficitSummary(totals: DeficitTotals) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val deficit = totals.deficit
        Text(when {
            totals.foodDays == 0 -> "Нет записей еды"
            deficit == null -> "Дефицит неизвестен"
            deficit.signum() > 0 -> "Дефицит ${deficit.kcalText()}"
            else -> "Профицит ${deficit.abs().kcalText()}"
        }, fontWeight = FontWeight.SemiBold)
        if (deficit?.signum() == 1) totals.fatGrams?.let { Text("Жира ушло ≈ ${it.toBigDecimal().ringNumber()} г") }
        GoalDeltaText(totals.goalDelta)
        Text("Норма белка выполнена ${totals.proteinMet} из ${totals.proteinDays} дней",
            style = MaterialTheme.typography.bodySmall)
        Text("Всего белка ${totals.proteinGrams.display()} г", style = MaterialTheme.typography.bodySmall,
            color = LocalNutrientColors.current.protein)
    }
}

@Composable
private fun DeficitRow(day: DeficitDay) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(day.day.caption(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (day.eaten == null) {
            Text("Нет записей о еде. День не учитывается в статистике.", style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DeficitCell("Съедено", day.eaten?.ringNumber(), Modifier.weight(1f), color = LocalNutrientColors.current.kcal)
            DeficitCell("Поддержание", day.maintenance?.toBigDecimal()?.ringNumber(), Modifier.weight(1.2f))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DeficitCell("Дефицит", day.deficit?.let {
                    val sign = if (it.signum() < 0) "−" else "+"
                    "$sign${it.abs().ringNumber()}"
                })
                if (day.goalDelta != null) DeficitCell("От цели", day.goalDelta.balanceAmount())
            }
            DeficitCell("Тренировка", day.workoutCalories?.let { "≈ ${it.roundToInt()}" }, Modifier.weight(1f))
        }
        HorizontalDivider(Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun DeficitCell(label: String, value: String?, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Box(modifier) {
        if (value != null) Column(Modifier.clearAndSetSemantics { contentDescription = "$label $value ккал" }) {
            Text(label, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("$value\u00a0ккал", style = MaterialTheme.typography.bodySmall, color = color)
        } else if (label == "Поддержание") {
            Text("Поддержание неизвестно", style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun BigDecimal.kcalText() = "${ringNumber()} ккал"
