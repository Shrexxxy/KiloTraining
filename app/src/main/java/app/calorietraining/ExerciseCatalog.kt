package app.calorietraining

import android.database.SQLException
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ExercisePhoto(
    val name: String,
    val muscle: String,
    val keywords: String,
    val first: Int,
    val second: Int,
    val equipment: Equipment,
    val technique: ExerciseTechnique,
    val dumbbell: Boolean = false,
    val searchPhrase: String? = null,
)

internal val exerciseCatalog = (chestCatalog + backCatalog + legsCatalog + shouldersCatalog + armsCatalog + coreCatalog)
    .sortedBy { it.first }.map { it.second }

internal fun String.searchKey() = trim().lowercase().replace('ё', 'е')

/** Ищет упражнения каталога по всем словам запроса в названии, группе мышц и синонимах. */
internal fun searchExercises(
    query: String,
    group: String? = null,
    equipment: Equipment? = null,
): List<ExercisePhoto> {
    val words = query.searchWords()
    return exerciseCatalog.filter { item ->
        val phrase = item.searchPhrase?.takeIf { words.containsAll(it.searchKey().split(" ")) }.orEmpty()
        val text = "${item.name} ${item.muscle} ${item.keywords} $phrase".searchKey()
        (group == null || group == item.muscle) &&
            (equipment == null || equipment == item.equipment) && words.all(text::contains)
    }
}

private fun String.searchWords() = searchKey().split(Regex("""\s+""")).filter(String::isNotEmpty)

internal fun similarExercises(exercise: ExercisePhoto): List<ExercisePhoto> =
    exerciseCatalog.asSequence()
        .filter { it != exercise && it.technique.primary.any(exercise.technique.primary::contains) }
        .sortedBy { it.muscle != exercise.muscle }
        .take(4)
        .toList()

internal fun photoForExercise(name: String) = exerciseCatalog.firstOrNull {
    it.name.searchKey() == name.searchKey()
}

internal fun usesDumbbell(name: String): Boolean =
    photoForExercise(name)?.dumbbell ?: ("гантел" in name.searchKey())

private val catalogByName = exerciseCatalog.associateBy { it.name }

private val exerciseGroups = listOf("Грудь", "Спина", "Ноги", "Плечи", "Руки", "Пресс")

internal class ExercisePickerState(
    val query: MutableState<String>,
    val group: MutableState<String?>,
    val equipment: MutableState<Equipment?>,
    val groupScroll: ScrollState,
    val equipmentScroll: ScrollState,
    val listState: LazyListState,
    private val listGeneration: MutableState<Int>,
) {
    val atListStart: Boolean
        get() = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0

    fun resetListAtStart() {
        // Без сброса список при сортировке удержит прежнюю первую строку, даже если она уедет вниз.
        if (atListStart) listGeneration.value++
    }
}

@Composable
internal fun rememberExercisePickerState(): ExercisePickerState {
    val query = rememberSaveable { mutableStateOf("") }
    val group = rememberSaveable { mutableStateOf<String?>(null) }
    val equipment = rememberSaveable { mutableStateOf<Equipment?>(null) }
    val groupScroll = rememberScrollState()
    val equipmentScroll = rememberScrollState()
    val listGeneration = rememberSaveable { mutableStateOf(0) }
    val listState = rememberSaveable(listGeneration.value, saver = LazyListState.Saver) { LazyListState() }
    return remember(listState) {
        ExercisePickerState(query, group, equipment, groupScroll, equipmentScroll, listState, listGeneration)
    }
}

@Composable
internal fun ExercisePicker(
    onSelect: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    state: ExercisePickerState = rememberExercisePickerState(),
) {
    var query by state.query
    var group by state.group
    var equipment by state.equipment
    var details by rememberSaveable { mutableStateOf<String?>(null) }
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var history by remember { mutableStateOf<ExerciseHistory?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val listState = state.listState
    // Восстановленная позиция относится к списку, отсортированному по истории.
    val waitForHistory = remember { !state.atListStart }
    LaunchedEffect(app) {
        try {
            val loaded = withContext(Dispatchers.IO) { FoodStore(app).use { it.exerciseHistory() } }
            state.resetListAtStart()
            history = loaded
        } catch (e: SQLException) {
            error = "Не удалось загрузить избранное и историю упражнений"
        }
    }
    val stackActions = LocalDensity.current.fontScale >= 1.5f
    details?.let { name ->
        val exercise = catalogByName[name]
        if (exercise != null) ExerciseMusclesScreen(exercise, onBack = { details = null }, modifier = modifier)
        else CustomMusclesScreen(name, onBack = { details = null })
        return
    }
    val matches = remember(query, group, equipment, history) {
        val names = searchExercises(query, group, equipment).map { it.name }
        val order = history
        if (order == null) names else {
            val custom = if (group == null && (equipment == null || equipment == Equipment.Other)) {
                val words = query.searchWords()
                (order.frequency.keys + order.favorites).filter { name ->
                    name !in catalogByName && words.all(name.searchKey()::contains)
                }
            } else emptyList()
            (names + custom).sortedWith(compareByDescending<String> { it in order.favorites }
                .thenByDescending { order.frequency[it] ?: 0 })
        }
    }
    fun resetList() = listState.requestScrollToItem(0)
    fun toggleFavorite(name: String) {
        val order = history ?: return
        if (saving) return
        val favorite = name !in order.favorites
        saving = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { FoodStore(app).use { it.setExerciseFavorite(name, favorite) } }
                resetList()
                history = order.copy(favorites = if (favorite) order.favorites + name else order.favorites - name)
                error = null
            } catch (e: SQLException) {
                error = "Не удалось сохранить избранное"
            } finally {
                saving = false
            }
        }
    }
    Column(modifier.fillMaxSize().imePadding(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ScreenHeader("Каталог упражнений", onBack = onClose, backEnabled = !saving)
        DiaryTextField(query, {
            query = it
            resetList()
        }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Название или группа мышц") })
        Row(Modifier.fillMaxWidth().horizontalScroll(state.groupScroll), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DiaryFilterChip(selected = group == null, onClick = {
                group = null
                resetList()
            }, label = { Text("Все") })
            exerciseGroups.forEach { value ->
                DiaryFilterChip(
                    selected = group == value,
                    onClick = {
                        group = if (group == value) null else value
                        resetList()
                    },
                    label = { Text(value, maxLines = 1, softWrap = false) },
                )
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(state.equipmentScroll), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Equipment.entries.forEach { value ->
                DiaryFilterChip(
                    selected = equipment == value,
                    onClick = {
                        equipment = if (equipment == value) null else value
                        resetList()
                    },
                    label = { Text(value.label, maxLines = 1, softWrap = false) },
                    leadingIcon = { EquipmentIcon(value) },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Найдено: ${matches.size}", style = MaterialTheme.typography.bodyMedium)
            if (query.isNotEmpty() || group != null || equipment != null) {
                TextButton(onClick = {
                    query = ""
                    group = null
                    equipment = null
                    resetList()
                }) {
                    Text("Сбросить")
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (!waitForHistory || history != null || error != null) LazyColumn(Modifier.weight(1f), state = listState) {
            if (matches.isEmpty()) item { Text("Совпадений нет", Modifier.padding(vertical = 16.dp)) }
            items(matches, key = { it }) { name ->
                val item = catalogByName[name]
                val favorite = history?.favorites?.contains(name) == true
                Row(
                    Modifier.fillMaxWidth().semantics { isTraversalGroup = true },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier.weight(1f).clickable(enabled = !saving) { onSelect(name) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (item != null) ExerciseListPhoto(item.second, 84.dp, 66.dp)
                        Column(Modifier.padding(horizontal = 12.dp)) {
                            Text(name, style = MaterialTheme.typography.titleMedium)
                            if (item != null) {
                                Text(item.muscle, style = MaterialTheme.typography.bodySmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    EquipmentIcon(item.equipment)
                                    Text(item.equipment.label, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    val actions: @Composable () -> Unit = {
                        ExerciseMusclesButton { details = name }
                        IconButton(
                            onClick = { toggleFavorite(name) },
                            modifier = Modifier.size(48.dp),
                            enabled = history != null && !saving,
                        ) {
                            Icon(
                                painterResource(if (favorite) R.drawable.ic_exercise_favorite else R.drawable.ic_exercise_favorite_outline),
                                contentDescription = if (favorite) "Убрать из избранного" else "Добавить в избранное",
                                tint = if (favorite) LocalDiaryAccents.current.workout else LocalContentColor.current,
                            )
                        }
                    }
                    if (stackActions) Column(content = { actions() }) else Row(content = { actions() })
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun EquipmentIcon(equipment: Equipment) {
    Icon(painterResource(equipment.icon), contentDescription = null, tint = LocalDiaryAccents.current.workout)
}

@Composable
internal fun ExerciseFrames(photo: ExercisePhoto, modifier: Modifier = Modifier) {
    var opened by rememberSaveable(photo.name) { mutableStateOf<Int?>(null) }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(photo.first, photo.second).forEachIndexed { index, resource ->
            Image(painterResource(resource), "Открыть фото: ${photo.name}, кадр ${index + 1}",
                Modifier.weight(1f).height(108.dp).clickable { opened = index }, contentScale = ContentScale.Fit)
        }
    }
    opened?.let { ExercisePhotoViewer(photo, it, { frame -> opened = frame }) { opened = null } }
}
