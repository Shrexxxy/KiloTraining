package app.calorietraining

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.StringWriter
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WorkoutListTest {
    private val app = RuntimeEnvironment.getApplication()

    @Test fun database14MigratesWithoutInventingTimestamps() {
        app.openOrCreateDatabase("workout-v14", 0, null).use { db ->
            db.execSQL("CREATE TABLE workout(id INTEGER PRIMARY KEY, day TEXT, title TEXT, minutes INTEGER)")
            db.execSQL("CREATE TABLE lifting(id INTEGER PRIMARY KEY, session INTEGER, exercise_group TEXT, exercise TEXT, weight TEXT, reps INTEGER, planned INTEGER, warmup INTEGER)")
            db.execSQL("INSERT INTO workout VALUES(7,'2026-11-20','Старая',30)")
            db.execSQL("INSERT INTO lifting VALUES(8,7,'bench','Жим','40',10,0,0)")
            db.execSQL("""CREATE TABLE my_product (
                id INTEGER PRIMARY KEY, name TEXT NOT NULL, brand TEXT NOT NULL, barcode TEXT,
                weighted INTEGER NOT NULL, energy TEXT NOT NULL, protein TEXT NOT NULL, fat TEXT NOT NULL,
                carbs TEXT NOT NULL, source TEXT NOT NULL, search_key TEXT NOT NULL, updated_at TEXT NOT NULL)""")
            db.execSQL("CREATE TABLE goal(start_day TEXT PRIMARY KEY, kcal INTEGER, protein INTEGER, fat INTEGER, carbs INTEGER)")
            db.createLegacyFoodTable()
            db.execSQL("DROP TABLE IF EXISTS food_favorite")
            db.version = 14
        }
        FoodStore(app, "workout-v14").use { store ->
            assertEquals(27, store.readableDatabase.version)
            assertEquals(listOf("2026-11-20", "Старая", "30", null, null, "0"),
                store.row("SELECT day,title,minutes,started_at,finished_at,live FROM workout WHERE id=7"))
            assertEquals(listOf("7", "Жим", "40", "10", null),
                store.row("SELECT session,exercise,weight,reps,done_at FROM lifting WHERE id=8"))
        }
    }

    @Test fun backup15RetainsWorkoutTimestamps() {
        FoodStore(app).use { source ->
            assertEquals("calorietraining/24", JSONObject(source.backup()).getString("format"))
            val id = source.fixture("Живая", "2026-11-23T19:05", live = true)
            source.writableDatabase.execSQL("UPDATE workout SET finished_at='2026-11-23T20:01',minutes=56 WHERE id=?", arrayOf(id))
            source.fixtureSet(id, "bench", "Жим", "60", "8", "2026-11-23T19:12:30")
            FoodStore(app, "round-trip").use { restored ->
                restored.readBackup(source.backup().reader())
                assertEquals(listOf("2026-11-23T19:05", "2026-11-23T20:01", "1", "56"),
                    restored.row("SELECT started_at,finished_at,live,minutes FROM workout WHERE id=$id"))
                assertEquals(listOf("2026-11-23T19:12:30"), restored.row("SELECT done_at FROM lifting WHERE session=$id"))
            }
        }
    }

    @Test fun workoutFeedSortsMixedStartPrecisionsWithinTheSameDay() {
        FoodStore(app).use { store ->
            val last = store.fixture("Последняя", "2026-12-05T18:43")
            val first = store.fixture("Первая", "2026-12-05T18:42")
            val middle = store.fixture("Вторая", "2026-12-05T18:42:10")
            assertEquals(listOf(last, middle, first), store.workouts().map { it.id })
        }
    }

    @Test fun movingWorkoutPreservesBothStartPrecisions() {
        FoodStore(app).use { store ->
            val date = LocalDate.parse("2026-12-04")
            for (time in listOf("18:42", "18:42:31")) {
                val id = store.fixture("Силовая", "2026-12-05T$time")
                store.moveWorkout(id, date)
                assertEquals(listOf(date.toString(), "${date}T$time"),
                    store.row("SELECT day,started_at FROM workout WHERE id=$id"))
                assertEquals(LocalDateTime.parse("${date}T$time"), store.workouts(session = id).single().startedAt)
            }
        }
    }

    @Test fun repeatingWorkoutStoresClockSecondsEvenThoughItIsNotLive() {
        val clock = WorkoutTestClock().apply { set("2026-12-06T18:42:31") }
        FoodStore(app, clock = clock).use { store ->
            val source = store.fixture("Силовая", "2026-12-03T18:42")
            val date = LocalDate.parse("2026-12-04")
            val id = store.repeatWorkout(store.workouts(session = source).single(), date)
            assertEquals(listOf("2026-12-04T18:42:31", "0"),
                store.row("SELECT started_at,live FROM workout WHERE id=$id"))
        }
    }

    @Test fun backupsRoundTripBothStartPrecisionsAsStored() {
        FoodStore(app).use { source ->
            val starts = listOf("2026-12-05T18:42", "2026-12-05T18:42:31")
            val ids = starts.map { source.fixture("Силовая", it) }
            val backup = source.backup()
            val json = JSONObject(backup)
            assertEquals("calorietraining/24", json.getString("format"))
            val rows = json.getJSONArray("workout")
            assertEquals(starts, (0 until rows.length()).map { rows.getJSONObject(it).getString("started_at") })
            FoodStore(app, "mixed-precision").use { restored ->
                restored.readBackup(backup.reader())
                assertEquals(starts, ids.map {
                    restored.row("SELECT started_at FROM workout WHERE id=$it").single()
                })
                assertEquals(starts.map(LocalDateTime::parse), ids.map {
                    restored.workouts(session = it).single().startedAt
                })
            }
        }
    }

    @Test fun backup13KeepsDatesAndSets() {
        val backup = """{"format":"calorietraining/13","workout":[{"id":"7","day":"2026-11-20","title":"Старая","minutes":"30"}],
            "lifting":[{"id":"8","session":"7","exercise_group":"bench","exercise":"Жим","weight":"40","reps":"10","planned":"0","warmup":"0"}],
            "food":[],"my_product":[],"measurement":[],"goal":[],"recipe":[],"ingredient":[],"workout_template":[],"template_set":[]}"""
        FoodStore(app).use { store ->
            store.readBackup(backup.reader())
            assertEquals(listOf("2026-11-20", "30", null, null, "0"),
                store.row("SELECT day,minutes,started_at,finished_at,live FROM workout WHERE id=7"))
            assertEquals(listOf("40", "10", null), store.row("SELECT weight,reps,done_at FROM lifting WHERE id=8"))
        }
    }

    @Test fun onlyLiveWorkoutRecordsSetTimeAndRest() {
        val clock = WorkoutTestClock()
        FoodStore(app, "rest-times", clock).use { store ->
            clock.set("2026-11-23T19:05")
            val recorded = store.newWorkout(LocalDateTime.parse("2026-11-21T18:00"), live = false)
            store.saveSet(recorded, SetDraft(group = "a", exercise = "Жим", weight = "60", reps = "8"))
            clock.set("2026-11-23T19:05:07")
            store.saveSet(recorded, SetDraft(group = "a", exercise = "Жим", weight = "60", reps = "8"))
            store.saveSet(recorded, SetDraft(group = "a", exercise = "Жим", weight = "62,5", reps = "6"), planned = true)
            val planned = store.workouts(session = recorded).single().sets.single { it.planned }
            store.completeSet(recorded, requireNotNull(planned.id))
            val past = store.workouts(session = recorded).single()
            assertTrue(past.sets.all { it.doneAt == null })
            assertTrue(past.restBySet().isEmpty())

            clock.set("2026-11-23T19:10")
            val live = store.newWorkout(LocalDateTime.now(clock), live = true)
            store.saveSet(live, SetDraft(group = "b", exercise = "Жим", weight = "60", reps = "8"))
            clock.set("2026-11-23T19:12:30")
            store.saveSet(live, SetDraft(group = "b", exercise = "Жим", weight = "60", reps = "8"))
            val now = store.workouts(session = live).single()
            assertEquals(listOf("2026-11-23T19:10", "2026-11-23T19:12:30"), now.sets.map { it.doneAt.toString() })
            assertEquals(150L, now.restBySet().values.single().seconds)
        }
    }

    private fun FoodStore.backup() = StringWriter().also(this::exportDiary).toString()
}

internal class WorkoutTestClock(
    @Volatile private var instant: Instant = Instant.parse("2026-11-23T12:05:00Z"),
    private val zone: ZoneId = ZoneId.of("Asia/Krasnoyarsk"),
) : Clock() {
    override fun instant() = instant
    override fun getZone() = zone
    override fun withZone(zone: ZoneId) = WorkoutTestClock(instant, zone)

    fun set(local: String) {
        instant = LocalDateTime.parse(local).atZone(zone).toInstant()
    }
}

internal fun FoodStore.row(sql: String): List<String?> = readableDatabase.rawQuery(sql, null).use { cursor ->
    assertTrue("Запрос должен вернуть строку", cursor.moveToFirst())
    List(cursor.columnCount) { cursor.getString(it) }
}

internal fun FoodStore.fixture(title: String, time: String, live: Boolean = false): Long {
    val id = newWorkout(LocalDate.parse(time.substringBefore('T')))
    writableDatabase.execSQL("UPDATE workout SET title=? WHERE id=?", arrayOf<Any>(title, id))
    if ('T' in time) writableDatabase.execSQL(
        "UPDATE workout SET started_at=?,live=? WHERE id=?", arrayOf<Any>(time, if (live) 1 else 0, id)
    )
    return id
}

internal fun FoodStore.fixtureSet(session: Long, group: String, exercise: String, weight: String, reps: String, time: String?) {
    saveSet(session, SetDraft(group = group, exercise = exercise, weight = weight, reps = reps))
    writableDatabase.execSQL(
        "UPDATE lifting SET done_at=? WHERE id=(SELECT max(id) FROM lifting WHERE session=?)", arrayOf<Any?>(time, session)
    )
}
