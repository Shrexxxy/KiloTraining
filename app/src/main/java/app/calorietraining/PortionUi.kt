package app.calorietraining

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/**
 * Ввод веса порцией: переключатель «г» и единиц продукта, количество с шагом в полпорции
 * и граммы под полем. В граммах остаётся прежнее поле веса.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PortionAmountInput(draft: FoodDraft, gramsLabel: String, enabled: Boolean, onEdit: (FoodDraft) -> Unit) {
    val unit = draft.portionUnit
    var adding by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DiaryFilterChip(unit == null, { onEdit(draft.withUnit(null)) }, { Text("г") }, enabled = enabled)
            draft.units.forEach { option ->
                DiaryFilterChip(unit == option, { onEdit(draft.withUnit(option)) }, { Text(option.chip) }, enabled = enabled)
            }
        }
        if (unit == null) {
            AmountField(gramsLabel, draft.grams, enabled) { onEdit(draft.copy(grams = it, portionLabel = null, portionQty = "")) }
        } else {
            val approx = if (unit.approx) "≈" else "="
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton({ onEdit(draft.stepQuantity(up = false)) }, Modifier.semantics { contentDescription = "Уменьшить на 0,5" },
                    enabled = enabled) { Text("−") }
                DiaryTextField(draft.portionQty, { onEdit(draft.withQuantity(it)) }, Modifier.weight(1f), enabled = enabled,
                    singleLine = true, label = { Text("Количество") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                FilledTonalButton({ onEdit(draft.stepQuantity(up = true)) }, Modifier.semantics { contentDescription = "Увеличить на 0,5" },
                    enabled = enabled) { Text("+") }
            }
            Text("1 ${unit.label} $approx ${unit.grams.display()} г", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            draft.grams.amount()?.let {
                Text("${if (unit.approx) "≈ " else ""}${it.display()} г", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (!draft.fromRecipe) {
            if (adding) NewPortionForm(draft::hasPortionLabel, onCancel = { adding = false }) { name, grams ->
                draft.withNewPortion(name, grams)?.let(onEdit)
                adding = false
            } else TextButton({ adding = true }, enabled = enabled) { Text("Новая порция") }
        }
    }
}

/** Форма новой порции встроена в экран: окно поверх экрана с полем ввода и отступом под клавиатуру зацикливает раскладку. */
@Composable
private fun NewPortionForm(taken: (String) -> Boolean, onCancel: () -> Unit, onAdd: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var grams by rememberSaveable { mutableStateOf("") }
    val duplicate = name.isNotBlank() && taken(name)
    val valid = name.isNotBlank() && !duplicate && grams.amount()?.signum() == 1
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Новая порция", style = MaterialTheme.typography.titleSmall)
        DiaryTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Название порции") },
            singleLine = true, isError = duplicate, supportingText = if (duplicate) ({ Text(DuplicatePortion) }) else null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        AmountField("Вес, г", grams, true) { grams = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onCancel) { Text("Отмена") }
            TextButton({ onAdd(name, grams) }, enabled = valid) { Text("Добавить порцию") }
        }
    }
}

private const val DuplicatePortion = "Такая порция уже есть"

private data class PortionRow(val name: String, val grams: String) {
    val blank get() = name.isBlank() && grams.isBlank()
    val weight get() = grams.amount()?.takeIf { it.signum() > 0 }
}

private val PortionRowsSaver = listSaver<List<PortionRow>, String>(
    save = { rows -> rows.flatMap { listOf(it.name, it.grams) } },
    restore = { saved -> saved.chunked(2).map { PortionRow(it[0], it[1]) } },
)

/**
 * Список порций в карточке продукта: название и вес в граммах, можно добавить, переименовать и удалить.
 * Недописанная строка или повтор подписи не теряются молча: у строки подсказка, а [onValidity] сообщает, что сохранять рано.
 */
@Composable
internal fun PortionListEditor(portions: List<PortionUnit>, onChange: (List<PortionUnit>) -> Unit,
    onValidity: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    var rows by rememberSaveable(stateSaver = PortionRowsSaver) { mutableStateOf(portions.map { PortionRow(it.name, it.grams.display()) }) }
    val problems = remember(rows) {
        val seen = mutableSetOf<String>()
        rows.map { row ->
            when {
                row.blank -> null
                row.name.isBlank() -> "Укажите название порции"
                row.weight == null -> "Укажите вес порции"
                !seen.add(portionLabelKey(row.name)) -> DuplicatePortion
                else -> null
            }
        }
    }
    LaunchedEffect(problems) { onValidity(problems.all { it == null }) }
    fun update(next: List<PortionRow>) {
        rows = next
        onChange(next.mapNotNull { row -> row.weight?.takeIf { row.name.isNotBlank() }?.let { PortionUnit(row.name.trim(), it) } })
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Порции", style = MaterialTheme.typography.titleMedium)
        rows.forEachIndexed { index, row ->
            val problem = problems[index]
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    DiaryTextField(row.name, { update(rows.toMutableList().also { list -> list[index] = row.copy(name = it) }) },
                        Modifier.fillMaxWidth(), label = { Text("Название порции") }, singleLine = true,
                        isError = problem != null && problem != "Укажите вес порции",
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                }
                DiaryTextField(row.grams, { update(rows.toMutableList().also { list -> list[index] = row.copy(grams = it) }) },
                    Modifier.width(112.dp), label = { Text("Вес, г") }, singleLine = true,
                    isError = row.grams.isNotEmpty() && row.weight == null || problem == "Укажите вес порции",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                IconButton({ update(rows.filterIndexed { i, _ -> i != index }) }, Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(R.drawable.ic_close), "Удалить порцию ${row.name}")
                }
            }
            problem?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
        TextButton({ update(rows + PortionRow("", "")) }) { Text("Добавить порцию") }
    }
}
