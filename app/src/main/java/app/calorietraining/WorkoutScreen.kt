package app.calorietraining

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

private val workoutTimeFormat = DateTimeFormatter.ofPattern("HH:mm")

private fun Workout.dateTimeCaption() = day.caption() + (startedAt?.let { " · ${it.format(workoutTimeFormat)}" } ?: "")

private fun Workout.captionWithStatus() = dateTimeCaption() + (status?.let { " · ${it.label}" } ?: "")

@Composable
fun WorkoutContent(state: WorkoutState, event: (WorkoutEvent) -> Unit, modifier: Modifier = Modifier) =
    TrainingPalette { WorkoutContentBody(state, event, modifier) }

@Composable
private fun WorkoutContentBody(state: WorkoutState, event: (WorkoutEvent) -> Unit, modifier: Modifier) {
    var recording by rememberSaveable { mutableStateOf(false) }
    var choosingStart by rememberSaveable { mutableStateOf(false) }
    var showingTemplates by rememberSaveable { mutableStateOf(false) }
    val opened = state.list.firstOrNull { it.id == state.opened }
    val session = state.session
    val draft = state.draft
    Scaffold(modifier = modifier, containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            DelayedProgress(state.busy)
            when {
                session != null && draft != null ->
                    SetEditor(state, session, draft, event, Modifier.consumeWindowInsets(padding))
                opened != null -> key(opened.id) { WorkoutDetails(state, opened, event) }
                showingTemplates -> Column(Modifier.padding(bottom = LocalDiaryNavigationClearance.current)) {
                    WorkoutTemplateLibrary(state, event) { showingTemplates = false }
                }
                else -> WorkoutFeed(state, event, onRecord = { recording = true },
                    onStart = { choosingStart = true }, onTemplates = { showingTemplates = true })
            }
        }
    }
    if (choosingStart) WorkoutStartSheet(state, onClose = { choosingStart = false }, onStart = {
        choosingStart = false
        event(it)
    })
    if (recording) WorkoutDateTimeDialog("Записать тренировку", "Записать", LocalDateTime.now(state.clock),
        onClose = { recording = false }, onConfirm = { recording = false; event(WorkoutEvent.Record(it)) })
}

@Composable
private fun ColumnScope.WorkoutFeed(
    state: WorkoutState, event: (WorkoutEvent) -> Unit, onRecord: () -> Unit,
    onStart: () -> Unit, onTemplates: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val active = state.activeWorkout
    val now = workoutNow(state, active, event)
    val history = state.list.filterNot { it.id == active?.id }
    ScreenTitleRow("Тренировки") {
        OutlinedButton(onTemplates, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            border = BorderStroke(1.dp, if (LocalDiaryDark.current) colors.outlineVariant else colors.outline)) {
            Text("Мои шаблоны")
        }
    }
    state.error?.let { Text(it, color = colors.error) }
    LazyColumn(Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 14.dp + LocalDiaryNavigationClearance.current)) {
        item(key = "workout-controls") {
            if (active == null) {
                WorkoutStartActions(!state.busy, onStart, onRecord)
            } else {
                ActiveWorkoutCard(active, now) { event(WorkoutEvent.Open(active.id)) }
            }
        }
        item(key = "workout-history-heading") {
            Text("История", Modifier.padding(top = 16.dp, bottom = 4.dp),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        if (history.isEmpty() && !state.busy && state.error == null) {
            item(key = "workout-history-empty") {
                Text("Тренировок пока нет", Modifier.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        items(history, key = { it.id }) { workout ->
            WorkoutHistoryRow(workout, now.year) { event(WorkoutEvent.Open(workout.id)) }
        }
    }
}

@Composable
private fun WorkoutStartActions(enabled: Boolean, onStart: () -> Unit, onRecord: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Button(
            onClick = onStart, enabled = enabled, modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text("Начать тренировку", Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Box(Modifier.padding(start = 8.dp).size(40.dp)
                .background(colors.onPrimary.copy(alpha = .14f), CircleShape).clearAndSetSemantics {},
                contentAlignment = Alignment.Center) {
                Text("▶", style = MaterialTheme.typography.titleSmall)
            }
        }
        val recordLabel = "Добавить прошедшую тренировку"
        val recordHint = "Внести в историю уже сделанную тренировку"
        TextButton(
            onClick = onRecord,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = "$recordLabel. $recordHint" },
            colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant),
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(recordLabel, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                Text(recordHint, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun ActiveWorkoutCard(workout: Workout, now: LocalDateTime, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val styles = MaterialTheme.typography
    val green = diaryAccents(LocalDiaryDark.current).protein
    val exerciseCount = remember(workout.sets) { workout.sets.map { it.exercise }.distinct().size }
    val name = workout.title.ifBlank { "Тренировка" }
    val title = name + if (exerciseCount > 0) " · ${exerciseCountCaption(exerciseCount)}" else ""
    val elapsed = workout.startedAt?.let { start ->
        formatRestElapsed(Duration.between(start, now).seconds.coerceAtLeast(0))
    }
    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth().testTag("active-workout-card").semantics {
            role = Role.Button
            contentDescription = listOfNotNull("Открыть идущую тренировку", name, elapsed).joinToString(". ")
        },
        shape = MaterialTheme.shapes.large,
        color = green.copy(alpha = .12f).compositeOver(colors.surfaceContainer),
        border = BorderStroke(1.dp, green.copy(alpha = .55f)),
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(7.dp).background(green, CircleShape))
                    Text("Идёт тренировка", style = styles.labelLarge, color = green)
                }
                FlowRow(Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(title, Modifier.weight(1f).padding(end = 8.dp),
                        style = styles.titleMedium, fontWeight = FontWeight.Bold)
                    if (elapsed != null) {
                        Text(elapsed, style = styles.headlineSmall, fontWeight = FontWeight.Bold, color = green)
                    }
                }
                Text(workout.completedSetsCaption(), style = styles.bodySmall, color = colors.onSurfaceVariant)
            }
            Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(20.dp), tint = green)
        }
    }
}

private val historyDateFormat = DateTimeFormatter.ofPattern("LLL, EEE", Locale.forLanguageTag("ru"))

@Composable
private fun WorkoutHistoryRow(workout: Workout, currentYear: Int, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val styles = MaterialTheme.typography
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.width(58.dp).clearAndSetSemantics { contentDescription = workout.captionWithStatus() },
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(workout.day.dayOfMonth.toString(), style = styles.headlineSmall, fontWeight = FontWeight.Bold)
            Text(workout.day.format(historyDateFormat), style = styles.labelSmall, color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center)
            if (workout.day.year != currentYear) {
                Text(workout.day.year.toString(), style = styles.labelSmall, color = colors.onSurfaceVariant)
            }
            workout.startedAt?.let {
                Text(it.format(workoutTimeFormat), style = styles.labelSmall, color = colors.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(workout.title.ifBlank { "Тренировка" }, style = styles.titleMedium, fontWeight = FontWeight.Bold)
                if (workout.status == WorkoutStatus.Plan) {
                    Text(WorkoutStatus.Plan.label, style = styles.labelSmall, color = colors.onSurfaceVariant)
                }
            }
            val exercises = workout.sets.map { it.exercise }.distinct()
            if (exercises.isNotEmpty()) WorkoutHistoryIcons(exercises)
            Text(workout.historyMetrics(), style = styles.bodySmall, color = colors.onSurfaceVariant)
        }
    }
    HorizontalDivider(color = colors.outlineVariant)
}

@Composable
private fun WorkoutHistoryIcons(exercises: List<String>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val size = 40.dp
        val spacing = 4.dp
        val slots = ((maxWidth + spacing) / (size + spacing)).toInt()
        if (slots == 0) return@BoxWithConstraints
        val count = if (exercises.size > slots) slots - 1 else exercises.size
        val more = exercises.size - count
        Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
            exercises.take(count).forEach { WorkoutExerciseIcon(it) }
            if (more > 0) {
                Box(Modifier.size(size).clearAndSetSemantics { contentDescription = "Ещё ${exerciseCountCaption(more)}" },
                    contentAlignment = Alignment.Center) {
                    Text("+$more", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private fun Workout.completedSetsCaption(): String {
    val count = sets.count { !it.planned }
    return "$count ${workoutCountWord(count, "подход", "подхода", "подходов")}"
}

private fun Workout.historyMetrics() = buildList {
    add(completedSetsCaption())
    minutes?.let { add("$it мин") }
    if (sets.any { !it.planned && it.weight.amount() != null }) {
        val kg = volume()
        add(if (kg >= BigDecimal(1000)) "${kg.movePointLeft(3).setScale(1, RoundingMode.HALF_UP).display()} т"
            else "${kg.groupedNumber()} кг")
    }
}.joinToString(" · ")
private fun Workout.elapsedMinutes(now: LocalDateTime): Long? =
    if (active) startedAt?.let { Duration.between(it, now).toMinutes().coerceAtLeast(0) }
    else minutes?.toLong()

@Composable
private fun workoutNow(state: WorkoutState, workout: Workout?, event: (WorkoutEvent) -> Unit): LocalDateTime {
    var now by remember(state.clock, workout?.lastDoneAt) { mutableStateOf(LocalDateTime.now(state.clock)) }
    LaunchedEffect(state.clock, workout?.id, workout?.active, workout?.lastDoneAt) {
        while (workout?.active == true) {
            now = LocalDateTime.now(state.clock)
            val last = workout.lastDoneAt ?: workout.startedAt
            if (last != null && now >= last.plusHours(3)) {
                event(WorkoutEvent.Refresh)
                break
            }
            delay(1000)
        }
    }
    return now
}

@Composable
private fun WorkoutDetails(state: WorkoutState, workout: Workout, event: (WorkoutEvent) -> Unit) {
    var exerciseDetails by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val now = workoutNow(state, workout, event)
    val today = now.toLocalDate()
    val setColumnTitle = if (workout.active || workout.day == today) "Сегодня" else workout.day.shortCaption(today)
    exerciseDetails?.let { name ->
        val photo = photoForExercise(name)
        Box(Modifier.padding(bottom = LocalDiaryNavigationClearance.current)) {
            if (photo != null) ExerciseMusclesScreen(photo, onBack = { exerciseDetails = null })
            else CustomMusclesScreen(name, onBack = { exerciseDetails = null })
        }
        return
    }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var replacing by rememberSaveable { mutableStateOf(false) }
    var savingTemplate by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    val label = workout.title.ifBlank { "Тренировка" }
    var editingDuration by rememberSaveable { mutableStateOf(false) }
    var moveDate by rememberSaveable(workout.day.toEpochDay()) { mutableStateOf<Long?>(null) }
    var repeating by rememberSaveable { mutableStateOf(false) }
    val repeatWorkout = {
        repeating = true
        moveDate = LocalDate.now(state.clock).toEpochDay()
    }
    val saveTemplate = { title = workout.title; savingTemplate = true }
    var editingStart by rememberSaveable { mutableStateOf(false) }
    var finishing by rememberSaveable { mutableStateOf(false) }
    var openingSummary by rememberSaveable { mutableStateOf(false) }
    var showingSummary by rememberSaveable { mutableStateOf(false) }
    val viewing = workout.completed && state.editing != workout.id
    LaunchedEffect(openingSummary, state.busy, workout.completed) {
        if (openingSummary && !state.busy) {
            showingSummary = workout.completed
            openingSummary = false
        }
    }
    val summary = if (workout.completed) rememberWorkoutSummary(workout, state.list) else null
    if (showingSummary && summary != null) {
        WorkoutSummaryDialog(workout, summary, today, onClose = { showingSummary = false },
            onSaveTemplate = saveTemplate, onRepeat = repeatWorkout)
    }
    val subtitle = if (workout.active) workout.activeCaption(workout.elapsedMinutes(now),
        state.activeExercises.planned.isNotEmpty() || workout.sets.any { it.planned }) else workout.captionWithStatus()
    ScreenHeader(label, onBack = { event(WorkoutEvent.BackToList) }, subtitle = subtitle) {
        IconButton(onClick = { title = workout.title; renaming = true }) {
            WorkoutDetailIcon(WorkoutDetailSymbol.Edit, "Переименовать")
        }
        if (workout.active) {
            ActiveWorkoutMenu(
                time = workout.startedAt?.format(workoutTimeFormat),
                canRepeat = workout.sets.any { !it.planned },
                canSaveTemplate = workout.sets.isNotEmpty(),
                onTime = { editingStart = true },
                onRepeat = repeatWorkout,
                onSaveTemplate = saveTemplate,
                onDelete = { confirm = true },
            )
        }
    }
    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (finishing) AlertDialog(onDismissRequest = { finishing = false },
        title = { Text("Завершить тренировку?") },
        confirmButton = { TextButton(enabled = !state.busy, onClick = {
            finishing = false
            openingSummary = true
            event(WorkoutEvent.Finish(workout.id))
        }) { Text("Завершить") } },
        dismissButton = { TextButton(onClick = { finishing = false }) { Text("Отмена") } })

    if (workout.completed) GlassTonalButton(onClick = {
        event(if (viewing) WorkoutEvent.StartEdit(workout.id) else WorkoutEvent.StopEdit)
    }, modifier = Modifier.fillMaxWidth(), contentPadding = ButtonDefaults.ContentPadding) {
        Text(if (viewing) "Редактировать" else "Готово")
    }
    if (editingDuration) {
        var input by rememberSaveable { mutableStateOf(workout.minutes?.toString().orEmpty()) }
        val minutes = input.toIntOrNull()
        val valid = input.isEmpty() || minutes in workoutMinutesRange
        AlertDialog(onDismissRequest = { editingDuration = false },
            title = { Text("Длительность тренировки") },
            text = {
                DiaryTextField(input, { input = it }, singleLine = true, isError = !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text("Минуты") }, supportingText = {
                        Text(if (valid) "Можно оставить пустым" else "Введите от 1 до 1440 минут")
                    })
            },
            confirmButton = { TextButton(enabled = valid, onClick = {
                event(WorkoutEvent.Duration(workout.id, minutes))
                editingDuration = false
            }) { Text("Сохранить") } },
            dismissButton = { TextButton(onClick = { editingDuration = false }) { Text("Отмена") } })
    }
    if (editingStart) WorkoutDateTimeDialog(
        "Изменить время начала", "Сохранить", workout.startedAt ?: workout.day.atStartOfDay(),
        onClose = { editingStart = false },
        onConfirm = { event(WorkoutEvent.ChangeStart(workout.id, it)); editingStart = false },
    )
    moveDate?.let { epoch ->
        val destination = java.time.LocalDate.ofEpochDay(epoch)
        AlertDialog(onDismissRequest = { moveDate = null },
            title = { Text(if (repeating) "Повторить тренировку" else "Перенести тренировку") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("$label · ${workout.day.caption()}")
                    if (repeating) Text("Подходов в плане: ${workout.sets.count { !it.planned }}. Отмечайте их по мере выполнения.")
                    Text("Новая дата", style = MaterialTheme.typography.labelLarge)
                    DiaryDaySelector(destination, true, { moveDate = it.toEpochDay() })
                }
            },
            confirmButton = {
                Button(enabled = (repeating || destination != workout.day), onClick = {
                    moveDate = null
                    event(if (repeating) WorkoutEvent.Repeat(workout.id, destination)
                        else WorkoutEvent.Move(workout.id, destination))
                }) { Text(if (repeating) "Создать план" else "Перенести") }
            },
            dismissButton = { TextButton(onClick = { moveDate = null }) { Text("Отмена") } })
    }
    if (replacing) TemplateChangeDialog(state.templates, label, onClose = { replacing = false },
        onChange = { template, _ ->
            event(WorkoutEvent.ReplaceTemplate(template.id, workout.id))
            replacing = false
        })
    if (renaming || savingTemplate) AlertDialog(
        onDismissRequest = { renaming = false; savingTemplate = false },
        title = { Text(if (savingTemplate) "Название шаблона" else "Название тренировки") },
        text = {
            DiaryTextField(title, { title = it }, singleLine = true,
                label = { Text("Название") }, placeholder = { Text("Спина и бицепс") })
        },
        confirmButton = { TextButton(enabled = (!savingTemplate || title.isNotBlank()), onClick = {
            event(if (savingTemplate) WorkoutEvent.SaveTemplate(workout.id, title) else WorkoutEvent.Rename(workout.id, title))
            renaming = false
            savingTemplate = false
        }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = { renaming = false; savingTemplate = false }) { Text("Отмена") } }
    )
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Удалить тренировку?") },
        text = { Text("Подходы тоже удалятся. Отменить нельзя.") },
        confirmButton = {
            Button(enabled = !state.busy, onClick = { confirm = false; event(WorkoutEvent.Remove(workout.id)) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError)) { Text("Удалить") }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Отмена") } })
    if (workout.active) {
        ActiveWorkoutBody(state, workout, now, setColumnTitle, listState, event,
            onMuscles = { exerciseDetails = it }, onFinish = { finishing = true })
        return
    }
    val rests = remember(workout.sets) { workout.restBySet() }
    val exercises = remember(workout.sets) { workout.exerciseCards() }
    val history = state.history?.takeIf { it.session == workout.id && it.day == workout.day }
    val timeRows: @Composable () -> Unit = {
        WorkoutDetailPanel {
            Column(Modifier.fillMaxWidth()) {
                WorkoutDetailRow("Дата", workout.day.caption(), WorkoutDetailSymbol.Date) {
                    repeating = false
                    moveDate = workout.day.toEpochDay()
                }
                HorizontalDivider()
                WorkoutDetailRow("Начало", workout.startedAt?.format(workoutTimeFormat) ?: "—", WorkoutDetailSymbol.Clock) {
                    editingStart = true
                }
                HorizontalDivider()
                WorkoutDetailRow("Длительность", workout.elapsedMinutes(now)?.let { "$it мин" } ?: "—",
                    WorkoutDetailSymbol.Duration) { editingDuration = true }
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp + LocalDiaryNavigationClearance.current),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "metrics") {
            if (summary == null) KiloCard {
                WorkoutMetrics(workout, workout.elapsedMinutes(now))
            } else WorkoutSummaryPreview(workout, summary) { showingSummary = true }
        }
        if (workout.completed) item(key = "workout-times") { timeRows() }
        if (!viewing) {
            workout.nextPlanned()?.let { next ->
                item(key = "next") {
                    NextSetCard(next, next.id != null,
                        edit = { event(WorkoutEvent.Edit(workout.id, next, toComplete = true)) },
                        complete = { next.id?.let { event(WorkoutEvent.Complete(workout.id, it)) } },
                    )
                }
            }
            item(key = "add-exercise") {
                GlassButton({ event(WorkoutEvent.Edit(workout.id, SetDraft())) }, LocalDiaryAccents.current.workout, Modifier.fillMaxWidth()) {
                    Text("Добавить упражнение")
                }
            }
        }
        items(exercises, key = { it.newestGroup() }) { sets ->
            val previous = history?.byExercise?.get(sets.first().exercise.trim())
            val isNew = history?.isNew(sets.first().exercise.trim()) == true
            ExerciseCard(sets, rests, setColumnTitle, onMuscles = { exerciseDetails = it },
                readOnly = viewing, previous = previous, isNew = isNew) {
                event(WorkoutEvent.Edit(workout.id, it))
            }
        }
        if (!workout.completed) item(key = "workout-times") { timeRows() }
        item(key = "workout-actions") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Действия", style = MaterialTheme.typography.titleMedium)
                WorkoutDetailPanel {
                    Column(Modifier.fillMaxWidth()) {
                        WorkoutDetailRow("Повторить тренировку", enabled = workout.sets.any { !it.planned },
                            onClick = repeatWorkout)
                        if (workout.sets.isNotEmpty()) {
                            HorizontalDivider()
                            WorkoutDetailRow("Сохранить как шаблон", onClick = saveTemplate)
                        }
                        if (state.templates.isNotEmpty()) {
                            HorizontalDivider()
                            WorkoutDetailRow("Обновить шаблон", enabled = workout.sets.isNotEmpty()) { replacing = true }
                        }
                    }
                }
                OutlinedButton(
                    onClick = { confirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Удалить тренировку") }
            }
        }
    }
}

@Composable
private fun WorkoutDetailPanel(content: @Composable () -> Unit) {
    KiloCard(Modifier.fillMaxWidth(), content = content)
}

private enum class ExercisePickerMode { Choose, Return }

@Composable
private fun SetEditor(
    state: WorkoutState,
    session: Long,
    draft: SetDraft,
    event: (WorkoutEvent) -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var confirmDelete by rememberSaveable(draft.id) { mutableStateOf(false) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить подход?") },
            text = { Text("${draft.exercise} · ${draft.reps} повт.") },
            confirmButton = { TextButton(onClick = {
                confirmDelete = false
                event(WorkoutEvent.DeleteSet)
            }) { Text("Удалить", color = colors.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Оставить") } }
        )
    }
    val toComplete = state.editingToComplete
    fun edit(value: SetDraft) = event(WorkoutEvent.Edit(session, value, toComplete = toComplete))
    val pickerState = rememberExercisePickerState()
    var pickerMode by rememberSaveable(draft.group) { mutableStateOf<ExercisePickerMode?>(null) }
    var selectedFromPicker by rememberSaveable(draft.group) { mutableStateOf(false) }
    if (pickerMode != null) {
        ExercisePicker(
            onSelect = { name ->
                edit(draft.copy(exercise = name))
                selectedFromPicker = true
                pickerMode = null
            },
            onClose = {
                if (pickerMode == ExercisePickerMode.Return) event(WorkoutEvent.Close)
                pickerMode = null
            },
            state = pickerState,
        )
        return
    }
    val group = state.list.firstOrNull { it.id == session }?.sets.orEmpty()
        .filter { it.group == draft.group }.inExecutionOrder()
    val editing = draft.id != null
    val canSave = draft.valid && !state.busy
    val scroll = rememberScrollState()
    BoxWithConstraints(modifier.fillMaxSize().imePadding()) {
        // В правке обе кнопки могут занимать по две строки.
        val minimumPinnedHeight = if (editing && !toComplete && LocalDensity.current.fontScale >= 1.5f) 208.dp else 144.dp
        val compact = maxHeight < minimumPinnedHeight
        val outer = if (compact) Modifier.verticalScroll(scroll) else Modifier
        Column(outer.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val fields = if (compact) Modifier else Modifier.weight(1f).verticalScroll(scroll)
            SetEditorFields(
                draft, group, state.previous, state.error, ::edit,
                onBack = {
                    if (selectedFromPicker) pickerMode = ExercisePickerMode.Return
                    else event(WorkoutEvent.Close)
                },
                onChoose = { pickerMode = ExercisePickerMode.Choose },
                onDelete = if (editing) ({ confirmDelete = true }) else null,
                modifier = fields,
            )
            Button(
                enabled = canSave,
                onClick = { event(WorkoutEvent.Save(planned = editing && draft.planned && !toComplete)) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(when {
                    toComplete -> "Засчитать"
                    editing -> "Сохранить изменения"
                    else -> "Записать подход"
                }, textAlign = TextAlign.Center)
            }
            if (!toComplete) OutlinedButton(
                enabled = canSave,
                onClick = { event(WorkoutEvent.Save(planned = !draft.planned)) },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, if (canSave) colors.primary else colors.outlineVariant),
            ) {
                Text(when {
                    !editing -> "Добавить в план"
                    draft.planned -> "Отметить выполненным"
                    else -> "Вернуть в план"
                }, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun SetEditorFields(
    draft: SetDraft,
    group: List<SetDraft>,
    previous: PreviousExercise?,
    error: String?,
    edit: (SetDraft) -> Unit,
    onBack: () -> Unit,
    onChoose: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val editing = draft.id != null
    val newExercise = !editing && group.isEmpty()
    Column(modifier.fillMaxWidth().padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenHeader(
            title = when {
                editing -> "Изменить подход"
                newExercise -> "Новое упражнение"
                else -> "Новый подход · ${draft.exercise}"
            },
            onBack = onBack,
        )
        if (editing) {
            val status = when {
                draft.planned -> "в плане"
                draft.doneAt != null -> "выполнен ${draft.doneAt.format(workoutTimeFormat)}"
                else -> "выполнен"
            }
            Text("Подход ${group.indexOfFirst { it.id == draft.id } + 1} · $status")
        }
        val catalogExercise = photoForExercise(draft.exercise)
        if (!newExercise) {
            if (editing) Text(draft.exercise, style = MaterialTheme.typography.titleMedium)
        } else if (catalogExercise != null) {
            Text(draft.exercise, style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val padding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                OutlinedButton(onClick = onChoose, modifier = Modifier.weight(1f), contentPadding = padding) {
                    SetOptionLabel("Сменить")
                }
                TextButton(onClick = { edit(draft.copy(exercise = "")) }, modifier = Modifier.weight(1f),
                    contentPadding = padding) {
                    SetOptionLabel("Своё упражнение", maxLines = 2)
                }
            }
        } else {
            DiaryTextField(
                draft.exercise, { edit(draft.copy(exercise = it)) }, Modifier.fillMaxWidth(),
                label = { Text("Название упражнения") }, singleLine = true,
                trailingIcon = {
                    IconButton(onClick = onChoose) {
                        Icon(painterResource(R.drawable.ic_exercise_catalog), contentDescription = "Выбрать из каталога")
                    }
                },
            )
        }
        if (newExercise) catalogExercise?.let { ExerciseFrames(it) }
        previous?.let {
            KiloCard {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("Прошлая тренировка · ${it.day.caption()}", style = MaterialTheme.typography.titleMedium)
                    it.sets.forEachIndexed { index, set ->
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            val weight = if (set.weight.isBlank()) "Свой вес" else "${set.weight} кг"
                            Text("${index + 1}.  $weight × ${set.reps}" + if (set.warmup) " · разминка" else "",
                                modifier = Modifier.align(Alignment.CenterVertically))
                            TextButton(onClick = {
                                edit(draft.copy(weight = set.weight, reps = set.reps, warmup = set.warmup))
                            }) { Text("Повторить") }
                        }
                    }
                }
            }
        }
        val dark = LocalDiaryDark.current
        val warm = warmupColor(dark)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().testTag("set-type")) {
            listOf("Рабочий", "Разминочный").forEachIndexed { index, label ->
                val warmup = index == 1
                SegmentedButton(
                    selected = draft.warmup == warmup,
                    onClick = { edit(draft.copy(warmup = warmup)) },
                    shape = SegmentedButtonDefaults.itemShape(index, count = 2),
                    modifier = Modifier.weight(1f),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = if (warmup) warm else colors.primary,
                        activeContentColor = if (warmup) Color.Black else colors.onPrimary,
                        inactiveContainerColor = kiloCardColor(dark),
                        inactiveContentColor = colors.onSurface,
                        activeBorderColor = Color.Transparent,
                        inactiveBorderColor = Color.Transparent,
                    ),
                    icon = {},
                ) { SetOptionLabel(label) }
            }
        }
        val dumbbell = usesDumbbell(draft.exercise)
        val step = if (dumbbell) BigDecimal.ONE else setWeightStep
        val weightLabel = if (dumbbell) "Вес одной гантели, кг" else "Вес, кг"
        SetCounter(
            draft.weight, { edit(draft.copy(weight = it)) }, weightLabel, "вес на ${step.display()}",
            KeyboardType.Decimal, Modifier.testTag("set-weight"), placeholder = "Свой вес",
        ) { direction ->
            val current = draft.weight.amount() ?: BigDecimal.ZERO
            val next = current + step * direction.toBigDecimal()
            edit(draft.copy(weight = if (next.signum() > 0) next.display() else ""))
        }
        SetCounter(
            draft.reps, { edit(draft.copy(reps = it)) }, "Повторы", "повторы на 1",
            KeyboardType.Number, Modifier.testTag("set-reps"), placeholder = "—",
        ) { direction ->
            val current = draft.reps.toIntOrNull()
            val next = if (current != null) {
                (current.toLong() + direction).coerceIn(1L, Int.MAX_VALUE.toLong()).toString()
            } else if (direction > 0) "1" else draft.reps
            edit(draft.copy(reps = next))
        }
        error?.let { Text(it, color = colors.error) }
        if (onDelete != null) TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
            Text("Удалить подход", color = colors.error)
        }
    }
}

@Composable
private fun SetOptionLabel(label: String, maxLines: Int = 1) {
    BasicText(
        label,
        style = MaterialTheme.typography.labelLarge.copy(color = LocalContentColor.current, textAlign = TextAlign.Center),
        maxLines = maxLines,
        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
    )
}

private val setWeightStep = BigDecimal("2.5")

@Composable
private fun SetCounter(
    text: String,
    onText: (String) -> Unit,
    label: String,
    stepDescription: String,
    keyboardType: KeyboardType,
    modifier: Modifier,
    placeholder: String,
    onStep: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    KiloCard(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepButton("−", "Уменьшить $stepDescription", enabled = true, stepOnRelease = true) { onStep(-1) }
                BasicTextField(
                    text, onText,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("diary-field")
                        .semantics { contentDescription = label },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineMedium.copy(
                        color = colors.onSurface, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    cursorBrush = SolidColor(colors.primary),
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            if (text.isEmpty()) {
                                Text(placeholder, color = colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                            }
                            inner()
                        }
                    },
                )
                StepButton("+", "Увеличить $stepDescription", enabled = true, stepOnRelease = true) { onStep(1) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkoutCalendar(date: LocalDate, onClose: () -> Unit, onChoose: (LocalDate) -> Unit) {
    val millis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val picker = rememberDatePickerState(initialSelectedDateMillis = millis, initialDisplayedMonthMillis = millis,
        yearRange = minOf(1900, date.year)..maxOf(2100, date.year))
    DatePickerDialog(onDismissRequest = onClose,
        confirmButton = { TextButton(enabled = picker.selectedDateMillis != null, onClick = {
            picker.selectedDateMillis?.let { onChoose(Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate()) }
        }) { Text("Выбрать") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } }) { DatePicker(picker, showModeToggle = false) }
}

@Composable
private fun WorkoutDateTimeDialog(title: String, action: String, initial: LocalDateTime,
    onClose: () -> Unit, onConfirm: (LocalDateTime) -> Unit) {
    var day by rememberSaveable { mutableLongStateOf(initial.toLocalDate().toEpochDay()) }
    var hours by rememberSaveable { mutableStateOf(initial.hour.toString().padStart(2, '0')) }
    var minutes by rememberSaveable { mutableStateOf(initial.minute.toString().padStart(2, '0')) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    val date = LocalDate.ofEpochDay(day)
    val hour = hours.toIntOrNull()
    val minute = minutes.toIntOrNull()
    if (calendar) {
        WorkoutCalendar(date, { calendar = false }) { day = it.toEpochDay(); calendar = false }
        return
    }
    AlertDialog(onDismissRequest = onClose, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { calendar = true }) { Text("Дата"); Text(" · ${date.caption()}") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DiaryTextField(hours, { hours = it }, Modifier.width(104.dp), label = { Text("Часы") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    DiaryTextField(minutes, { minutes = it }, Modifier.width(104.dp), label = { Text("Минуты") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
            }
        },
        confirmButton = { TextButton(enabled = hour in 0..23 && minute in 0..59, onClick = {
            if (hour != null && minute != null) onConfirm(date.atTime(hour, minute))
        }) { Text(action) } },
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } })
}

@Composable
internal fun TemplateChangeDialog(templates: List<WorkoutTemplate>, source: String?, onClose: () -> Unit,
    initialTemplate: WorkoutTemplate? = null,
    onChange: (WorkoutTemplate, String) -> Unit) {
    var selectedId by rememberSaveable { mutableStateOf(initialTemplate?.id) }
    var name by rememberSaveable { mutableStateOf(initialTemplate?.title.orEmpty()) }
    val selected = templates.find { it.id == selectedId }
    val rename = source == null
    AlertDialog(onDismissRequest = onClose,
        modifier = if (rename) Modifier.padding(horizontal = 24.dp).widthIn(max = 480.dp).fillMaxWidth() else Modifier,
        properties = DialogProperties(usePlatformDefaultWidth = !rename),
        title = { Text(when {
            selected == null -> "Выберите шаблон"
            source == null -> "Новое название шаблона"
            else -> "Обновить «${selected.title}»?"
        }) },
        text = {
            if (selected == null) LazyColumn {
                items(templates, key = { it.id }) { template ->
                    TextButton(onClick = { selectedId = template.id; name = template.title }) { Text(template.title) }
                }
            } else if (source == null) {
                DiaryTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Название") })
            } else Text("Подходы из тренировки «$source» заменят текущие подходы шаблона.")
        },
        confirmButton = {
            if (selected != null) TextButton(enabled = source != null || name.isNotBlank(),
                onClick = { onChange(selected, name) }) { Text(if (source == null) "Сохранить" else "Заменить подходы") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } })
}

@Preview(locale="ru")
@Composable
private fun WorkoutPreview() {
    MaterialTheme { WorkoutContent(WorkoutState(list=listOf(Workout(1,listOf(SetDraft(exercise="Жим лёжа",weight="40",reps="12"))))),{}) }
}
