package app.calorietraining

import java.time.LocalDate

internal fun FoodStore.deficitHistory(today: LocalDate): DeficitHistory {
    val days = finishedDays(today)
    val oldest = days.last()
    val weights = readableDatabase.rawQuery(
        """SELECT day,weight,fat FROM measurement WHERE weight!='' AND day<=? AND
            (day>=? OR day=(SELECT MAX(day) FROM measurement WHERE weight!='' AND day<?))""",
        arrayOf(today.toString(), oldest.toString(), oldest.toString()),
    ).use { rows ->
        buildList {
            while (rows.moveToNext()) add(Measurement(LocalDate.parse(rows.getString(0)), rows.getString(1), rows.getString(2)))
        }
    }
    return calculateDeficitHistory(
        today, onboardingData(today).profile, weights, days.associateWith(::entries),
        days.associateWith(::goalsFor), workouts(oldest, days.first()).groupBy(Workout::day),
    )
}
