package app.calorietraining

import java.math.BigDecimal
import java.time.LocalDate

internal enum class ExerciseResult(val label: String) { Better("лучше"), Lower("чуть ниже"), Equal("так же"), First("впервые") }

internal data class BestWorkoutSet(val weight: BigDecimal, val reps: Int) : Comparable<BestWorkoutSet> {
    override fun compareTo(other: BestWorkoutSet): Int = compareValuesBy(this, other, { it.weight }, { it.reps })

    fun caption() = "${if (weight.signum() == 0) "своё тело" else "${weight.display()} кг"} × $reps"
}

internal data class ExerciseComparison(
    val name: String,
    val current: BestWorkoutSet?,
    val previous: BestWorkoutSet?,
    val previousDay: LocalDate?,
    val status: ExerciseResult,
    val delta: String,
)

private fun workoutSet(weight: String, reps: String) =
    BestWorkoutSet(weight.amount() ?: BigDecimal.ZERO, reps.toIntOrNull() ?: 0)

internal fun SetDraft.isWorkingSet() = !planned && !warmup

private fun List<SetDraft>.bestWorkingSet() =
    filter { it.isWorkingSet() }.maxOfOrNull { workoutSet(it.weight, it.reps) }

internal fun compareExercise(name: String, sets: List<SetDraft>, past: PreviousExercise?): ExerciseComparison {
    val current = sets.bestWorkingSet()
    val previous = past?.sets?.filterNot { it.warmup }?.maxOfOrNull { workoutSet(it.weight, it.reps) }
    val status = when {
        previous == null || current == null -> ExerciseResult.First
        current > previous -> ExerciseResult.Better
        current < previous -> ExerciseResult.Lower
        else -> ExerciseResult.Equal
    }
    val delta = if (current == null || previous == null) "" else buildList {
        val weight = current.weight - previous.weight
        val reps = current.reps - previous.reps
        if (weight.signum() != 0) add("${weight.signed()} кг")
        if (reps != 0) add("${reps.toBigDecimal().signed()} ${repetitions(kotlin.math.abs(reps))}")
    }.joinToString()
    return ExerciseComparison(name, current, previous, past?.day, status, delta)
}

private fun BigDecimal.signed() = if (signum() > 0) "+${display()}" else "−${abs().display()}"

internal fun workoutCountWord(count: Int, one: String, few: String, many: String) = when {
    count % 100 in 11..14 -> many
    count % 10 == 1 -> one
    count % 10 in 2..4 -> few
    else -> many
}

private fun repetitions(count: Int) = workoutCountWord(count, "повторение", "повторения", "повторений")

internal fun Workout.workingVolume(): BigDecimal = sets.filter { it.isWorkingSet() }.sumOf { set ->
    val attempt = workoutSet(set.weight, set.reps)
    attempt.weight * attempt.reps.toBigDecimal()
}

private fun Workout.pastWorkouts(workouts: List<Workout>) =
    workouts.asSequence().filter { it.day < day || (it.day == day && it.id < id) }

internal fun Workout.volumeHistory(workouts: List<Workout>): List<Workout> {
    if (title.isBlank()) return emptyList()
    val past = pastWorkouts(workouts).filter { it.title == title && it.completed }
        .sortedWith(compareByDescending<Workout> { it.startedAt ?: it.day.atStartOfDay() }.thenByDescending { it.id })
        .take(3).toList()
    return if (past.isEmpty()) emptyList() else past.asReversed() + this
}

internal fun Workout.summaryExercises(): Map<String, List<SetDraft>> =
    exerciseCards().flatten().groupBy { it.exercise }

internal fun Workout.workoutRecords(workouts: List<Workout>): List<String> {
    val previousBests = pastWorkouts(workouts).flatMap { it.sets.asSequence() }
        .filter { it.isWorkingSet() }
        .groupingBy { it.exercise }
        .fold(null as BestWorkoutSet?) { best, set ->
            val attempt = workoutSet(set.weight, set.reps)
            if (best == null || attempt > best) attempt else best
        }
    return summaryExercises().mapNotNull { (name, sets) ->
        val past = previousBests[name] ?: return@mapNotNull null
        val current = sets.bestWorkingSet() ?: return@mapNotNull null
        if (current > past) "$name ${current.caption()}" else null
    }.take(2)
}
