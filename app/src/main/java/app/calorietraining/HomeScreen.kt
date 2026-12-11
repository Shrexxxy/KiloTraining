package app.calorietraining

import android.app.Application
import android.database.SQLException
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class HomeNutrition(val calories: BigDecimal, val macros: Macros, val goals: DailyGoals)

internal class HomeData {
    var nutrition by mutableStateOf<HomeNutrition?>(null)
    var history by mutableStateOf<DeficitHistory?>(null)
    var weight by mutableStateOf<WeightGoalState?>(null)
    var streak by mutableStateOf<StreakState?>(null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    app: Application,
    workout: WorkoutState,
    openNutrition: (LocalDate) -> Unit,
    addFood: (LocalDate, Meal) -> Unit,
    openWorkout: (Workout?) -> Unit,
    home: HomeData = remember { HomeData() },
    onWeightGoalApplied: () -> Unit = {},
    openProfile: (ProfileAnchor, Int) -> Unit = { _, _ -> },
) {
    val clock = workout.clock
    val today = produceState(LocalDate.now(clock), clock) {
        while (true) {
            val now = clock.instant()
            value = now.atZone(clock.zone).toLocalDate()
            val nextDay = value.plusDays(1).atStartOfDay(clock.zone).toInstant()
            delay(Duration.between(now, nextDay).toMillis().coerceAtLeast(1))
        }
    }.value
    val thisWeek = remember(today) { CalendarWeek(today) }
    // В понедельник текущая неделя ещё пуста, поэтому обе карточки показывают прошлую.
    val weeksBack = if (today.dayOfWeek == DayOfWeek.MONDAY) 1 else 0
    val calendar = remember(today, weeksBack) { CalendarWeek(today, weeksBack) }
    val history = home.history?.takeIf { it.calendar == thisWeek }?.forWeek(calendar)
    var choosingMeal by rememberSaveable { mutableStateOf(false) }
    var streakOpen by rememberSaveable { mutableStateOf(false) }
    var loadError by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(app, home, today, attempt) {
        loadError = false
        try {
            val previousWeight = home.weight
            val (summary, weight, history) = withContext(Dispatchers.IO) {
                FoodStore(app).use { store ->
                    val entries = store.entries(today)
                    Triple(HomeNutrition(entries.sumOf { it.calories }, entries.dailyMacros(), store.goalsFor(today)),
                        store.weightGoalState(today), store.deficitHistory(today))
                }
            }
            home.nutrition = summary
            home.history = history
            // Сохранение веса могло завершиться после начала чтения.
            if (home.weight === previousWeight) home.weight = weight
            // Сбой огонька не должен прятать остальную главную.
            home.streak = try {
                withContext(Dispatchers.IO) { FoodStore(app, clock = clock).use { it.foodStreak() } }
            } catch (e: SQLException) {
                null
            }
        } catch (e: SQLException) {
            loadError = true
        }
    }

    val scroll = rememberScrollState()
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, bottom = 16.dp + LocalDiaryNavigationClearance.current),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                ScreenTitleRow("Главная")
                Text(today.caption(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            home.nutrition?.let {
                TodayCard(it, home.streak, onStreak = { streakOpen = true }, onClick = { openNutrition(today) }, onAddMeal = { choosingMeal = true })
            }
            home.weight?.let { state ->
                WeightCard(today, state, save = { weight ->
                    val saveDay = LocalDate.now(workout.clock)
                    val updated = withContext(Dispatchers.IO) {
                        FoodStore(app).use { store ->
                            store.saveWeight(saveDay, weight)
                            store.weightGoalState(saveDay)
                        }
                    }
                    home.weight = updated
                    attempt++
                }, apply = {
                    val applyDay = LocalDate.now(workout.clock)
                    val applied = withContext(Dispatchers.IO) {
                        FoodStore(app).use { it.applyWeightGoalRecommendation(applyDay) }
                    }
                    if (applied) onWeightGoalApplied()
                    attempt++
                })
            }
            TrainingCard(calendar, workout, openWorkout) { openProfile(ProfileAnchor.WORKOUTS, weeksBack) }
            history?.let { WeekCard(it) { openProfile(ProfileAnchor.DEFICIT, weeksBack) } }
            DelayedProgress(!loadError && home.nutrition == null)
            if (loadError) {
                Text("Не удалось загрузить сводку", color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { attempt++ }) { Text("Повторить") }
            }
        }
    }
    if (streakOpen) home.streak?.let { state ->
        StreakDialog(state, close = { streakOpen = false }) {
            home.streak = withContext(Dispatchers.IO) {
                FoodStore(app, clock = clock).use { store ->
                    store.restoreStreak()
                    store.foodStreak()
                }
            }
            streakOpen = false
        }
    }
    if (choosingMeal) ModalBottomSheet(
        onDismissRequest = { choosingMeal = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
            Text("Какой приём?", style = MaterialTheme.typography.titleLarge)
            Meal.entries.forEach { meal ->
                TextButton(
                    onClick = {
                        choosingMeal = false
                        addFood(today, meal)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(meal.label) }
            }
        }
    }
}

@Composable
private fun TrainingCard(
    calendar: CalendarWeek, workout: WorkoutState, openWorkout: (Workout?) -> Unit, openProfile: () -> Unit,
) {
    val accent = diaryAccents(LocalDiaryDark.current, training = true).workout
    val scheme = MaterialTheme.colorScheme
    val active = workout.activeWorkout
    // WorkoutViewModel загружает все сессии из хранилища.
    val completed = remember(workout.list, calendar.today) {
        workout.list.filter { it.completed && it.day <= calendar.today }
    }
    val week = remember(calendar, completed) {
        completed.filter { it.day in calendar.dates }.groupingBy(Workout::day).eachCount()
    }
    val last = completed.maxOfOrNull { it.day }
    KiloCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WeekHeading("Тренировка", calendar.dateRange(), "Статистика: тренировки", openProfile)
            if (!workout.busy || completed.isNotEmpty()) {
                val stacked = LocalDensity.current.fontScale > 1.4f
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = if (stacked) Alignment.Top else Alignment.CenterVertically) {
                    TrainingCounter(week.values.sum(), if (calendar.weeksBack == 0) "на этой неделе" else "на прошлой неделе",
                        accent, Alignment.Start, if (stacked) Modifier.weight(1f) else Modifier, stacked)
                    TrainingCounter(completed.size, "всего", accent, Alignment.End,
                        if (stacked) Modifier.weight(1f) else Modifier, stacked)
                }
            }
            PeriodCalendar(ProfilePeriod.WEEK, ProfileWindow(calendar.monday, calendar.dates.last()),
                calendar.today, weekHeight = 26.dp, shortDates = true) { date ->
                val count = week[date] ?: 0
                val fill = when {
                    count > 0 -> accent
                    date >= calendar.today -> Color.Transparent
                    else -> scheme.surfaceContainerHighest
                }
                PeriodCalendarCell(workoutDayStatus(count), fill)
            }
            if (last != null && calendar.weeksBack == 0) {
                Text("Последняя тренировка: ${last.caption()}", style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant)
            }
            workout.error?.let { Text(it, color = scheme.error) }
            if (active != null) {
                ActiveWorkoutDetails(active, workout.clock, accent) { openWorkout(active) }
            } else {
                GlassButton(onClick = { openWorkout(null) }, accent = accent, modifier = Modifier.fillMaxWidth(),
                    enabled = !workout.busy) {
                    HomeButtonIcon("M8 5v14l11-7z", filled = true)
                    Text("Начать тренировку")
                }
            }
        }
    }
}

@Composable
private fun TrainingCounter(count: Int, caption: String, accent: Color, alignment: Alignment.Horizontal,
    modifier: Modifier, stacked: Boolean) {
    val number: @Composable () -> Unit = {
        Text(count.toString(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = accent)
    }
    val label: @Composable () -> Unit = {
        Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (stacked) {
        Column(modifier, horizontalAlignment = alignment) {
            number()
            label()
        }
    } else {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (alignment == Alignment.End) { label(); number() } else { number(); label() }
        }
    }
}

@Composable
private fun ActiveWorkoutDetails(active: Workout, clock: Clock, accent: Color, onOpen: () -> Unit) {
    val minutes by produceState(0L, active.startedAt, clock) {
        val start = active.startedAt ?: return@produceState
        while (true) {
            val seconds = Duration.between(start, LocalDateTime.now(clock)).seconds.coerceAtLeast(0)
            value = seconds / 60
            delay((60 - seconds % 60) * 1000)
        }
    }
    Column(Modifier.fillMaxWidth().clickable(onClick = onOpen), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        Text("Идёт тренировка", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column {
                Text(elapsedCaption(minutes), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("время", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column {
                Text("${active.sets.count { !it.planned }}/${active.sets.size}",
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("подходы", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        GlassButton(onOpen, accent, Modifier.fillMaxWidth(), style = GlassButtonStyle.Liquid) {
            Text("Продолжить")
        }
    }
}

internal fun elapsedCaption(minutes: Long): String =
    if (minutes < 60) "$minutes мин" else "${minutes / 60} ч ${(minutes % 60).toString().padStart(2, '0')} мин"

@Composable
private fun TodayCard(
    summary: HomeNutrition, streak: StreakState?, onStreak: () -> Unit, onClick: () -> Unit, onAddMeal: () -> Unit,
) {
    val accents = LocalDiaryAccents.current
    val nutrients = LocalNutrientColors.current
    val goal = summary.goals.kcal
    KiloCard(Modifier.fillMaxWidth(), onClick = onClick) {
        // Значок огонька занимает 48 dp: верхний отступ и низ строки уменьшены, чтобы карточка не выросла.
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = if (streak != null) 4.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val trim = if (streak != null) 12.dp.roundToPx().coerceAtMost(placeable.height) else 0
                layout(placeable.width, placeable.height - trim) { placeable.place(0, 0) }
            }, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Сегодня", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                streak?.let { StreakBadge(it, onStreak) }
            }
            if (streak?.milestone == true) StreakCongrats(streak.days)
            if (goal == null) {
                Text("${summary.calories.ringNumber(grouped = false)} ккал",
                    style = MaterialTheme.typography.titleLarge, color = nutrients.kcal)
                TextButton(onClick = onClick) { Text("Задать цель") }
            } else {
                val fraction = ringState(summary.calories, goal)?.fraction ?: 0f
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        progress = { fraction.coerceAtMost(1f) },
                        modifier = Modifier.size(38.dp),
                        color = nutrients.kcal,
                        strokeWidth = 4.dp,
                    )
                    Column {
                        Text(nutrientSummary("${summary.calories.ringNumber(grouped = false)} из $goal ккал", prefix = "съедено "))
                        Text(
                            calorieGoalStatus(summary.calories, goal, today = true, grouped = false),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val bars: @Composable (Modifier) -> Unit = { modifier ->
                    MacroBar("Б", summary.macros.protein, summary.goals.macros.protein, nutrients.protein, modifier)
                    MacroBar("Ж", summary.macros.fat, summary.goals.macros.fat, nutrients.fat, modifier)
                    MacroBar("У", summary.macros.carbs, summary.goals.macros.carbs, nutrients.carbs, modifier)
                }
                if (LocalDensity.current.fontScale >= 1.5f) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { bars(Modifier.fillMaxWidth()) }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { bars(Modifier.weight(1f)) }
                }
            }
            GlassButton(onAddMeal, accents.kcal, Modifier.fillMaxWidth().testTag("home-add-meal")) {
                HomeButtonIcon("M12 5v14M5 12h14")
                Text("Добавить приём пищи")
            }
        }
    }
}

@Composable
private fun HomeButtonIcon(pathData: String, filled: Boolean = false) {
    val path = remember(pathData) { PathParser().parsePathString(pathData).toPath() }
    val color = LocalContentColor.current
    Canvas(Modifier.size(18.dp)) {
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            drawPath(path, color, style = if (filled) Fill else Stroke(width = 2f, cap = StrokeCap.Round))
        }
    }
    Spacer(Modifier.width(8.dp))
}

@Composable
private fun MacroBar(label: String, total: String, goal: Int?, color: Color, modifier: Modifier) {
    val value = total.amount()
    val fraction = ringState(value, goal)?.fraction ?: 0f
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("$label ${value?.ringNumber(grouped = false) ?: "—"}${goal?.let { "/$it" }.orEmpty()} г",
            style = MaterialTheme.typography.labelSmall)
        LinearProgressIndicator(progress = { fraction.coerceAtMost(1f) }, modifier = Modifier.fillMaxWidth().height(3.dp), color = color)
    }
}

@Composable
private fun WeightCard(today: LocalDate, state: WeightGoalState, save: suspend (String) -> Unit, apply: suspend () -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var applying by remember { mutableStateOf(false) }
    var applyFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val progress = state.progress
    val current = progress.current
    val accent = LocalDiaryAccents.current.workout
    KiloCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Вес", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (current == null) Text("Вес ещё не записан")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                progress.start?.let { WeightMetric("Старт", it, Modifier.weight(1f)) }
                if (current != null) {
                    WeightMetric("Текущий", current, Modifier.weight(1f).testTag("weight-current")) {
                        progress.start?.let {
                            val alignment = if (progress.target == null) Alignment.End else Alignment.CenterHorizontally
                            WeightChange(current - it, alignment)
                        }
                    }
                }
                progress.target?.let { WeightMetric("Цель", it, Modifier.weight(1f)) }
            }

            if (progress.achieved) Text("Цель достигнута", style = MaterialTheme.typography.bodyMedium)
            if (progress.directionMismatch) {
                Text("Цель не совпадает с направлением", style = MaterialTheme.typography.bodyMedium)
            }
            progress.forecast?.let { date ->
                val pattern = if (date.year == today.year) "d MMMM" else "d MMMM yyyy"
                val caption = date.format(DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag("ru")))
                Text("Цель примерно к $caption", style = MaterialTheme.typography.bodyMedium)
            }

            state.adjustment?.let { adjustment ->
                val change = if (adjustment < 0) "−${-adjustment}" else "+$adjustment"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("$change ккал в день", style = MaterialTheme.typography.bodyMedium)
                    TextButton(enabled = !applying, onClick = {
                        if (applying) return@TextButton
                        applying = true
                        applyFailed = false
                        scope.launch {
                            try {
                                apply()
                            } catch (_: SQLException) {
                                applyFailed = true
                            } finally {
                                applying = false
                            }
                        }
                    }) { Text("Применить") }
                }
            }
            if (applyFailed) Text("Не удалось изменить дневную цель", color = MaterialTheme.colorScheme.error)

            GlassButton(onClick = { editing = true }, accent = accent, modifier = Modifier.fillMaxWidth()) {
                HomeButtonIcon("M4 20h16M7 20l2-12h6l2 12M10 12h4")
                Text("Записать вес")
            }
        }
    }
    if (editing) MaterialTheme(colorScheme = diaryColorScheme(LocalDiaryDark.current)) {
        WeightDialog((current ?: BigDecimal.ZERO).scaleDisplay(), { editing = false }, save)
    }
}

@Composable
private fun WeightMetric(
    label: String,
    weight: BigDecimal,
    modifier: Modifier,
    change: @Composable () -> Unit = {},
) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("${weight.display()} кг", style = MaterialTheme.typography.titleLarge)
        change()
    }
}

@Composable
private fun WeightChange(delta: BigDecimal, overflowAlignment: Alignment.Horizontal) {
    val change = when (delta.signum()) {
        1 -> "+${delta.display()} кг"
        -1 -> "−${delta.abs().display()} кг"
        else -> "без изменений"
    }
    Surface(
        // Под соседними значениями свободно: используем место для крупного текста.
        modifier = Modifier.wrapContentWidth(overflowAlignment, unbounded = true).padding(top = 8.dp),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .12f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(change, Modifier.semantics {
            contentDescription = "Изменение от стартового веса: $change"
        }.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun WeightDialog(initial: String, close: () -> Unit, save: suspend (String) -> Unit) {
    var weight by rememberSaveable { mutableStateOf(initial) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val value = weight.scaleWeight()
    AlertDialog(
        onDismissRequest = { if (!saving) close() },
        modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Записать вес") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WeightScale(weight, { weight = it; error = false }, enabled = !saving)
                if (error) Text("Не удалось сохранить замер", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !saving && value != null, onClick = {
                val record = value ?: return@TextButton
                saving = true
                error = false
                scope.launch {
                    try {
                        save(record.stripTrailingZeros().toPlainString())
                        close()
                    } catch (e: SQLException) {
                        error = true
                    } finally {
                        saving = false
                    }
                }
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = close) { Text("Отмена") } },
    )
}
