package app.calorietraining

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import java.time.LocalDate

@Composable
internal fun ProfileScreen(
    model: ProfileViewModel,
    onSettings: () -> Unit,
    personalData: UserProfile? = null,
    lastMeasurement: Measurement? = null,
    anchor: ProfileAnchor? = null,
    anchorWeeksBack: Int = 0,
    onAnchorReached: () -> Unit = {},
    onRecalculate: ((Measurement?) -> Unit)? = null,
    onOpenDeficitHistory: (() -> Unit)? = null,
    section: ProfileSection? = null,
    onSectionChange: ((ProfileSection?) -> Unit)? = null,
) {
    val state by model.uiState.collectAsStateWithLifecycle()
    val today = model.today()
    var localSection by rememberSaveable { mutableStateOf<ProfileSection?>(null) }
    val changeSection: (ProfileSection?) -> Unit = onSectionChange ?: { localSection = it }
    val opened = if (onSectionChange == null) localSection else section
    val overviewScroll = rememberScrollState()
    val detailState = rememberSaveableStateHolder()
    LaunchedEffect(model, today) {
        if (anchor == null && model.uiState.value.draft == null) model.refresh()
    }
    LaunchedEffect(model, anchor, anchorWeeksBack) {
        if (anchor != null) {
            if (onSectionChange == null) localSection = anchor.section
            model.openWeek(anchorWeeksBack)
            model.uiState.first { !it.busy }
            onAnchorReached()
        }
    }

    val stats = state.stats
    val measurement = if (stats == null) lastMeasurement else {
        stats.measurements.firstOrNull { it.weight.isNotEmpty() && it.day <= today }
    }
    val visibleState = if (anchor != null && (state.period != ProfilePeriod.WEEK || state.offset != anchorWeeksBack)) {
        state.copy(period = ProfilePeriod.WEEK, offset = anchorWeeksBack, calendar = null, error = null)
    } else state

    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { padding ->
        val body = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)
        Box(body) {
            val draft = state.draft
            when {
                draft != null -> ProfileMeasurementEditor(draft, state, today, model::event)
                opened == null -> Column(
                    Modifier.fillMaxSize().verticalScroll(overviewScroll)
                        .padding(bottom = 16.dp + LocalDiaryNavigationClearance.current),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ScreenTitleRow("Профиль") {
                        IconButton(onClick = onSettings) {
                            Icon(painterResource(R.drawable.ic_settings), contentDescription = "Настройки")
                        }
                    }
                    ProfileLoadError(state.error) { model.event(ProfileEvent.Retry) }
                    ProfileOverview(state, today, changeSection)
                }
                else -> detailState.SaveableStateProvider(opened.name) {
                    ProfileDetail(visibleState, today, opened, model::event, { changeSection(null) },
                        onOpenDeficitHistory, personalData, measurement, onRecalculate?.let { { it(measurement) } })
                }
            }
            DelayedProgress(state.busy)
        }
    }
}

@Composable
private fun ProfileMeasurementEditor(
    draft: Measurement,
    state: ProfileState,
    today: LocalDate,
    event: (ProfileEvent) -> Unit,
) {
    var confirm by rememberSaveable(draft.day.toEpochDay()) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("Замер тела", onBack = { event(ProfileEvent.Close) }, backEnabled = !state.busy)
        DiaryDaySelector(draft.day, !state.busy, { event(if (state.fatOnly) ProfileEvent.OpenFat(it) else ProfileEvent.Open(it)) })
        if (!state.fatOnly) DiaryTextField(
            draft.weight, { event(ProfileEvent.Edit(draft.copy(weight = it))) }, Modifier.fillMaxWidth(),
            singleLine = true, label = { Text("Вес, кг") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        DiaryTextField(
            draft.fat, { event(ProfileEvent.Edit(draft.copy(fat = it))) }, Modifier.fillMaxWidth(),
            singleLine = true, label = { Text("Жир, %") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        Text(if (state.fatOnly) "Вес этого дня не меняется." else "Можно заполнить одно поле. На каждую дату сохраняется один замер.")
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        GlassButton({ event(ProfileEvent.Save) }, LocalDiaryAccents.current.kcal,
            enabled = !state.busy && draft.valid && draft.day <= today, style = GlassButtonStyle.Liquid) { Text("Сохранить замер") }
        if (!state.fatOnly && state.stats?.measurements?.any { it.day == draft.day } == true) {
            TextButton(onClick = { confirm = true }, enabled = !state.busy) { Text("Удалить замер") }
        }
        if (confirm) AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Удалить замер?") },
            text = { Text(draft.day.caption()) },
            confirmButton = { TextButton(onClick = { confirm = false; event(ProfileEvent.Delete) }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun ProfileDetail(
    state: ProfileState,
    today: LocalDate,
    section: ProfileSection,
    event: (ProfileEvent) -> Unit,
    onBack: () -> Unit,
    onOpenDeficitHistory: (() -> Unit)?,
    personalData: UserProfile?,
    measurement: Measurement?,
    onRecalculate: (() -> Unit)?,
) {
    var history by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(section.title, onBack = onBack)
        if (section != ProfileSection.PERSONAL) ProfilePeriodControls(state, today, event)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ProfileLoadError(state.error) { event(ProfileEvent.Retry) }

        val calendar = state.calendar
        val period = state.period
        val page: (Int) -> Unit = { event(ProfileEvent.Move(it)) }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().testTag("profile-detail-list"),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (section == ProfileSection.PERSONAL) {
                item("personal") { MyDataBlock(personalData, measurement, today.year, onRecalculate) }
            } else if (calendar != null) {
                when (section) {
                    ProfileSection.WEIGHT -> weightDetails(calendar, period, page, today, history, { history = !history }, event)
                    ProfileSection.DEFICIT -> item("deficit") {
                        ProfileDeficitCalendar(period, calendar, page, onOpenDeficitHistory)
                    }
                    ProfileSection.NUTRITION -> nutritionDetails(calendar, period, page)
                    ProfileSection.WORKOUTS -> workoutDetails(calendar, period, page, state.weeklyMuscles)
                    ProfileSection.PERSONAL -> Unit
                }
            }
        }
    }
}

@Composable
private fun ProfilePeriodControls(state: ProfileState, today: LocalDate, event: (ProfileEvent) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("profile-period-controls").padding(bottom = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (period in ProfilePeriod.entries) {
                DiaryFilterChip(
                    selected = state.period == period,
                    onClick = { event(ProfileEvent.Period(period)) },
                    enabled = !state.busy,
                    label = { CompactControlLabel { Text(period.label, maxLines = 1) } },
                )
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DateArrow(R.drawable.ic_chevron_left, "Предыдущий период", state.calendar?.canGoBack == true && !state.busy) {
                event(ProfileEvent.Move(1))
            }
            Text(
                (state.calendar?.window ?: state.period.window(today, state.offset)).caption(state.period),
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
            )
            DateArrow(R.drawable.ic_chevron_right, "Следующий период", state.offset > 0 && !state.busy) {
                event(ProfileEvent.Move(-1))
            }
        }
    }
}

@Composable
private fun ProfileLoadError(error: String?, onRetry: () -> Unit) {
    if (error == null) return
    Column {
        Text(error, color = MaterialTheme.colorScheme.error)
        TextButton(onClick = onRetry) { Text("Повторить") }
    }
}

private fun LazyListScope.weightDetails(
    calendar: ProfileCalendarStats,
    period: ProfilePeriod,
    page: (Int) -> Unit,
    today: LocalDate,
    history: Boolean,
    toggleHistory: () -> Unit,
    event: (ProfileEvent) -> Unit,
) {
    val allRecords = calendar.stats.measurements
    val records = allRecords.filter { it.day in calendar.window.start..minOf(calendar.window.end, today) }
    item("weight-trend") { ProfileWeightTrend(records, period, { event(ProfileEvent.Open(today)) }) }

    if (!history && records.isNotEmpty()) item("latest-measurements") {
        ProfileBlock("Последние замеры") {
            records.take(3).forEachIndexed { index, record ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                MeasurementRow(record, onClick = { event(ProfileEvent.Open(record.day)) })
            }
        }
    }
    item("measurement-calendar") {
        ProfileBlock("Календарь замеров") {
            ProfileWeightCalendar(period, calendar, records, page)
            val fat = records.firstOrNull { it.fat.isNotEmpty() }
            fat?.let {
                ProfileMetric("ЖИР", "${it.fat.amount()?.display() ?: it.fat}%", Modifier.fillMaxWidth(), it.day.caption())
            }
            MeasurementFatTrend(records, period)
            OutlinedButton(onClick = { event(ProfileEvent.OpenFat(today)) }, modifier = Modifier.fillMaxWidth()) {
                Text("Записать % жира")
            }
            if (allRecords.isNotEmpty()) TextButton(onClick = toggleHistory) {
                Text(if (history) "Скрыть историю" else "История всех замеров")
            }
        }
    }
    if (history) items(allRecords, key = { "measurement:${it.day}" }) { record ->
        OutlinedCard(Modifier.fillMaxWidth()) {
            MeasurementRow(record, onClick = { event(ProfileEvent.Open(record.day)) }, modifier = Modifier.padding(horizontal = 12.dp))
        }
    }
}

@Composable
private fun MeasurementRow(record: Measurement, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val details = listOfNotNull(
        record.weight.takeIf(String::isNotEmpty)?.let { "$it кг" },
        record.fat.takeIf(String::isNotEmpty)?.let { "Жир $it%" },
    )
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(record.day.caption(), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Column(horizontalAlignment = Alignment.End) {
            details.forEach { detail -> Text(detail, style = MaterialTheme.typography.titleSmall) }
        }
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

private fun LazyListScope.nutritionDetails(calendar: ProfileCalendarStats, period: ProfilePeriod, page: (Int) -> Unit) {
    val profile = calendar.stats
    val caloriePeriod = if (period == ProfilePeriod.YEAR) "по месяцам" else "по дням"
    item("calories") {
        ProfileBlock("Калории $caloriePeriod") {
            CaloriesChart(profile.series, profile.current, caloriePeriod)
            if (profile.todayEntries.isNotEmpty()) {
                ChartLabel("Сегодня: ${profile.todayEntries.sumOf { it.calories }.groupedNumber()} ккал",
                    color = LocalNutrientColors.current.kcal)
            }
        }
    }
    item("macros") { ProfileBlock("БЖУ") { MacrosChart(profile.series) } }
    item("protein") { ProfileProteinCalendar(period, calendar, page) }
    profile.previous?.let { previous ->
        item("comparison") {
            ProfileBlock("Сравнение периодов") {
                PeriodComparison(profile.current, previous, calendar.window.caption(period),
                    calendar.previousWindow.caption(period), nutrition = true)
            }
        }
    }
    item("meal-hours") { ProfileBlock("Когда я обычно ем") { MealHours(profile.hours) } }
}

private fun LazyListScope.workoutDetails(
    calendar: ProfileCalendarStats,
    period: ProfilePeriod,
    page: (Int) -> Unit,
    weeklyMuscles: MuscleLoad?,
) {
    val stats = calendar.current
    val series = calendar.series
    item("workout-calendar") {
        ProfileBlock("Календарь тренировок") {
            val color = diaryAccents(LocalDiaryDark.current, training = true).workout
            if (stats.workouts == 0) Text("Добавь тренировку.")
            else Text(workoutDayStatus(stats.workouts), style = MaterialTheme.typography.titleLarge, color = color)
            ProfileWorkoutCalendar(period, calendar, page)
        }
    }
    if (stats.workouts > 0) item("workout-activity") {
        ProfileBlock("Нагрузка") {
            val color = diaryAccents(LocalDiaryDark.current, training = true).workout
            val grouping = when (period) {
                ProfilePeriod.WEEK -> "по дням"
                ProfilePeriod.DAYS_30 -> "по неделям"
                ProfilePeriod.YEAR -> "по месяцам"
            }
            val points = series.workouts
            ChartLabel("Занятия $grouping")
            ChartBars(points.map { it.count.takeIf { count -> count > 0 }?.toFloat() }, color,
                "Тренировки $grouping, занятий ${stats.workouts}")
            ChartDates(points.first().day, points.last().day)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.4f) 2 else 3) {
                ProfileMetric("ПОДХОДОВ", stats.sets.toBigDecimal().groupedNumber(), Modifier.weight(1f))
                ProfileMetric("ПОВТОРЕНИЙ", stats.reps.toBigDecimal().groupedNumber(), Modifier.weight(1f))
                ProfileMetric("ОБЪЁМ", "${stats.volume.groupedNumber()} кг", Modifier.weight(1f))
            }
            stats.averageMinutes?.let { average ->
                ChartLabel("Время · ${stats.totalMinutes} мин · в среднем ${average.display()} мин")
            }
        }
    }
    weeklyMuscles?.let { load -> item("muscles") { WeeklyMusclesBlock(load) } }
    item("bench") {
        ProfileBlock("Жим штанги лёжа") {
            if (series.bench.isEmpty()) Text("Добавь рабочий подход жима лёжа.")
            else {
                TrendChart("Лучший рабочий вес", "кг", LocalDiaryAccents.current.workout, series.bench.map { it.day to it.weight })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    stats.benchRecords.forEach { (reps, weight) ->
                        WorkoutSetTile(weight.groupedNumber(), reps.toString())
                    }
                }
            }
        }
    }
    calendar.stats.previous?.let { previous ->
        item("comparison") {
            ProfileBlock("Сравнение периодов") {
                PeriodComparison(stats, previous, calendar.window.caption(period),
                    calendar.previousWindow.caption(period), nutrition = false)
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
private fun MyDataBlock(profile: UserProfile?, measurement: Measurement?, year: Int, recalculate: (() -> Unit)?) {
    val color = baseAccents(LocalDiaryDark.current).kcal
    ProfileBlock("Анкета") {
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
        if (recalculate != null) OutlinedButton(recalculate, Modifier.fillMaxWidth(),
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
