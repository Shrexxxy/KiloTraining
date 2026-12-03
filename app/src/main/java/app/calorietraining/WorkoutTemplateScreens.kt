package app.calorietraining

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

private const val emptyTemplates =
    "Шаблонов пока нет. После тренировки нажмите «Сохранить как шаблон» — она появится здесь."

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkoutStartSheet(state: WorkoutState, onClose: () -> Unit, onStart: (WorkoutEvent) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("С чего начнём?", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), "Закрыть") }
            }
            Button(enabled = !state.busy, onClick = { onStart(WorkoutEvent.StartLive) },
                modifier = Modifier.fillMaxWidth()) { Text("Без шаблона") }
            Text("Мои шаблоны", style = MaterialTheme.typography.titleMedium)
            if (state.templates.isEmpty()) Text(emptyTemplates, color = MaterialTheme.colorScheme.onSurfaceVariant)
            state.templates.forEach { template ->
                TintedGlassCard(LocalDiaryAccents.current.workout, Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = !state.busy) { onStart(WorkoutEvent.StartTemplate(template.id)) }
                            .padding(12.dp),
                    ) { TemplateLabels(template) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Готовые программы", Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium)
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text("скоро", Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
internal fun WorkoutTemplateLibrary(state: WorkoutState, event: (WorkoutEvent) -> Unit, onBack: () -> Unit) {
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var renameId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    val selected = state.templates.find { it.id == selectedId }
    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (selected != null) {
        ScreenHeader(selected.title, onBack = { selectedId = null })
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                selected.sets.groupBy { it.group }.values.forEach { sets ->
                    TintedGlassCard(LocalDiaryAccents.current.workout, Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(sets.first().exercise, style = MaterialTheme.typography.titleMedium)
                            sets.forEach { set ->
                                val weight = set.weight.ifBlank { "Своё тело" }
                                val value = if (weight.toBigDecimalOrNull() != null) "$weight кг" else weight
                                Text("$value × ${set.reps}" + if (set.warmup) " · Разминка" else "",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Button(onClick = {
                selectedId = null
                onBack()
                event(WorkoutEvent.StartTemplate(selected.id))
            }, enabled = !state.busy && state.activeWorkout == null,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) { Text("Начать по шаблону") }
        }
    } else {
        ScreenHeader("Мои шаблоны", onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.templates.isEmpty()) Text(emptyTemplates, color = MaterialTheme.colorScheme.onSurfaceVariant)
            state.templates.forEach { template ->
                TintedGlassCard(LocalDiaryAccents.current.workout, Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().clickable { selectedId = template.id }.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(8.dp)) {
                            TemplateLabels(template)
                        }
                        IconButton(onClick = { renameId = template.id }, enabled = !state.busy) {
                            Icon(painterResource(R.drawable.ic_template_edit), "Переименовать")
                        }
                        IconButton(onClick = { deleteId = template.id }, enabled = !state.busy) {
                            Icon(painterResource(R.drawable.ic_template_delete), "Удалить")
                        }
                    }
                }
            }
        }
    }

    state.templates.find { it.id == renameId }?.let { template ->
        TemplateChangeDialog(state.templates, source = null, initialTemplate = template, onClose = { renameId = null },
            onChange = { current, name ->
                renameId = null
                event(WorkoutEvent.RenameTemplate(current.id, name))
            })
    }
    state.templates.find { it.id == deleteId }?.let { template ->
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text("Удалить шаблон «${template.title}»?") },
            text = { Text("Тренировки, начатые с него, останутся.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteId = null
                    event(WorkoutEvent.DeleteTemplate(template.id))
                }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun TemplateLabels(template: WorkoutTemplate) {
    val exercises = template.sets.distinctBy { it.group }.size
    val sets = template.sets.size
    Text(template.title, style = MaterialTheme.typography.titleMedium)
    Text(
        "$exercises ${countEnding(exercises, "упражнение", "упражнения", "упражнений")} · " +
            "$sets ${countEnding(sets, "подход", "подхода", "подходов")}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun countEnding(count: Int, one: String, few: String, many: String): String = when {
    count % 100 in 11..14 -> many
    count % 10 == 1 -> one
    count % 10 in 2..4 -> few
    else -> many
}
