package app.calorietraining

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.StringWriter
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FoodNutritionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun weighedPortionSurvivesCopyAndBackup() {
        val day = LocalDate.now()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        FoodStore(context, "source").use { store ->
            val macros = Macros("10","0","")
            store.save(day, FoodDraft(name="Творог", weighted=true, energy="90", grams="150", macros=macros))
            store.copyMeal(day,day.plusDays(1),Meal.UNSPECIFIED)
            val backup = StringWriter().also(store::exportDiary)
            FoodStore(context,"restore").use { restored ->
                restored.readBackup(backup.toString().reader())
                val draft = restored.entries(day.plusDays(1)).single().edit()
                assertEquals(macros, draft.macros)
                assertEquals(Macros("15","0",""), draft.portionMacros)
            }
        }
    }

    @Test fun upgradesVersion23WithoutChangingDiary() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "favorites-upgrade"
        val day = LocalDate.now()
        FoodStore(context, name).use { store ->
            store.save(day, FoodDraft(name = "Компот", energy = "59"))
            store.writableDatabase.execSQL("DROP TABLE IF EXISTS food_favorite")
            store.writableDatabase.dropWeightGoalColumns()
            store.writableDatabase.version = 23
        }
        FoodStore(context, name).use { store ->
            assertEquals(25, store.readableDatabase.version)
            assertEquals("Компот", store.entries(day).single().name)
            store.readableDatabase.rawQuery("SELECT * FROM food_favorite", null).use {
                assertEquals(0, it.count)
            }
        }
    }

    @Test fun incompleteDayKeepsOnlyKnownTotals() {
        val a = FoodEntry(1,"A","80","",80.toBigDecimal(), macros = Macros("4","0","8"))
        val b = FoodEntry(2,"B","50","",50.toBigDecimal(), macros = Macros("2","","0"))
        assertEquals(Macros("6","","8"), listOf(a,b).dailyMacros())
    }

    @Test fun failedAndEmptySearchKeepManualEntryAvailable() {
        val online = androidx.compose.runtime.mutableStateOf<CatalogSearch>(CatalogSearch.Failed("чай"))
        var closed = false
        compose.setContent { MaterialTheme {
            FoodLibrary(emptyList(), {}, { closed = true }, search = {}, online = online.value)
        } }
        compose.onNodeWithText("Название продукта или блюда").performTextInput("чай")
        compose.onNodeWithText("Каталог недоступен", substring = true).assertExists()
        compose.runOnIdle { online.value = CatalogSearch.Results("чай", emptyList()) }
        compose.onNodeWithText("В каталоге нет совпадений с калорийностью").assertExists()
        compose.headerBack()
        assertTrue(closed)
    }

    @Test fun catalogSearchSendsNameAndSelectsResult() {
        var request = ""
        var chosen: FoodDraft? = null
        compose.setContent { MaterialTheme {
            FoodLibrary(emptyList(), { chosen = it }, {}, search = { request = it },
                online = CatalogSearch.Results("кефир", listOf(FoodDraft(name="Кефир", weighted=true, energy="50"))))
        } }
        compose.onNodeWithText("Название продукта или блюда").performTextInput("кефир")
        compose.onNodeWithText("Найти в интернете").assertDoesNotExist()
        compose.awaitUntil(5_000) { request == "кефир" }
        assertEquals("кефир", request)
        compose.onNodeWithText("Кефир").performClick()
        assertEquals("50", chosen?.energy)
    }
    @Test fun serverNutritionUsesRoundedDisplayValues() {
        val product = ServerProduct("Компот", 58.73899999999999, protein = 0.30000000000000004).toDraft()
        assertEquals("59", product.energy)
        assertEquals("0,3", product.macros.protein)
        assertEquals("84", ServerProduct("Морс", 83.64).toDraft().energy)
    }

    @Test fun searchWaitsAfterLastEditAndIgnoresOneCharacter() {
        val requests = mutableListOf<String>()
        compose.mainClock.autoAdvance = false
        compose.setContent { MaterialTheme {
            FoodLibrary(emptyList(), {}, {}, search = { requests.add(it) }, online = CatalogSearch.Idle)
        } }
        val input = compose.onNodeWithText("Название продукта или блюда")
        input.performTextInput("к")
        compose.mainClock.advanceTimeBy(600)
        assertTrue(requests.isEmpty())
        input.performTextReplacement("ко")
        compose.mainClock.advanceTimeBy(150)
        input.performTextReplacement("ком")
        compose.mainClock.advanceTimeBy(150)
        input.performTextReplacement("комп")
        compose.mainClock.advanceTimeBy(480)
        assertTrue(requests.isEmpty())
        compose.mainClock.advanceTimeBy(64)
        compose.awaitUntil(5_000) { requests.isNotEmpty() }
        assertEquals(listOf("комп"), requests)
    }
    @Test fun lateCatalogResultForPreviousQueryIsHidden() {
        val online = androidx.compose.runtime.mutableStateOf<CatalogSearch>(CatalogSearch.Idle)
        compose.setContent { MaterialTheme {
            FoodLibrary(emptyList(), {}, {}, search = {}, online = online.value)
        } }
        val input = compose.onNodeWithText("Название продукта или блюда")
        input.performTextInput("ком")
        input.performTextReplacement("компот")
        compose.runOnIdle {
            online.value = CatalogSearch.Results("ком", listOf(FoodDraft(name = "Устаревший результат")))
        }
        compose.onNodeWithText("Устаревший результат").assertDoesNotExist()
        compose.runOnIdle {
            online.value = CatalogSearch.Results("компот", listOf(FoodDraft(name = "Компот")))
        }
        compose.onNodeWithText("Компот").assertExists()
    }

    @Test fun openFoodFactsRoundsWhileParsing() {
        val response = org.json.JSONObject("""{
            "product_name": "Компот",
            "nutriments": {"energy-kcal_100g": 58.73899999999999, "proteins_100g": 0.30000000000000004,
                           "fat_100g": 3.0}
        }""")
        val product = response.asProduct()
        assertEquals("59", product.energy)
        assertEquals(Macros("0,3", "3", ""), product.macros)
    }
}
