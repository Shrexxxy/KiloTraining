package app.calorietraining

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import java.math.BigDecimal
import java.math.RoundingMode

/** Общая порция, доступная у любого продукта; вес приблизителен, пока у продукта не задан свой. */
internal class CommonPortion(val key: String, val name: String, val label: String, val grams: Int, val approx: Boolean = false) {
    fun matches(other: String): Boolean = other.searchableName().let { it == name.searchableName() || it == label.searchableName() }
}

internal val commonPortions = listOf(
    CommonPortion("tsp", "Чайная ложка", "ч. л.", 5),
    CommonPortion("tbsp", "Столовая ложка", "ст. л.", 15),
    CommonPortion("glass", "Стакан", "стак.", 250, approx = true),
)

private val shortNames = mapOf("штука" to "шт", "штук" to "шт", "шт" to "шт")

private const val QUANTITY_STEP = "0.5"

/**
 * Порция продукта: название и вес в граммах. Если название совпадает с общей порцией
 * («ст. л.», «Стакан»), вес продукта заменяет общий.
 */
class PortionUnit(val name: String, grams: BigDecimal, val approx: Boolean = false) {
    val grams: BigDecimal = grams.stripTrailingZeros()

    internal val common: CommonPortion? get() = commonPortions.firstOrNull { it.matches(name) }

    /** Ключ общей порции, которую эта порция перекрывает. */
    val commonKey: String? get() = common?.key

    /** Короткая подпись для дневника: «шт», «ст. л.» или название как есть. */
    val label: String get() = common?.label ?: shortNames[name.searchableName()] ?: name.trim()

    /** Подпись на кнопке выбора единицы. */
    val chip: String get() = if (common != null) label else name.trim()

    override fun equals(other: Any?) = other is PortionUnit && name == other.name &&
        grams.compareTo(other.grams) == 0 && approx == other.approx

    override fun hashCode() = 31 * name.hashCode() + grams.hashCode()

    override fun toString() = "PortionUnit($name, ${grams.toPlainString()})"
}

internal fun BigDecimal.plain(): String = stripTrailingZeros().toPlainString()

/** Единицы продукта: свои порции, затем общие; вес общей берётся из своей порции с тем же названием. */
internal fun unitsOf(portions: List<PortionUnit>): List<PortionUnit> {
    val overrides = portions.filter { it.commonKey != null }.associateBy { it.commonKey }
    val own = portions.filter { it.commonKey == null }
    return own + commonPortions.map { common ->
        overrides[common.key]?.let { PortionUnit(common.name, it.grams) } ?: PortionUnit(common.name, BigDecimal(common.grams), common.approx)
    }
}

/** Единицы, доступные при вводе: граммы идут отдельным вариантом. */
val FoodDraft.units: List<PortionUnit> get() = unitsOf(portions)

/** Выбранная порция; если она удалена у продукта, запись считается в граммах. */
val FoodDraft.portionUnit: PortionUnit?
    get() = if (weighted) portionLabel?.let { label -> units.firstOrNull { it.label == label } } else null

/** Количество порций, округлённое до двух знаков; null, если оно не больше нуля или не число. */
internal val FoodDraft.portionQuantity: BigDecimal?
    get() = portionQty.amount()?.setScale(2, RoundingMode.HALF_UP)?.takeIf { it.signum() > 0 }

/** Количество в том виде, как его показывают в поле. */
val FoodDraft.portionQtyText: String get() = portionQuantity?.display() ?: portionQty

private fun FoodDraft.recalculated(): FoodDraft {
    val unit = portionUnit ?: return this
    return copy(grams = portionQuantity?.multiply(unit.grams)?.plain().orEmpty())
}

/** Переключает единицу; null возвращает ввод в граммы, вес остаётся прежним. */
fun FoodDraft.withUnit(unit: PortionUnit?, quantity: String = "1"): FoodDraft =
    if (unit == null) copy(portionLabel = null, portionQty = "")
    else copy(portionLabel = unit.label, portionQty = quantity).recalculated()

/** Меняет количество выбранной порции и пересчитывает граммы. */
fun FoodDraft.withQuantity(text: String): FoodDraft = if (portionUnit == null) this else copy(portionQty = text).recalculated()

/** Сдвигает количество на полпорции, не опуская ниже половины. */
internal fun FoodDraft.stepQuantity(up: Boolean): FoodDraft {
    val step = BigDecimal(QUANTITY_STEP)
    val current = portionQuantity ?: BigDecimal.ONE
    val next = if (up) current + step else (current - step).max(step)
    return withQuantity(next.display())
}

/** Короткая подпись порции с таким названием, приведённая для сравнения. */
internal fun portionLabelKey(name: String): String = PortionUnit(name.trim(), BigDecimal.ONE).label.searchableName()

/** У продукта уже есть своя порция с такой же подписью («Штука» и «шт» различить нельзя). */
internal fun FoodDraft.hasPortionLabel(name: String): Boolean = portions.any { portionLabelKey(it.name) == portionLabelKey(name) }

/** Добавляет порцию к продукту и выбирает её; null, если нет названия, вес не больше нуля или такая подпись уже есть. */
fun FoodDraft.withNewPortion(name: String, grams: String): FoodDraft? {
    val weight = grams.amount()?.takeIf { it.signum() > 0 }
    if (name.isBlank() || weight == null || hasPortionLabel(name)) return null
    val unit = PortionUnit(name.trim(), weight)
    return copy(portions = portions + unit).withUnit(unit)
}

/** «2 шт (50 г)» для записи с порцией; без порции null. */
fun FoodEntry.portionText(): String? {
    val label = portionLabel ?: return null
    val quantity = portionQty?.amount() ?: return null
    val weight = grams.amount() ?: return null
    return "${quantity.display()} $label (${weight.display()} г)"
}

internal fun SQLiteDatabase.createProductPortions() {
    execSQL("""CREATE TABLE product_portion (
        id INTEGER PRIMARY KEY, product_id INTEGER NOT NULL, name TEXT NOT NULL,
        grams TEXT NOT NULL, common_key TEXT
    )""")
    execSQL("CREATE INDEX product_portion_product ON product_portion(product_id)")
}

internal fun SQLiteDatabase.addFoodPortions() {
    execSQL("ALTER TABLE food ADD COLUMN portion_label TEXT")
    execSQL("ALTER TABLE food ADD COLUMN portion_qty TEXT")
}

internal fun SQLiteDatabase.portionsByProduct(): Map<Long, List<PortionUnit>> =
    rawQuery("SELECT product_id, name, grams FROM product_portion ORDER BY id", null).use { rows ->
        val result = linkedMapOf<Long, MutableList<PortionUnit>>()
        while (rows.moveToNext()) {
            result.getOrPut(rows.getLong(0)) { mutableListOf() }.add(PortionUnit(rows.getString(1), BigDecimal(rows.getString(2))))
        }
        result
    }

/** Добавляет порции карточке; порция с тем же названием обновляется, остальные не трогаются. */
internal fun SQLiteDatabase.mergePortions(productId: Long, portions: List<PortionUnit>) {
    if (portions.isEmpty()) return
    val existing = rawQuery("SELECT id, name FROM product_portion WHERE product_id=?", arrayOf(productId.toString())).use { rows ->
        buildMap { while (rows.moveToNext()) put(rows.getString(1).searchableName(), rows.getLong(0)) }
    }
    for (portion in portions) {
        val values = ContentValues().apply {
            put("product_id", productId)
            put("name", portion.name.trim())
            put("grams", portion.grams.toPlainString())
            put("common_key", portion.commonKey)
        }
        val id = existing[portion.name.searchableName()]
        if (id == null) insertOrThrow("product_portion", null, values)
        else update("product_portion", values, "id=?", arrayOf(id.toString()))
    }
}

/** Заменяет весь набор порций карточки. */
internal fun SQLiteDatabase.replacePortions(productId: Long, portions: List<PortionUnit>) {
    delete("product_portion", "product_id=?", arrayOf(productId.toString()))
    mergePortions(productId, portions.distinctBy { it.name.searchableName() })
}
