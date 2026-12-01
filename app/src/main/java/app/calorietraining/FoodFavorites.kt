package app.calorietraining

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase

data class FavoriteFood(val food: FoodDraft, val repeat: Boolean)

private fun FoodDraft.favoriteBarcode() = barcode?.takeIf(::validBarcode)

internal fun FoodDraft.favoriteKey(): String {
    val (name, weighted) = foodSuggestionKey(name, weighted)
    return favoriteBarcode()?.let { "barcode:$it" } ?: "name:$weighted:$name"
}

internal val favoriteFoodColumns = listOf("id", "favorite_key", "name", "brand", "barcode", "weighted",
    "energy", "protein", "fat", "carbs", "grams", "repeat_entry", "source", "photo_hash")

internal fun SQLiteDatabase.createFoodFavorites() {
    execSQL("""CREATE TABLE food_favorite (
        id INTEGER PRIMARY KEY, favorite_key TEXT NOT NULL UNIQUE,
        name TEXT NOT NULL, brand TEXT NOT NULL, barcode TEXT, weighted INTEGER NOT NULL,
        energy TEXT NOT NULL, protein TEXT NOT NULL, fat TEXT NOT NULL, carbs TEXT NOT NULL,
        grams TEXT NOT NULL, repeat_entry INTEGER NOT NULL, source TEXT NOT NULL, photo_path TEXT, photo_hash TEXT
    )""")
}

internal fun FoodStore.favoriteFoods(): List<FavoriteFood> = readableDatabase.rawQuery(
    """SELECT name, brand, barcode, weighted, energy, protein, fat, carbs, grams, repeat_entry, source,
        photo_path, photo_hash FROM food_favorite ORDER BY id""", null
).use { rows ->
    buildList {
        while (rows.moveToNext()) {
            val food = FoodDraft(name = rows.getString(0), brand = rows.getString(1), barcode = rows.getString(2),
                weighted = rows.getInt(3) != 0, energy = rows.getString(4),
                macros = Macros(rows.getString(5), rows.getString(6), rows.getString(7)), grams = rows.getString(8),
                photoPath = rows.getString(11), photoHash = rows.getString(12))
            val origin = rows.getString(10).takeIf(String::isNotEmpty)?.let {
                ProductOrigin(it, food.name, food.energy, food.macros, food.brand, food.barcode, food.weighted)
            }
            add(FavoriteFood(food.copy(origin = origin), rows.getInt(9) != 0))
        }
    }
}

internal fun FoodStore.toggleFavorite(favorite: FavoriteFood) {
    val db = writableDatabase
    val food = favorite.food
    val key = food.favoriteKey()
    db.atomic {
        val existing = db.query("food_favorite", arrayOf("photo_path"), "favorite_key = ?", arrayOf(key),
            null, null, null).use { rows -> if (rows.moveToFirst()) true to rows.getString(0) else false to null }
        if (existing.first) {
            db.delete("food_favorite", "favorite_key = ?", arrayOf(key))
            existing.second?.let(unusedPhotos::add)
        } else {
            db.insertOrThrow("food_favorite", null, ContentValues().apply {
                put("favorite_key", key)
                put("name", food.name)
                put("brand", food.brand)
                put("barcode", food.favoriteBarcode())
                put("weighted", if (food.weighted) 1 else 0)
                put("energy", food.energy)
                put("protein", food.macros.protein)
                put("fat", food.macros.fat)
                put("carbs", food.macros.carbs)
                put("grams", food.grams)
                put("repeat_entry", if (favorite.repeat) 1 else 0)
                put("source", food.origin?.source.orEmpty())
                put("photo_path", food.photoPath)
                put("photo_hash", context.photoHash(food.photoPath) ?: food.photoHash?.takeIf(::validPhotoHash))
            })
        }
    }
    cleanUnusedPhotos()
}
