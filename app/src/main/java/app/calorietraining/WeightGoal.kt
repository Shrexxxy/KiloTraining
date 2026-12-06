package app.calorietraining

import android.database.SQLException
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

private val minimumMonthlyPace = "0.5".toBigDecimal()
private val maximumMonthlyPace = 4.toBigDecimal()
private val defaultMonthlyPace = "1.2".toBigDecimal()

internal fun String.targetWeightAmount(): BigDecimal? =
    amount()?.takeIf { it >= 30.toBigDecimal() && it <= 300.toBigDecimal() }

internal fun goalDirectionProblem(kind: GoalKind?, current: BigDecimal?, target: BigDecimal?): String? {
    if (kind == null || current == null || target == null) return null
    val comparison = target.compareTo(current)
    val required = when {
        kind == GoalKind.LOSE && comparison >= 0 -> "меньше"
        kind == GoalKind.GAIN && comparison <= 0 -> "больше"
        else -> return null
    }
    return "Для цели «${kind.label}» целевой вес должен быть $required текущего (${current.display()} кг)"
}

internal data class WeightGoalProgress(
    val start: BigDecimal?,
    val current: BigDecimal?,
    val target: BigDecimal?,
    val achieved: Boolean = false,
    val forecast: LocalDate? = null,
    val direction: Int = 0,
    val movement: BigDecimal? = null,
    val directionMismatch: Boolean = false,
)

internal data class WeightGoalState(val progress: WeightGoalProgress, val adjustment: Int?)

internal fun calculateWeightGoal(
    today: LocalDate, targetWeight: String?, weights: List<Measurement>, kind: GoalKind? = null,
): WeightGoalProgress {
    val eligible = weights.mapNotNull { measurement ->
        measurement.weight.scaleWeight()?.takeIf { measurement.day <= today }?.let { measurement.day to it }
    }.sortedBy { it.first }
    val start = eligible.firstOrNull()?.second
    val latest = eligible.lastOrNull()
    val current = latest?.second
    val target = targetWeight?.targetWeightAmount()
    if (start == null || latest == null || current == null || target == null) {
        return WeightGoalProgress(start, current, target)
    }

    val plannedDirection = when (kind) {
        GoalKind.LOSE -> -1
        GoalKind.GAIN -> 1
        else -> null
    }
    val startDirection = target.compareTo(start)
    if (goalDirectionProblem(kind, current, target) != null) {
        // Цель могла быть корректной на старте и уже достигнутой по последнему замеру.
        val achieved = startDirection == plannedDirection
        return WeightGoalProgress(start, current, target, achieved = achieved, directionMismatch = !achieved)
    }

    val direction = plannedDirection ?: startDirection.takeUnless { it == 0 } ?: target.compareTo(current)
    val remaining = (target - current) * direction.toBigDecimal()
    if (remaining.signum() <= 0) return WeightGoalProgress(start, current, target, achieved = true)

    val boundary = today.minusDays(30)
    val anchor = eligible.lastOrNull { it.first <= boundary }
    val movement = anchor?.takeIf { latest.first > boundary }?.let {
        (current - it.second) * direction.toBigDecimal()
    }
    val pace = movement?.coerceIn(minimumMonthlyPace, maximumMonthlyPace) ?: defaultMonthlyPace
    val days = (remaining * 30.toBigDecimal()).divide(pace, 0, RoundingMode.CEILING).longValueExact()
    return WeightGoalProgress(start, current, target, forecast = today.plusDays(days), direction = direction, movement = movement)
}

internal fun FoodStore.weightGoalState(today: LocalDate): WeightGoalState {
    val profile = userProfile()
    val weights = readableDatabase.rawQuery(
        "SELECT day,weight FROM measurement WHERE day<=? AND weight!=''",
        arrayOf(today.toString()),
    ).use { rows ->
        buildList {
            while (rows.moveToNext()) add(Measurement(LocalDate.parse(rows.getString(0)), rows.getString(1)))
        }
    }
    val progress = calculateWeightGoal(today, profile?.targetWeight, weights, profile?.kind)
    val adjustment = if (profile != null) weightGoalAdjustment(today, progress, profile.lastWeightGoalAdjustmentDay) else null
    return WeightGoalState(progress, adjustment)
}

private fun FoodStore.weightGoalAdjustment(today: LocalDate, progress: WeightGoalProgress, lastDay: LocalDate?): Int? {
    val movement = progress.movement ?: return null
    if (movement >= minimumMonthlyPace || lastDay?.plusDays(30)?.isAfter(today) == true) return null
    val direction = progress.direction
    val delta = direction * 100
    val goalToday = goalsFor(today).kcal ?: return null
    if (goalToday.toLong() + delta !in 1L..Int.MAX_VALUE.toLong()) return null

    var logged = 0
    for (day in finishedDays(today)) {
        val food = entries(day)
        if (food.isEmpty()) continue
        val goal = goalsFor(day).kcal ?: return null
        if ((food.sumOf { it.calories } - goal.toBigDecimal()).signum() * direction < 0) return null
        logged++
    }
    return delta.takeIf { logged >= 25 }
}

internal fun FoodStore.applyWeightGoalRecommendation(today: LocalDate): Boolean {
    val db = writableDatabase
    db.atomic {
        val delta = weightGoalState(today).adjustment ?: return false
        val goals = goalsFor(today)
        setGoals(today, goals.copy(kcal = requireNotNull(goals.kcal) + delta))
        val values = android.content.ContentValues().apply { put("last_weight_goal_adjustment_day", today.toString()) }
        if (db.update("user_profile", values, "id=1", null) != 1) throw SQLException("user_profile")
    }
    return true
}
