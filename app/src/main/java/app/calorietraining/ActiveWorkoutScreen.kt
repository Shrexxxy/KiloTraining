package app.calorietraining

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.time.Duration
import java.time.LocalDateTime

internal fun Workout.activeCaption(minutes: Long?, hasPlan: Boolean): String {
    val done = sets.count { !it.planned }
    val count = if (hasPlan) "$done/${sets.size}" else done.toString()
    return "${minutes?.let { "$it мин" } ?: "—"} · $count · ${volume().groupedNumber()} кг"
}

@Composable
internal fun ActiveWorkoutMenu(
    time: String?,
    canRepeat: Boolean,
    canSaveTemplate: Boolean,
    onTime: () -> Unit,
    onRepeat: () -> Unit,
    onSaveTemplate: () -> Unit,
    onDelete: () -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = "Действия тренировки" }) {
            Text("⋯", style = MaterialTheme.typography.headlineSmall)
        }
        KiloMenu(expanded = open, onDismissRequest = { open = false }) {
            KiloMenuItem("Дата и время", value = time, onClick = { open = false; onTime() })
            KiloMenuItem("Повторить тренировку", enabled = canRepeat, onClick = { open = false; onRepeat() })
            KiloMenuItem("Сохранить как шаблон", enabled = canSaveTemplate, onClick = { open = false; onSaveTemplate() })
            KiloMenuDivider()
            KiloMenuItem("Удалить тренировку", destructive = true, onClick = { open = false; onDelete() })
        }
    }
}

@Composable
internal fun ActiveWorkoutBody(
    state: WorkoutState,
    workout: Workout,
    now: LocalDateTime,
    setColumnTitle: String,
    listState: LazyListState,
    event: (WorkoutEvent) -> Unit,
    onMuscles: (String) -> Unit,
    onFinish: () -> Unit,
) {
    val cards = remember(workout.sets) { workout.exerciseCards() }
    val rests = remember(workout.sets) { workout.restBySet() }
    val history = state.history?.takeIf { it.session == workout.id && it.day == workout.day }
    val next = remember(workout.sets) { workout.nextPlanned() }
    val presentation = state.activeExercises
    val latest = remember(workout.sets, presentation.lastRecordedGroup) {
        workout.lastRecordedSet(presentation.lastRecordedGroup)
    }
    val current = cards.find { sets -> sets.any { it.group == latest?.group } }
        ?: cards.find { sets -> sets.any { it.group == next?.group } }
        ?: cards.firstOrNull()
    val accent = LocalDiaryAccents.current.workout
    val live = liveWorkoutColor()
    val colors = MaterialTheme.colorScheme
    val clearance = LocalDiaryNavigationClearance.current

    fun edit(draft: SetDraft) = event(WorkoutEvent.Edit(workout.id, draft))

    Column(Modifier.fillMaxSize().padding(bottom = clearance)) {
        Box(Modifier.weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(cards, key = { it.first().group }) { sets ->
                    val group = sets.first().group
                    val exercise = sets.first().exercise
                    val previous = history?.byExercise?.get(exercise.trim())
                    val isNew = history?.isNew(exercise.trim()) == true
                    val hasNext = next != null && sets.any { it.group == next.group }
                    val started = sets.any { !it.planned }
                    val pinned = group in presentation.pinned
                    val expanded = presentation.expanded[group] ?: (pinned || sets === current || (hasNext && !started))
                    val completed = sets.none { it.planned } && sets.any { it.group in presentation.planned }
                    val toggle = { event(WorkoutEvent.SetExerciseExpanded(workout.id, group, !expanded)) }
                    val pin: @Composable RowScope.() -> Unit = {
                        if (completed) Text("✓", Modifier.semantics { contentDescription = "План выполнен" },
                            color = live, style = MaterialTheme.typography.titleMedium)
                        ExercisePin(exercise, pinned) { event(WorkoutEvent.ToggleExercisePin(workout.id, group)) }
                    }
                    if (expanded) {
                        ExerciseCard(sets, rests, setColumnTitle, onMuscles, previous = previous, isNew = isNew, onToggle = toggle,
                            active = true, firstTime = isNew && started,
                            pulse = hasNext || (next == null && sets === current), actions = pin, edit = ::edit)
                    } else {
                        CollapsedWorkoutExercise(sets, previous, isNew && started, toggle, pin)
                    }
                }
                item(key = "add-exercise") {
                    val shape = MaterialTheme.shapes.large
                    Surface(onClick = { edit(SetDraft()) },
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth().drawBehind {
                            val width = 1.dp.toPx()
                            drawRoundRect(accent, size = Size(size.width - width, size.height - width),
                                topLeft = Offset(width / 2, width / 2),
                                cornerRadius = CornerRadius(16.dp.toPx()),
                                style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
                        },
                        shape = shape,
                        color = Color.Transparent,
                        contentColor = accent,
                    ) {
                        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                            Text("+ Добавить упражнение", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                item(key = "finish") {
                    OutlinedButton(onClick = onFinish, enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, live),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = live.copy(alpha = .09f), contentColor = live),
                    ) {
                        Text("Завершить тренировку", fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (listState.canScrollForward) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(22.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, colors.background.copy(alpha = .78f)))))
            }
        }
        val draft = current?.draftForNewSet()
        ActiveWorkoutDock(
            workout,
            now,
            next ?: draft,
            planned = next != null,
            busy = state.busy,
            onEdit = { if (next != null) event(WorkoutEvent.Edit(workout.id, next, toComplete = true))
                else draft?.let(::edit) },
            onRecord = { if (next != null) next.id?.let { event(WorkoutEvent.Complete(workout.id, it)) }
                else draft?.let(::edit) },
        )
    }
}

@Composable
private fun ActiveWorkoutDock(
    workout: Workout,
    now: LocalDateTime,
    set: SetDraft?,
    planned: Boolean,
    busy: Boolean,
    onEdit: () -> Unit,
    onRecord: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val live = liveWorkoutColor()
    val enabled = !busy && set != null && (!planned || set.id != null)
    val rest = workout.lastDoneAt
    val seconds = (rest ?: workout.startedAt)?.let { Duration.between(it, now).seconds.coerceAtLeast(0) }
    val shape = MaterialTheme.shapes.large
    val restLabel = "ОТДЫХ"
    val largeText = LocalDensity.current.fontScale > 1.4f
    val labelStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
    val timerStyle = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold)
    val measurer = rememberTextMeasurer()
    val timerWidth = with(LocalDensity.current) {
        maxOf(
            measurer.measure("88:88", style = timerStyle, maxLines = 1, softWrap = false).size.width,
            measurer.measure(restLabel, style = labelStyle).size.width,
        ).toDp()
    }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        shape = shape,
        color = live.copy(alpha = .08f).compositeOver(colors.surfaceContainer),
        border = BorderStroke(1.dp, live.copy(alpha = .45f).compositeOver(colors.outlineVariant)),
        shadowElevation = 5.dp,
    ) {
        val record: @Composable (Modifier) -> Unit = { placement ->
            Button(
                onClick = onRecord,
                enabled = enabled,
                modifier = placement.testTag(if (planned) "set-complete" else "set-record"),
                shape = MaterialTheme.shapes.medium,
                contentPadding = PaddingValues(horizontal = 12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = live,
                    contentColor = if (LocalDiaryDark.current) colors.background else Color.White),
            ) { Text(if (planned) "Засчитать" else "Записать") }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.widthIn(min = timerWidth), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (rest == null) "ВРЕМЯ" else restLabel, style = labelStyle, color = live)
                    Text(seconds?.let(::formatRestElapsed) ?: "—",
                        style = timerStyle, color = live, maxLines = 1, softWrap = false)
                }
                if (set != null) {
                    Spacer(Modifier.width(10.dp))
                    VerticalDivider(Modifier.height(32.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(
                        Modifier.weight(1f).clip(MaterialTheme.shapes.small)
                            .testTag(if (planned) "set-edit-planned" else "set-edit-free")
                            .clickable(enabled = enabled, role = Role.Button, onClickLabel = "Изменить подход", onClick = onEdit)
                            .heightIn(min = 48.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (planned) {
                            Text("Следующий · ${set.exercise}", color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall, maxLines = if (largeText) 4 else 2,
                                overflow = TextOverflow.Ellipsis)
                            Text(workoutSetLabel(set.weight, set.reps), style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            Text(set.exercise, style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (!largeText) {
                        Spacer(Modifier.width(8.dp))
                        record(Modifier)
                    }
                }
            }
            if (largeText && set != null) record(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun CollapsedWorkoutExercise(
    sets: List<SetDraft>,
    previous: PreviousExercise?,
    firstTime: Boolean,
    toggle: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    val exercise = sets.first().exercise
    val photo = remember(exercise) { photoForExercise(exercise) }
    val done = sets.filterNot { it.planned }
    val caption = if (done.isNotEmpty()) {
        val count = done.size
        val word = workoutCountWord(count, "подход", "подхода", "подходов")
        val best = done.maxWith(compareBy({ it.weight.amount() ?: BigDecimal.ZERO }, { it.reps.toIntOrNull() ?: 0 }))
        "$count $word · ${workoutSetLabel(best.weight, best.reps)}"
    } else previous?.sets?.takeIf { it.isNotEmpty() }?.let { old ->
        val best = old.maxWith(compareBy({ it.weight.amount() ?: BigDecimal.ZERO }, { it.reps.toIntOrNull() ?: 0 }))
        "прошлый раз ${old.size} × ${workoutSetLabel(best.weight, best.reps)}"
    }
    KiloCard {
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).clickable(
                    role = Role.Button, onClickLabel = "Развернуть", onClick = toggle,
                ),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                photo?.let { ExerciseListPhoto(it.second, 36.dp, 36.dp) }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(exercise, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold)
                        if (firstTime) FirstExerciseStar("Новое упражнение")
                    }
                    caption?.let { Text(it, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            actions()
        }
    }
}

@Composable
private fun ExercisePin(exercise: String, pinned: Boolean, onClick: () -> Unit) {
    val accent = LocalDiaryAccents.current.workout
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    IconButton(onClick = onClick, modifier = Modifier.semantics {
        contentDescription = if (pinned) "Открепить $exercise" else "Закрепить $exercise"
        stateDescription = if (pinned) "Закреплено" else "Не закреплено"
    }) {
        Box(Modifier.size(28.dp)
            .background(if (pinned) accent.copy(alpha = .14f) else Color.Transparent, shape)
            .border(1.dp, if (pinned) accent else colors.outlineVariant, shape),
            contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_workout_pin), contentDescription = null, modifier = Modifier.size(16.dp),
                tint = if (pinned) accent else colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun liveWorkoutColor(): Color = if (LocalDiaryDark.current) Color(0xFF7FD6A8) else Color(0xFF1F8055)

