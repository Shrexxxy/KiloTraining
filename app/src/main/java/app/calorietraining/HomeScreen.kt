package app.calorietraining

import android.app.Application
import android.database.SQLException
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

internal data class HomeNutrition(val calories: BigDecimal, val macros: Macros, val goals: DailyGoals)

internal class HomeData {
    var nutrition by mutableStateOf<HomeNutrition?>(null)
    var history by mutableStateOf<DeficitHistory?>(null)
    var weights by mutableStateOf<List<Measurement>?>(null)
}

private fun FoodStore.recentWeights(today: LocalDate): List<Measurement> = readableDatabase.rawQuery(
    "SELECT day,weight,fat FROM measurement WHERE day<=? AND weight!='' ORDER BY day DESC LIMIT 2",
    arrayOf(today.toString()),
).use { rows ->
    buildList {
        while (rows.moveToNext()) add(Measurement(LocalDate.parse(rows.getString(0)), rows.getString(1), rows.getString(2)))
    }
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
    showingDeficit: Boolean = false,
    openDeficit: () -> Unit = {},
    closeDeficit: () -> Unit = {},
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
    val calendar = remember(today) { CalendarWeek(today) }
    val history = home.history?.takeIf { it.calendar == calendar }
    var choosingMeal by rememberSaveable { mutableStateOf(false) }
    var loadError by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(app, home, today, attempt) {
        loadError = false
        try {
            val previousWeights = home.weights
            val (summary, recent, history) = withContext(Dispatchers.IO) {
                FoodStore(app).use { store ->
                    val entries = store.entries(today)
                    Triple(HomeNutrition(entries.sumOf { it.calories }, entries.dailyMacros(), store.goalsFor(today)),
                        store.recentWeights(today), store.deficitHistory(today))
                }
            }
            home.nutrition = summary
            home.history = history
            // Сохранение веса могло завершиться после начала чтения.
            if (home.weights === previousWeights) home.weights = recent
        } catch (e: SQLException) {
            loadError = true
        }
    }

    val scroll = rememberScrollState()
    if (showingDeficit) {
        DeficitScreen(history, closeDeficit)
        return
    }

    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, bottom = 16.dp + LocalDiaryNavigationClearance.current),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                ScreenTitleRow("Главная")
                Text(today.caption(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            home.nutrition?.let { TodayCard(it, onClick = { openNutrition(today) }, onAddMeal = { choosingMeal = true }) }
            home.weights?.let { recent ->
                WeightCard(today, recent) { weight ->
                    val saveDay = LocalDate.now(workout.clock)
                    val updated = withContext(Dispatchers.IO) {
                        FoodStore(app).use { store ->
                            store.saveWeight(saveDay, weight)
                            store.recentWeights(saveDay)
                        }
                    }
                    home.weights = updated
                    attempt++
                }
            }
            TrainingCard(calendar, workout, openWorkout)
            history?.let { WeekCard(it, openDeficit) }
            DelayedProgress(!loadError && home.nutrition == null)
            if (loadError) {
                Text("Не удалось загрузить сводку", color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { attempt++ }) { Text("Повторить") }
            }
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
private fun TrainingCard(calendar: CalendarWeek, workout: WorkoutState, openWorkout: (Workout?) -> Unit) {
    val accent = diaryAccents(LocalDiaryDark.current, training = true).workout
    val scheme = MaterialTheme.colorScheme
    val active = workout.activeWorkout
    // WorkoutViewModel загружает все сессии из хранилища.
    val completed = remember(workout.list) { workout.list.filter(Workout::completed) }
    val week = remember(calendar, completed) {
        completed.filter { it.day in calendar.dates }.groupingBy(Workout::day).eachCount()
    }
    val last = completed.maxOfOrNull { it.day }
    val resume = active?.let { { openWorkout(it) } }
    GlassCard(accent, Modifier.fillMaxWidth(), onClick = resume) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WeekHeading("Тренировка", calendar.dateRange())
            if (!workout.busy || completed.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(week.values.sum().toString(), style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold, color = accent)
                    Column {
                        Text("на этой неделе", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        Text("всего ${completed.size}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                }
            }
            WeekCalendar(calendar, height = 26.dp) { date ->
                val count = week[date] ?: 0
                val fill = when {
                    count > 0 -> accent
                    date >= calendar.today -> Color.Transparent
                    else -> scheme.surfaceContainerHighest
                }
                val status = when {
                    count == 0 && date > calendar.today -> "будущий день"
                    count == 0 -> "тренировок нет"
                    count % 100 in 11..14 -> "$count тренировок"
                    count % 10 == 1 -> "$count тренировка"
                    count % 10 in 2..4 -> "$count тренировки"
                    else -> "$count тренировок"
                }
                WeekCalendarCell(status, fill)
            }
            if (last != null) {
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
private fun ActiveWorkoutDetails(active: Workout, clock: Clock, accent: Color, onOpen: () -> Unit) {
    val minutes by produceState(0L, active.startedAt, clock) {
        val start = active.startedAt ?: return@produceState
        while (true) {
            val seconds = Duration.between(start, LocalDateTime.now(clock)).seconds.coerceAtLeast(0)
            value = seconds / 60
            delay((60 - seconds % 60) * 1000)
        }
    }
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

internal fun elapsedCaption(minutes: Long): String =
    if (minutes < 60) "$minutes мин" else "${minutes / 60} ч ${(minutes % 60).toString().padStart(2, '0')} мин"

@Composable
private fun TodayCard(summary: HomeNutrition, onClick: () -> Unit, onAddMeal: () -> Unit) {
    val accents = LocalDiaryAccents.current
    val nutrients = LocalNutrientColors.current
    val goal = summary.goals.kcal
    GlassCard(accents.kcal, Modifier.fillMaxWidth(), onClick = onClick) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Сегодня", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (goal == null) {
                Text("${summary.calories.ringNumber(grouped = false)} ккал", style = MaterialTheme.typography.titleLarge)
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
                        Text("съедено ${summary.calories.ringNumber(grouped = false)} из $goal ккал")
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
private fun WeightCard(today: LocalDate, recent: List<Measurement>, save: suspend (String) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val latest = recent.firstOrNull()
    GlassCard(LocalDiaryAccents.current.workout, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Вес", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (latest == null) {
                Text("Вес ещё не записан")
            } else {
                val weight = latest.weight.amount()
                Text("${weight?.display() ?: latest.weight} кг", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(latest.day.caption(), style = MaterialTheme.typography.bodySmall)
                    val previous = recent.getOrNull(1)?.weight?.amount()
                    if (weight != null && previous != null) {
                        val delta = weight - previous
                        val change = when (delta.signum()) {
                            1 -> "+${delta.display()} кг"
                            -1 -> "−${delta.abs().display()} кг"
                            else -> "без изменений"
                        }
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(
                                change,
                                modifier = Modifier.semantics {
                                    contentDescription = "Изменение с прошлого замера: $change"
                                }.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
            val accents = LocalDiaryAccents.current
            GlassButton(onClick = { editing = true }, accent = accents.workout, modifier = Modifier.fillMaxWidth()) {
                HomeButtonIcon("M4 20h16M7 20l2-12h6l2 12M10 12h4")
                Text("Записать вес")
            }
        }
    }
    if (editing) MaterialTheme(colorScheme = diaryColorScheme(LocalDiaryDark.current)) {
        WeightDialog((latest?.weight?.amount() ?: BigDecimal.ZERO).scaleDisplay(), { editing = false }, save)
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
