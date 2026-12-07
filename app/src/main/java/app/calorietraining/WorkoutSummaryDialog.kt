package app.calorietraining

import android.database.SQLException
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal data class WorkoutSummaryData(
    val comparisons: List<ExerciseComparison>,
    val firstTime: List<String>,
    val muscles: MuscleLoad,
    val volumeHistory: List<Workout>,
    val records: List<String>,
)

@Composable
internal fun rememberWorkoutSummary(workout: Workout, workouts: List<Workout>): WorkoutSummaryData {
    val app = LocalContext.current.applicationContext
    val exercises = remember(workout.sets) { workout.summaryExercises() }
    val initialMuscles = remember(workout) { muscleLoad(listOf(workout), workout.day) { photoForExercise(it)?.technique } }
    val history = remember(workout, workouts) { workout.volumeHistory(workouts) }
    val records = remember(workout, workouts) { workout.workoutRecords(workouts) }
    var comparisons by remember(workout, workouts) { mutableStateOf(emptyList<ExerciseComparison>()) }
    var firstTime by remember(workout, workouts) { mutableStateOf(emptyList<String>()) }
    var muscles by remember(workout) { mutableStateOf(initialMuscles) }
    LaunchedEffect(workout, workouts, app) {
        val (past, load) = withContext(Dispatchers.IO) {
            try {
                FoodStore(app).use { store ->
                    val custom = store.customMuscles()
                    val history = exercises.mapValues { (name, _) -> store.previousExercise(workout.day, workout.id, name) }
                    history to muscleLoad(listOf(workout), workout.day) { photoForExercise(it)?.technique ?: custom[it.searchKey()] }
                }
            } catch (_: SQLException) {
                null to initialMuscles
            }
        }
        if (past != null) {
            comparisons = exercises.mapNotNull { (name, sets) ->
                past[name]?.let { compareExercise(name, sets, it) }
            }
            firstTime = exercises.mapNotNull { (name, sets) ->
                name.takeIf { past[name] == null && sets.any { !it.planned } }
            }
        }
        muscles = load
    }
    return WorkoutSummaryData(comparisons, firstTime, muscles, history, records)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkoutSummaryPreview(workout: Workout, summary: WorkoutSummaryData, onOpen: () -> Unit) {
    KiloCard {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.width(116.dp)) { SummaryMuscles(summary.muscles, 76.dp, showCaptions = false) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val sets = workout.sets.count { it.isWorkingSet() }
                    val count = workoutCountWord(sets, "подход", "подхода", "подходов")
                    Text(listOfNotNull(workout.summaryMinutes()?.let { "$it мин" }, "$sets $count").joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium)
                    Text("${workout.workingVolume().groupedNumber()} кг", style = MaterialTheme.typography.titleLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ComparisonCount(summary.comparisons, ExerciseResult.Better)
                        ComparisonCount(summary.comparisons, ExerciseResult.Lower, "ниже")
                    }
                }
            }
            GlassTonalButton(onClick = onOpen, modifier = Modifier.fillMaxWidth(),
                contentPadding = ButtonDefaults.ContentPadding) { Text("Итоги") }
        }
    }
}

@Composable
internal fun WorkoutSummaryDialog(
    workout: Workout,
    summary: WorkoutSummaryData,
    today: LocalDate,
    onClose: () -> Unit,
    onSaveTemplate: () -> Unit,
    onRepeat: () -> Unit,
) {
    val density = LocalDensity.current
    val pager = rememberPagerState { 4 }
    val scope = rememberCoroutineScope()
    var shown by rememberSaveable { mutableIntStateOf(0) }
    fun show(page: Int) { scope.launch { pager.animateScrollToPage(page) } }

    // Окно рисуется под системными панелями: градиент идёт под строку состояния и жестовую панель.
    val properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    Dialog(onDismissRequest = onClose, properties = properties) {
        CompositionLocalProvider(LocalDensity provides density) {
            Surface(
                Modifier.fillMaxSize().testTag("summary-backdrop").trainingBackdrop(LocalDiaryDark.current),
                color = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp)) {
                    Box(Modifier.fillMaxWidth().height(52.dp)) {
                        Row(Modifier.align(Alignment.Center)) {
                            repeat(pager.pageCount) { page ->
                                val active = pager.currentPage == page
                                Box(Modifier.size(44.dp, 48.dp)
                                    .semantics { selected = active; contentDescription = "Страница ${page + 1} из 4" }
                                    .clickable(role = Role.Button) { show(page) }, contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(if (active) 18.dp else 8.dp, 8.dp).background(
                                        if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        CircleShape,
                                    ))
                                }
                            }
                        }
                        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterEnd)) {
                            Icon(painterResource(R.drawable.ic_close), "Закрыть")
                        }
                    }
                    HorizontalPager(state = pager, modifier = Modifier.weight(1f).testTag("summary-pager")) { page ->
                        val blocks = when (page) {
                            0 -> overviewBlocks(workout, summary.muscles)
                            1 -> comparisonBlocks(summary, if (workout.day == today) "Сегодня" else workout.day.caption())
                            2 -> volumeBlocks(workout, summary, today)
                            else -> nextBlocks(workout, onSaveTemplate, onRepeat)
                        }
                        SummaryPage(blocks, pager.settledPage == page, shown and (1 shl page) != 0) {
                            shown = shown or (1 shl page)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (pager.currentPage > 0) OutlinedButton(
                            onClick = { show(pager.currentPage - 1) }, modifier = Modifier.weight(1f),
                        ) { Text("Назад", textAlign = TextAlign.Center) }
                        val last = pager.currentPage == pager.pageCount - 1
                        Button(onClick = { if (last) onClose() else show(pager.currentPage + 1) },
                            modifier = Modifier.weight(1.3f)) {
                            Text(if (last) "Готово" else "Дальше", textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

private typealias SummaryBlock = @Composable (Float) -> Unit

/** Размер области слайда: блоки подбирают по нему высоту, чтобы занять экран. */
private val LocalSummaryPage = compositionLocalOf { DpSize(360.dp, 600.dp) }

@Composable
private fun SummaryPage(blocks: List<SummaryBlock>, active: Boolean, shown: Boolean, onShown: () -> Unit) {
    val progress = remember { Animatable(if (shown) 1f else 0f) }
    val advance = 60
    val entrance = 330
    val duration = entrance + advance * blocks.lastIndex
    LaunchedEffect(active) {
        if (shown && !active) progress.snapTo(1f)
        if (active && progress.value < 1f) {
            onShown()
            progress.animateTo(1f, tween(duration, easing = LinearEasing))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalSummaryPage provides DpSize(maxWidth, maxHeight)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                blocks.forEachIndexed { index, block ->
                    val fraction = ((progress.value * duration - index * advance) / entrance).coerceIn(0f, 1f)
                    val eased = LinearOutSlowInEasing.transform(fraction)
                    Box(Modifier.fillMaxWidth().graphicsLayer {
                        alpha = eased
                        translationY = (1f - eased) * 14.dp.toPx()
                    }) { block(eased) }
                }
            }
        }
    }
}

private val summaryClock = DateTimeFormatter.ofPattern("HH:mm")

private fun Workout.summaryMinutes(): Long? = minutes?.toLong() ?: startedAt?.let { start ->
    finishedAt?.let { Duration.between(start, it).toMinutes().coerceAtLeast(0) }
}

private fun overviewBlocks(workout: Workout, muscles: MuscleLoad): List<SummaryBlock> = listOf(
    { SummaryHeading("Тренировка завершена") },
    { Text(workout.title.ifBlank { "Тренировка" }, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold) },
    {
        val start = workout.startedAt
        val end = workout.finishedAt ?: start?.let { workout.minutes?.let { minutes -> it.plusMinutes(minutes.toLong()) } }
        val time = listOfNotNull(start?.format(summaryClock), end?.format(summaryClock)).joinToString("–")
        SecondaryText(listOf(workout.day.caption(), time).filter { it.isNotEmpty() }.joinToString(" · "))
    },
    {
        OverviewMetrics(workout)
    },
    {
        val page = LocalSummaryPage.current
        // Фигура 1:2 не выше, чем позволяет ширина половины слайда; остальное отдано шапке и сводке.
        val byWidth = (page.width - 8.dp) / 2 * (978f / 487f)
        val height = if (LocalDensity.current.fontScale > 1.4f) 145.dp else min(page.height - 250.dp, byWidth).coerceAtLeast(210.dp)
        SummaryMuscles(muscles, height, zoomable = true)
    },
)

@Composable
private fun OverviewMetrics(workout: Workout) {
    val values = listOf(
        "Время" to (workout.summaryMinutes()?.let { "$it мин" } ?: "—"),
        "Подходы" to workout.sets.count { it.isWorkingSet() }.toString(),
        "Объём" to "${workout.workingVolume().groupedNumber()} кг",
    )
    KiloCard {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(12.dp)) {
            if (maxWidth >= 280.dp && LocalDensity.current.fontScale <= 1.4f) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    values.forEach { (label, value) ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            SecondaryText(label)
                            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center)
                        }
                    }
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                values.forEach { (label, value) -> SummaryMetric(label, value) }
            }
        }
    }
}

@Composable
private fun SummaryMetric(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
    }
}

@Composable
private fun SummaryMuscles(load: MuscleLoad, height: Dp, showCaptions: Boolean = true, zoomable: Boolean = false) {
    val accent = LocalDiaryAccents.current.workout
    val shown = load.scores.filterKeys { it in load.primary }
    val maximum = shown.values.maxOrNull()?.toFloat() ?: 1f
    val names = shown.entries.sortedByDescending { it.value }
        .joinToString { (muscle, score) -> "${muscle.label} ${score.display()}" }
    MuscleDiagram("Нагрузка мышц за тренировку: $names", figureHeight = height, showCaptions = showCaptions,
        zoomable = zoomable) { muscle ->
        shown[muscle]?.let { accent.copy(alpha = 0.25f + 0.75f * it.toFloat() / maximum) } ?: Color.Transparent
    }
}

private fun comparisonBlocks(summary: WorkoutSummaryData, currentDayLabel: String): List<SummaryBlock> = buildList {
    add { SummaryHeading("По сравнению с прошлым разом") }
    if (summary.firstTime.isNotEmpty()) {
        val names = summary.firstTime.take(3).joinToString()
        val remaining = summary.firstTime.size - 3
        val suffix = if (remaining > 0) " …и ещё $remaining" else ""
        add {
            Row(Modifier.testTag("summary-first-time"), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FirstExerciseStar()
                Text("Впервые: $names$suffix", style = MaterialTheme.typography.titleSmall)
            }
        }
        if (summary.comparisons.isEmpty()) {
            add { Text("В следующий раз здесь будет сравнение", style = MaterialTheme.typography.bodyMedium) }
        }
    }
    if (summary.comparisons.isNotEmpty()) {
        add { ComparisonCounts(summary.comparisons) }
        summary.comparisons.forEach { comparison -> add { ComparisonCard(comparison, currentDayLabel) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComparisonCounts(comparisons: List<ExerciseComparison>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(ExerciseResult.Better, ExerciseResult.Lower, ExerciseResult.Equal).forEach {
            ComparisonCount(comparisons, it, hideZero = false)
        }
    }
}

@Composable
private fun ComparisonCount(comparisons: List<ExerciseComparison>, result: ExerciseResult,
    label: String = result.label, hideZero: Boolean = true) {
    if (comparisons.isEmpty()) return
    val count = comparisons.count { it.status == result }
    if (!hideZero || count > 0) ResultLabel("$count $label", result)
}

@Composable
private fun ComparisonCard(comparison: ExerciseComparison, currentDayLabel: String) {
    KiloCard {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(comparison.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (comparison.current == null) {
                SecondaryText("Без рабочих подходов")
            } else {
                ResultLabel(comparison.status.label, comparison.status)
                comparison.previous?.let { previous ->
                    SummaryMetric(comparison.previousDay?.caption().orEmpty(), previous.caption())
                }
                SummaryMetric(currentDayLabel, comparison.current.caption())
                if (comparison.delta.isNotEmpty()) ResultLabel(comparison.delta, comparison.status)
            }
        }
    }
}

@Composable
private fun ResultLabel(label: String, result: ExerciseResult, style: TextStyle = MaterialTheme.typography.labelMedium) {
    val accents = baseAccents(LocalDiaryDark.current)
    val color = when (result) {
        ExerciseResult.Better -> accents.protein
        ExerciseResult.Lower -> accents.carbs
        ExerciseResult.Equal, ExerciseResult.First -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(label, Modifier.background(color.copy(alpha = .12f), RoundedCornerShape(8.dp)).padding(6.dp, 3.dp),
        color = color, style = style)
}

private fun volumeBlocks(workout: Workout, summary: WorkoutSummaryData, today: LocalDate): List<SummaryBlock> = buildList {
    add { SummaryHeading("Общий объём") }
    add { Text("${workout.workingVolume().groupedNumber()} кг", style = MaterialTheme.typography.displayMedium,
        fontWeight = FontWeight.Bold) }
    val history = summary.volumeHistory
    if (history.isNotEmpty()) {
        val previous = history[history.lastIndex - 1]
        val delta = workout.workingVolume() - previous.workingVolume()
        add {
            val day = previous.day.caption()
            val big = MaterialTheme.typography.titleSmall
            when (delta.signum()) {
                1 -> ResultLabel("На ${delta.groupedNumber()} кг больше, чем $day", ExerciseResult.Better, big)
                -1 -> ResultLabel("На ${delta.abs().groupedNumber()} кг меньше, чем $day", ExerciseResult.Lower, big)
                else -> ResultLabel("Столько же, сколько $day", ExerciseResult.Equal, big)
            }
        }
        add { progress -> VolumeBars(history, today, progress) }
        add { SecondaryText("Тренировки «${workout.title}»") }
    }
    summary.records.forEach { record ->
        add { RecordCard(record) }
    }
}

/** Рекорд «название вес × повторы»: вес с повторами на отдельной строке и без переноса внутри. */
@Composable
private fun RecordCard(record: String) {
    val split = Regex("^(.*) (\\S+ кг|своё тело) × (\\S+)$").matchEntire(record)
    val name = split?.groupValues?.get(1) ?: record
    val result = split?.let { "${it.groupValues[2]} × ${it.groupValues[3]}".replace(' ', '\u00A0') }
    KiloCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SecondaryText("Рекорд")
            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            result?.let { Text(it, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
        }
    }
}

private val volumeBarDate = DateTimeFormatter.ofPattern("dd.MM")

@Composable
private fun VolumeBars(workouts: List<Workout>, today: LocalDate, progress: Float) {
    val volumes = remember(workouts) { workouts.map { it.workingVolume() } }
    val max = volumes.max().toFloat().coerceAtLeast(1f)
    val color = LocalDiaryAccents.current.workout
    val barsHeight = (LocalSummaryPage.current.height - 380.dp).coerceIn(120.dp, 220.dp)
    KiloCard {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            workouts.forEachIndexed { index, workout ->
                val latest = index == workouts.lastIndex
                val showToday = latest && workout.day == today
                val date = workout.day.format(volumeBarDate)
                val label = if (showToday && LocalDensity.current.fontScale <= 1.4f) "Сегодня" else date
                val spokenDate = if (showToday) "Сегодня, $date" else date
                Column(Modifier.weight(1f).semantics { contentDescription = "$spokenDate · ${volumes[index].groupedNumber()} кг" },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(barsHeight).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().height(barsHeight * (volumes[index].toFloat() / max).coerceAtLeast(.02f))
                            .graphicsLayer { scaleY = progress; transformOrigin = TransformOrigin(.5f, 1f) }
                            .background(color.copy(alpha = if (latest) 1f else .35f), RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp)))
                    }
                    Text(label, Modifier.padding(top = 5.dp), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

private fun nextBlocks(workout: Workout, onSave: () -> Unit, onRepeat: () -> Unit): List<SummaryBlock> = listOf(
    { SummaryHeading("Что дальше") },
    {
        NextAction("Сохранить как шаблон", "Заготовка для будущих тренировок", workout.sets.isNotEmpty(), onSave) {
            Icon(painterResource(R.drawable.ic_exercise_catalog), null, Modifier.size(32.dp))
        }
    },
    {
        NextAction("Повторить в другой день", "Те же упражнения на новую дату", workout.sets.any { !it.planned }, onRepeat) {
            WorkoutDetailIcon(WorkoutDetailSymbol.Date, iconSize = 32.dp)
        }
    },
)

/** Крупная карточка-действие слайда «Что дальше»: на всю ширину, без обводки. */
@Composable
private fun NextAction(title: String, hint: String, enabled: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val height = ((LocalSummaryPage.current.height - 120.dp) / 2).coerceIn(96.dp, 160.dp)
    KiloCard(Modifier.fillMaxWidth().heightIn(min = height).testTag("summary-action-$title"), onClick = onClick, enabled = enabled) {
        Row(Modifier.fillMaxWidth().heightIn(min = height).padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).background(LocalDiaryAccents.current.workout.copy(alpha = .16f), CircleShape),
                contentAlignment = Alignment.Center) { icon() }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                SecondaryText(hint)
            }
        }
    }
}

@Composable
private fun SummaryHeading(text: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
}

@Composable
private fun SecondaryText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

internal enum class WorkoutDetailSymbol { Edit, Date, Clock, Duration }

@Composable
internal fun WorkoutDetailRow(
    label: String,
    value: String? = null,
    symbol: WorkoutDetailSymbol? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        symbol?.let { WorkoutDetailIcon(it) }
        val labelColor = if (enabled) MaterialTheme.colorScheme.onSurface else color.copy(alpha = .55f)
        if (value != null && LocalDensity.current.fontScale > 1.4f) {
            Column(Modifier.weight(1f)) {
                Text(label, color = labelColor)
                Text(value, color = color, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            Text(label, Modifier.weight(1.4f), color = labelColor)
            value?.let { Text(it, Modifier.weight(1f), color = color, textAlign = TextAlign.End) }
        }
    }
}

@Composable
internal fun WorkoutDetailIcon(symbol: WorkoutDetailSymbol, description: String? = null, iconSize: Dp = 22.dp) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(iconSize).then(if (description == null) Modifier else Modifier.semantics { contentDescription = description })) {
        val u = size.width / 24f
        fun point(x: Int, y: Int) = Offset(x * u, y * u)
        fun line(x: Int, y: Int, x2: Int, y2: Int) =
            drawLine(color, point(x, y), point(x2, y2), 1.7f * u, StrokeCap.Round)
        when (symbol) {
            WorkoutDetailSymbol.Edit -> {
                line(4, 20, 4, 16)
                line(4, 16, 16, 4)
                line(16, 4, 20, 8)
                line(20, 8, 8, 20)
                line(8, 20, 4, 20)
                line(13, 7, 17, 11)
            }
            WorkoutDetailSymbol.Date -> {
                drawRoundRect(color, point(3, 5), Size(18 * u, 16 * u),
                    androidx.compose.ui.geometry.CornerRadius(2 * u), style = Stroke(1.7f * u))
                line(3, 10, 21, 10)
                line(8, 3, 8, 7)
                line(16, 3, 16, 7)
            }
            WorkoutDetailSymbol.Clock, WorkoutDetailSymbol.Duration -> {
                val timer = symbol == WorkoutDetailSymbol.Duration
                val center = if (timer) 13 else 12
                drawCircle(color, (if (timer) 8 else 9) * u, point(12, center), style = Stroke(1.7f * u))
                line(12, 8, 12, center)
                if (timer) line(9, 2, 15, 2) else line(12, center, 15, 14)
            }
        }
    }
}
