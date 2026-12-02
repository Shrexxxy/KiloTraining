package app.calorietraining

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import java.math.BigDecimal
import java.math.RoundingMode
import org.json.JSONArray
import org.json.JSONObject

data class Recipe(val id: Long? = null, val name: String = "", val cooked: String = "",
    val ingredients: List<FoodDraft> = emptyList()) {
    fun food(): FoodDraft? {
        val yield = cooked.amount()?.takeIf { it.signum() > 0 } ?: return null
        if (name.isBlank() || ingredients.isEmpty() || ingredients.any { !it.weighted || it.calories == null }) return null
        fun perHundred(value: (FoodDraft) -> String, blankIsZero: Boolean = false): String {
            if (blankIsZero && ingredients.all { value(it).isBlank() }) return ""
            var sum = BigDecimal.ZERO
            for (item in ingredients) {
                val nutrient = value(item).amount()
                    ?: if (blankIsZero && value(item).isBlank()) BigDecimal.ZERO else return ""
                sum += nutrient * requireNotNull(item.grams.amount())
            }
            return sum.divide(yield, 10, RoundingMode.HALF_UP).display()
        }
        return FoodDraft(name = name.trim(), weighted = true, energy = perHundred({ it.energy }), fromRecipe = true,
            macros = Macros(perHundred({ it.macros.protein }, true), perHundred({ it.macros.fat }, true),
                perHundred({ it.macros.carbs }, true)))
    }
}

internal fun createRecipeTables(db: SQLiteDatabase) {
    db.execSQL("CREATE TABLE recipe(id INTEGER PRIMARY KEY, name TEXT NOT NULL, cooked TEXT NOT NULL)")
    db.execSQL("""CREATE TABLE ingredient(id INTEGER PRIMARY KEY, recipe_id INTEGER NOT NULL,
        name TEXT NOT NULL, grams TEXT NOT NULL, energy TEXT NOT NULL,
        protein TEXT NOT NULL, fat TEXT NOT NULL, carbs TEXT NOT NULL)""")
    db.execSQL("CREATE INDEX ingredient_owner ON ingredient(recipe_id)")
}

fun FoodStore.recipes(): List<Recipe> {
    val items = mutableMapOf<Long, MutableList<FoodDraft>>()
    readableDatabase.rawQuery("SELECT recipe_id,name,grams,energy,protein,fat,carbs FROM ingredient ORDER BY id", null).use { rows ->
        while (rows.moveToNext()) {
            items.getOrPut(rows.getLong(0)) { mutableListOf() }.add(FoodDraft(name = rows.getString(1),
                weighted = true, grams = rows.getString(2), energy = rows.getString(3),
                macros = Macros(rows.getString(4), rows.getString(5), rows.getString(6))))
        }
    }
    return readableDatabase.rawQuery("SELECT id,name,cooked FROM recipe ORDER BY id DESC", null).use { rows ->
        buildList { while (rows.moveToNext()) add(Recipe(rows.getLong(0), rows.getString(1), rows.getString(2),
            items[rows.getLong(0)].orEmpty())) }
    }
}

fun FoodStore.saveRecipe(recipe: Recipe) {
    requireNotNull(recipe.food())
    val db = writableDatabase
    db.atomic {
        val header = ContentValues().apply { put("name", recipe.name.trim()); put("cooked", recipe.cooked.trim()) }
        val id = recipe.id ?: db.insertOrThrow("recipe", null, header)
        if (recipe.id != null) {
            val args = arrayOf(id.toString())
            if (db.update("recipe", header, "id=?", args) != 1) throw android.database.SQLException("Рецепт отсутствует")
            db.delete("ingredient", "recipe_id=?", args)
        }
        for (food in recipe.ingredients) {
            db.insertOrThrow("ingredient", null, ContentValues().apply {
                put("recipe_id", id)
                put("name", food.name.trim())
                put("grams", food.grams.trim())
                put("energy", food.energy.trim())
                put("protein", food.macros.protein.trim())
                put("fat", food.macros.fat.trim())
                put("carbs", food.macros.carbs.trim())
            })
        }
    }
}


internal fun createRecipeDraftTable(db: SQLiteDatabase) {
    db.execSQL("""CREATE TABLE recipe_draft(id INTEGER PRIMARY KEY CHECK(id=1),
        recipe_id INTEGER, name TEXT NOT NULL, cooked TEXT NOT NULL, ingredients TEXT NOT NULL)""")
}

internal fun FoodStore.recipeDraft(): Recipe? =
    readableDatabase.rawQuery("SELECT recipe_id,name,cooked,ingredients FROM recipe_draft", null).use { row ->
        if (!row.moveToFirst()) return@use null
        val ingredients = JSONArray(row.getString(3))
        Recipe(if (row.isNull(0)) null else row.getLong(0), row.getString(1), row.getString(2),
            List(ingredients.length()) { index ->
                val item = ingredients.getJSONObject(index)
                FoodDraft(name = item.getString("name"), grams = item.getString("grams"),
                    energy = item.getString("energy"), weighted = item.getBoolean("weighted"),
                    macros = Macros(item.getString("protein"), item.getString("fat"), item.getString("carbs")),
                    barcode = item.optString("barcode").ifEmpty { null }, brand = item.optString("brand"))
            })
    }

internal fun FoodStore.writeRecipeDraft(recipe: Recipe) {
    val ingredients = JSONArray()
    recipe.ingredients.forEach { food ->
        ingredients.put(JSONObject().put("name", food.name).put("grams", food.grams)
            .put("energy", food.energy).put("weighted", food.weighted)
            .put("protein", food.macros.protein).put("fat", food.macros.fat).put("carbs", food.macros.carbs)
            .put("barcode", food.barcode).put("brand", food.brand))
    }
    writableDatabase.insertWithOnConflict("recipe_draft", null, ContentValues().apply {
        put("id", 1)
        put("recipe_id", recipe.id)
        put("name", recipe.name)
        put("cooked", recipe.cooked)
        put("ingredients", ingredients.toString())
    }, SQLiteDatabase.CONFLICT_REPLACE).let {
        if (it < 0) throw android.database.SQLException("Не удалось сохранить черновик")
    }
}

internal fun FoodStore.clearRecipeDraft() {
    writableDatabase.delete("recipe_draft", null, null)
}

internal fun FoodStore.saveIngredientProduct(food: FoodDraft): Boolean {
    if (food.id != null || food.fromRecipe || food.name.isBlank() ||
        listOf(food.energy, food.macros.protein, food.macros.fat, food.macros.carbs).any { it.amount() == null }) return false
    val barcode = food.barcode?.takeIf(String::isNotBlank)
    val exists = if (barcode != null) myProductByBarcode(barcode) != null else
        myProducts(food.name).any {
            it.barcode == null && it.name.searchableName() == food.name.searchableName() && it.weighted == food.weighted
        }
    if (exists) return false
    writableDatabase.upsertCard(MyProduct(name = food.name, brand = food.brand, barcode = barcode,
        weighted = food.weighted, energy = food.energy, macros = food.macros, source = food.origin?.source ?: "manual"))
    return true
}
