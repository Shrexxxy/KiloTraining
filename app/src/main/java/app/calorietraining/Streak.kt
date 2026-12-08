package app.calorietraining

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** Сколько базовых восстановителей выдаётся в начале каждого месяца. */
internal const val BASE_RESTORERS = 3

/** Столько дней после гашения огонёк можно восстановить: гашение в 00:00 первого дня, срок до 00:00 третьего. */
private const val RESTORE_DAYS = 2L

private const val RESTORE = "RESTORE"
private const val BONUS = "BONUS"
private const val DAY = "DAY"

/** Состояние огонька на сегодня: горит (запись сегодня есть), серый (записи ещё нет) или погас. */
enum class StreakPhase { LIT, GRAY, DARK }

/**
 * Огонёк за ведение дневника питания.
 * [days] — серия на сегодня; у погасшего огонька — серия на момент гашения.
 */
data class StreakState(
    val days: Int,
    val phase: StreakPhase,
    val darkSince: LocalDateTime? = null,
    val restoreUntil: LocalDateTime? = null,
    val baseLeft: Int = BASE_RESTORERS,
    val bonusLeft: Int = 0,
) {
    val restorers get() = baseLeft + bonusLeft
    val canRestore get() = phase == StreakPhase.DARK && restorers > 0

    /** Поздравление показывается в день, когда серия дошла до круглого числа. */
    val milestone get() = phase == StreakPhase.LIT && isStreakMilestone(days)
}

internal fun isStreakMilestone(days: Int) = days == 7 || days == 30 || days == 100

internal data class StreakRun(val days: Int, val darkDay: LocalDate?)

/**
 * Идёт по дням от первого засчитанного до [today].
 * Пропущенные дни, закрытые восстановлением, в серию не добавляются и не обрывают её.
 * Если окно восстановления прошло, серия сбрасывается в 0, а записи погасшего периода в новую серию не идут.
 */
internal fun runStreak(counted: Set<LocalDate>, restoreDays: Set<LocalDate>, today: LocalDate): StreakRun {
    var day = counted.minOrNull() ?: return StreakRun(0, null)
    var streak = 0
    var darkDay: LocalDate? = null
    // Засчитанные дни за время, пока огонёк погашен: возвращаются в серию только восстановлением.
    var darkCounted = 0
    while (day <= today) {
        val dark = darkDay
        if (dark != null && day >= dark.plusDays(RESTORE_DAYS)) {
            streak = 0
            darkDay = null
        } else if (dark != null && day in restoreDays) {
            streak += darkCounted
            darkDay = null
        }
        val counts = day in counted
        if (darkDay != null) {
            if (counts) darkCounted++
        } else if (counts) streak++
        else if (day < today && streak > 0) {
            darkDay = day.plusDays(1)
            darkCounted = 0
        }
        day = day.plusDays(1)
    }
    return StreakRun(streak, darkDay)
}

/** Помечает день засчитанным навсегда: удаление записи серию не отнимает. */
internal fun SQLiteDatabase.markStreakDay(day: LocalDate, at: Long) {
    insertWithOnConflict("streak_event", null, ContentValues().apply {
        put("kind", DAY)
        put("day", day.toString())
        put("source", "")
        put("at", at)
    }, SQLiteDatabase.CONFLICT_IGNORE)
}

/** Дни, которые зажгли огонёк: запись еды за день D сделана в тот же календарный день D. */
private fun FoodStore.countedDays(): Set<LocalDate> {
    val marked = eventDays(DAY)
    // Записи из копий и баз, где день ещё не помечен, догоняем по времени создания.
    val missing = mutableMapOf<LocalDate, Long>()
    readableDatabase.rawQuery("SELECT day, created_at FROM food WHERE created_at IS NOT NULL", null).use { rows ->
        while (rows.moveToNext()) {
            val day = LocalDate.parse(rows.getString(0))
            val created = Instant.ofEpochMilli(rows.getLong(1))
            if (day !in marked && created.atZone(clock.zone).toLocalDate() == day) missing.putIfAbsent(day, created.toEpochMilli())
        }
    }
    if (missing.isEmpty()) return marked
    writableDatabase.atomic { missing.forEach { (day, at) -> writableDatabase.markStreakDay(day, at) } }
    return marked + missing.keys
}

private fun FoodStore.eventDays(kind: String): Set<LocalDate> = readableDatabase.rawQuery(
    "SELECT day FROM streak_event WHERE kind=?", arrayOf(kind),
).use { rows -> buildSet { while (rows.moveToNext()) add(LocalDate.parse(rows.getString(0))) } }

private fun FoodStore.count(sql: String, vararg args: String): Int =
    readableDatabase.rawQuery(sql, args).use { it.moveToFirst(); it.getInt(0) }

/** Выдаёт бонус за каждую закончившуюся неделю пн–вс, где записи были каждый день и восстановитель не тратился. */
private fun FoodStore.awardBonuses(counted: Set<LocalDate>, today: LocalDate) {
    val first = counted.minOrNull() ?: return
    val restoreDays = eventDays(RESTORE)
    val awarded = eventDays(BONUS)
    var monday = first.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    while (monday.plusDays(6) < today) {
        val week = (0L..6L).map(monday::plusDays)
        if (monday !in awarded && week.all { it in counted } && week.none { it in restoreDays }) {
            writableDatabase.insertWithOnConflict("streak_event", null, ContentValues().apply {
                put("kind", BONUS)
                put("day", monday.toString())
                put("source", "")
                put("at", clock.millis())
            }, SQLiteDatabase.CONFLICT_IGNORE)
        }
        monday = monday.plusWeeks(1)
    }
}

/** Огонёк на сегодняшний день по часам приложения; заодно выдаёт положенные бонусы. */
fun FoodStore.foodStreak(): StreakState {
    val today = clock.instant().atZone(clock.zone).toLocalDate()
    val counted = countedDays()
    awardBonuses(counted, today)
    val run = runStreak(counted, eventDays(RESTORE), today)
    val month = YearMonth.from(today).toString() + "%"
    val baseSpent = count("SELECT COUNT(*) FROM streak_event WHERE kind=? AND source='BASE' AND day LIKE ?", RESTORE, month)
    val bonusEarned = count("SELECT COUNT(*) FROM streak_event WHERE kind=?", BONUS)
    val bonusSpent = count("SELECT COUNT(*) FROM streak_event WHERE kind=? AND source='BONUS'", RESTORE)
    val darkDay = run.darkDay
    return StreakState(
        days = run.days,
        phase = when {
            darkDay != null -> StreakPhase.DARK
            today in counted -> StreakPhase.LIT
            else -> StreakPhase.GRAY
        },
        darkSince = darkDay?.atStartOfDay(),
        restoreUntil = darkDay?.plusDays(RESTORE_DAYS)?.atStartOfDay(),
        baseLeft = (BASE_RESTORERS - baseSpent).coerceAtLeast(0),
        bonusLeft = (bonusEarned - bonusSpent).coerceAtLeast(0),
    )
}

/** Тратит один восстановитель (сначала базовый, потом бонусный). Возвращает false, если восстановить нельзя. */
fun FoodStore.restoreStreak(): Boolean {
    var restored = false
    writableDatabase.atomic {
        val state = foodStreak()
        if (!state.canRestore) return@atomic
        writableDatabase.insertOrThrow("streak_event", null, ContentValues().apply {
            put("kind", RESTORE)
            put("day", clock.instant().atZone(clock.zone).toLocalDate().toString())
            put("source", if (state.baseLeft > 0) "BASE" else BONUS)
            put("at", clock.millis())
        })
        restored = true
    }
    return restored
}

/** Время создания записи еды и события огонька (восстановления и бонусы). */
internal fun SQLiteDatabase.addFoodStreak() {
    execSQL("ALTER TABLE food ADD COLUMN created_at INTEGER")
    execSQL("""CREATE TABLE streak_event (
        id INTEGER PRIMARY KEY,
        kind TEXT NOT NULL CHECK(kind IN ('RESTORE','BONUS','DAY')),
        day TEXT NOT NULL,
        source TEXT NOT NULL DEFAULT '' CHECK(source IN ('','BASE','BONUS')),
        at INTEGER NOT NULL,
        UNIQUE(kind, day)
    )""")
}
