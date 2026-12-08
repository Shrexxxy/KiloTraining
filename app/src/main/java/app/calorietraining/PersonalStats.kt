package app.calorietraining

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
private val clockInput = Regex("""(?:[01][0-9]|2[0-3]):[0-5][0-9]""")
fun validMealTime(value: String) = value.isEmpty() || clockInput.matches(value)
fun defaultMealTime(day: LocalDate, clock: Clock) =
    if (day == LocalDate.now(clock)) LocalTime.now(clock).format(clockFormat) else ""

fun createMeasurements(db: SQLiteDatabase) {
    db.execSQL("CREATE TABLE measurement(day TEXT PRIMARY KEY, weight TEXT NOT NULL, fat TEXT NOT NULL)")
}

data class Measurement(val day: LocalDate, val weight: String = "", val fat: String = "") {
    val valid: Boolean get() {
        val percent = fat.amount()
        return (weight.isNotEmpty() || fat.isNotEmpty()) &&
            (weight.isEmpty() || weight.amount()?.signum() == 1) &&
            (fat.isEmpty() || (percent != null && percent > BigDecimal.ZERO && percent <= 100.toBigDecimal()))
    }
}

fun FoodStore.saveMeasurement(record: Measurement) {
    require(record.valid)
    writableDatabase.insertWithOnConflict("measurement", null, ContentValues().apply {
        put("day", record.day.toString())
        put("weight", record.weight)
        put("fat", record.fat)
    }, SQLiteDatabase.CONFLICT_REPLACE).also { if (it == -1L) throw android.database.SQLException("measurement") }
}

/** Замер за день или `null`, если за этот день ничего не записано. */
internal fun FoodStore.measurementOn(day: LocalDate): Measurement? =
    readableDatabase.rawQuery("SELECT weight,fat FROM measurement WHERE day=?", arrayOf(day.toString())).use {
        if (it.moveToFirst()) Measurement(day, it.getString(0), it.getString(1)) else null
    }

/**
 * Сохраняет правку замера из формы: поле, которое пользователь не менял, берётся из базы,
 * чтобы форма, открытая до записи на другом экране, не затёрла чужое значение.
 */
internal fun FoodStore.saveEdited(draft: Measurement, original: Measurement?) {
    require(draft.valid)
    val db = writableDatabase
    db.beginTransaction()
    try {
        val fresh = measurementOn(draft.day)
        val merged = if (original == null) draft else Measurement(
            draft.day,
            if (draft.weight != original.weight) draft.weight else fresh?.weight.orEmpty(),
            if (draft.fat != original.fat) draft.fat else fresh?.fat.orEmpty(),
        )
        if (merged.weight.isEmpty() && merged.fat.isEmpty()) {
            db.delete("measurement", "day=?", arrayOf(draft.day.toString()))
        } else {
            saveMeasurement(merged)
        }
        db.setTransactionSuccessful()
    } finally {
        db.endTransaction()
    }
}

/** Записывает только вес дня; жир этого дня остаётся как был. */
fun FoodStore.saveWeight(day: LocalDate, weight: String) {
    require(weight.amount()?.signum() == 1)
    saveField(day, "weight", weight)
}

/** Записывает только жир дня; вес этого дня остаётся как был. */
fun FoodStore.saveFat(day: LocalDate, fat: String) {
    require(Measurement(day, fat = fat).valid && fat.isNotEmpty())
    saveField(day, "fat", fat)
}

// Колонка берётся из двух своих вызовов выше, не из ввода пользователя.
private fun FoodStore.saveField(day: LocalDate, column: String, value: String) {
    val db = writableDatabase
    db.beginTransaction()
    try {
        val changed = db.update("measurement", ContentValues().apply { put(column, value) }, "day=?", arrayOf(day.toString()))
        if (changed == 0) {
            val inserted = db.insert("measurement", null, ContentValues().apply {
                put("day", day.toString())
                put("weight", if (column == "weight") value else "")
                put("fat", if (column == "fat") value else "")
            })
            if (inserted == -1L) throw android.database.SQLException("measurement")
        }
        db.setTransactionSuccessful()
    } finally {
        db.endTransaction()
    }
}

data class PeriodStats(
    val workouts: Int, val sets: Int, val reps: Long, val volume: BigDecimal,
    val benchSets: Int, val benchAverage: BigDecimal?, val benchMax: BigDecimal?,
    val foodDays: Int, val averageCalories: BigDecimal?,
    val proteinDays: Int = 0, val averageProtein: BigDecimal? = null, val benchRecords: Map<Int, BigDecimal> = emptyMap(),
    val totalMinutes: Long = 0, val timedWorkouts: Int = 0
) {
    val averageMinutes get() = totalMinutes.toBigDecimal().averageBy(timedWorkouts)
}
data class ProfileStats(val current: PeriodStats, val previous: PeriodStats?, val end: LocalDate,
    val hours: List<Int>, val measurements: List<Measurement>, val todayEntries: List<FoodEntry>, val series: ProfileSeries)

private fun BigDecimal.averageBy(count: Int) =
    if (count == 0) null else divide(count.toBigDecimal(), 2, RoundingMode.HALF_UP)

private val benchNames = setOf("жим штанги лежа", "жим лежа", "жим лежа штанги", "жим лежа со штангой")

internal fun isBenchExercise(name: String) = name.trim().lowercase().replace('ё', 'е') in benchNames

internal const val completedProfileWorkout = """(w.finished_at IS NOT NULL OR
    (w.live=0 AND l.session IS NOT NULL AND NOT EXISTS
        (SELECT 1 FROM lifting planned WHERE planned.session=w.id AND planned.planned=1)))"""

private fun FoodStore.periodStats(
    window: ProfileWindow,
    food: Map<LocalDate, List<FoodEntry>>,
): PeriodStats {
    val range = arrayOf(window.start.toString(), window.end.toString())
    val db = readableDatabase
    var totalMinutes = 0L
    var timedWorkouts = 0
    var workouts = 0
    var lastSession = -1L
    var sets = 0
    var reps = 0L
    var volume = BigDecimal.ZERO
    var benchSum = BigDecimal.ZERO
    var benchCount = 0
    val records = sortedMapOf<Int, BigDecimal>()
    var best: BigDecimal? = null
    db.rawQuery("""SELECT w.id,l.exercise,l.weight,l.reps,l.warmup,w.minutes FROM workout w
        LEFT JOIN lifting l ON l.session=w.id AND l.planned=0 WHERE w.day BETWEEN ? AND ?
            AND $completedProfileWorkout ORDER BY w.id""", range).use { rows ->
        while (rows.moveToNext()) {
            val session = rows.getLong(0)
            if (session != lastSession) {
                workouts++
                lastSession = session
                val minutes = rows.getInt(5)
                if (minutes > 0) {
                    totalMinutes += minutes
                    timedWorkouts++
                }
            }
            if (rows.isNull(1)) continue
            val count = rows.getLong(3)
            sets++
            reps += count
            val weight = rows.getString(2).amount() ?: continue
            volume += weight * count.toBigDecimal()
            if (rows.getInt(4) == 0 && isBenchExercise(rows.getString(1))) {
                val repetitions = count.toInt()
                records[repetitions] = records[repetitions]?.max(weight) ?: weight
                benchSum += weight
                benchCount++
                best = best?.max(weight) ?: weight
            }
        }
    }
    val calories = food.values.sumOf { entries -> entries.sumOf { it.calories } }
    val completeDays = food.values.mapNotNull { entries ->
        val protein = entries.mapNotNull { it.edit().portionMacros.protein.amount() }
        protein.takeIf { it.size == entries.size }?.sumOf { it }
    }
    val foodDays = food.size
    return PeriodStats(workouts, sets, reps, volume, benchCount, benchSum.averageBy(benchCount), best,
        foodDays, calories.averageBy(foodDays), completeDays.size,
        completeDays.fold(BigDecimal.ZERO, BigDecimal::add).averageBy(completeDays.size), records, totalMinutes, timedWorkouts)
}

internal data class ProfileCalendarStats(
    val stats: ProfileStats,
    val window: ProfileWindow,
    val previousWindow: ProfileWindow,
    val canGoBack: Boolean,
    val deficitDays: List<DeficitDay>,
) {
    val current get() = stats.current
    val series get() = stats.series
}

internal fun FoodStore.profileStats(period: ProfilePeriod, offset: Int, today: LocalDate): ProfileCalendarStats {
    val window = period.window(today, offset)
    val previous = period.window(today, offset + 1)
    val through = minOf(window.end, today)
    val food = entriesBetween(window.start, through)
    val goals = goalsBetween(window.start, through)
    val profile = userProfile()
    val stats = readProfileStats(window, previous, today, period, food, goals, profile?.heightCm)
    val dates = generateSequence(window.start) { it.plusDays(1) }
        .takeWhile { it <= through && it < today }.toList()
    val deficitDays = calculateDeficitDays(dates, profile, stats.measurements, food, goals)
    val canGoBack = readableDatabase.rawQuery(
        """SELECT EXISTS(SELECT 1 FROM food WHERE day<=?) OR EXISTS(SELECT 1 FROM workout WHERE day<=?)
            OR EXISTS(SELECT 1 FROM measurement WHERE day<=?)""",
        Array(3) { previous.end.toString() },
    ).use { it.moveToFirst() && it.getInt(0) == 1 }
    return ProfileCalendarStats(stats, window, previous, canGoBack, deficitDays)
}

private fun FoodStore.readProfileStats(
    window: ProfileWindow,
    previousWindow: ProfileWindow,
    today: LocalDate,
    period: ProfilePeriod,
    food: Map<LocalDate, List<FoodEntry>>,
    goals: Map<LocalDate, DailyGoals>,
    heightCm: Int?,
): ProfileStats {
    val current = periodStats(window.copy(end = minOf(window.end, today)), food)
    val previous = periodStats(previousWindow, entriesBetween(previousWindow.start, previousWindow.end))
    val hours = MutableList(24) { 0 }
    for (entries in food.values) {
        val mealsByHour = entries.mapNotNull { entry ->
            val hour = entry.mealTime.take(2).toIntOrNull()?.takeIf { it in hours.indices }
            hour?.let { entry.meal to it }
        }.toSet()
        for ((_, hour) in mealsByHour) hours[hour]++
    }
    val db = readableDatabase
    val measurements = db.rawQuery("SELECT day,weight,fat FROM measurement WHERE day<=? ORDER BY day DESC",
        arrayOf(today.toString())).use { rows ->
        buildList { while (rows.moveToNext()) add(Measurement(LocalDate.parse(rows.getString(0)), rows.getString(1), rows.getString(2))) }
    }
    return ProfileStats(current, previous, today, hours, measurements,
        food[today].orEmpty(), profileSeries(window, today, period, food, goals, heightCm))
}
