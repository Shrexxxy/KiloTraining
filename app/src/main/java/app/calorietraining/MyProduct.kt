package app.calorietraining

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.time.Instant
import java.time.format.DateTimeFormatterBuilder

private val cardTimestamp = DateTimeFormatterBuilder().appendInstant(9).toFormatter()
private val spaces = Regex("""[\s\p{Z}]+""")
internal fun String.searchableName() = trim().lowercase().replace('ё', 'е').replace(spaces, " ")

data class MyProduct(
    val id: Long? = null,
    val name: String = "",
    val brand: String = "",
    val barcode: String? = null,
    val weighted: Boolean = true,
    val energy: String = "",
    val macros: Macros = Macros(),
    val source: String = "manual",
    val updatedAt: String = "",
    /** Свои порции продукта: «Кружка 400 г»; порция с названием общей меняет её вес у этого продукта. */
    val portions: List<PortionUnit> = emptyList()
) {
    internal fun matches(query: String): Boolean {
        val text = "$name $brand".searchableName()
        return query.searchableName().split(' ').all(text::contains)
    }

    /** Карточку можно сохранить: есть название, калорийность и допустимые БЖУ. */
    internal fun fillsCard() = name.isNotBlank() && energy.amount() != null && macros.valid

    internal fun toDraft() = FoodDraft(name = name, weighted = weighted, energy = energy,
        barcode = barcode, macros = macros, brand = brand,
        origin = ProductOrigin(source, name, energy, macros, brand, barcode, weighted), portions = portions)
}

data class ProductOrigin(val source: String, val name: String, val energy: String, val macros: Macros,
    val brand: String = "", val barcode: String? = null, val weighted: Boolean = true)

internal fun SQLiteDatabase.createMyProducts() {
    execSQL("""CREATE TABLE my_product (
        id INTEGER PRIMARY KEY, name TEXT NOT NULL, brand TEXT NOT NULL DEFAULT '',
        barcode TEXT UNIQUE, weighted INTEGER NOT NULL CHECK(weighted IN (0,1)),
        energy TEXT NOT NULL, protein TEXT NOT NULL, fat TEXT NOT NULL, carbs TEXT NOT NULL,
        source TEXT NOT NULL CHECK(source IN ('manual','openfoodfacts')),
        search_key TEXT NOT NULL, updated_at TEXT NOT NULL, pending_sync INTEGER NOT NULL DEFAULT 1
    )""")
    execSQL("CREATE UNIQUE INDEX my_product_name ON my_product(search_key,weighted) WHERE barcode IS NULL")
}

internal fun Cursor.card() = MyProduct(getLong(0), getString(1), getString(2), getString(3),
    getInt(4) == 1, getString(5), Macros(getString(6), getString(7), getString(8)), getString(9), getString(10))

internal const val selectCard = "SELECT id,name,brand,barcode,weighted,energy,protein,fat,carbs,source,updated_at FROM my_product"

fun FoodStore.myProducts(query: String = ""): List<MyProduct> {
    val portions = readableDatabase.portionsByProduct()
    return readableDatabase.rawQuery("$selectCard ORDER BY updated_at DESC,id DESC", null).use { rows ->
        buildList {
            while (rows.moveToNext()) {
                val card = rows.card().let { it.copy(portions = portions[it.id].orEmpty()) }
                if (card.matches(query)) add(card)
            }
        }
    }
}

fun FoodStore.myProductByBarcode(code: String): MyProduct? =
    readableDatabase.rawQuery("$selectCard WHERE barcode=?", arrayOf(code)).use {
        if (it.moveToFirst()) it.card().let { card -> card.copy(portions = readableDatabase.portionsByProduct()[card.id].orEmpty()) } else null
    }

/** Сохраняет карточку; набор порций заменяется, а при [keepPortions] только дополняется: ничего не стирается. */
fun FoodStore.saveMyProduct(product: MyProduct, keepPortions: Boolean = false) {
    val db = writableDatabase
    db.atomic {
        val id = db.upsertCard(product.copy(updatedAt = ""))
        if (keepPortions) db.mergePortions(id, product.portions) else db.replacePortions(id, product.portions)
    }
}

fun FoodStore.deleteMyProduct(id: Long) {
    val db = writableDatabase
    db.atomic {
        db.delete("product_portion", "product_id=?", arrayOf(id.toString()))
        db.delete("my_product", "id=?", arrayOf(id.toString()))
    }
}

/** Порции карточки, которой соответствует продукт: по штрихкоду, иначе по названию. */
fun FoodStore.portionsFor(food: FoodDraft): List<PortionUnit> {
    if (!food.weighted || food.name.isBlank()) return emptyList()
    val barcode = food.barcode?.takeIf(String::isNotBlank)
    val id = readableDatabase.rawQuery(
        "SELECT id FROM my_product WHERE (barcode=? OR (search_key=? AND weighted=1)) ORDER BY (barcode=?) DESC, updated_at DESC LIMIT 1",
        arrayOf(barcode.orEmpty(), food.name.searchableName(), barcode.orEmpty()),
    ).use { if (it.moveToFirst()) it.getLong(0) else null } ?: return emptyList()
    return readableDatabase.portionsByProduct()[id].orEmpty()
}

/** Подпись порции, которой продукт записывали в последний раз; null, если в граммах или не записывали. */
internal fun FoodStore.lastPortionLabel(food: FoodDraft): String? =
    readableDatabase.rawQuery(
        "SELECT portion_label FROM food WHERE name=? AND grams<>'' ORDER BY day DESC, id DESC LIMIT 1",
        arrayOf(food.name.trim()),
    ).use { if (it.moveToFirst()) it.getString(0) else null }

internal fun SQLiteDatabase.upsertCard(card: MyProduct): Long {
    val name = card.name.trim()
    val key = name.searchableName()
    val barcode = card.barcode?.takeIf(String::isNotBlank)
    val weighted = if (card.weighted) 1 else 0
    val (where, args) = if (barcode != null) "barcode=?" to arrayOf(barcode)
        else "barcode IS NULL AND search_key=? AND weighted=?" to arrayOf(key, weighted.toString())
    val duplicate = rawQuery("SELECT id FROM my_product WHERE $where", args).use {
        if (it.moveToFirst()) it.getLong(0) else null
    }
    val values = ContentValues().apply {
        put("name", name)
        put("brand", card.brand.trim())
        put("barcode", barcode)
        put("weighted", weighted)
        put("energy", card.energy.trim())
        put("protein", card.macros.protein.trim())
        put("fat", card.macros.fat.trim())
        put("carbs", card.macros.carbs.trim())
        put("source", card.source)
        put("search_key", key)
        put("pending_sync", 1)
        put("updated_at", card.updatedAt.ifEmpty { cardTimestamp.format(Instant.now()) })
    }
    val id = duplicate ?: card.id
    if (duplicate != null && card.id != null && duplicate != card.id) {
        delete("product_portion", "product_id=?", arrayOf(card.id.toString()))
        delete("my_product", "id=?", arrayOf(card.id.toString()))
    }
    return if (id == null || update("my_product", values, "id=?", arrayOf(id.toString())) == 0) {
        insertOrThrow("my_product", null, values)
    } else id
}

internal fun SQLiteDatabase.transferLegacyProducts(table: String) {
    val cachedNames = mutableSetOf<String>()
    if (hasProductColumns(table, "code", "name", "energy", "protein", "fat", "carbs")) {
        rawQuery("SELECT code,name,energy,protein,fat,carbs FROM $table ORDER BY code", null).use { rows ->
            while (rows.moveToNext()) {
                val name = rows.getString(1)
                cachedNames.add(name.searchableName())
                upsertCard(MyProduct(name = name, barcode = rows.getString(0), energy = rows.getString(2),
                    macros = Macros(rows.getString(3), rows.getString(4), rows.getString(5)), source = "openfoodfacts"))
            }
        }
    }
    execSQL("DROP TABLE IF EXISTS $table")
    if (!hasProductColumns("food", "id", "day", "name", "grams", "energy", "protein", "fat", "carbs")) return
    val seen = mutableSetOf<Pair<String, Boolean>>()
    rawQuery("SELECT name,grams,energy,protein,fat,carbs,day FROM food ORDER BY day DESC,id DESC", null).use { rows ->
        while (rows.moveToNext()) {
            val name = rows.getString(0)
            val key = name.searchableName()
            val weighted = rows.getString(1).isNotEmpty()
            if (key in cachedNames || !seen.add(key to weighted)) continue
            upsertCard(MyProduct(name = name, weighted = weighted, energy = rows.getString(2),
                macros = Macros(rows.getString(3), rows.getString(4), rows.getString(5)),
                updatedAt = rows.getString(6) + "T00:00:00.000000000Z"))
        }
    }
}

private fun SQLiteDatabase.hasProductColumns(table: String, vararg required: String): Boolean =
    rawQuery("PRAGMA table_info($table)", null).use { rows ->
        val name = rows.getColumnIndexOrThrow("name")
        val columns = buildSet { while (rows.moveToNext()) add(rows.getString(name)) }
        required.all(columns::contains)
    }
