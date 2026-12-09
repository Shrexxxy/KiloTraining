package app.calorietraining

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import java.io.Reader
import java.io.Writer
import java.time.LocalDate
import java.time.LocalDateTime

private val weightGoalFields = listOf("target_weight", "last_weight_goal_adjustment_day")
private val portionFields = listOf("portion_label", "portion_qty")

private val tables = linkedMapOf(
    "recipe" to listOf("id","name","cooked"),
    "ingredient" to listOf("id","recipe_id","name","grams","energy","protein","fat","carbs"),
    "venue" to listOf("id", "name", "created_at", "logo_hash"),
    "food" to listOf("id", "day", "name", "energy", "grams", "calories", "meal", "meal_time", "protein", "fat", "carbs", "venue_id", "photo_hash", "created_at") + portionFields,
    "my_product" to listOf("id", "name", "brand", "barcode", "weighted", "energy", "protein", "fat", "carbs", "source", "search_key", "updated_at"),
    "product_portion" to listOf("id", "product_id", "name", "grams", "common_key"),
    "workout" to listOf("id", "day", "title", "minutes", "started_at", "finished_at", "live"),
    "lifting" to listOf("id", "session", "exercise_group", "exercise", "weight", "reps", "planned", "warmup", "done_at"),
    "workout_template" to listOf("id", "title"),
    "template_set" to listOf("id", "template", "exercise_group", "exercise", "weight", "reps", "warmup"),
    "goal" to listOf("start_day", "kcal", "protein", "fat", "carbs", "carbs_zero"),
    "measurement" to listOf("day", "weight", "fat"),
    "user_profile" to (listOf("id", "sex", "birth_year", "height_cm", "activity", "goal_kind", "updated_at") + weightGoalFields),
    "exercise_muscle" to listOf("exercise_key", "muscle", "is_primary"),
    "exercise_favorite" to listOf("name"),
    "food_favorite" to favoriteFoodColumns,
    "streak_event" to listOf("id", "kind", "day", "source", "at"),
)

private val legacyProductColumns = listOf("code", "name", "energy", "protein", "fat", "carbs")

private val legacyGoalTables = mapOf(
    "macro_goal" to listOf("id", "protein", "fat", "carbs"),
    "daily_goal" to listOf("id", "kcal"),
)

private val workoutTimeFields = mapOf(
    "workout" to listOf("started_at", "finished_at", "live"),
    "lifting" to listOf("done_at"),
)
private val nullableTimeFields = setOf("started_at", "finished_at", "done_at")

private const val FORMAT_VERSION = 24
private val photoHashFields = mapOf("food" to "photo_hash", "venue" to "logo_hash", "food_favorite" to "photo_hash")
private const val FORMAT = "calorietraining/$FORMAT_VERSION"

internal inline fun SQLiteDatabase.atomic(block: () -> Unit) {
    beginTransaction()
    try {
        block()
        setTransactionSuccessful()
    } finally { endTransaction() }
}

private fun SQLiteDatabase.eachRow(table: String, columns: List<String>, consume: (List<String?>) -> Unit) {
    query(table, columns.toTypedArray(), null, null, null, null, null).use { cursor ->
        while (cursor.moveToNext()) consume(columns.indices.map { cursor.getString(it) })
    }
}

fun FoodStore.exportDiary(output: Writer) {
    val db = readableDatabase
    JsonWriter(output).use { json ->
        db.atomic {
            refreshPhotoHashes()
            json.beginObject().name("format").value(FORMAT)
            tables.forEach { (table, columns) ->
                json.name(table).beginArray()
                db.eachRow(table, columns) { values ->
                    json.beginObject()
                    columns.zip(values).forEach { (column, value) -> json.name(column).value(value) }
                    json.endObject()
                }
                json.endArray()
            }
            json.endObject()
        }
    }
}

private fun validateRow(table: String, row: ContentValues) {
    fun field(name: String) = row.getAsString(name)
    fun validNutrition() = listOf("energy", "protein", "fat", "carbs").all {
        field(it).isEmpty() || field(it).amount() != null
    }
    if ("id" in row.keySet()) require(field("id").toLong() > 0)
    if (table == "food" || table == "workout") LocalDate.parse(field("day"))
    if (table == "template_set" || table == "lifting") require(field("warmup") in setOf("0", "1"))
    when (table) {
        "product_portion" -> {
            require(field("product_id").toLong() > 0 && field("name").isNotBlank())
            require(field("grams").amount()?.signum() == 1)
            field("common_key")?.let { key -> require(commonPortions.any { it.key == key }) }
        }
        "food_favorite" -> {
            val weighted = field("weighted")
            require(weighted in setOf("0", "1") && field("repeat_entry") in setOf("0", "1"))
            require(field("name").isNotBlank() && validNutrition())
            field("barcode")?.let { require(validBarcode(it)) }
            require(field("favorite_key") == FoodDraft(name = field("name"), barcode = field("barcode"),
                weighted = weighted == "1").favoriteKey())
            require(field("grams").isEmpty() || field("grams").amount() != null)
            require(field("source") in setOf("", "manual", "openfoodfacts"))
        }
        "exercise_favorite" -> require(field("name").isNotBlank())
        "exercise_muscle" -> {
            require(field("exercise_key").isNotBlank())
            Muscle.valueOf(field("muscle"))
            require(field("is_primary") in setOf("0", "1"))
        }
        "venue" -> require(field("name").isNotBlank() && field("created_at").toLongOrNull() != null)
        "recipe" -> require(field("name").isNotBlank() && field("cooked").amount()?.signum() == 1)
        "ingredient" -> require(field("recipe_id").toLong() > 0 && FoodDraft(name=field("name"), weighted=true,
            grams=field("grams"), energy=field("energy"), macros=Macros(field("protein"),field("fat"),field("carbs"))).calories != null)
        "workout" -> {
            require(field("minutes") == "0" || field("minutes").toIntOrNull() in workoutMinutesRange)
            require(field("live") in setOf("0", "1"))
            val start = field("started_at")?.let(LocalDateTime::parse)
            require(start == null || start.toLocalDate().toString() == field("day"))
            require(field("live") == "0" || start != null)
            field("finished_at")?.let(LocalDateTime::parse)
        }
        "workout_template" -> require(field("title").isNotBlank())
        "template_set" -> require(field("template").toLong() > 0 && field("exercise_group").isNotBlank() &&
            SetDraft(exercise = field("exercise"), weight = field("weight"), reps = field("reps")).valid)
        "measurement" -> require(Measurement(LocalDate.parse(field("day")), field("weight"), field("fat")).valid)
        "goal" -> {
            require(LocalDate.parse(field("start_day")).toString() == field("start_day"))
            require(listOf("kcal", "protein", "fat", "carbs").all { field(it).toInt() >= 0 })
            require(field("carbs_zero") == "0" || (field("carbs_zero") == "1" && field("carbs") == "0"))
        }
        "user_profile" -> {
            require(field("id") == "1" && field("height_cm").toInt() in 120..230)
            require(field("birth_year").toInt() >= 1)
            Sex.valueOf(field("sex"))
            ActivityLevel.valueOf(field("activity"))
            GoalKind.valueOf(field("goal_kind"))
            field("target_weight")?.let { require(it.targetWeightAmount() != null) }
            field("last_weight_goal_adjustment_day")?.let { require(LocalDate.parse(it).toString() == it) }
            java.time.Instant.parse(field("updated_at"))
        }
        "macro_goal" -> require(field("id") == "1" &&
            listOf("protein", "fat", "carbs").all { field(it).toInt() >= 0 })
        "daily_goal" -> require(field("id") == "1" && field("kcal").toInt() > 0)
        "streak_event" -> {
            require(LocalDate.parse(field("day")).toString() == field("day"))
            require(field("at").toLongOrNull() != null)
            require(if (field("kind") == "RESTORE") field("source") in setOf("BASE", "BONUS")
                else field("kind") in setOf("BONUS", "DAY") && field("source").isEmpty())
        }
        "food" -> {
            field("created_at")?.let { require(it.toLongOrNull() != null) }
            Meal.valueOf(field("meal"))
            require(validMealTime(field("meal_time")))
            val grams = field("grams")
            val kcal = FoodDraft(name = field("name"), weighted = grams.isNotEmpty(),
                energy = field("energy"), grams = grams).calories
            require(kcal != null && field("calories").amount()?.compareTo(kcal) == 0)
            val label = field("portion_label")
            val quantity = field("portion_qty")
            require((label == null) == (quantity == null))
            if (label != null) require(label.isNotBlank() && grams.isNotEmpty() && quantity?.amount()?.signum() == 1)
        }
        "product" -> require(validBarcode(field("code")) && field("energy").amount() != null)
        "my_product" -> {
            require(field("barcode")?.let(::validBarcode) != false)
            require(field("weighted") in listOf("0", "1"))
            require(field("source") in listOf("manual", "openfoodfacts"))
            require(field("search_key") == field("name").searchableName())
            require(validNutrition())
            java.time.Instant.parse(field("updated_at"))
        }
        "lifting" -> {
            require(field("planned") in setOf("0", "1") && field("session").toLong() > 0 && field("exercise_group").isNotBlank() &&
                SetDraft(exercise = field("exercise"), weight = field("weight"), reps = field("reps")).valid)
            field("done_at")?.let {
                require(field("planned") == "0")
                LocalDateTime.parse(it)
            }
        }
    }
}

// До подтверждения данные записываются только в пустую временную базу.
fun FoodStore.readBackup(input: Reader): String {
    val db = writableDatabase
    val seen = mutableSetOf<String>()
    val counts = mutableMapOf<String, Int>()
    val legacyGoals = ContentValues()
    var version = 0
    var missingDuration = false
    var missingWorkoutTitle = false
    var missingMeal = false
    var missingPlan = false
    var missingTime = false
    var missingWarmup = false
    var missingMacros = false
    var missingWorkoutTimes = false
    var hasWorkoutTimes = false
    var hasPhotoHash = false
    var hasVenueLink = false
    var missingVenueLink = false
    var hasWeightGoalFields = false
    var missingWeightGoalFields = false
    var hasCreatedAt = false
    var missingCreatedAt = false
    var hasPortionFields = false
    var missingPortionFields = false
    JsonReader(input).use { json ->
        db.atomic {
            clearRecipeDraft()
            json.beginObject()
            while (json.hasNext()) {
                val key = json.nextName()
                require(seen.add(key))
                if (key == "format") {
                    val format = json.nextString()
                    version = format.substringAfterLast('/').toInt()
                    require(version in 1..FORMAT_VERSION && format == "calorietraining/$version")
                    continue
                }
                val columns = requireNotNull(if (key == "product") legacyProductColumns else tables[key] ?: legacyGoalTables[key])
                if (key == "product") db.execSQL("""CREATE TEMP TABLE legacy_product (
                    code TEXT PRIMARY KEY, name TEXT NOT NULL, energy TEXT NOT NULL,
                    protein TEXT NOT NULL, fat TEXT NOT NULL, carbs TEXT NOT NULL)""")
                json.beginArray()
                var count = 0
                while (json.hasNext()) {
                    val row = ContentValues()
                    json.beginObject()
                    while (json.hasNext()) {
                        val field = json.nextName()
                        require(field in columns && !row.containsKey(field))
                        if ((key in setOf("my_product", "food_favorite") && field == "barcode" || key == "food" && (field == "venue_id" || field == "created_at") || field in nullableTimeFields || key == "food" && field in portionFields || key == "product_portion" && field == "common_key" || field == photoHashFields[key] || field in weightGoalFields) &&
                            json.peek() == JsonToken.NULL) {
                            json.nextNull()
                            row.putNull(field)
                        } else {
                            require(json.peek() == JsonToken.STRING)
                            row.put(field, json.nextString())
                        }
                    }
                    json.endObject()
                    photoHashFields[key]?.let { field ->
                        if (row.containsKey(field)) hasPhotoHash = true else row.putNull(field)
                        row.getAsString(field)?.let { require(validPhotoHash(it)) }
                    }
                    workoutTimeFields[key].orEmpty().forEach { field ->
                        if (row.containsKey(field)) hasWorkoutTimes = true
                        else {
                            missingWorkoutTimes = true
                            if (field == "live") row.put(field, "0") else row.putNull(field)
                        }
                    }
                    if (key == "food") {
                        if (row.containsKey("venue_id")) {
                            hasVenueLink = true
                            row.getAsString("venue_id")?.let { require(it.toLong() > 0) }
                        } else {
                            missingVenueLink = true
                            row.putNull("venue_id")
                        }
                    }
                    if (key == "food") {
                        if (row.containsKey("created_at")) hasCreatedAt = true
                        else {
                            missingCreatedAt = true
                            row.putNull("created_at")
                        }
                    }
                    if (key == "food") portionFields.forEach { field ->
                        if (row.containsKey(field)) hasPortionFields = true
                        else {
                            missingPortionFields = true
                            row.putNull(field)
                        }
                    }
                    if (key == "food" && !row.containsKey("meal_time")) {
                        row.put("meal_time", "")
                        missingTime = true
                    }
                    if (key == "lifting" && !row.containsKey("warmup")) {
                        missingWarmup = true
                        row.put("warmup", "0")
                    }
                    if (key == "lifting" && !row.containsKey("planned")) {
                        missingPlan = true
                        row.put("planned", "0")
                    }
                    if (key == "workout" && !row.containsKey("minutes")) {
                        row.put("minutes", "0")
                        missingDuration = true
                    }
                    if (key == "workout" && !row.containsKey("title")) {
                        missingWorkoutTitle = true
                        row.put("title", "")
                    }
                    if (key == "food" && !row.containsKey("meal")) {
                        missingMeal = true
                        row.put("meal", Meal.UNSPECIFIED.name)
                    }
                    if (key == "food" || key == "product") {
                        for (field in listOf("protein","fat","carbs")) {
                            if (!row.containsKey(field)) {
                                row.put(field, "")
                                missingMacros = true
                            }
                            val value = row.getAsString(field)
                            require(value.isEmpty() || value.amount() != null)
                        }
                    }
                    if (key == "goal" && !row.containsKey("carbs_zero")) row.put("carbs_zero", "0")
                    if (key == "user_profile") weightGoalFields.forEach { field ->
                        if (row.containsKey(field)) hasWeightGoalFields = true
                        else {
                            missingWeightGoalFields = true
                            row.putNull(field)
                        }
                    }
                    require(row.size() == columns.size)
                    if (key == "exercise_muscle" && version in 1..18 && row.getAsString("muscle") == "Shoulders") {
                        // В копиях до 19 были «плечи»: разворачиваем в три дельты с той же ролью.
                        for (delt in listOf(Muscle.FrontDelts, Muscle.SideDelts, Muscle.RearDelts)) {
                            val part = ContentValues(row).apply { put("muscle", delt.name) }
                            validateRow(key, part)
                            db.insertOrThrow(key, null, part)
                        }
                    } else {
                        validateRow(key, row)
                        if (key in legacyGoalTables) {
                            require(count == 0)
                            legacyGoals.putAll(row)
                        } else db.insertOrThrow(if (key == "product") "legacy_product" else key, null, row)
                    }
                    count++
                }
                json.endArray()
                counts[key] = count
            }
            json.endObject()
            val expected = tables.keys.toMutableSet()
            if (version < 24) expected.remove("product_portion")
            require(if (version >= 24) !missingPortionFields else !hasPortionFields)
            if (version < 23) expected.remove("streak_event")
            require(if (version >= 23) !missingCreatedAt else !hasCreatedAt)
            if (version < 21) expected.remove("food_favorite")
            if (version < 20) expected.remove("exercise_favorite")
            require(version >= 18 || !hasPhotoHash)
            if (version < 17) expected.remove("exercise_muscle")
            if (version < 16) expected.remove("venue")
            require(if (version >= 16) !missingVenueLink else !hasVenueLink)
            if (version < 15) expected.remove("user_profile")
            require(if (version >= 22) !missingWeightGoalFields else !hasWeightGoalFields)
            if (version < 13) {
                expected.remove("my_product")
                expected.add("product")
            }
            if (version < 12) {
                expected.remove("goal")
                if (version >= 2) expected.add("daily_goal")
                if (version == 11) expected.add("macro_goal")
            }
            if (version < 9) expected.removeAll(listOf("recipe", "ingredient"))
            if (version < 8) expected.removeAll(listOf("workout_template", "template_set"))
            if (version < 6) expected.remove("measurement")
            require(version < 10 || !missingDuration)
            require(version < 8 || !missingWarmup)
            require(version < 7 || !missingMacros)
            require(version < 6 || !missingTime)
            require(version < 5 || !missingPlan)
            require(version < 4 || !missingMeal)
            require(version < 3 || !missingWorkoutTitle)
            require(if (version >= 14) !missingWorkoutTimes else !hasWorkoutTimes)
            require(json.peek() == JsonToken.END_DOCUMENT && seen == expected + "format")
            if (version < 13) {
                db.transferLegacyProducts("legacy_product")
                counts["my_product"] = db.rawQuery("SELECT COUNT(*) FROM my_product", null).use {
                    it.moveToFirst()
                    it.getInt(0)
                }
            }
            if (version < 12) {
                fun value(name: String) = legacyGoals.getAsInteger(name) ?: 0
                db.importLegacyGoals(value("kcal"), value("protein"), value("fat"), value("carbs"), LocalDate.now(clock))
            }
            db.rawQuery("""SELECT 1 FROM food f LEFT JOIN venue v ON v.id=f.venue_id
                WHERE f.venue_id IS NOT NULL AND v.id IS NULL LIMIT 1""", null).use { require(!it.moveToFirst()) }
            db.rawQuery("""SELECT 1 FROM product_portion p LEFT JOIN my_product m ON m.id=p.product_id
                WHERE m.id IS NULL LIMIT 1""", null).use { require(!it.moveToFirst()) }
            db.rawQuery("""SELECT 1 FROM ingredient i LEFT JOIN recipe r ON r.id=i.recipe_id WHERE r.id IS NULL
                UNION ALL SELECT 1 FROM recipe r WHERE NOT EXISTS (SELECT 1 FROM ingredient i WHERE i.recipe_id=r.id) LIMIT 1""",
                null).use { require(!it.moveToFirst()) }
            db.rawQuery("""SELECT 1 FROM template_set s LEFT JOIN workout_template t ON t.id=s.template
                WHERE t.id IS NULL LIMIT 1""", null).use { require(!it.moveToFirst()) }
            db.rawQuery("""SELECT 1 FROM workout_template t WHERE NOT EXISTS
                (SELECT 1 FROM template_set s WHERE s.template=t.id) LIMIT 1""", null).use { require(!it.moveToFirst()) }
            db.rawQuery("""SELECT 1 FROM lifting l LEFT JOIN workout w ON w.id=l.session
                WHERE w.id IS NULL LIMIT 1""", null).use { require(!it.moveToFirst()) }
        }
    }
    return "Записей питания: ${counts["food"]}. Продуктов: ${counts["my_product"]}. Тренировок: ${counts["workout"]}. Подходов: ${counts["lifting"]}. Замеров: ${counts["measurement"] ?: 0}. Шаблонов: ${counts["workout_template"] ?: 0}. Рецептов: ${counts["recipe"] ?: 0}."
}

fun FoodStore.replaceFrom(staged: FoodStore) {
    val db = writableDatabase
    db.atomic {
        db.rawQuery("SELECT photo_path FROM food UNION SELECT logo_path FROM venue UNION SELECT photo_path FROM food_favorite", null).use {
            while (it.moveToNext()) it.getString(0)?.let(unusedPhotos::add)
        }
        clearRecipeDraft()
        tables.keys.reversed().forEach { db.delete(it, null, null) }
        tables.forEach { (name, columns) ->
            staged.readableDatabase.eachRow(name, columns) { values ->
                val row = ContentValues()
                columns.zip(values).forEach { (column, value) -> row.put(column, value) }
                db.insertOrThrow(name, null, row)
            }
        }
        reuseLocalPhotos()
    }
    cleanUnusedPhotos()
}
