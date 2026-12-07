package app.calorietraining

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * Общие карточки и меню дневника.
 * Кнопки, тени и градиенты разделов — Glass.kt, размытие фона — FrostedBackdrop.kt.
 * Палитра, цвета КБЖУ и типографика — DiaryTheme.kt.
 * Поля и чипы — DiaryTextField.kt, ScannedProductPage.kt и DiaryFilterChip.kt.
 * Шапки — ScreenHeader.kt, ScreenTitle.kt и MealGroupHeader.kt.
 * Карточки упражнений и подходов — WorkoutCards.kt.
 */
@Composable
internal fun KiloCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val fill = kiloCardColor(LocalDiaryDark.current).copy(alpha = .82f)
    GlassFrame(modifier, onClick, enabled, MaterialTheme.shapes.large) {
        Box(Modifier.background(fill)) { content() }
    }
}

internal fun kiloCardColor(dark: Boolean): Color = if (dark) Color(0xFF181C1C) else Color.White

/** Жёлтый разминки: иконка в таблице подходов и выбранный сегмент «Разминочный». */
internal fun warmupColor(dark: Boolean): Color = if (dark) Color(0xFFE9C27A) else Color(0xFFB07A12)

/** Круглая кнопка со стрелкой: круг 40 dp, зона нажатия 48 dp. */
@Composable
internal fun KiloArrowButton(description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(40.dp).background(scheme.onSurface.copy(alpha = .08f), CircleShape)
            .border(1.dp, scheme.outlineVariant, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(24.dp), tint = scheme.onSurface)
        }
    }
}

/** Сегментный переключатель на 2–3 варианта; выбранный вариант отдаёт состояние «выбран». */
@Composable
internal fun KiloSegmentedSwitch(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { index, label ->
            SegmentedButton(
                selected = index == selected,
                onClick = { onSelect(index) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(label, maxLines = 1, softWrap = false) }
        }
    }
}

@Composable
internal fun KiloMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!expanded) return
    val shadowInset = 8.dp
    val insetPx = with(LocalDensity.current) { shadowInset.roundToPx() }
    val shape = MaterialTheme.shapes.large
    val fill = kiloCardColor(LocalDiaryDark.current)
    Popup(KiloMenuPosition(insetPx), onDismissRequest, PopupProperties(focusable = true)) {
        GlassFrame(Modifier.padding(shadowInset).testTag("kilo-menu"), null, true, shape) {
            Column(
                Modifier.width(IntrinsicSize.Max).background(fill).verticalScroll(rememberScrollState()).padding(6.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun KiloMenuItem(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: Painter? = null,
    value: String? = null,
    destructive: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp),
        enabled = enabled,
        leadingIcon = icon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(20.dp)) } },
        trailingIcon = value?.let { { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 1) } },
        colors = MenuDefaults.itemColors(
            textColor = if (destructive) colors.error else colors.onSurface,
            leadingIconColor = colors.onSurfaceVariant,
            trailingIconColor = colors.onSurfaceVariant,
        ),
    )
}

@Composable
internal fun KiloMenuDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
}

private data class KiloMenuPosition(val inset: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        val left = anchorBounds.left - inset
        val right = anchorBounds.right + inset - popupContentSize.width
        val horizontal = if (layoutDirection == LayoutDirection.Ltr) listOf(left, right) else listOf(right, left)
        val x = horizontal.firstOrNull { it in 0..maxX } ?: horizontal.first().coerceIn(0, maxX)
        val below = anchorBounds.bottom - inset
        val above = anchorBounds.top + inset - popupContentSize.height
        val y = listOf(below, above).firstOrNull { it in 0..maxY } ?: below.coerceIn(0, maxY)
        return IntOffset(x, y)
    }
}


internal data class PeriodCalendarCell(val status: String, val color: Color)

private val calendarWeekdays = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
private val calendarMonths = listOf("янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
private val calendarDate = DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru"))

@Composable
internal fun PeriodCalendar(
    period: ProfilePeriod,
    window: ProfileWindow,
    today: LocalDate,
    modifier: Modifier = Modifier,
    weekHeight: Dp = 22.dp,
    shortDates: Boolean = false,
    onPage: ((Int) -> Unit)? = null,
    cell: @Composable (LocalDate) -> PeriodCalendarCell,
) {
    val page = rememberUpdatedState(onPage)
    val swipe = if (onPage == null) Modifier else Modifier.pointerInput(Unit) {
        var distance = 0f
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            onDragEnd = { if (abs(distance) >= 24.dp.toPx()) page.value?.invoke(if (distance > 0) 1 else -1) },
        ) { _, delta -> distance += delta }
    }
    Column(modifier.fillMaxWidth().then(swipe), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (period) {
            ProfilePeriod.WEEK -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                calendarWeekdays.forEachIndexed { index, label ->
                    CalendarCell(window.start.plusDays(index.toLong()), today, Modifier.weight(1f), weekHeight,
                        corner = 6.dp, weekday = label, shortDates = shortDates, cell = cell)
                }
            }
            ProfilePeriod.DAYS_30 -> {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    calendarWeekdays.forEach { label ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            CalendarLabel(label)
                        }
                    }
                }
                CalendarGrid(window, today, 4.dp, 16.dp, 4.dp, showFutureThroughSunday = true, cell = cell)
            }
            ProfilePeriod.YEAR -> {
                for (months in calendarMonths.chunked(4).withIndex()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        months.value.forEachIndexed { index, month ->
                            val days = YearMonth.of(window.start.year, months.index * 4 + index + 1)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                CalendarLabel(month)
                                CalendarGrid(ProfileWindow(days.atDay(1), days.atEndOfMonth()), today,
                                    1.5.dp, null, 1.5.dp, cell = cell)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarGrid(
    window: ProfileWindow,
    today: LocalDate,
    gap: Dp,
    height: Dp?,
    corner: Dp,
    showFutureThroughSunday: Boolean = false,
    cell: @Composable (LocalDate) -> PeriodCalendarCell,
) {
    val first = CalendarWeek(window.start).monday
    val lastMonday = CalendarWeek(window.end).monday
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        generateSequence(first) { it.plusWeeks(1) }.takeWhile { it <= lastMonday }.forEach { monday ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                repeat(7) { index ->
                    val date = monday.plusDays(index.toLong())
                    val shape = Modifier.weight(1f)
                    if (date in window.start..window.end || (showFutureThroughSunday && date > window.end && date > today)) {
                        CalendarCell(date, today, shape, height, corner, cell = cell)
                    } else {
                        Spacer(if (height == null) shape.aspectRatio(1f) else shape.height(height))
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarLabel(label: String) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CalendarCell(
    date: LocalDate,
    today: LocalDate,
    modifier: Modifier,
    height: Dp?,
    corner: Dp,
    weekday: String? = null,
    shortDates: Boolean = false,
    cell: @Composable (LocalDate) -> PeriodCalendarCell,
) {
    val scheme = MaterialTheme.colorScheme
    val current = date == today
    val future = date > today
    val (status, fill) = if (future) PeriodCalendarCell("будущий день", Color.Transparent) else cell(date)
    val dateLabel = date.format(when {
        shortDates -> profileChartDate
        date.year != today.year -> historicalCalendarDate
        else -> calendarDate
    })
    val description = "$dateLabel, ${if (current) "сегодня, " else ""}$status"
    Column(modifier.clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Canvas(if (height == null) Modifier.fillMaxWidth().aspectRatio(1f) else Modifier.fillMaxWidth().height(height)) {
            val radius = corner.toPx()
            drawRoundRect(fill, cornerRadius = CornerRadius(radius))
            if (current || future) {
                val color = when {
                    future -> scheme.onSurfaceVariant.copy(alpha = .32f)
                    fill == Color.Transparent -> scheme.onSurfaceVariant
                    else -> scheme.surface
                }
                val width = (if (current && weekday != null) 2.dp else 1.dp).toPx()
                val inset = width / 2
                drawRoundRect(color, topLeft = Offset(inset, inset),
                    size = Size((size.width - width).coerceAtLeast(0f), (size.height - width).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius((radius - inset).coerceAtLeast(0f)),
                    style = Stroke(width, pathEffect = if (current)
                        PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())) else null))
            }
        }
        weekday?.let { CalendarLabel(it) }
    }
}

private val historicalCalendarDate = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru"))
