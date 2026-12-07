package app.calorietraining

import java.math.BigDecimal
import java.math.RoundingMode.HALF_UP
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters.previousOrSame

data class CaloriePoint(val day: LocalDate, val kcal: BigDecimal?, val goal: Int?)
data class WorkoutPoint(val day: LocalDate, val count: Int)
data class BenchPoint(val day: LocalDate, val weight: BigDecimal)
data class Bmi(val value: BigDecimal, val zone: Pair<BigDecimal?, BigDecimal?>)
data class ProfileMacros(val protein: BigDecimal?, val fat: BigDecimal?, val carbs: BigDecimal?) {
    val calorieShares: List<Int> get() {
        val calories = listOf(protein to 4, fat to 9, carbs to 4)
            .map { (grams, factor) -> (grams ?: BigDecimal.ZERO) * factor.toBigDecimal() }
        val total = calories.sumOf { it }
        if (total.signum() == 0) return emptyList()
        val shares = calories.map { it.movePointRight(2).divideAndRemainder(total) }
        val rounded = shares.map { it[0].toInt() }.toMutableList()
        shares.indices.sortedByDescending { shares[it][1] }.take(100 - rounded.sum()).forEach { rounded[it]++ }
        return rounded
    }
}

data class ProfileSeries(
    val calories: List<CaloriePoint>, val macros: ProfileMacros, val macroGoals: MacroGoals,
    val workouts: List<WorkoutPoint>, val bench: List<BenchPoint>, val bmi: Bmi?,
    val aboveGoalDays: Int,
    internal val workoutDays: Map<LocalDate, Int>,
)

internal val bmiBoundaries = listOf("18.5", "25", "30").map(String::toBigDecimal)

internal fun profileBmi(heightCm: Int?, weight: BigDecimal?): Bmi? {
    if (heightCm == null || heightCm <= 0 || weight == null) return null
    val value = weight.divide(heightCm.toBigDecimal().movePointLeft(2).pow(2), 1, HALF_UP)
    val index = bmiBoundaries.indexOfFirst { value < it }.let { if (it == -1) bmiBoundaries.size else it }
    return Bmi(value, bmiBoundaries.getOrNull(index - 1) to bmiBoundaries.getOrNull(index))
}

private enum class ProfileBucket {
    DAY, WEEK, MONTH;

    fun start(day: LocalDate): LocalDate = when (this) {
        DAY -> day
        WEEK -> day.with(previousOrSame(DayOfWeek.MONDAY))
        MONTH -> day.withDayOfMonth(1)
    }

    fun next(day: LocalDate): LocalDate = when (this) {
        DAY -> day.plusDays(1)
        WEEK -> day.plusWeeks(1)
        MONTH -> day.plusMonths(1)
    }

    fun dates(from: LocalDate, end: LocalDate): List<LocalDate> =
        generateSequence(start(from), ::next).takeWhile { it <= end }.toList()
}

private fun List<BigDecimal>.mean(): BigDecimal? =
    takeIf { it.isNotEmpty() }?.let { sumOf { value -> value }.divide(size.toBigDecimal(), 2, HALF_UP) }

internal fun FoodStore.profileSeries(
    window: ProfileWindow,
    today: LocalDate,
    period: ProfilePeriod,
    food: Map<LocalDate, List<FoodEntry>>,
    goals: Map<LocalDate, DailyGoals>,
    heightCm: Int?,
): ProfileSeries {
    val db = readableDatabase
    val through = minOf(window.end, today)
    val range = arrayOf(window.start.toString(), through.toString())
    val calories = food.mapValues { (_, entries) -> entries.sumOf { it.calories } }
    val dailyMacros = food.values.map { entries ->
        val portions = entries.map { it.edit().portionMacros }
        listOf(Macros::protein, Macros::fat, Macros::carbs).map { nutrient ->
            val amounts = portions.mapNotNull { nutrient(it).amount() }
            amounts.takeIf { it.size == portions.size }?.sumOf { it }
        }
    }

    val sessions = linkedMapOf<Long, LocalDate>()
    val bench = linkedMapOf<Long, BenchPoint>()
    db.rawQuery("""SELECT w.id,w.day,l.exercise,l.weight,l.warmup FROM workout w
        LEFT JOIN lifting l ON l.session=w.id AND l.planned=0 WHERE w.day BETWEEN ? AND ?
            AND $completedProfileWorkout
        ORDER BY w.day,w.started_at,w.id""", range).use { rows ->
        while (rows.moveToNext()) {
            val id = rows.getLong(0)
            val day = sessions.getOrPut(id) { LocalDate.parse(rows.getString(1)) }
            if (rows.isNull(2) || rows.getInt(4) != 0 || !isBenchExercise(rows.getString(2))) continue
            val weight = rows.getString(3)?.amount() ?: continue
            val best = bench[id]?.weight
            if (best == null || weight > best) bench[id] = BenchPoint(day, weight)
        }
    }

    val calorieBucket = if (period == ProfilePeriod.YEAR) ProfileBucket.MONTH else ProfileBucket.DAY
    val workoutBucket = when (period) {
        ProfilePeriod.WEEK -> ProfileBucket.DAY
        ProfilePeriod.DAYS_30 -> ProfileBucket.WEEK
        ProfilePeriod.YEAR -> ProfileBucket.MONTH
    }

    val history = generateSequence(window.start) { it.plusDays(1) }.takeWhile { it <= window.end }.map { day ->
        CaloriePoint(day, calories[day], goals[day]?.kcal)
    }.toList()
    val caloriePoints = history.groupBy { calorieBucket.start(it.day) }.map { (day, points) ->
        CaloriePoint(day, points.mapNotNull { it.kcal }.mean(), points.mapNotNull { it.goal?.toBigDecimal() }
            .mean()?.setScale(0, HALF_UP)?.toInt())
    }
    val workouts = sessions.values.groupingBy(workoutBucket::start).eachCount()
    val benchPoints = sessions.keys.mapNotNull(bench::get)
    val benchTrend = if (period == ProfilePeriod.YEAR) {
        benchPoints.groupBy { it.day.withDayOfMonth(1) }.map { (_, points) -> points.maxBy(BenchPoint::weight) }
    } else benchPoints
    fun macroAverage(index: Int) = dailyMacros.mapNotNull { it[index] }.mean()
    return ProfileSeries(
        caloriePoints, ProfileMacros(macroAverage(0), macroAverage(1), macroAverage(2)), goals.getValue(through).macros,
        workoutBucket.dates(window.start, window.end).map { WorkoutPoint(it, workouts[it] ?: 0) },
        benchTrend, profileBmi(heightCm, latestWeightMeasurement(through)?.weight?.amount()),
        history.count { point -> point.kcal != null && point.goal != null && point.kcal > point.goal.toBigDecimal() },
        sessions.values.groupingBy { it }.eachCount(),
    )
}
