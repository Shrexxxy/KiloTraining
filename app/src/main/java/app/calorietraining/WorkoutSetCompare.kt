package app.calorietraining

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.LocalDate

/**
 * Прошлые подходы упражнений открытой тренировки; [session] и [day] защищают от чужого результата.
 * [loaded] - упражнения, для которых история уже прочитана: без этого «нет в [byExercise]» не отличить от «ещё грузится».
 */
data class WorkoutHistory(
    val session: Long,
    val day: LocalDate,
    val byExercise: Map<String, PreviousExercise>,
    val loaded: Set<String>,
) {
    /** Упражнение впервые: история по нему загружена и прошлых выполнений нет. */
    fun isNew(exercise: String) = exercise in loaded && exercise !in byExercise
}

/**
 * Строка таблицы «было - сегодня». [next] - строка, куда пойдёт следующий подход;
 * [number] - порядковый номер сегодняшнего подхода в карточке.
 */
internal data class CompareRow(
    val label: String,
    val warmup: Boolean,
    val previous: PreviousSet?,
    val today: SetDraft?,
    val number: Int?,
    val next: Boolean,
)

/**
 * Сопоставляет разминку с разминкой и рабочие с рабочими по порядку. Короткая сторона остаётся пустой.
 * Подсвеченная строка - первая свободная; если истории не хватило, добавляется новая в конце.
 */
internal fun compareRows(today: List<SetDraft>, previous: PreviousExercise?): List<CompareRow> {
    val numbered = today.withIndex().toList()
    val todayWarm = numbered.filter { it.value.warmup }
    val todayWork = numbered.filterNot { it.value.warmup }
    val prevWarm = previous?.sets.orEmpty().filter { it.warmup }
    val prevWork = previous?.sets.orEmpty().filterNot { it.warmup }
    fun rows(warmup: Boolean, now: List<IndexedValue<SetDraft>>, was: List<PreviousSet>, count: Int) = List(count) { i ->
        val set = now.getOrNull(i)
        CompareRow(if (warmup) "" else (i + 1).toString(), warmup, was.getOrNull(i), set?.value, set?.let { it.index + 1 }, false)
    }
    val rows = (rows(true, todayWarm, prevWarm, maxOf(todayWarm.size, prevWarm.size)) +
        rows(false, todayWork, prevWork, maxOf(todayWork.size, prevWork.size))).toMutableList()
    val index = rows.indexOfFirst { it.today == null && (todayWork.isEmpty() || !it.warmup) }
    if (index >= 0) {
        rows[index] = rows[index].copy(next = true)
    } else {
        val warmup = todayWork.isEmpty() && todayWarm.isNotEmpty()
        val label = if (warmup) "" else (todayWork.size + 1).toString()
        val extra = CompareRow(label, warmup, null, null, null, true)
        rows.add(if (warmup) todayWarm.size else rows.size, extra)
    }
    return rows
}

@Composable
internal fun SetComparisonTable(
    sets: List<SetDraft>,
    previous: PreviousExercise?,
    rests: Map<Long?, Duration>,
    readOnly: Boolean,
    setColumnTitle: String,
    isNew: Boolean = false,
    active: Boolean = false,
    pulse: Boolean = false,
    onEdit: (SetDraft) -> Unit,
    onAdd: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalDiaryAccents.current.workout
    val warm = if (LocalDiaryDark.current) Color(0xFFE9C27A) else Color(0xFFB07A12)
    val labels = MaterialTheme.typography.labelMedium
    val hasPrevious = !isNew
    val currentWeight = if (hasPrevious) .43f else .86f
    val rows = compareRows(sets, previous)
    val rowHeight = if (active) 34.dp else 40.dp
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
            Text("№", Modifier.weight(.14f), style = labels, color = colors.onSurfaceVariant)
            if (hasPrevious) Text("Было", Modifier.weight(.43f), style = labels, color = colors.onSurfaceVariant)
            Text(setColumnTitle, Modifier.weight(currentWeight), style = labels, color = colors.onSurfaceVariant)
        }
        rows.forEachIndexed { index, row ->
            if (!hasPrevious && readOnly && row.today == null) return@forEachIndexed
            val highlighted = row.next && !readOnly
            val color = if (row.warmup) warm else colors.onSurface
            Row(
                Modifier.fillMaxWidth().testTag("compare-row-$index")
                    .background(if (highlighted) accent.copy(alpha = .16f) else Color.Transparent, RoundedCornerShape(10.dp))
                    .heightIn(min = rowHeight).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (row.warmup) {
                    Box(Modifier.weight(.14f)) {
                        Icon(painterResource(R.drawable.ic_warmup), "Разминка", Modifier.size(16.dp), tint = warm)
                    }
                } else {
                    Text(row.label, Modifier.weight(.14f), style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold, color = color)
                }
                if (hasPrevious) {
                    val was = row.previous
                    val previousLabel = was?.let { workoutSetLabel(it.weight, it.reps) } ?: "—"
                    Text(previousLabel, Modifier.weight(.43f), style = MaterialTheme.typography.bodyMedium,
                        color = if (was == null) colors.onSurfaceVariant else color.copy(alpha = .8f))
                }
                Box(Modifier.weight(currentWeight)) {
                    val set = row.today
                    when {
                        set != null -> {
                            val status = when {
                                set.planned -> "в плане"
                                set.warmup -> "разминка"
                                else -> "выполнен"
                            }
                            val label = workoutSetLabel(set.weight, set.reps)
                            val description = "Подход ${row.number}: $label, $status"
                            val click = if (readOnly) Modifier else Modifier.clickable(role = Role.Button) { onEdit(set) }
                            Column(click.fillMaxWidth().heightIn(min = rowHeight).semantics(mergeDescendants = true) { contentDescription = description },
                                verticalArrangement = Arrangement.Center) {
                                Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                                    color = if (set.planned) colors.onSurfaceVariant else color)
                                rests[set.id]?.let {
                                    Text("отдых ${formatRestElapsed(it.seconds)}", style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant)
                                }
                            }
                        }
                        highlighted && active -> RecordSetButton(pulse, onAdd)
                        highlighted -> Box(Modifier.fillMaxWidth().heightIn(min = 40.dp)
                            .clickable(role = Role.Button, onClick = onAdd), contentAlignment = Alignment.CenterStart) {
                            Text("+ записать", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                                color = accent)
                        }
                        else -> Text("—", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordSetButton(pulse: Boolean, onRecord: () -> Unit) {
    val accent = LocalDiaryAccents.current
    val outline = if (pulse) {
        val progress by rememberInfiniteTransition(label = "Кнопка записи подхода").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing)),
            label = "Расходящаяся обводка",
        )
        Modifier.drawBehind {
            val spread = 7.dp.toPx() * progress
            drawRoundRect(
                color = accent.workout.copy(alpha = .55f * (1f - progress)),
                topLeft = Offset(-spread, -spread),
                size = Size(size.width + spread * 2f, size.height + spread * 2f),
                cornerRadius = CornerRadius(10.dp.toPx() + spread),
                style = Stroke(1.5.dp.toPx()),
            )
        }
    } else Modifier
    Box(Modifier.heightIn(min = 36.dp).clickable(role = Role.Button, onClick = onRecord),
        contentAlignment = Alignment.CenterStart) {
        Text("+ записать", Modifier.then(outline).background(accent.workout, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
            color = accent.onWorkout)
    }
}
