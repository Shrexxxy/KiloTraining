package app.calorietraining

import android.database.sqlite.SQLiteDatabase
import java.io.StringWriter
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WeightGoalStorageTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val day = LocalDate.of(2026, 12, 2)
    private val profile = UserProfile(Sex.MALE, 1996, 180, ActivityLevel.MODERATE, GoalKind.LOSE)
    private val goals = DailyGoals(2500, MacroGoals(139, 66, 250))
    private val target = "78.5"
    private val adjusted = day.minusDays(5).toString()

    @Test fun upgradeFrom24PreservesProfileMeasurementsAndGoalsAndMatchesFreshSchema() {
        FoodStore(app, "v24").use { store ->
            store.saveMeasurement(Measurement(day.minusDays(31), "85"))
            store.saveMeasurement(Measurement(day, "82", "18"))
            store.setGoals(day, goals)
            store.writableDatabase.apply {
                execSQL("DROP TABLE user_profile")
                execSQL("""CREATE TABLE user_profile (
                    id INTEGER PRIMARY KEY CHECK(id=1),
                    sex TEXT NOT NULL, birth_year INTEGER NOT NULL, height_cm INTEGER NOT NULL,
                    activity TEXT NOT NULL, goal_kind TEXT NOT NULL, updated_at TEXT NOT NULL
                )""")
                execSQL("""INSERT INTO user_profile VALUES
                    (1,'MALE',1996,180,'MODERATE','LOSE','2026-11-23T10:15:00Z')""")
                dropStreakSchema()
                version = 24
            }
        }
        FoodStore(app, "v24").use { store ->
            assertEquals(26, store.readableDatabase.version)
            assertEquals(profile, store.onboardingData(day).profile)
            assertEquals(listOf(null, null), store.goalColumns())
            assertEquals(Measurement(day.minusDays(31), "85"), store.measurementOn(day.minusDays(31)))
            assertEquals(Measurement(day, "82", "18"), store.measurementOn(day))
            assertEquals(goals, store.goalsFor(day))
            FoodStore(app, "fresh25").use { fresh ->
                assertEquals(fresh.readableDatabase.profileSchema(), store.readableDatabase.profileSchema())
            }
        }
    }

    @Test fun restores21And22IncludingExplicitNull() {        val empty = backup("empty")
        assertEquals("calorietraining/23", empty.getString("format"))
        val row = empty.profileRow()
        for (key in listOf("target_weight", "last_weight_goal_adjustment_day")) {
            assertTrue(row.has(key))
            assertTrue(row.isNull(key))
        }
        checkRestore("nulls", empty, listOf(null, null))

        val filled = backup("filled", target, adjusted)
        assertEquals(target, filled.profileRow().getString("target_weight"))
        assertEquals(adjusted, filled.profileRow().getString("last_weight_goal_adjustment_day"))
        checkRestore("filled", filled, listOf(target, adjusted))
        checkRestore("cleared", backup("cleared", null, adjusted), listOf(null, adjusted))

        val legacy = JSONObject(filled.toString()).put("format", "calorietraining/21").withoutStreak()
        legacy.profileRow().remove("target_weight")
        legacy.profileRow().remove("last_weight_goal_adjustment_day")
        checkRestore("legacy21", legacy, listOf(null, null))
    }

    @Test fun rejectsBadOrMissing22FieldsAndKeepsDestinationIntact() {
        val source = backup("invalid", target, adjusted)
        val invalid = listOf<(JSONObject) -> Unit>(
            { it.profileRow().remove("target_weight") },
            { it.profileRow().remove("last_weight_goal_adjustment_day") },
            { it.profileRow().put("target_weight", "301") },
            { it.profileRow().put("target_weight", "") },
            { it.profileRow().put("target_weight", 78.5) },
            { it.profileRow().put("last_weight_goal_adjustment_day", "2026-02-31") },
            { it.profileRow().put("last_weight_goal_adjustment_day", "") },
            { it.put("format", "calorietraining/21") },
        )
        FoodStore(app, "unchanged").use { store ->
            val previous = day.minusDays(60)
            store.saveMeasurement(Measurement(previous, "90"))
            store.setGoals(previous, DailyGoals(2100))
            val before = store.export().toString()
            for (change in invalid) {
                val damaged = JSONObject(source.toString()).also(change)
                assertThrows(RuntimeException::class.java) { store.readBackup(damaged.toString().reader()) }
                assertEquals(before, store.export().toString())
            }
        }
    }

    private fun backup(name: String, weight: String? = null, lastDay: String? = null) =
        FoodStore(app, "source-$name").use { store ->
            store.saveOnboarding(profile, Measurement(day, "82"), goals)
            store.save(day, FoodDraft(name = "Обед", energy = "2300"))
            if (weight != null || lastDay != null) {
                store.writableDatabase.execSQL("UPDATE user_profile SET target_weight=?, last_weight_goal_adjustment_day=?",
                    arrayOf(weight, lastDay))
            }
            store.export()
        }

    private fun checkRestore(name: String, backup: JSONObject, expected: List<String?>) {
        FoodStore(app, "stage-$name").use { staged ->
            staged.readBackup(backup.toString().reader())
            FoodStore(app, "destination-$name").use { store ->
                store.replaceFrom(staged)
                assertEquals(expected, store.goalColumns())
                assertEquals(goals, store.goalsFor(day))
                assertEquals("82", store.measurementOn(day)?.weight)
                assertEquals("Обед", store.entries(day).single().name)
            }
        }
    }

    private fun SQLiteDatabase.profileSchema() = rawQuery("PRAGMA table_info(user_profile)", null).use { rows ->
        buildList { while (rows.moveToNext()) add((0 until rows.columnCount).map(rows::getString)) }
    }

    private fun FoodStore.goalColumns() =
        readableDatabase.rawQuery("SELECT target_weight,last_weight_goal_adjustment_day FROM user_profile", null).use {
            assertTrue(it.moveToFirst())
            listOf(it.getString(0), it.getString(1))
        }

    private fun FoodStore.export() = JSONObject(StringWriter().also(::exportDiary).toString())
    private fun JSONObject.profileRow() = getJSONArray("user_profile").getJSONObject(0)
}

internal fun SQLiteDatabase.dropWeightGoalColumns() {
    execSQL("ALTER TABLE user_profile DROP COLUMN target_weight")
    execSQL("ALTER TABLE user_profile DROP COLUMN last_weight_goal_adjustment_day")
}
