package app.calorietraining

import android.database.sqlite.SQLiteDatabase
import java.io.StringWriter
import java.math.BigDecimal
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Порции продукта: хранение, расчёт граммов, запись в дневник, переход базы и копии. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PortionStoreTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Moscow")
    private val day = LocalDate.of(2026, 12, 9)
    private val clock = Clock.fixed(day.atTime(12, 0).atZone(zone).toInstant(), zone)

    private val cookies = FoodDraft(name = "Печенье", weighted = true, energy = "450", macros = Macros("7", "15", "70"))
    private val sugar = FoodDraft(name = "Сахар", weighted = true, energy = "400", macros = Macros("0", "0", "100"))

    private fun <T> on(name: String = "portions", block: (FoodStore) -> T): T = FoodStore(app, name, clock).use(block)

    private fun FoodDraft.unit(label: String) = units.single { it.label == label }

    private fun FoodStore.rows(sql: String): List<List<String?>> = readableDatabase.rawQuery(sql, null).use { rows ->
        buildList { while (rows.moveToNext()) add((0 until rows.columnCount).map(rows::getString)) }
    }

    private fun SQLiteDatabase.schema(table: String) =
        rawQuery("PRAGMA table_info($table)", null).use { rows ->
            buildList { while (rows.moveToNext()) add((0 until rows.columnCount).map(rows::getString)) }
        }

    private fun FoodStore.export() = JSONObject(StringWriter().also(::exportDiary).toString())

    private fun FoodStore.card(name: String) = myProducts().single { it.name == name }

    private fun portion(name: String, grams: Int) = PortionUnit(name, BigDecimal(grams))

    @Test fun p1PortionsOfTheCardAreSavedAndOfferedInThePortion() = on { store ->
        store.saveMyProduct(MyProduct(name = "Кофе с молоком", energy = "50",
            portions = listOf(portion("Кружка", 400))))
        val card = store.card("Кофе с молоком")
        assertEquals(listOf(portion("Кружка", 400)), card.portions)
        val units = card.toDraft().units
        assertTrue("Кружка" in units.map { it.name })
        assertEquals(BigDecimal(400).compareTo(units.single { it.name == "Кружка" }.grams), 0)
    }

    @Test fun commonPortionsAreOfferedForEveryProduct() = on { _ ->
        val units = sugar.units
        assertEquals(listOf("ч. л.", "ст. л.", "стак."), units.map { it.label })
        assertEquals(listOf(5, 15, 250), units.map { it.grams.toInt() })
        assertEquals(listOf(false, false, true), units.map { it.approx })
    }

    @Test fun p2NewPortionAtEntryTimeIsSavedWithTheProductAndShownInTheDiary() = on { store ->
        val draft = requireNotNull(cookies.withNewPortion("Штука", "25")).withQuantity("2")
        assertEquals("50", draft.grams)
        assertEquals(0, BigDecimal("225").compareTo(draft.calories))
        store.save(day, draft)
        val entry = store.entries(day).single()
        assertEquals("50", entry.grams)
        assertEquals(0, BigDecimal("225").compareTo(entry.calories))
        assertEquals("2 шт (50 г)", entry.portionText())
        assertEquals(listOf(portion("Штука", 25)), store.card("Печенье").portions)
    }

    @Test fun p3FractionalQuantityOfCommonPortion() = on { store ->
        val tablespoon = sugar.unit("ст. л.")
        val draft = sugar.withUnit(tablespoon).withQuantity("1,5")
        assertEquals("22.5", draft.grams)
        assertEquals(0, BigDecimal("90").compareTo(draft.calories))
        store.save(day, draft)
        val entry = store.entries(day).single()
        assertEquals("1,5 ст. л. (22,5 г)", entry.portionText())
        assertEquals(0, BigDecimal("90").compareTo(entry.calories))
    }

    @Test fun p4OwnWeightOfCommonPortionWinsOnlyForThatProduct() = on { store ->
        store.saveMyProduct(MyProduct(name = "Мёд", energy = "330", portions = listOf(portion("ст. л.", 21))))
        val honey = store.card("Мёд").toDraft()
        assertEquals(0, BigDecimal(21).compareTo(honey.unit("ст. л.").grams))
        assertEquals(0, BigDecimal(21).compareTo(honey.withUnit(honey.unit("ст. л.")).withQuantity("1").grams.toBigDecimal()))
        assertEquals(0, BigDecimal(15).compareTo(sugar.unit("ст. л.").grams))
        assertEquals(1, honey.units.count { it.label == "ст. л." })
        assertEquals(listOf("tbsp"), store.rows("SELECT common_key FROM product_portion").map { it[0] })
    }

    @Test fun p5GramsStayAsTheyWere() = on { store ->
        store.save(day, cookies.copy(grams = "150"))
        val entry = store.entries(day).single()
        assertEquals("150", entry.grams)
        assertNull(entry.portionText())
        assertNull(entry.portionLabel)
        assertEquals(listOf(listOf<String?>(null, null)), store.rows("SELECT portion_label, portion_qty FROM food"))
    }

    @Test fun p7EditingAnEntryChangesQuantityAndRecalculates() = on { store ->
        store.save(day, requireNotNull(cookies.withNewPortion("Штука", "25")).withQuantity("2"))
        val entry = store.entries(day).single()
        val edit = entry.edit().let { it.copy(portions = store.portionsFor(it)) }
        assertEquals("шт", edit.portionLabel)
        assertEquals("2", edit.portionQty)
        assertEquals("Штука", requireNotNull(edit.portionUnit).name)
        val changed = edit.withQuantity("3")
        assertEquals("75", changed.grams)
        store.save(day, changed)
        val saved = store.entries(day).single()
        assertEquals("3 шт (75 г)", saved.portionText())
        assertEquals(0, BigDecimal("337.5").compareTo(saved.calories))
    }

    @Test fun p8CopyingAMealKeepsPortionAndQuantity() = on { store ->
        store.save(day, requireNotNull(cookies.withNewPortion("Штука", "25")).withQuantity("2").copy(meal = Meal.BREAKFAST))
        val next = day.plusDays(1)
        store.copyMeal(day, next, Meal.BREAKFAST)
        assertEquals("2 шт (50 г)", store.entries(next).single().portionText())
    }

    @Test fun suggestionsCarryThePortionOfTheLastEntry() = on { store ->
        store.save(day, requireNotNull(cookies.withNewPortion("Штука", "25")).withQuantity("2"))
        val repeat = store.foodSuggestions(day).single()
        assertEquals("шт", repeat.portionLabel)
        assertEquals("2", repeat.portionQty)
        assertEquals("50", repeat.grams)
    }

    @Test fun p9DeletedPortionStaysInOldEntriesButLeavesTheProduct() = on { store ->
        store.save(day, requireNotNull(cookies.withNewPortion("Штука", "25")).withQuantity("2"))
        val card = store.card("Печенье")
        store.saveMyProduct(card.copy(portions = emptyList()))
        assertTrue(store.card("Печенье").portions.isEmpty())
        assertEquals("2 шт (50 г)", store.entries(day).single().portionText())
        assertFalse("Штука" in store.card("Печенье").toDraft().units.map { it.name })
    }

    @Test fun portionsGoAwayWithTheCard() = on { store ->
        store.saveMyProduct(MyProduct(name = "Кофе", energy = "50", portions = listOf(portion("Кружка", 400))))
        store.deleteMyProduct(requireNotNull(store.card("Кофе").id))
        assertEquals(0, store.rows("SELECT COUNT(*) FROM product_portion")[0][0]!!.toInt())
    }

    @Test fun editingAnEntryKeepsPortionsOfTheCardAndEntryOfRemovedPortionBecomesGrams() = on { store ->
        store.save(day, requireNotNull(cookies.withNewPortion("Штука", "25")).withQuantity("2"))
        store.saveMyProduct(store.card("Печенье").copy(portions = emptyList()))
        val edit = store.entries(day).single().edit().let { it.copy(portions = store.portionsFor(it)) }
        assertNull(edit.portionUnit)
        store.save(day, edit)
        assertNull(store.entries(day).single().portionLabel)
        assertEquals("50", store.entries(day).single().grams)
    }

    @Test fun d4QuantityIsValidated() {
        val base = requireNotNull(cookies.withNewPortion("Штука", "25"))
        for (bad in listOf("0", "-1", "", "abc", "0,00")) {
            val draft = base.withQuantity(bad)
            assertNull("«$bad»", draft.calories)
            assertEquals("Введите количество порций", draft.portionHint())
        }
        val rounded = base.withQuantity("1,555")
        assertEquals("39", rounded.grams)
        assertEquals("1,56", rounded.portionQtyText)
        assertNotNull(rounded.calories)
    }

    @Test fun d1UpgradeFrom26KeepsEntriesAndSchemaMatchesFresh() {
        on("v26") { store ->
            store.save(day, FoodDraft(name = "Старая запись", weighted = true, energy = "250", grams = "200"))
            store.writableDatabase.apply {
                dropPortionSchema()
                version = 26
            }
        }
        on("v26") { store ->
            assertEquals(27, store.readableDatabase.version)
            val entry = store.entries(day).single()
            assertEquals("Старая запись", entry.name)
            assertEquals("200", entry.grams)
            assertEquals(0, BigDecimal("500").compareTo(entry.calories))
            assertEquals(listOf(listOf<String?>(null, null)), store.rows("SELECT portion_label, portion_qty FROM food"))
            assertEquals("0", store.rows("SELECT COUNT(*) FROM product_portion")[0][0])
            assertEquals("Старая запись", store.myProducts().single().name)
            on("fresh27") { fresh ->
                assertEquals(fresh.readableDatabase.schema("food"), store.readableDatabase.schema("food"))
                assertEquals(fresh.readableDatabase.schema("product_portion"), store.readableDatabase.schema("product_portion"))
            }
        }
    }

    @Test fun d2BackupRoundTripKeepsPortionsAndEntries() {
        on("source") { store ->
            store.save(day, requireNotNull(cookies.withNewPortion("Штука", "25")).withQuantity("2"))
            store.save(day, sugar.let { it.withUnit(it.unit("ст. л.")) }.withQuantity("1,5"))
            store.save(day, sugar.copy(grams = "100"))
            store.saveMyProduct(MyProduct(name = "Мёд", energy = "330", portions = listOf(portion("ст. л.", 21), portion("Банка", 500))))
        }
        val json = on("source") { it.export() }
        assertEquals("calorietraining/24", json.getString("format"))
        assertEquals(3, json.getJSONArray("product_portion").length())
        val expectedEntries = on("source") { it.entries(day) }
        val expectedPortions = on("source") { it.rows("SELECT product_id, name, grams, common_key FROM product_portion ORDER BY id") }
        on("stage") { staged ->
            staged.readBackup(json.toString().reader())
            on("destination") { store ->
                store.replaceFrom(staged)
                assertEquals(expectedEntries, store.entries(day))
                assertEquals(expectedPortions,
                    store.rows("SELECT product_id, name, grams, common_key FROM product_portion ORDER BY id"))
                assertEquals(listOf("2 шт (50 г)", "1,5 ст. л. (22,5 г)", null), store.entries(day).map { it.portionText() })
                assertEquals(json.toString(), store.export().toString())
            }
        }
    }

    @Test fun d3OldBackupsRestoreWithoutPortions() {
        on("old-source") { store ->
            store.save(day, cookies.copy(grams = "150"))
        }
        val current = on("old-source") { it.export() }
        for (version in listOf(23, 22)) {
            val old = JSONObject(current.toString()).put("format", "calorietraining/$version").withoutPortions()
            if (version == 22) old.withoutStreak()
            on("old-stage$version") { staged ->
                staged.readBackup(old.toString().reader())
                on("old-dest$version") { store ->
                    store.replaceFrom(staged)
                    val entry = store.entries(day).single()
                    assertEquals("150", entry.grams)
                    assertNull(entry.portionLabel)
                    assertNull(entry.portionText())
                    assertEquals("0", store.rows("SELECT COUNT(*) FROM product_portion")[0][0])
                    assertEquals(listOf(listOf<String?>(null, null)), store.rows("SELECT portion_label, portion_qty FROM food"))
                }
            }
        }
    }

    @Test fun brokenPortionDataIsRejectedAndDestinationKept() {
        on("bad-source") { store ->
            store.save(day, requireNotNull(cookies.withNewPortion("Штука", "25")).withQuantity("2"))
        }
        val good = on("bad-source") { it.export() }
        val broken = listOf<(JSONObject) -> Unit>(
            { it.getJSONArray("food").getJSONObject(0).remove("portion_qty") },
            { it.getJSONArray("food").getJSONObject(0).put("portion_qty", "0") },
            { it.getJSONArray("food").getJSONObject(0).put("portion_qty", "x") },
            { it.getJSONArray("food").getJSONObject(0).put("portion_label", JSONObject.NULL) },
            { it.remove("product_portion") },
            { it.getJSONArray("product_portion").getJSONObject(0).put("grams", "0") },
            { it.getJSONArray("product_portion").getJSONObject(0).put("name", " ") },
            { it.getJSONArray("product_portion").getJSONObject(0).put("product_id", "999") },
            { it.getJSONArray("product_portion").getJSONObject(0).put("common_key", "pinch") },
            { it.put("format", "calorietraining/23") },
        )
        on("bad-keep") { store ->
            store.save(day, cookies.copy(grams = "10"))
            val before = store.export().toString()
            for (change in broken) {
                val damaged = JSONObject(good.toString()).also(change)
                assertThrows(RuntimeException::class.java) { store.readBackup(damaged.toString().reader()) }
                assertEquals(before, store.export().toString())
            }
        }
    }
}

/** Копия формата 23: без таблицы порций и без полей порции у записей. */
internal fun JSONObject.withoutPortions(): JSONObject {
    remove("product_portion")
    val food = getJSONArray("food")
    for (i in 0 until food.length()) food.getJSONObject(i).apply {
        remove("portion_label")
        remove("portion_qty")
    }
    return this
}

/** Возвращает базу к виду до порций, чтобы проверять переход с прошлых версий. */
internal fun android.database.sqlite.SQLiteDatabase.dropPortionSchema() {
    execSQL("DROP TABLE product_portion")
    execSQL("ALTER TABLE food DROP COLUMN portion_label")
    execSQL("ALTER TABLE food DROP COLUMN portion_qty")
}
