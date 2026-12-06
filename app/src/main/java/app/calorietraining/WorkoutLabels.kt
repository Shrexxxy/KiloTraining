package app.calorietraining

internal fun exerciseCountCaption(count: Int) =
    "$count ${workoutCountWord(count, "упражнение", "упражнения", "упражнений")}"

internal fun workoutSetLabel(weight: String, reps: String) =
    "${if (weight.isBlank()) "Свой вес" else "$weight кг"} × $reps"
