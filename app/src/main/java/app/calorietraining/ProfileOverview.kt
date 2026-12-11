package app.calorietraining

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.math.RoundingMode.HALF_UP
import java.time.LocalDate

private val statisticsSections = listOf(ProfileSection.WEIGHT, ProfileSection.DEFICIT, ProfileSection.NUTRITION, ProfileSection.WORKOUTS)

@Composable
internal fun ProfileOverview(
    state: ProfileState,
    today: LocalDate,
    onOpen: (ProfileSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val calendar = state.calendar
    val window = calendar?.window ?: state.period.window(today, state.offset)
    val selectedThrough = minOf(window.end, today)
    val weights = remember(calendar, window, selectedThrough) {
        profileWeightPoints(calendar?.stats?.measurements.orEmpty().filter { it.day in window.start..selectedThrough })
    }
    val deficitDays = calendar?.deficitDays.orEmpty()
    val totals = remember(deficitDays) { deficitDays.totals() }

    BoxWithConstraints(modifier.fillMaxWidth().testTag("profile-overview")) {
        val columns = if (maxWidth >= 320.dp && LocalDensity.current.fontScale < 1.4f) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val periodLabel = if (state.period == ProfilePeriod.YEAR) "год" else state.period.label
            Text("Сводка за $periodLabel · ${window.caption(state.period)}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            statisticsSections.chunked(columns).forEach { sections ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    sections.forEach { section ->
                        OverviewTile(section, onClick = { onOpen(section) }, Modifier.weight(1f).fillMaxHeight()) {
                            when (section) {
                                ProfileSection.WEIGHT -> {
                                    val latest = weights.lastOrNull()?.value
                                    OverviewValue(latest?.let { "${it.display()} кг" } ?: "—")
                                    WeightChangeLabel(weights)
                                    if (weights.isNotEmpty()) {
                                        Spacer(Modifier.weight(1f))
                                        ProfileWeightPlot(weights, LocalNutrientColors.current.kcal,
                                            Modifier.fillMaxWidth().height(38.dp).testTag("profile-weight-preview"))
                                    }
                                }
                                ProfileSection.DEFICIT -> {
                                    val deficit = totals.deficit
                                    OverviewValue(deficit?.let { "${it.balanceAmount()} ккал" } ?: "—",
                                        deficit?.let { balanceColor(it) } ?: MaterialTheme.colorScheme.onSurface)
                                    GoalDeltaText(totals.goalDelta)
                                    if (deficitDays.isNotEmpty()) {
                                        Spacer(Modifier.weight(1f))
                                        DeficitPreview(deficitDays, today, window)
                                    }
                                }
                                ProfileSection.NUTRITION -> {
                                    val average = calendar?.current?.averageCalories?.setScale(0, HALF_UP)?.groupedNumber()
                                    OverviewValue(average?.let { "$it ккал" } ?: "—")
                                    if (average != null) ChartLabel("В среднем за день")
                                    if (totals.proteinDays > 0) {
                                        ChartLabel("Белок: ${totals.proteinMet} из ${totals.proteinDays} дней")
                                        Spacer(Modifier.weight(1f))
                                        LinearProgressIndicator(
                                            progress = { totals.proteinMet.toFloat() / totals.proteinDays },
                                            modifier = Modifier.fillMaxWidth().height(6.dp),
                                            color = LocalNutrientColors.current.protein,
                                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        )
                                    }
                                }
                                ProfileSection.WORKOUTS -> {
                                    val count = calendar?.current?.workouts ?: 0
                                    val accent = diaryAccents(LocalDiaryDark.current, training = true).workout
                                    OverviewValue(if (count > 0) "$count за период" else "—", accent)
                                    if (count > 0 && calendar != null) {
                                        Spacer(Modifier.weight(1f))
                                        ChartBars(calendar.series.workouts.map { point -> point.count.takeIf { it > 0 }?.toFloat() },
                                            accent, "${state.period.label}: ${workoutDayStatus(count)}", height = 37)
                                    }
                                }
                                ProfileSection.PERSONAL -> Unit
                            }
                        }
                    }
                }
            }
            val section = ProfileSection.PERSONAL
            ProfileSectionSurface(section, onClick = { onOpen(section) }, Modifier.fillMaxWidth()) {
                OverviewTileTitle(section, Modifier.heightIn(min = 52.dp).padding(horizontal = 14.dp))
            }
        }
    }
}

@Composable
private fun OverviewTile(
    section: ProfileSection,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    ProfileSectionSurface(section, onClick, modifier) {
        Column(Modifier.fillMaxWidth().heightIn(min = 142.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OverviewTileTitle(section)
            content()
        }
    }
}

@Composable
private fun ProfileSectionSurface(
    section: ProfileSection,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(onClick = onClick, modifier = modifier.testTag("profile-tile-${section.name}"),
        shape = MaterialTheme.shapes.large, color = kiloCardColor(LocalDiaryDark.current),
        contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 2.dp, content = content)
}

@Composable
private fun OverviewTileTitle(section: ProfileSection, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(section.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun OverviewValue(value: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
}

@Composable
private fun DeficitPreview(days: List<DeficitDay>, today: LocalDate, window: ProfileWindow) {
    val last = minOf(today.minusDays(1), window.end)
    val byDate = remember(days) { days.associateBy(DeficitDay::day) }
    val dates = (6L downTo 0L).map(last::minusDays).filter { it >= window.start }
    if (dates.isEmpty()) return
    val cells = dates.map { date -> DeficitCalendarCell(date, today, byDate[date]) }
    val summary = dates.zip(cells).joinToString(", ") { (date, cell) -> "${date.caption()}: ${cell.status}" }
    Row(Modifier.fillMaxWidth().chartDescription("Последние дни периода: $summary"),
        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        cells.forEach { cell ->
            Box(Modifier.weight(1f).height(16.dp).background(cell.color, RoundedCornerShape(4.dp)))
        }
    }
}

@Preview(locale = "ru", widthDp = 393)
@Composable
private fun ProfileOverviewPreview() {
    DiaryTheme(ThemeMode.LIGHT) {
        DiaryBackground(profile = true) {
            ProfileOverview(ProfileState(), LocalDate.of(2026, 12, 11), {}, Modifier.padding(16.dp))
        }
    }
}
