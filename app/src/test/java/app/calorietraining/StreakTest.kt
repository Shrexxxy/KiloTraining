package app.calorietraining

import java.io.StringWriter
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Огонёк за дневник питания: часы приложения задаются отдельно на каждое действие. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StreakTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Moscow")

    private fun at(day: LocalDate, hour: Int = 12, minute: Int = 0): Clock =
        Clock.fixed(day.atTime(hour, minute).atZone(zone).toInstant(), zone)

    private fun d(day: Int, month: Int = 12) = LocalDate.of(2026, month, day)

    private fun <T> on(clock: Clock, name: String = "streak", block: (FoodStore) -> T): T =
        FoodStore(app, name, clock).use(block)

    /** Запись еды за [day], сделанная в календарный день [madeOn]. */
    private fun log(day: LocalDate, madeOn: LocalDate = day, name: String = "streak") =
        on(at(madeOn), name) { it.save(day, FoodDraft(name = "Еда", energy = "100")) }

    private fun state(now: LocalDate, hour: Int = 12, name: String = "streak") =
        on(at(now, hour), name) { it.foodStreak() }

    @Test fun entryForTodayLightsFireAndSecondEntryDoesNotAdd() {
        log(d(8))
        assertEquals(1, state(d(8)).days)
        assertEquals(StreakPhase.LIT, state(d(8)).phase)
        log(d(8))
        assertEquals(1, state(d(8)).days)
    }

    @Test fun entriesForOtherDaysDoNotCount() {
        log(d(7), madeOn = d(8))
        log(d(9), madeOn = d(8))
        val now = state(d(8))
        assertEquals(0, now.days)
        assertEquals(StreakPhase.GRAY, now.phase)
        log(d(5), madeOn = d(8))
        assertEquals(0, state(d(8)).days)
        // Вчерашний день, записанный сегодня, не зажёг и вчера.
        assertEquals(0, state(d(9)).days)
    }

    @Test fun noEntryYetTodayIsGrayAndKeepsStreak() {
        for (day in 1..3) log(d(day))
        val now = state(d(4))
        assertEquals(3, now.days)
        assertEquals(StreakPhase.GRAY, now.phase)
        assertEquals(3, state(d(4), hour = 23).days)
    }

    @Test fun missedDayExtinguishesAtMidnightAndOneRestorerBringsBackFire() {
        log(d(5))
        assertEquals(StreakPhase.GRAY, state(d(6)).phase)
        val dark = state(d(7), hour = 0)
        assertEquals(StreakPhase.DARK, dark.phase)
        assertEquals(1, dark.days)
        assertEquals(d(7).atStartOfDay(), dark.darkSince)
        assertEquals(d(9).atStartOfDay(), dark.restoreUntil)
        assertEquals(3, dark.baseLeft)

        assertTrue(on(at(d(7), 18)) { it.restoreStreak() })
        val restored = state(d(7), hour = 19)
        assertEquals(StreakPhase.GRAY, restored.phase)
        assertEquals(1, restored.days)
        assertEquals(2, restored.baseLeft)

        log(d(7))
        assertEquals(2, state(d(7), hour = 20).days)
        assertEquals(StreakPhase.LIT, state(d(7), hour = 20).phase)
    }

    @Test fun oneRestorerCoversSeveralMissedDays() {
        log(d(5))
        assertTrue(on(at(d(8), 10)) { it.restoreStreak() })
        val now = state(d(8), hour = 11)
        assertEquals(1, now.days)
        assertEquals(2, now.baseLeft)
        assertEquals(StreakPhase.GRAY, now.phase)
        log(d(8))
        assertEquals(2, state(d(8), hour = 13).days)
    }

    @Test fun streakResetsAfter48HoursWithoutRestore() {
        log(d(4))
        log(d(5))
        assertEquals(StreakPhase.DARK, state(d(8), hour = 23).phase)
        assertEquals(2, state(d(8), hour = 23).days)
        val reset = state(d(9), hour = 0)
        assertEquals(0, reset.days)
        assertEquals(StreakPhase.GRAY, reset.phase)
        assertFalse(on(at(d(9), 0, 5)) { it.restoreStreak() })
        assertEquals(3, state(d(9)).baseLeft)
        log(d(9))
        assertEquals(1, state(d(9)).days)
    }

    @Test fun baseStockResetsEachMonthAndBonusStays() {
        // Неделя 16-22 ноября без пропусков даёт бонусный восстановитель.
        for (day in 16..28) log(d(day, 11))
        assertTrue(state(d(30, 11)).let { it.phase == StreakPhase.DARK && it.bonusLeft == 1 && it.baseLeft == 3 })
        assertTrue(on(at(d(30, 11), 9)) { it.restoreStreak() })
        val november = state(d(30, 11), hour = 10)
        assertEquals(2, november.baseLeft)
        assertEquals(1, november.bonusLeft)

        val december = state(d(2))
        assertEquals(3, december.baseLeft)
        assertEquals(1, december.bonusLeft)
    }

    @Test fun uninterruptedWeekGivesBonusAndWeekWithRestoreDoesNot() {
        for (day in 9..15) log(d(day, 11))
        assertEquals(0, state(d(15, 11)).bonusLeft)
        assertEquals(1, state(d(16, 11)).bonusLeft)
        for (day in 16..21) log(d(day, 11))
        // 22 ноября пропущено, 23-го восстановление, зато остальные дни недели записаны.
        assertTrue(on(at(d(23, 11), 8)) { it.restoreStreak() })
        for (day in 23..29) log(d(day, 11))
        val now = state(d(30, 11))
        assertEquals(1, now.bonusLeft)
        assertEquals(2, now.baseLeft)
        assertEquals(StreakPhase.GRAY, now.phase)
    }

    @Test fun deletingEntriesDoesNotTakeBackCountedDays() {
        log(d(6)); log(d(7)); log(d(8))
        on(at(d(8), 13)) { store ->
            for (day in 6..8) store.entries(d(day)).forEach { store.delete(d(day), it.id) }
            val now = store.foodStreak()
            assertEquals(3, now.days)
            assertEquals(StreakPhase.LIT, now.phase)
        }
        assertEquals(3, state(d(9)).days)
    }

    @Test fun daysLoggedWhileDarkWithoutRestoreDoNotStartNewStreak() {
        log(d(4)); log(d(5))
        // 6 пропущено, огонёк погас 7-го; записи 7 и 8 без восстановления.
        log(d(7)); log(d(8))
        assertEquals(StreakPhase.DARK, state(d(8), hour = 23).phase)
        val burnt = state(d(9), hour = 1)
        assertEquals(0, burnt.days)
        assertEquals(StreakPhase.GRAY, burnt.phase)
        log(d(9))
        assertEquals(1, state(d(9), hour = 20).days)
    }

    @Test fun bonusIsAwardedOnceAndRepeatedChecksAreHarmless() {
        for (day in 2..8) log(d(day, 11))
        repeat(3) { assertEquals(1, state(d(9, 11)).bonusLeft) }
        assertEquals(listOf<String?>("1"), on(at(d(9, 11))) { it.row("SELECT COUNT(*) FROM streak_event WHERE kind='BONUS'") })
    }

    @Test fun reopeningDoesNotWriteNewRowsAndKeepsResult() {
        for (day in 2..8) log(d(day, 11))
        val first = state(d(9, 11))
        val rows = on(at(d(9, 11))) { it.row("SELECT COUNT(*), SUM(id), SUM(at) FROM streak_event") }
        repeat(3) { assertEquals(first, state(d(9, 11))) }
        assertEquals(rows, on(at(d(9, 11))) { it.row("SELECT COUNT(*), SUM(id), SUM(at) FROM streak_event") })
    }

    @Test fun backupKeepsBonusEventAndCountedDays() {
        for (day in 2..8) log(d(day, 11), name = "bonus-source")
        val expected = state(d(9, 11), name = "bonus-source")
        assertEquals(1, expected.bonusLeft)
        val json = on(at(d(9, 11)), "bonus-source") { it.export() }
        assertTrue((0 until json.getJSONArray("streak_event").length()).any {
            json.getJSONArray("streak_event").getJSONObject(it).getString("kind") == "BONUS"
        })
        on(at(d(9, 11)), "bonus-stage") { staged ->
            staged.readBackup(json.toString().reader())
            on(at(d(9, 11)), "bonus-destination") { store ->
                store.replaceFrom(staged)
                assertEquals(expected, store.foodStreak())
            }
        }
    }

    @Test fun spendsBaseFirstThenBonus() {
        for (day in 2..8) log(d(day, 11))
        // Бонус за неделю 2-8 ноября, три базовых тратим подряд в декабре.
        log(d(1))
        for (cycle in 0..2) {
            val restoreDay = 3 + cycle * 2
            assertTrue(on(at(d(restoreDay), 9)) { it.restoreStreak() })
            log(d(restoreDay))
        }
        val spent = state(d(8))
        assertEquals(0, spent.baseLeft)
        assertEquals(1, spent.bonusLeft)
        assertEquals(StreakPhase.DARK, state(d(9)).phase)
        assertTrue(on(at(d(9), 9)) { it.restoreStreak() })
        assertEquals(0, state(d(9), hour = 10).bonusLeft)
    }

    @Test fun noRestorersDisablesRestore() {
        log(d(1))
        for (cycle in 0..2) {
            val restoreDay = 3 + cycle * 2
            assertTrue(on(at(d(restoreDay), 9)) { it.restoreStreak() })
            log(d(restoreDay))
        }
        val dark = state(d(9))
        assertEquals(StreakPhase.DARK, dark.phase)
        assertEquals(0, dark.restorers)
        assertFalse(dark.canRestore)
        assertFalse(on(at(d(9), 12)) { it.restoreStreak() })
        assertEquals(StreakPhase.DARK, state(d(9)).phase)
    }

    @Test fun congratulationsOnDay7And30And100Only() {
        for (day in 1..6) log(d(day))
        assertFalse(state(d(6)).milestone)
        log(d(7))
        assertTrue(state(d(7)).milestone)
        assertFalse(state(d(8)).milestone)
        log(d(8))
        assertFalse(state(d(8)).milestone)
        assertTrue(isStreakMilestone(30))
        assertTrue(isStreakMilestone(100))
        assertFalse(isStreakMilestone(29))
        assertFalse(isStreakMilestone(0))
    }

    @Test fun upgradeFrom25KeepsEntriesWithoutCreationTimeAndStreakIsZero() {
        on(at(d(8)), "v25") { store ->
            store.save(d(8), FoodDraft(name = "Старая запись", energy = "250"))
            store.writableDatabase.apply {
                execSQL("ALTER TABLE food DROP COLUMN created_at")
                execSQL("DROP TABLE streak_event")
                dropPortionSchema()
                version = 25
            }
        }
        on(at(d(8), 15), "v25") { store ->
            assertEquals(27, store.readableDatabase.version)
            assertEquals("Старая запись", store.entries(d(8)).single().name)
            assertEquals(listOf<String?>(null), store.row("SELECT created_at FROM food"))
            val now = store.foodStreak()
            assertEquals(0, now.days)
            assertEquals(StreakPhase.GRAY, now.phase)
            assertEquals(3, now.baseLeft)
            store.save(d(8), FoodDraft(name = "Новая", energy = "100"))
            assertEquals(1, store.foodStreak().days)
            on(at(d(8)), "fresh26") { fresh ->
                assertEquals(fresh.readableDatabase.schema("food"), store.readableDatabase.schema("food"))
                assertEquals(fresh.readableDatabase.schema("streak_event"), store.readableDatabase.schema("streak_event"))
            }
        }
    }

    @Test fun backupRoundTripsCreationTimeAndRestorers() {
        log(d(5), name = "source")
        on(at(d(7), 18), "source") { it.restoreStreak() }
        log(d(7), name = "source")
        val json = export("source")
        assertEquals("calorietraining/24", json.getString("format"))
        assertEquals(1, (0 until json.getJSONArray("streak_event").length()).count {
            json.getJSONArray("streak_event").getJSONObject(it).getString("kind") == "RESTORE"
        })
        val expected = state(d(7), hour = 20, name = "source")

        on(at(d(7), 20), "stage") { staged ->
            staged.readBackup(json.toString().reader())
            on(at(d(7), 20), "destination") { store ->
                store.replaceFrom(staged)
                assertEquals(expected, store.foodStreak())
                assertEquals(
                    on(at(d(7)), "source") { it.row("SELECT created_at FROM food ORDER BY id") },
                    store.row("SELECT created_at FROM food ORDER BY id"),
                )
            }
        }
    }

    @Test fun backup22RestoresWithoutCreationTimeAndDefaultRestorers() {
        log(d(5), name = "source22")
        val old = export("source22").asFormat22()
        on(at(d(6)), "stage22") { staged ->
            staged.readBackup(old.toString().reader())
            on(at(d(6)), "destination22") { store ->
                store.replaceFrom(staged)
                assertEquals("Еда", store.entries(d(5)).single().name)
                assertEquals(listOf<String?>(null), store.row("SELECT created_at FROM food"))
                val now = store.foodStreak()
                assertEquals(0, now.days)
                assertEquals(3, now.baseLeft)
                assertEquals(0, now.bonusLeft)
            }
        }
    }

    @Test fun rejectsBrokenStreakDataAndKeepsDestination() {
        log(d(5), name = "source-bad")
        on(at(d(7), 18), "source-bad") { it.restoreStreak() }
        val good = export("source-bad")
        val broken = listOf<(JSONObject) -> Unit>(
            { it.getJSONArray("food").getJSONObject(0).remove("created_at") },
            { it.getJSONArray("food").getJSONObject(0).put("created_at", "вчера") },
            { it.remove("streak_event") },
            { it.getJSONArray("streak_event").getJSONObject(0).put("kind", "OTHER") },
            { it.getJSONArray("streak_event").getJSONObject(0).put("day", "2026-02-31") },
            { it.getJSONArray("streak_event").getJSONObject(0).put("at", "x") },
        )
        on(at(d(8)), "keep") { store ->
            log(d(8), name = "keep")
            val before = store.export().toString()
            for (change in broken) {
                val damaged = JSONObject(good.toString()).also(change)
                assertThrows(RuntimeException::class.java) { store.readBackup(damaged.toString().reader()) }
                assertEquals(before, store.export().toString())
            }
        }
    }

    private fun export(name: String) = on(at(d(9)), name) { it.export() }

    private fun FoodStore.export() = JSONObject(StringWriter().also(::exportDiary).toString())

    private fun android.database.sqlite.SQLiteDatabase.schema(table: String) =
        rawQuery("PRAGMA table_info($table)", null).use { rows ->
            buildList { while (rows.moveToNext()) add((0 until rows.columnCount).map(rows::getString)) }
        }
}

/** Копия без времени создания записей и без событий огонька, как до появления огонька. */
internal fun JSONObject.withoutStreak(): JSONObject {
    remove("streak_event")
    val food = getJSONArray("food")
    for (i in 0 until food.length()) food.getJSONObject(i).remove("created_at")
    return withoutPortions()
}

/** Копия формата 22. */
internal fun JSONObject.asFormat22(): JSONObject = JSONObject(toString()).put("format", "calorietraining/22").withoutStreak()

/** Возвращает базу к виду до огонька, чтобы проверять переход с прошлых версий. */
internal fun android.database.sqlite.SQLiteDatabase.dropStreakSchema() {
    execSQL("ALTER TABLE food DROP COLUMN created_at")
    execSQL("DROP TABLE streak_event")
    dropPortionSchema()
}
