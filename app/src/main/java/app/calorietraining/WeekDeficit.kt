package app.calorietraining

import java.math.BigDecimal
import java.time.DayOfWeek.MONDAY
import java.time.Duration
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters.previousOrSame
import kotlin.math.roundToInt

private const val KCAL_PER_KILOGRAM_OF_FAT = 7700

internal data class DeficitDay(
    val day: LocalDate,
    val eaten: BigDecimal?,
    val maintenance: Int?,
    val deficit: BigDecimal?,
    val calorieGoal: Int?,
    val goalDelta: BigDecimal?,
    val proteinGrams: BigDecimal,
    val proteinGoal: Int?,
    val workoutCalories: Double?,
)

internal data class DeficitTotals(
    val deficit: BigDecimal?,
    val goalDelta: BigDecimal?,
    val fatGrams: Int?,
    val proteinGrams: BigDecimal,
    val proteinMet: Int,
    val proteinDays: Int,
    val workoutCalories: Int?,
    val foodDays: Int,
)

/** Неделя пн–вс; [weeksBack] сдвигает её в прошлое, а [today] остаётся настоящим днём. */
internal data class CalendarWeek(val today: LocalDate, val weeksBack: Int = 0) {
    val monday: LocalDate = today.with(previousOrSame(MONDAY)).minusWeeks(weeksBack.toLong())
    val dates: List<LocalDate> = (0L..6L).map(monday::plusDays)
}

internal data class DeficitHistory(
    val hasProfile: Boolean,
    val calendar: CalendarWeek,
    val days: List<DeficitDay>,
    val week: DeficitTotals,
    val month: DeficitTotals,
) {
    /** Те же дни, но итог недели считается по другой неделе из окна в 30 дней. */
    fun forWeek(other: CalendarWeek): DeficitHistory =
        if (other == calendar) this else copy(calendar = other, week = days.filter { it.day in other.dates }.totals())
}

internal fun calculateDeficitHistory(
    today: LocalDate,
    profile: UserProfile?,
    weights: List<Measurement>,
    food: Map<LocalDate, List<FoodEntry>>,
    goals: Map<LocalDate, DailyGoals>,
    workouts: Map<LocalDate, List<Workout>>,
): DeficitHistory {
    val days = calculateDeficitDays(finishedDays(today), profile, weights, food, goals, workouts)
    val calendar = CalendarWeek(today)
    return DeficitHistory(profile != null, calendar, days,
        days.filter { it.day in calendar.dates }.totals(), days.totals())
}

internal fun calculateDeficitDays(
    dates: List<LocalDate>,
    profile: UserProfile?,
    weights: List<Measurement>,
    food: Map<LocalDate, List<FoodEntry>>,
    goals: Map<LocalDate, DailyGoals>,
    workouts: Map<LocalDate, List<Workout>> = emptyMap(),
): List<DeficitDay> {
    val measurements = weights.mapNotNull { measurement ->
        val weight = measurement.weight.amount()?.toDouble()?.takeIf { it.isFinite() && it > 0 }
        weight?.let { Triple(measurement.day, it, measurement.fat.amount()?.toDouble()) }
    }.sortedBy { it.first }
    return dates.map { day ->
        val measured = measurements.lastOrNull { it.first <= day }
        val maintenance = if (profile != null && measured != null) {
            calculateGoals(GoalInput(profile.sex, profile.birthYear, profile.heightCm,
                measured.second, measured.third, profile.activity, profile.kind, day.year))
                .expenditure.roundToInt()
        } else null
        val entries = food[day].orEmpty()
        val eaten = entries.takeIf { it.isNotEmpty() }?.sumOf { it.calories }
        val protein = entries.sumOf { it.edit().portionMacros.protein.amount() ?: BigDecimal.ZERO }
        val deficit = if (maintenance != null && eaten != null) maintenance.toBigDecimal() - eaten else null
        val goal = goals[day]
        val calorieGoal = goal?.kcal?.takeIf { it > 0 && eaten != null }
        val goalDelta = if (calorieGoal != null && eaten != null) calorieGoal.toBigDecimal() - eaten else null
        val workoutCalories = measured?.let { (_, weight, _) ->
            workouts[day].orEmpty().filter { workout -> workout.sets.any { !it.planned } }
                .takeIf { it.isNotEmpty() }?.sumOf { it.workCalories(weight) }
        }
        DeficitDay(day, eaten, maintenance, deficit, calorieGoal, goalDelta, protein,
            goal?.macros?.protein?.takeIf { eaten != null }, workoutCalories)
    }
}

internal fun finishedDays(today: LocalDate): List<LocalDate> = (1L..30L).map(today::minusDays)

private fun Workout.workCalories(weight: Double): Double {
    val duration = if (startedAt != null && finishedAt != null) {
        Duration.between(startedAt, finishedAt).seconds.takeIf { it >= 0 }
    } else null
    val work = sets.count { !it.planned } * 45L
    val seconds = minOf(work, duration ?: minutes?.times(60L) ?: work)
    return 6 * weight * seconds / 3600
}

internal fun List<DeficitDay>.totals(): DeficitTotals {
    val deficit = mapNotNull { it.deficit }.takeIf { it.isNotEmpty() }?.sumOf { it }
    val goalDelta = mapNotNull { it.goalDelta }.takeIf { it.isNotEmpty() }?.sumOf { it }
    val fat = deficit?.takeIf { it.signum() != 0 }
        ?.let { (it.abs().toDouble() * 100 / KCAL_PER_KILOGRAM_OF_FAT).roundToInt() * 10 * it.signum() }
    val workoutCalories = mapNotNull { it.workoutCalories }.takeIf { it.isNotEmpty() }
        ?.let { (it.sum() / 10).roundToInt() * 10 }
    return DeficitTotals(deficit, goalDelta, fat, sumOf { it.proteinGrams },
        count { day -> day.proteinGoal?.let { day.proteinGrams >= it.toBigDecimal() } == true },
        count { it.proteinGoal != null }, workoutCalories, count { it.eaten != null })
}
