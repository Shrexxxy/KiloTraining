package app.calorietraining

import java.math.BigDecimal
import java.time.Duration
import java.time.LocalDate
import kotlin.math.roundToInt

internal data class DeficitDay(
    val day: LocalDate,
    val eaten: BigDecimal?,
    val maintenance: Int?,
    val deficit: BigDecimal?,
    val proteinGrams: BigDecimal,
    val proteinGoal: Int?,
    val workoutCalories: Double?,
)

internal data class DeficitTotals(
    val deficit: BigDecimal?,
    val fatGrams: Int?,
    val proteinGrams: BigDecimal,
    val proteinMet: Int,
    val proteinDays: Int,
    val workoutCalories: Int?,
    val foodDays: Int,
)

internal data class DeficitHistory(
    val hasProfileAndWeight: Boolean,
    val days: List<DeficitDay>,
    val week: DeficitTotals,
    val month: DeficitTotals,
)

internal fun calculateDeficitHistory(
    today: LocalDate,
    profile: UserProfile?,
    weights: List<Measurement>,
    food: Map<LocalDate, List<FoodEntry>>,
    goals: Map<LocalDate, DailyGoals>,
    workouts: Map<LocalDate, List<Workout>>,
): DeficitHistory {
    val measurements = weights.mapNotNull { measurement ->
        val weight = measurement.weight.amount()?.toDouble()?.takeIf { it.isFinite() && it > 0 }
        weight?.let { Triple(measurement.day, it, measurement.fat.amount()?.toDouble()) }
    }.sortedBy { it.first }
    val days = finishedDays(today).map { day ->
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
        val workoutCalories = measured?.let { (_, weight, _) ->
            workouts[day].orEmpty().filter { workout -> workout.sets.any { !it.planned } }
                .takeIf { it.isNotEmpty() }?.sumOf { it.workCalories(weight) }
        }
        DeficitDay(day, eaten, maintenance, deficit, protein,
            goals[day]?.macros?.protein?.takeIf { eaten != null }, workoutCalories)
    }
    return DeficitHistory(profile != null && measurements.any { it.first <= today },
        days, days.take(7).totals(), days.totals())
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

private fun List<DeficitDay>.totals(): DeficitTotals {
    val deficit = mapNotNull { it.deficit }.takeIf { it.isNotEmpty() }?.sumOf { it }
    val fat = deficit?.takeIf { it.signum() > 0 }?.let { (it.toDouble() / 77).roundToInt() * 10 }
    val workoutCalories = mapNotNull { it.workoutCalories }.takeIf { it.isNotEmpty() }
        ?.let { (it.sum() / 10).roundToInt() * 10 }
    return DeficitTotals(deficit, fat, sumOf { it.proteinGrams },
        count { day -> day.proteinGoal?.let { day.proteinGrams >= it.toBigDecimal() } == true },
        count { it.proteinGoal != null }, workoutCalories, count { it.eaten != null })
}
