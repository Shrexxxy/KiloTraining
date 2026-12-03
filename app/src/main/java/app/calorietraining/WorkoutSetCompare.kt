package app.calorietraining

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.LocalDate

/** Прошлые подходы упражнений открытой тренировки; [session] и [day] защищают от чужого результата. */
data class WorkoutHistory(val session: Long, val day: LocalDate, val byExercise: Map<String, PreviousExercise>)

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
        CompareRow(if (warmup) "Р" else (i + 1).toString(), warmup, was.getOrNull(i), set?.value, set?.let { it.index + 1 }, false)
    }
    val rows = (rows(true, todayWarm, prevWarm, maxOf(todayWarm.size, prevWarm.size)) +
        rows(false, todayWork, prevWork, maxOf(todayWork.size, prevWork.size))).toMutableList()
    val index = rows.indexOfFirst { it.today == null && (todayWork.isEmpty() || !it.warmup) }
    if (index >= 0) {
        rows[index] = rows[index].copy(next = true)
    } else {
        val warmup = todayWork.isEmpty() && todayWarm.isNotEmpty()
        val label = if (warmup) "Р" else (todayWork.size + 1).toString()
        val extra = CompareRow(label, warmup, null, null, null, true)
        rows.add(if (warmup) todayWarm.size else rows.size, extra)
    }
    return rows
}

private fun PreviousSet.label() = "${if (weight.isBlank()) "Свой вес" else "$weight кг"} × $reps"

private fun SetDraft.label() = "${if (weight.isBlank()) "Свой вес" else "$weight кг"} × $reps"

@Composable
internal fun SetComparisonTable(
    sets: List<SetDraft>,
    previous: PreviousExercise?,
    rests: Map<Long?, Duration>,
    readOnly: Boolean,
    onEdit: (SetDraft) -> Unit,
    onAdd: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalDiaryAccents.current.workout
    val warm = if (LocalDiaryDark.current) Color(0xFFE9C27A) else Color(0xFFB07A12)
    val labels = MaterialTheme.typography.labelMedium
    val rows = compareRows(sets, previous)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
            Text("№", Modifier.weight(.14f), style = labels, color = colors.onSurfaceVariant)
            Text("Было", Modifier.weight(.43f), style = labels, color = colors.onSurfaceVariant)
            Text("Сегодня", Modifier.weight(.43f), style = labels, color = colors.onSurfaceVariant)
        }
        rows.forEachIndexed { index, row ->
            val highlighted = row.next && !readOnly
            val color = if (row.warmup) warm else colors.onSurface
            Row(
                Modifier.fillMaxWidth().testTag("compare-row-$index")
                    .background(if (highlighted) accent.copy(alpha = .16f) else Color.Transparent, RoundedCornerShape(10.dp))
                    .heightIn(min = 40.dp).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(row.label, Modifier.weight(.14f), style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold, color = color)
                val was = row.previous
                Text(was?.label() ?: "—", Modifier.weight(.43f), style = MaterialTheme.typography.bodyMedium,
                    color = if (was == null) colors.onSurfaceVariant else color.copy(alpha = .8f))
                Box(Modifier.weight(.43f)) {
                    val set = row.today
                    when {
                        set != null -> {
                            val status = when {
                                set.planned -> "в плане"
                                set.warmup -> "разминка"
                                else -> "выполнен"
                            }
                            val description = "Подход ${row.number}: ${set.label()}, $status"
                            val click = if (readOnly) Modifier else Modifier.clickable(role = Role.Button) { onEdit(set) }
                            Column(click.fillMaxWidth().heightIn(min = 40.dp).semantics(mergeDescendants = true) { contentDescription = description },
                                verticalArrangement = Arrangement.Center) {
                                Text(set.label(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                                    color = if (set.planned) colors.onSurfaceVariant else color)
                                rests[set.id]?.let {
                                    Text("отдых ${formatRestElapsed(it.seconds)}", style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant)
                                }
                            }
                        }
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
