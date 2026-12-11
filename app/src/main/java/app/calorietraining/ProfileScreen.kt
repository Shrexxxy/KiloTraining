package app.calorietraining

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate

@Composable
internal fun ProfileScreen(
    model: ProfileViewModel, onSettings: () -> Unit,
    personalData: UserProfile? = null, lastMeasurement: Measurement? = null,
    anchor: ProfileAnchor? = null, anchorWeeksBack: Int = 0, onAnchorReached: () -> Unit = {},
    onRecalculate: ((Measurement?) -> Unit)? = null,
    onOpenDeficitHistory: (() -> Unit)? = null,
) {
    val state by model.uiState.collectAsStateWithLifecycle()
    val today = model.today()
    var preparedAnchor by remember { mutableStateOf<ProfileAnchor?>(null) }
    LaunchedEffect(model, today) {
        if (anchor == null && model.uiState.value.draft == null) model.refresh()
    }
    LaunchedEffect(model, anchor, anchorWeeksBack) {
        preparedAnchor = null
        if (anchor != null) {
            model.openWeek(anchorWeeksBack)
            preparedAnchor = anchor
        }
    }
    Box {
        ProfileContent(state, model::event, onSettings, onOpenDeficitHistory, today, preparedAnchor, anchorWeeksBack, onAnchorReached,
            myData = onRecalculate?.let { recalculate ->
                {
                    val measurement = state.stats?.let { stats ->
                        stats.measurements.firstOrNull { it.weight.isNotEmpty() && it.day <= today }
                    } ?: lastMeasurement.takeIf { state.stats == null }
                    MyDataBlock(personalData, measurement, today.year, recalculate = { recalculate(measurement) })
                }
            })
        DelayedProgress(state.busy)
    }
}

@Composable
private fun ProfileContent(
    state: ProfileState,
    event: (ProfileEvent) -> Unit,
    onSettings: () -> Unit,
    onOpenDeficitHistory: (() -> Unit)?,
    today: LocalDate,
    anchor: ProfileAnchor?,
    anchorWeeksBack: Int,
    onAnchorReached: () -> Unit,
    myData: (@Composable () -> Unit)?,
) {
    val draft = state.draft
    var history by rememberSaveable { mutableStateOf(false) }
    val listState = key(draft != null) { rememberLazyListState() }
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { padding ->
        val body = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)
        if (draft != null) {
            var confirm by rememberSaveable(draft.day.toEpochDay()) { mutableStateOf(false) }
            Column(body.imePadding().verticalScroll(rememberScrollState()).padding(bottom = LocalDiaryNavigationClearance.current), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ScreenHeader("Замер тела", onBack = { event(ProfileEvent.Close) })
                DiaryDaySelector(draft.day, true, { event(if (state.fatOnly) ProfileEvent.OpenFat(it) else ProfileEvent.Open(it)) })
                if (!state.fatOnly) DiaryTextField(draft.weight, { event(ProfileEvent.Edit(draft.copy(weight = it))) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Вес, кг") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                DiaryTextField(draft.fat, { event(ProfileEvent.Edit(draft.copy(fat = it))) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Жир, %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Text(if (state.fatOnly) "Вес этого дня не меняется." else "Можно заполнить одно поле. На каждую дату сохраняется один замер.")
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                GlassButton({ event(ProfileEvent.Save) }, LocalDiaryAccents.current.kcal,
                    enabled = draft.valid && draft.day <= today, style = GlassButtonStyle.Liquid) { Text("Сохранить замер") }
                if (!state.fatOnly && state.stats?.measurements?.any { it.day == draft.day } == true) {
                    TextButton(onClick = { confirm = true }) { Text("Удалить замер") }
                }
                if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Удалить замер?") },
                    text = { Text(draft.day.caption()) },
                    confirmButton = { TextButton(onClick = { confirm = false; event(ProfileEvent.Delete) }) { Text("Удалить") } },
                    dismissButton = { TextButton(onClick = { confirm = false }) { Text("Отмена") } })
            }
        } else {
            val sections = buildMap<String, @Composable () -> Unit> {
                put("header") {
                    ScreenTitleRow("Профиль") {
                        IconButton(onClick = onSettings) {
                            Icon(painterResource(R.drawable.ic_settings), contentDescription = "Настройки")
                        }
                    }
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (period in ProfilePeriod.entries) {
                            DiaryFilterChip(selected = state.period == period, onClick = { event(ProfileEvent.Period(period)) },
                                label = { CompactControlLabel { Text(period.label, maxLines = 1) } })
                        }
                    }
                    val period = state.period
                    val calendar = state.calendar
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        DateArrow(R.drawable.ic_chevron_left, "Предыдущий период", calendar?.canGoBack == true && !state.busy) {
                            event(ProfileEvent.Move(1))
                        }
                        Text((calendar?.window ?: period.window(today, state.offset)).caption(period),
                            style = MaterialTheme.typography.titleSmall)
                        DateArrow(R.drawable.ic_chevron_right, "Следующий период", state.offset > 0 && !state.busy) {
                            event(ProfileEvent.Move(-1))
                        }
                    }
                    state.error?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { event(ProfileEvent.Retry) }) { Text("Повторить") }
                    }
                }
                if (myData != null) put("personal", myData)
                val calendar = state.calendar
                if (calendar != null) {
                    val profile = calendar.stats
                    val stats = profile.current
                    val series = profile.series
                    val period = state.period
                    val page: (Int) -> Unit = { event(ProfileEvent.Move(it)) }
                    val caloriePeriod = if (period == ProfilePeriod.YEAR) "по месяцам" else "по дням"
                    put(ProfileAnchor.DEFICIT.name) { ProfileDeficitCalendar(period, calendar, page, onOpenDeficitHistory) }
                    put("protein") { ProfileProteinCalendar(period, calendar, page) }
                    put("calories") { ProfileBlock("Калории $caloriePeriod") {
                        CaloriesChart(series, stats, caloriePeriod)
                        if (profile.todayEntries.isNotEmpty()) {
                            ChartLabel("Сегодня: ${profile.todayEntries.sumOf { it.calories }.groupedNumber()} ккал",
                                color = LocalNutrientColors.current.kcal)
                        }
                    } }
                    put("macros") { ProfileBlock("БЖУ") { MacrosChart(series) } }
                    put("measurements") { ProfileBlock("Мои замеры") {
                        val records = profile.measurements.filter { it.day in calendar.window.start..minOf(calendar.window.end, profile.end) }
                        val weight = records.firstOrNull { it.weight.isNotEmpty() }
                        val fat = records.firstOrNull { it.fat.isNotEmpty() }
                        if (profile.measurements.isEmpty()) {
                            Text("—", style = MaterialTheme.typography.titleLarge)
                            Text("Добавь первый замер.")
                        }
                        if (weight != null || fat != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                weight?.let { ProfileMetric("ВЕС", "${it.weight.amount()?.display() ?: it.weight} кг", Modifier.weight(1f), it.day.caption()) }
                                fat?.let { ProfileMetric("ЖИР", "${it.fat.amount()?.display() ?: it.fat}%", Modifier.weight(1f), it.day.caption()) }
                            }
                        }
                        ProfileWeightCalendar(period, calendar, records, page)
                        MeasurementTrends(records, hasHistory = profile.measurements.isNotEmpty(), period = period)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { event(ProfileEvent.Open(today)) }, Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) { Text("Записать замер") }
                            OutlinedButton(onClick = { event(ProfileEvent.OpenFat(today)) }, Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) { Text("Записать % жира") }
                        }
                        if (profile.measurements.isNotEmpty()) TextButton(onClick = { history = !history }) {
                            Text(if (history) "Скрыть историю" else "История всех замеров")
                        }
                    } }
                    if (history) for (m in profile.measurements) put("measurement:${m.day}") {
                        OutlinedCard(onClick = { event(ProfileEvent.Open(m.day)) }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(m.day.caption(), style = MaterialTheme.typography.titleMedium)
                                Text(listOfNotNull(m.weight.takeIf(String::isNotEmpty)?.let { "$it кг" },
                                    m.fat.takeIf(String::isNotEmpty)?.let { "Жир $it%" }).joinToString(" · "))
                            }
                        }
                    }
                    put(ProfileAnchor.WORKOUTS.name) { ProfileBlock("Тренировки") {
                        val color = diaryAccents(LocalDiaryDark.current, training = true).workout
                        val points = series.workouts
                        val grouping = when (period) {
                            ProfilePeriod.WEEK -> "по дням"
                            ProfilePeriod.DAYS_30 -> "по неделям"
                            ProfilePeriod.YEAR -> "по месяцам"
                        }
                        if (stats.workouts == 0) {
                            Text("—", style = MaterialTheme.typography.titleLarge)
                            Text("Добавь тренировку.")
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stats.workouts.toBigDecimal().groupedNumber(), style = MaterialTheme.typography.titleLarge, color = color)
                                ChartLabel("Занятия $grouping")
                            }
                        }
                        ProfileWorkoutCalendar(period, calendar, page)
                        if (stats.workouts > 0) {
                            ChartBars(points.map { it.count.takeIf { count -> count > 0 }?.toFloat() }, color,
                                "Тренировки $grouping, занятий ${stats.workouts}")
                            ChartDates(points.first().day, points.last().day)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ProfileMetric("ПОДХОДОВ", stats.sets.toBigDecimal().groupedNumber(), Modifier.weight(1f))
                                ProfileMetric("ПОВТОРЕНИЙ", stats.reps.toBigDecimal().groupedNumber(), Modifier.weight(1f))
                                ProfileMetric("ОБЪЁМ", "${stats.volume.groupedNumber()} кг", Modifier.weight(1f))
                            }
                            stats.averageMinutes?.let { average ->
                                ChartLabel("Время · ${stats.totalMinutes} мин · в среднем ${average.display()} мин")
                            }
                        }
                    } }
                    state.weeklyMuscles?.let { load -> put("muscles") { WeeklyMusclesBlock(load) } }
                    put("bench") { ProfileBlock("Жим штанги лёжа") {
                        if (series.bench.isEmpty()) Text("Добавь рабочий подход жима лёжа.")
                        else {
                            TrendChart("Лучший рабочий вес", "кг", LocalDiaryAccents.current.workout,
                                series.bench.map { it.day to it.weight })
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                stats.benchRecords.forEach { (reps, weight) ->
                                    WorkoutSetTile(weight.groupedNumber(), reps.toString())
                                }
                            }
                        }
                    } }
                    profile.previous?.let { previous ->
                        put("comparison") { ProfileBlock("Сравнение периодов") {
                            PeriodComparison(stats, previous, calendar.window.caption(period), calendar.previousWindow.caption(period))
                        } }
                    }
                    put("meal-hours") { ProfileBlock("Когда я обычно ем") { MealHours(profile.hours) } }
                }
            }.entries.toList()
            val anchorIndex = sections.indexOfFirst { it.key == anchor?.name }
            LaunchedEffect(anchor, anchorIndex, state.busy, state.period, state.offset) {
                if (anchorIndex >= 0 && !state.busy && state.period == ProfilePeriod.WEEK && state.offset == anchorWeeksBack) {
                    listState.scrollToItem(anchorIndex)
                    onAnchorReached()
                }
            }
            LazyColumn(body, state = listState, verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 16.dp + LocalDiaryNavigationClearance.current)) {
                items(sections, key = { it.key }) { section -> section.value() }
            }
        }
    }
}

@Composable
private fun WeeklyMusclesBlock(load: MuscleLoad) {
    val accent = LocalDiaryAccents.current.workout
    ProfileBlock("Мышцы за неделю") {
        if (load.scores.isNotEmpty()) {
            val ranked = load.scores.entries.sortedWith(
                compareByDescending<Map.Entry<Muscle, java.math.BigDecimal>> { it.value }.thenBy { it.key },
            )
            val maxScore = ranked.first().value.toFloat()
            val description = ranked.joinToString { (muscle, score) -> "${muscle.label} ${score.display()}" }
            MuscleDiagram("Нагрузка мышц за 7 дней: $description") { muscle ->
                val score = load.scores[muscle]
                if (score == null) Color.Transparent else accent.copy(alpha = 0.25f + 0.75f * (score.toFloat() / maxScore))
            }
            for ((muscle, score) in ranked.take(5)) {
                Text("${muscle.label.replaceFirstChar { it.uppercaseChar() }} — ${score.display()}")
            }
            ChartLabel("Подходы: основная мышца 1, дополнительная 0,5")
        } else if (load.unknownSets == 0) {
            Text("За 7 дней нет рабочих подходов")
        }
        if (load.unknownSets > 0) {
            Text("Подходов без данных о мышцах: ${load.unknownSets}")
        }
    }
}

@Composable
private fun MyDataBlock(profile: UserProfile?, measurement: Measurement?, year: Int, recalculate: () -> Unit) {
    val color = baseAccents(LocalDiaryDark.current).kcal
    ProfileBlock("Мои данные") {
        val goal = when (profile?.kind) {
            GoalKind.LOSE -> "Похудеть"
            GoalKind.MAINTAIN -> "Поддерживать"
            GoalKind.GAIN -> "Набрать"
            null -> "—"
        }
        Surface(Modifier.fillMaxWidth(), color = color.copy(alpha = .14f), shape = MaterialTheme.shapes.medium) {
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (profile != null) {
                    Icon(painterResource(R.drawable.ic_goal), contentDescription = null,
                        modifier = Modifier.testTag("goal-icon"), tint = color)
                }
                ProfileValue("ЦЕЛЬ", goal, MaterialTheme.colorScheme.onSurface)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.4f) 2 else 3) {
            ProfileMetric("ВОЗРАСТ", profile?.let { (year - it.birthYear).toString() } ?: "—", Modifier.weight(1f))
            ProfileMetric("РОСТ", profile?.let { "${it.heightCm} см" } ?: "—", Modifier.weight(1f))
            ProfileMetric("ВЕС", measurement?.weight?.amount()?.let { "${it.display()} кг" } ?: "—", Modifier.weight(1f))
        }
        val bmi = profileBmi(profile?.heightCm, measurement?.weight?.amount())
        if (bmi != null) {
            Text("ИМТ · ${bmi.value.display()}", style = MaterialTheme.typography.titleSmall)
            BmiChart(bmi)
        }
        if (profile != null) {
            ActivityChart(profile.activity, color)
            ChartLabel(profile.activity.label)
        }
        OutlinedButton(recalculate, Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) { Text("Пересчитать цель") }
    }
}

@Composable
internal fun ProfileBlock(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Блок используется в нейтральном Профиле и в тонированных Настройках.
    GlassCard(MaterialTheme.colorScheme.onSurfaceVariant, Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun ProfileMetric(label: String, value: String, modifier: Modifier, caption: String? = null) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHighest.copy(alpha = .55f)) {
        Column(Modifier.padding(10.dp)) {
            ProfileValue(label, value, colors.onSurface)
            if (caption != null) Text(caption, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProfileValue(label: String, value: String, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun MealHours(hours: List<Int>) {
    val colors = MaterialTheme.colorScheme
    val kcal = LocalDiaryAccents.current.kcal
    val peak = hours.maxOrNull() ?: 0
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHighest.copy(alpha = .55f)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (peak == 0) Text("Добавь время еды.")
            else {
                Row(Modifier.fillMaxWidth().chartDescription(
                    "Приёмы пищи по часам, всего ${hours.sum()}, пик в ${hours.indexOf(peak)}:00, приёмов $peak"
                ), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    hours.forEachIndexed { hour, count ->
                        Box(Modifier.weight(1f).height(64.dp)
                            .background(colors.surfaceContainer, MaterialTheme.shapes.extraSmall)
                            .semantics { contentDescription = "$hour:00, приёмов пищи: $count" },
                            contentAlignment = Alignment.BottomCenter) {
                            if (count > 0) Box(Modifier.fillMaxWidth().fillMaxHeight(count.toFloat() / peak)
                                .background(kcal, MaterialTheme.shapes.extraSmall))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    for (hour in listOf("00:00", "06:00", "12:00", "18:00", "23:00")) {
                        Text(hour, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
