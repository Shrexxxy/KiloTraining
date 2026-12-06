package app.calorietraining

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.time.Duration

internal fun Workout.volume(): BigDecimal = sets.filterNot { it.planned }.sumOf { set ->
    (set.weight.amount() ?: BigDecimal.ZERO) * set.reps.toBigDecimal()
}

internal fun Workout.nextPlanned(): SetDraft? =
    sets.groupBy { it.group }.values.firstNotNullOfOrNull { group -> group.firstOrNull { it.planned } }

internal fun List<SetDraft>.inExecutionOrder(): List<SetDraft> =
    sortedWith(compareBy({ it.planned }, { it.doneAt }, { it.id }))

/**
 * Карточки упражнений сверху вниз, новые выше. Соседние карточки с одним упражнением склеены,
 * подходы внутри - по группам во времени, в каждой группе в порядке выполнения.
 */
internal fun Workout.exerciseCards(): List<List<SetDraft>> {
    val groups = sets.groupBy { it.group }.values.sortedBy { group -> group.minOf { it.id ?: 0L } }
    val cards = mutableListOf<MutableList<SetDraft>>()
    for (group in groups) {
        val ordered = group.inExecutionOrder()
        if (cards.lastOrNull()?.first()?.exercise == ordered.first().exercise) cards.last() += ordered
        else cards += ordered.toMutableList()
    }
    return cards.reversed()
}

/** Группа, в которую «+ записать» дописывает подход: самая новая из склеенных. */
internal fun List<SetDraft>.newestGroup(): String =
    groupBy { it.group }.maxBy { (_, group) -> group.minOf { it.id ?: 0L } }.key

internal fun List<SetDraft>.draftForNewSet(): SetDraft {
    val group = newestGroup()
    return filter { it.group == group }.maxBy { it.id ?: 0L }.copy(id = null, planned = false, doneAt = null)
}

internal fun Workout.lastRecordedSet(preferredGroup: String? = null): SetDraft? {
    val completed = sets.filterNot { it.planned }.inExecutionOrder()
    val latest = completed.lastOrNull() ?: return null
    return completed.lastOrNull { it.group == preferredGroup && it.doneAt == latest.doneAt } ?: latest
}

internal fun BigDecimal.groupedNumber(): String {
    val number = display()
    val digits = number.removePrefix("-")
    val integer = digits.substringBefore(',')
    val grouped = integer.reversed().chunked(3).joinToString("\u00a0").reversed()
    return (if (number.startsWith("-")) "-" else "") + grouped + digits.substring(integer.length)
}

@Composable
internal fun WorkoutMetrics(workout: Workout, minutes: Long?) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val metrics = listOf("ПОДХОДЫ" to "${workout.sets.count { !it.planned }}/${workout.sets.size}",
            "ВРЕМЯ" to (minutes?.let { "$it мин" } ?: "—"), "ОБЪЁМ" to "${workout.volume().groupedNumber()} кг")
        metrics.forEachIndexed { index, (name, value) ->
            if (index > 0) VerticalDivider(Modifier.height(30.dp), color = colors.outlineVariant)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(name, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun NextSetCard(set: SetDraft, enabled: Boolean, edit: () -> Unit, complete: () -> Unit) {
    val accent = LocalDiaryAccents.current.workout
    val colors = MaterialTheme.colorScheme
    TintedGlassCard(accent) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text("Следующий · ${set.exercise}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Text(workoutSetLabel(set.weight, set.reps), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                GlassButton(edit, accent, Modifier.testTag("set-edit-planned"), enabled,
                    contentPadding = PaddingValues(horizontal = 14.dp)) {
                    Text("Изменить")
                }
                GlassButton(complete, accent, Modifier.testTag("set-complete"), enabled, GlassButtonStyle.Liquid,
                    contentPadding = PaddingValues(horizontal = 14.dp)) {
                    Text("Засчитать")
                }
            }
        }
    }
}

@Composable
internal fun ExerciseCard(
    sets: List<SetDraft>,
    rests: Map<Long?, Duration>,
    onMuscles: (String) -> Unit,
    readOnly: Boolean = false,
    previous: PreviousExercise? = null,
    onToggle: (() -> Unit)? = null,
    active: Boolean = false,
    firstTime: Boolean = false,
    pulse: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    edit: (SetDraft) -> Unit,
) {
    val exercise = sets.first().exercise
    val photo = remember(exercise) { photoForExercise(exercise) }
    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(if (active) 8.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (active) 4.dp else 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (active) 4.dp else 10.dp)) {
                val title = if (onToggle == null) Modifier else Modifier.heightIn(min = 48.dp).clickable(
                    role = Role.Button, onClickLabel = "Свернуть", onClick = onToggle,
                )
                Row(Modifier.weight(1f).then(title), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (active) 8.dp else 10.dp)) {
                    val size = if (active) 36.dp else 48.dp
                    photo?.let { ExerciseListPhoto(it.second, size, size) }
                    Column {
                        Text(exercise, style = if (active) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold)
                        previous?.let {
                            Text("прошлый раз ${it.day.caption()}", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (exercise.isNotBlank()) {
                    ExerciseMusclesButton(if (photo == null) "Мышцы упражнения" else "Мышцы и техника") {
                        onMuscles(exercise)
                    }
                }
                actions()
            }
            if (firstTime) {
                val accent = LocalDiaryAccents.current.workout
                Row(
                    Modifier.testTag("first-time-badge").background(accent.copy(alpha = .12f), MaterialTheme.shapes.medium)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FirstExerciseStar()
                    Text(
                        "Впервые! Новое упражнение в вашем дневнике",
                        style = MaterialTheme.typography.labelLarge.copy(textGeometricTransform = TextGeometricTransform(scaleX = .9f)),
                    )
                }
            }
            SetComparisonTable(sets, previous, rests, readOnly, active = active, pulse = pulse,
                onEdit = edit, onAdd = { edit(sets.draftForNewSet()) })
        }
    }
    if (active) KiloCard(content = content)
    else TintedGlassCard(LocalDiaryAccents.current.workout, content = content)
}

@Composable
internal fun FirstExerciseStar() {
    Icon(painterResource(R.drawable.ic_first_exercise_star), null, Modifier.size(18.dp),
        tint = LocalDiaryAccents.current.workout)
}

@Composable
internal fun WorkoutSetTile(
    weight: String,
    reps: String,
    warmup: Boolean = false,
    planned: Boolean = false,
    number: Int? = null,
    caption: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalDiaryAccents.current.workout
    val (background, foreground, status) = when {
        planned -> Triple(colors.surfaceContainerHighest, colors.onSurfaceVariant, "в плане")
        warmup -> Triple(accent.copy(alpha = 0.35f).compositeOver(colors.surfaceContainer), colors.onSurface, "разминка")
        else -> Triple(accent, LocalDiaryAccents.current.onWorkout, "выполнен")
    }
    val label = workoutSetLabel(weight, reps)
    val description = when {
        number != null -> "Подход $number: $label, $status"
        warmup -> "Разминка"
        else -> null
    }
    val modifier = if (description == null) Modifier else Modifier.semantics { contentDescription = description }
    val shape = RoundedCornerShape(12.dp)
    val content: @Composable () -> Unit = {
        Column(Modifier.heightIn(min = 40.dp).padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            if (caption != null) Text(caption, style = MaterialTheme.typography.labelSmall)
        }
    }
    if (onClick == null) Surface(modifier, shape, background, foreground, content = content)
    else Surface(onClick = onClick, modifier = modifier, shape = shape, color = background,
        contentColor = foreground, content = content)
}
