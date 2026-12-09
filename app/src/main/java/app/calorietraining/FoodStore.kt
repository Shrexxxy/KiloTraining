package app.calorietraining

import android.content.ContentValues
import android.database.Cursor
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

private val decimalInput = Regex("""[0-9]+(?:[.,][0-9]+)?""")

internal fun String.amount(): BigDecimal? =
    trim().takeIf(decimalInput::matches)?.replace(',', '.')?.toBigDecimalOrNull()

internal fun BigDecimal.roundedNutrition(scale: Int): String =
    setScale(scale, RoundingMode.HALF_UP).display()

fun BigDecimal.display(): String = stripTrailingZeros().toPlainString().replace('.', ',')

/** Число для табло веса: всегда одна цифра после запятой. */
internal fun BigDecimal.scaleDisplay(): String = setScale(1, RoundingMode.HALF_UP).toPlainString().replace('.', ',')

internal fun foodSuggestionKey(name: String, weighted: Boolean) = name.trim().lowercase() to weighted

enum class Meal(val label: String) {
    BREAKFAST("Завтрак"), LUNCH("Обед"), DINNER("Ужин"), SNACK("Перекус"), UNSPECIFIED("Без категории")
}

/** Необязательные дневные цели по макронутриентам в граммах. */
data class MacroGoals(val protein: Int? = null, val fat: Int? = null, val carbs: Int? = null)

data class Macros(val protein: String = "", val fat: String = "", val carbs: String = "") {
    val valid get() = listOf(protein, fat, carbs).all { it.isBlank() || it.amount() != null }

    fun forPortion(factor: BigDecimal?): Macros {
        fun scale(value: String) = factor?.let { value.amount()?.multiply(it) }
            ?.setScale(2, RoundingMode.HALF_UP)?.display().orEmpty()
        return Macros(scale(protein), scale(fat), scale(carbs))
    }

    fun label(): String = labelParts().joinToString(" · ")

    internal fun labelParts(showGrams: Boolean = true): List<String> {
        fun grams(value: String) = when {
            value.isBlank() -> "—"
            showGrams -> "$value г"
            else -> value
        }
        return listOf("Б ${grams(protein)}", "Ж ${grams(fat)}", "У ${grams(carbs)}")
    }
}

fun List<FoodEntry>.dailyMacros(): Macros {
    val portions = map { it.edit().portionMacros }
    fun total(field: (Macros) -> String): String {
        if (portions.isEmpty()) return ""
        var sum = BigDecimal.ZERO
        for (portion in portions) sum += field(portion).amount() ?: BigDecimal.ZERO
        return sum.display()
    }
    return Macros(total(Macros::protein), total(Macros::fat), total(Macros::carbs))
}

data class FoodDraft(
    val id: Long? = null,
    val name: String = "",
    val weighted: Boolean = false,
    val energy: String = "",
    val grams: String = "",
    val barcode: String? = null,
    val meal: Meal = Meal.UNSPECIFIED,
    val mealTime: String = "",
    val macros: Macros = Macros(),
    val brand: String = "",
    val origin: ProductOrigin? = null,
    val fromRecipe: Boolean = false,
    val venueName: String = "",
    val photoPath: String? = null,
    val photoHash: String? = null,
    /** Порции продукта; при сохранении записи недостающие попадают в его карточку. */
    val portions: List<PortionUnit> = emptyList(),
    /** Подпись выбранной порции; null, если вес введён в граммах. */
    val portionLabel: String? = null,
    val portionQty: String = ""
) {
    val portionMacros get() = macros.forPortion(if (weighted) grams.amount()?.movePointLeft(2) else BigDecimal.ONE)
    val calories: BigDecimal?
        get() {
            if (!validMealTime(mealTime)) return null
            val (kcal, weight) = portionInput() as? PortionInput.Valid ?: return null
            val portion = weight?.let { (it * kcal).movePointLeft(2) } ?: kcal
            return portion.setScale(2, RoundingMode.HALF_UP)
        }

    internal fun portionHint(): String? = (portionInput() as? PortionInput.Invalid)?.hint

    private fun portionInput(): PortionInput {
        if (portionUnit != null && portionQuantity == null) return PortionInput.Invalid("Введите количество порций")
        val weight = if (weighted) {
            grams.amount()?.takeIf { it.signum() > 0 } ?: return PortionInput.Invalid("Введите вес порции")
        } else null
        val kcal = energy.amount() ?: return PortionInput.Invalid("Укажите калорийность на 100 г")
        if (!macros.valid) return PortionInput.Invalid("Проверьте белки, жиры и углеводы")
        if (name.isBlank()) return PortionInput.Invalid("Введите название")
        return PortionInput.Valid(kcal, weight)
    }

    private sealed interface PortionInput {
        data class Valid(val kcal: BigDecimal, val weight: BigDecimal?) : PortionInput
        data class Invalid(val hint: String) : PortionInput
    }
}

data class FoodEntry(
    val id: Long,
    val name: String,
    val energy: String,
    val grams: String,
    val calories: BigDecimal,
    val meal: Meal = Meal.UNSPECIFIED,
    val mealTime: String = "",
    val macros: Macros = Macros(),
    val venueName: String = "",
    val photoPath: String? = null,
    val photoHash: String? = null,
    val portionLabel: String? = null,
    val portionQty: String? = null
) {
    fun edit() = FoodDraft(id, name, grams.isNotEmpty(), energy, grams, meal = meal, mealTime = mealTime,
        macros = macros, venueName = venueName, photoPath = photoPath, photoHash = photoHash,
        portionLabel = portionLabel, portionQty = portionQty?.amount()?.display().orEmpty())
}

/** Дневные цели по калориям и макронутриентам. */
data class DailyGoals(val kcal: Int? = null, val macros: MacroGoals = MacroGoals())

private fun SQLiteDatabase.hasTable(name: String): Boolean =
    rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", arrayOf(name)).use { it.moveToFirst() }

internal fun SQLiteDatabase.importLegacyGoals(kcal: Int, protein: Int, fat: Int, carbs: Int, today: LocalDate) {
    if (kcal == 0 && protein == 0 && fat == 0 && carbs == 0) return
    val firstDay = if (hasTable("food")) rawQuery("SELECT MIN(day) FROM food", null).use {
        it.moveToFirst()
        it.getString(0)
    } else null
    execSQL("INSERT INTO goal(start_day,kcal,protein,fat,carbs) VALUES(?,?,?,?,?)",
        arrayOf<Any>(firstDay ?: today.toString(), kcal, protein, fat, carbs))
}

class FoodStore(internal val context: Context, databaseName: String = "food.db",
    internal val clock: java.time.Clock = java.time.Clock.systemDefaultZone(),
) : SQLiteOpenHelper(context, databaseName, null, 27) {
    internal val unusedPhotos = mutableSetOf<String>()
    private fun createLegacyCalorieTable(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE daily_goal (id INTEGER PRIMARY KEY CHECK(id=1), kcal INTEGER NOT NULL CHECK(kcal>0))")
    }

    private fun createLegacyMacroTable(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE macro_goal (
            id INTEGER PRIMARY KEY CHECK(id=1),
            protein INTEGER NOT NULL DEFAULT 0 CHECK(protein>=0),
            fat INTEGER NOT NULL DEFAULT 0 CHECK(fat>=0),
            carbs INTEGER NOT NULL DEFAULT 0 CHECK(carbs>=0)
        )""")
    }

    private fun createGoalTable(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE goal (
            start_day TEXT PRIMARY KEY,
            kcal INTEGER NOT NULL DEFAULT 0 CHECK(kcal>=0),
            protein INTEGER NOT NULL DEFAULT 0 CHECK(protein>=0),
            fat INTEGER NOT NULL DEFAULT 0 CHECK(fat>=0),
            carbs INTEGER NOT NULL DEFAULT 0 CHECK(carbs>=0)
        )""")
    }

    /** Возвращает цели, действовавшие в выбранный день. */
    fun goalsFor(day: LocalDate): DailyGoals = readableDatabase.rawQuery(
        "SELECT kcal,protein,fat,carbs,carbs_zero FROM goal WHERE start_day <= ? ORDER BY start_day DESC LIMIT 1",
        arrayOf(day.toString())
    ).use { row ->
        if (row.moveToFirst()) row.readGoals() else DailyGoals()
    }

    private fun Cursor.readGoals(): DailyGoals {
        fun value(index: Int) = getInt(index).takeIf { it > 0 }
        return DailyGoals(value(0), MacroGoals(value(1), value(2), if (getInt(4) == 1) 0 else value(3)))
    }

    internal fun goalsBetween(from: LocalDate, through: LocalDate): Map<LocalDate, DailyGoals> =
        readableDatabase.rawQuery(
            """SELECT kcal,protein,fat,carbs,carbs_zero,start_day FROM goal
                WHERE start_day BETWEEN COALESCE((SELECT MAX(start_day) FROM goal WHERE start_day<=?), ?) AND ?
                ORDER BY start_day""",
            arrayOf(from.toString(), from.toString(), through.toString()),
        ).use { rows ->
            var next = rows.moveToFirst()
            var effective = DailyGoals()
            buildMap {
                var day = from
                while (day <= through) {
                    val date = day.toString()
                    while (next && rows.getString(5) <= date) {
                        effective = rows.readGoals()
                        next = rows.moveToNext()
                    }
                    put(day, effective)
                    day = day.plusDays(1)
                }
            }
        }

    /** Устанавливает цели с указанного дня. Пустая запись завершает действие предыдущих целей. */
    fun setGoals(from: LocalDate, goals: DailyGoals) {
        val (protein, fat, carbs) = goals.macros
        require(listOfNotNull(goals.kcal, protein, fat).all { it > 0 } && (carbs == null || carbs >= 0))
        writableDatabase.execSQL("INSERT OR REPLACE INTO goal(start_day,kcal,protein,fat,carbs,carbs_zero) VALUES(?,?,?,?,?,?)",
            arrayOf<Any>(from.toString(), goals.kcal ?: 0, protein ?: 0, fat ?: 0, carbs ?: 0, if (carbs == 0) 1 else 0))
    }

    private fun migrateGoals(db: SQLiteDatabase) {
        createGoalTable(db)
        val kcal = if (db.hasTable("daily_goal")) db.rawQuery("SELECT kcal FROM daily_goal WHERE id=1", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        } else 0
        db.rawQuery("SELECT protein,fat,carbs FROM macro_goal WHERE id=1", null).use {
            if (it.moveToFirst()) db.importLegacyGoals(kcal, it.getInt(0), it.getInt(1), it.getInt(2), LocalDate.now(clock))
            else db.importLegacyGoals(kcal, 0, 0, 0, LocalDate.now(clock))
        }
        db.execSQL("DROP TABLE IF EXISTS daily_goal")
        db.execSQL("DROP TABLE macro_goal")
    }

    private fun SQLiteDatabase.createExerciseMuscles() {
        execSQL("""CREATE TABLE exercise_muscle (
            exercise_key TEXT NOT NULL,
            muscle TEXT NOT NULL,
            is_primary INTEGER NOT NULL CHECK(is_primary IN (0,1)),
            PRIMARY KEY(exercise_key, muscle)
        )""")
    }

    /** Заменяет прежние «плечи» тремя дельтами с той же ролью; запись остаётся в одной транзакции обновления. */
    private fun SQLiteDatabase.splitShoulders() {
        execSQL("""INSERT OR IGNORE INTO exercise_muscle(exercise_key, muscle, is_primary)
            SELECT e.exercise_key, d.muscle, e.is_primary FROM exercise_muscle e
            CROSS JOIN (SELECT 'FrontDelts' AS muscle UNION ALL SELECT 'SideDelts' UNION ALL SELECT 'RearDelts') d
            WHERE e.muscle = 'Shoulders'""")
        execSQL("DELETE FROM exercise_muscle WHERE muscle = 'Shoulders'")
    }

    /** Возвращает выбранные мышцы своих упражнений по нормализованным названиям. */
    internal fun customMuscles(): Map<String, ExerciseTechnique> = readableDatabase.rawQuery(
        "SELECT exercise_key, muscle, is_primary FROM exercise_muscle ORDER BY exercise_key, muscle", null,
    ).use { rows ->
        val byExercise = mutableMapOf<String, MutableMap<Muscle, Boolean>>()
        while (rows.moveToNext()) {
            val key = rows.getString(0)
            if (photoForExercise(key) != null) continue
            byExercise.getOrPut(key) { mutableMapOf() }[Muscle.valueOf(rows.getString(1))] = rows.getInt(2) == 1
        }
        byExercise.mapValues { (_, roles) ->
            ExerciseTechnique(
                primary = Muscle.entries.filter { roles[it] == true },
                secondary = Muscle.entries.filter { roles[it] == false },
                steps = emptyList(),
            )
        }
    }

    /** Заменяет выбор мышц для своего упражнения. Пустой выбор удаляет запись. */
    internal fun saveCustomMuscles(name: String, primary: List<Muscle>, secondary: List<Muscle>) {
        val key = name.searchKey()
        if (key.isEmpty() || photoForExercise(key) != null) return
        val roles = secondary.associateWith { 0 } + primary.associateWith { 1 }
        val db = writableDatabase
        db.atomic {
            db.delete("exercise_muscle", "exercise_key=?", arrayOf(key))
            roles.forEach { (muscle, isPrimary) ->
                db.execSQL("INSERT INTO exercise_muscle(exercise_key, muscle, is_primary) VALUES(?,?,?)",
                    arrayOf<Any>(key, muscle.name, isPrimary))
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE food (
            id INTEGER PRIMARY KEY, day TEXT NOT NULL, name TEXT NOT NULL,
            energy TEXT NOT NULL, grams TEXT NOT NULL, calories TEXT NOT NULL, meal TEXT NOT NULL DEFAULT 'UNSPECIFIED', meal_time TEXT NOT NULL DEFAULT ''
        )""")
        db.execSQL("CREATE INDEX food_day ON food(day)")
        createJournalTables(db)
        createGoalTable(db)
        createMeasurements(db)
        addMacroColumns(db)
        createTemplateTables(db)
        createRecipeTables(db)
        addDuration(db)
        createMyProductsOnOpen(db)
        addWorkoutTimes(db)
        createUserProfileAndZeroCarbs(db)
        db.createVenues()
        db.createExerciseMuscles()
        db.addPhotoHashes()
        db.createExerciseFavorites()
        createRecipeDraftTable(db)
        db.createFoodFavorites()
        db.addWeightGoalColumns()
        db.addFoodStreak()
        db.createProductPortions()
        db.addFoodPortions()
    }

    private fun createUserProfileAndZeroCarbs(db: SQLiteDatabase) {
        db.createUserProfile()
        // В существующих целях 0 обозначает отсутствие цели по этому макронутриенту.
        db.execSQL("ALTER TABLE goal ADD COLUMN carbs_zero INTEGER NOT NULL DEFAULT 0 CHECK(carbs_zero IN (0,1))")
    }

    private fun createMyProductsOnOpen(db: SQLiteDatabase) {
        db.createMyProducts()
        db.transferLegacyProducts("product")
    }

    private fun addDuration(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE workout ADD COLUMN minutes INTEGER NOT NULL DEFAULT 0 CHECK(minutes BETWEEN 0 AND 1440)")
    }

    private fun addMacroColumns(db: SQLiteDatabase) {
        for (table in listOf("food", "product")) for (field in listOf("protein", "fat", "carbs")) {
            db.execSQL("ALTER TABLE $table ADD COLUMN $field TEXT NOT NULL DEFAULT ''")
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 7) {
            db.execSQL("ALTER TABLE food ADD COLUMN meal_time TEXT NOT NULL DEFAULT ''")
            createMeasurements(db)
        }
        if (oldVersion < 2) createJournalTables(db)
        if (oldVersion < 3) createLegacyCalorieTable(db)
        if (oldVersion in 2..3) db.execSQL("ALTER TABLE workout ADD COLUMN title TEXT NOT NULL DEFAULT ''")
        if (oldVersion < 5) db.execSQL("ALTER TABLE food ADD COLUMN meal TEXT NOT NULL DEFAULT 'UNSPECIFIED'")
        if (oldVersion in 2..5) db.execSQL("ALTER TABLE lifting ADD COLUMN planned INTEGER NOT NULL DEFAULT 0")
        if (oldVersion < 8) addMacroColumns(db)
        if (oldVersion < 9) createTemplateTables(db)
        if (oldVersion < 10) createRecipeTables(db)
        if (oldVersion < 11) addDuration(db)
        if (oldVersion < 12) createLegacyMacroTable(db)
        if (oldVersion < 13) migrateGoals(db)
        if (oldVersion < 14) createMyProductsOnOpen(db)
        if (oldVersion == 14) db.execSQL("ALTER TABLE my_product ADD COLUMN pending_sync INTEGER NOT NULL DEFAULT 1")
        if (oldVersion < 16) addWorkoutTimes(db)
        if (oldVersion < 17) createUserProfileAndZeroCarbs(db)
        if (oldVersion < 18) db.createVenues()
        if (oldVersion < 19) db.createExerciseMuscles()
        if (oldVersion < 20) db.addPhotoHashes()
        if (oldVersion < 21) db.splitShoulders()
        if (oldVersion < 22) db.createExerciseFavorites()
        if (oldVersion < 23) createRecipeDraftTable(db)
        if (oldVersion < 24) db.createFoodFavorites()
        if (oldVersion < 25) db.addWeightGoalColumns()
        if (oldVersion < 26) db.addFoodStreak()
        if (oldVersion < 27) {
            db.createProductPortions()
            db.addFoodPortions()
        }
    }

    private val foodProjection = """SELECT f.id,f.name,energy,grams,calories,meal,meal_time,protein,fat,carbs,
        v.name,photo_path,photo_hash,f.day,f.portion_label,f.portion_qty FROM food f LEFT JOIN venue v ON f.venue_id=v.id"""

    fun entries(day: LocalDate): List<FoodEntry> = readableDatabase.rawQuery(
        "$foodProjection WHERE f.day=? ORDER BY f.id", arrayOf(day.toString())
    ).use { rows ->
        buildList { while (rows.moveToNext()) add(rows.readFoodEntry()) }
    }

    internal fun entriesBetween(from: LocalDate, through: LocalDate): Map<LocalDate, List<FoodEntry>> =
        readableDatabase.rawQuery(
            "$foodProjection WHERE f.day BETWEEN ? AND ? ORDER BY f.day,f.id",
            arrayOf(from.toString(), through.toString()),
        ).use { rows ->
            val days = linkedMapOf<LocalDate, MutableList<FoodEntry>>()
            while (rows.moveToNext()) {
                days.getOrPut(LocalDate.parse(rows.getString(13))) { mutableListOf() }.add(rows.readFoodEntry())
            }
            days
        }

    private fun Cursor.readFoodEntry() = FoodEntry(getLong(0), getString(1), getString(2), getString(3),
        getString(4).toBigDecimal(), Meal.valueOf(getString(5)), getString(6),
        Macros(getString(7), getString(8), getString(9)), getString(10).orEmpty(), getString(11), getString(12),
        getString(14), getString(15))

    private val selectSuggestion = """
        SELECT f.name, energy, grams, protein, fat, carbs, v.name, photo_path, photo_hash, f.portion_label, f.portion_qty
        FROM food f LEFT JOIN venue v ON f.venue_id = v.id
    """.trimIndent()

    // Вес повтора переносится только вместе с порцией: количество порций без граммов бессмысленно.
    private fun Cursor.suggestion() = FoodDraft(name = getString(0),
        weighted = getString(2).isNotEmpty(), energy = getString(1), grams = if (getString(9) != null) getString(2) else "",
        macros = Macros(getString(3), getString(4), getString(5)), venueName = getString(6).orEmpty(),
        photoPath = getString(7), photoHash = getString(8), portionLabel = getString(9),
        portionQty = getString(10)?.amount()?.display().orEmpty())

    fun foodSuggestions(day: LocalDate? = null, limit: Int = Int.MAX_VALUE): List<FoodDraft> = readableDatabase.rawQuery(
        "$selectSuggestion ${if (day == null) "" else "WHERE day <= ?"} ORDER BY day DESC, f.id DESC",
        day?.let { arrayOf(it.toString()) }
    ).use { rows ->
        val seen = mutableSetOf<Pair<String, Boolean>>()
        buildList {
            while (size < limit && rows.moveToNext()) {
                val food = rows.suggestion()
                if (seen.add(foodSuggestionKey(food.name, food.weighted))) add(food)
            }
        }
    }

    fun frequentFoods(day: LocalDate, limit: Int = 5): List<FoodDraft> = readableDatabase.rawQuery(
        "$selectSuggestion WHERE day BETWEEN ? AND ? ORDER BY day DESC, f.id DESC",
        arrayOf(day.minusDays(59).toString(), day.toString())
    ).use { rows ->
        val foods = linkedMapOf<Pair<String, Boolean>, MutableList<FoodDraft>>()
        while (rows.moveToNext()) {
            val food = rows.suggestion()
            foods.getOrPut(foodSuggestionKey(food.name, food.weighted)) { mutableListOf() }.add(food)
        }
        foods.values.filter { it.size > 1 }.sortedByDescending { it.size }.take(limit).map { it.first() }
    }

    fun save(day: LocalDate, draft: FoodDraft) {
        val values = ContentValues().apply {
            put("protein", draft.macros.protein.trim())
            put("fat", draft.macros.fat.trim())
            put("carbs", draft.macros.carbs.trim())
            put("day", day.toString())
            put("name", draft.name.trim())
            put("meal", draft.meal.name)
            put("meal_time", draft.mealTime)
            put("energy", draft.energy.trim())
            put("grams", if (draft.weighted) draft.grams.trim() else "")
            val unit = draft.portionUnit
            val quantity = draft.portionQuantity
            put("portion_label", if (unit != null && quantity != null) unit.label else null)
            put("portion_qty", if (unit != null && quantity != null) quantity.plain() else null)
            put("calories", requireNotNull(draft.calories).toPlainString())
            // Время создания ставится один раз: правка записи огонёк не зажигает.
            if (draft.id == null) put("created_at", clock.millis())
        }
        val db = writableDatabase
        db.atomic {
            val oldPhoto = draft.id?.let { id ->
                db.rawQuery("SELECT photo_path, photo_hash FROM food WHERE id = ? AND day = ?", arrayOf(id.toString(), day.toString()))
                    .use { rows ->
                        if (!rows.moveToFirst()) return@atomic
                        rows.getString(0) to rows.getString(1)
                    }
            }
            values.put("venue_id", db.findOrCreateVenue(draft.venueName, clock.millis()))
            val path = draft.photoPath ?: oldPhoto?.first.takeIf {
                draft.photoHash != null && draft.photoHash == oldPhoto?.second
            }
            values.put("photo_path", path)
            values.put("photo_hash", context.photoHash(path) ?: when {
                oldPhoto != null && oldPhoto.first == path -> oldPhoto.second
                draft.id == null -> draft.photoHash?.takeIf(::validPhotoHash)
                else -> null
            })
            val saved = if (draft.id == null) {
                db.insertOrThrow("food", null, values)
                markCountedToday(db, day)
                true
            } else db.update("food", values, "id = ? AND day = ?", arrayOf(draft.id.toString(), day.toString())) > 0
            if (saved) oldPhoto?.first?.takeIf { it != path }?.let(unusedPhotos::add)
            if (saved && !draft.fromRecipe) {
                val origin = draft.origin
                val source = if (origin != null && draft.name == origin.name &&
                    draft.energy == origin.energy && draft.macros == origin.macros &&
                    draft.brand == origin.brand && draft.barcode == origin.barcode && draft.weighted == origin.weighted) origin.source else "manual"
                val cardId = db.upsertCard(MyProduct(name = draft.name, brand = draft.brand, barcode = draft.barcode,
                    weighted = draft.weighted, energy = draft.energy, macros = draft.macros, source = source))
                if (draft.weighted) db.mergePortions(cardId, draft.portions)
            }
        }
        cleanUnusedPhotos()
    }

    /** Записывает все позиции приёма одной транзакцией: при сбое не остаётся ни одной. */
    fun saveAll(day: LocalDate, drafts: List<FoodDraft>) {
        writableDatabase.atomic { drafts.forEach { save(day, it) } }
    }

    /** Запись за сегодняшний день, сделанная сегодня, зажигает огонёк. */
    private fun markCountedToday(db: SQLiteDatabase, day: LocalDate) {
        if (day == LocalDate.now(clock)) db.markStreakDay(day, clock.millis())
    }

    fun copyMeal(source: LocalDate, destination: LocalDate, meal: Meal) {
        val db = writableDatabase
        db.atomic {
            db.execSQL(
                """INSERT INTO food(day, name, energy, grams, calories, meal, protein, fat, carbs, venue_id, photo_path, photo_hash, created_at,
                       portion_label, portion_qty)
                   SELECT ?, name, energy, grams, calories, meal, protein, fat, carbs, venue_id, photo_path, photo_hash, ?,
                       portion_label, portion_qty FROM food
                   WHERE day = ? AND meal = ? ORDER BY id""",
                arrayOf(destination.toString(), clock.millis(), source.toString(), meal.name)
            )
            if (db.rawQuery("SELECT changes()", null).use { it.moveToFirst() && it.getInt(0) > 0 }) {
                markCountedToday(db, destination)
            }
        }
    }

    fun delete(day: LocalDate, id: Long) {
        val db = writableDatabase
        db.atomic {
            db.entryPhoto(day, id)?.let(unusedPhotos::add)
            db.delete("food", "id = ? AND day = ?", arrayOf(id.toString(), day.toString()))
        }
        cleanUnusedPhotos()
    }
}
