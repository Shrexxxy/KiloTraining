package app.calorietraining

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

data class WorkoutTemplate(val id: Long, val title: String, val sets: List<SetDraft> = emptyList())

internal fun createTemplateTables(db: SQLiteDatabase) {
    db.execSQL("ALTER TABLE lifting ADD COLUMN warmup INTEGER NOT NULL DEFAULT 0")
    db.execSQL("CREATE TABLE workout_template(id INTEGER PRIMARY KEY, title TEXT NOT NULL)")
    db.execSQL("""CREATE TABLE template_set(id INTEGER PRIMARY KEY, template INTEGER NOT NULL,
        exercise_group TEXT NOT NULL, exercise TEXT NOT NULL, weight TEXT NOT NULL,
        reps INTEGER NOT NULL, warmup INTEGER NOT NULL)""")
    db.execSQL("CREATE INDEX template_set_owner ON template_set(template)")
}

fun FoodStore.templates(): List<WorkoutTemplate> = readableDatabase.rawQuery(
    """SELECT t.id,t.title,s.id,s.exercise_group,s.exercise,s.weight,s.reps,s.warmup
        FROM workout_template t LEFT JOIN template_set s ON s.template=t.id
        ORDER BY t.id DESC,s.id""", null
).use { rows ->
    val titles = linkedMapOf<Long, String>()
    val sets = mutableMapOf<Long, MutableList<SetDraft>>()
    while (rows.moveToNext()) {
        val id = rows.getLong(0)
        titles.putIfAbsent(id, rows.getString(1))
        if (!rows.isNull(2)) {
            sets.getOrPut(id) { mutableListOf() }.add(SetDraft(
                group = rows.getString(3), exercise = rows.getString(4), weight = rows.getString(5),
                reps = rows.getInt(6).toString(), warmup = rows.getInt(7) != 0,
            ))
        }
    }
    titles.map { (id, title) -> WorkoutTemplate(id, title, sets[id].orEmpty()) }
}

fun FoodStore.deleteTemplate(id: Long) {
    val db = writableDatabase
    db.atomic {
        val args = arrayOf(id.toString())
        db.delete("template_set", "template=?", args)
        db.delete("workout_template", "id=?", args)
    }
}

fun FoodStore.saveTemplate(session: Long, title: String) {
    require(title.isNotBlank())
    val db = writableDatabase
    db.atomic {
        val id = db.insertOrThrow("workout_template", null, ContentValues().apply { put("title", title.trim()) })
        db.copyTemplateSets(id, session)
    }
}

private fun SQLiteDatabase.copyTemplateSets(id: Long, session: Long) {
    execSQL("""INSERT INTO template_set(template,exercise_group,exercise,weight,reps,warmup)
        SELECT ?,exercise_group,exercise,weight,reps,warmup FROM lifting WHERE session=? ORDER BY id""",
        arrayOf(id, session))
    rawQuery("SELECT 1 FROM template_set WHERE template=? LIMIT 1", arrayOf(id.toString())).use {
        if (!it.moveToFirst()) throw android.database.SQLException("Тренировка пуста")
    }
}

fun FoodStore.renameTemplate(id: Long, title: String) {
    require(title.isNotBlank())
    val values = ContentValues().apply { put("title", title.trim()) }
    if (writableDatabase.update("workout_template", values, "id=?", arrayOf(id.toString())) != 1) {
        throw android.database.SQLException("Шаблон не найден")
    }
}

fun FoodStore.replaceTemplate(id: Long, session: Long) {
    val db = writableDatabase
    db.atomic {
        val args = arrayOf(id.toString())
        if (db.delete("template_set", "template=?", args) == 0) {
            throw android.database.SQLException("Шаблон не найден")
        }
        db.copyTemplateSets(id, session)
    }
}

fun FoodStore.startTemplate(template: Long, date: LocalDate) {
    startTemplate(template) { newWorkout(date) }
}

internal fun FoodStore.startTemplate(template: Long, start: LocalDateTime): Long =
    startTemplate(template, live = true) { newWorkout(start, live = true) }

private fun FoodStore.startTemplate(template: Long, live: Boolean = false, create: () -> Long): Long {
    val db = writableDatabase
    var session = 0L
    db.atomic {
        if (live) {
            finishInactiveWorkouts()
            db.rawQuery("SELECT id FROM workout WHERE live=1 AND finished_at IS NULL LIMIT 1", null).use {
                if (it.moveToFirst()) session = it.getLong(0)
            }
            if (session != 0L) return@atomic
        }
        val title = db.rawQuery("SELECT title FROM workout_template WHERE id=?", arrayOf(template.toString())).use {
            if (!it.moveToFirst()) throw android.database.SQLException("Шаблон не найден")
            it.getString(0)
        }
        session = create()
        db.execSQL("UPDATE workout SET title=? WHERE id=?", arrayOf<Any>(title, session))
        db.execSQL("""INSERT INTO lifting(session,exercise_group,exercise,weight,reps,warmup,planned)
            SELECT ?,? || exercise_group,exercise,weight,reps,warmup,1
            FROM template_set WHERE template=? ORDER BY id""", arrayOf(session, UUID.randomUUID().toString(), template))
    }
    return session
}
