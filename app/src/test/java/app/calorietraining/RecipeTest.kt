package app.calorietraining

import android.graphics.Insets
import android.view.View
import android.view.WindowInsets
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.StringWriter
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35], qualifiers = "ru-rRU-w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RecipeTest {
    @get:Rule val compose = createComposeRule()
    private val rice = FoodDraft(name="Рис", weighted=true, grams="500", energy="350", macros=Macros("7","0","80"))
    private val sauce = FoodDraft(name="Соус", weighted=true, grams="100", energy="50", macros=Macros("","0","10"))
    private val pilaf = Recipe(name="Плов", cooked="1200", ingredients=listOf(rice,sauce))

    @Test fun portionsAndBackupUseIndependentSnapshots() {
        val context = RuntimeEnvironment.getApplication()
        val day = LocalDate.now()
        FoodStore(context).use { store ->
            store.saveRecipe(pilaf)
            val original = store.recipes().single()
            val portion = original.food()!!.copy(grams="280")
            assertEquals("420", portion.calories?.display())
            assertEquals("8,17", portion.portionMacros.protein)
            assertEquals("0", portion.portionMacros.fat)
            store.save(day, portion)
            store.saveRecipe(original.copy(cooked="600"))
            FoodStore(context,"restored").use { restored ->
                restored.readBackup(StringWriter().also(store::exportDiary).toString().reader())
                assertEquals("420", restored.entries(day).single().calories.display())
                assertEquals("840", restored.recipes().single().food()!!.copy(grams="280").calories?.display())
            }
        }
        assertNull(pilaf.copy(cooked="0").food())
        assertNull(pilaf.copy(ingredients=emptyList()).food())
    }

    @Test fun previousDatabaseGainsEmptyRecipeBook() {
        val context = RuntimeEnvironment.getApplication()
        context.openOrCreateDatabase("beforeRecipes", 0, null).use { db ->
            db.execSQL("CREATE TABLE workout(id INTEGER PRIMARY KEY, day TEXT, title TEXT)")
            db.execSQL("INSERT INTO workout VALUES(1,'2026-11-01','Верх А')")
            db.execSQL("CREATE TABLE lifting(id INTEGER PRIMARY KEY, session INTEGER, exercise_group TEXT, exercise TEXT, weight TEXT, reps INTEGER, planned INTEGER, warmup INTEGER)")
            db.createLegacyFoodTable()
            db.execSQL("DROP TABLE IF EXISTS food_favorite")
            db.version = 9
        }
        FoodStore(context, "beforeRecipes").use { store ->
            assertTrue(store.recipes().isEmpty())
            store.saveRecipe(pilaf)
            store.readableDatabase.rawQuery("SELECT title FROM workout", null).use {
                assertTrue(it.moveToFirst())
                assertEquals("Верх А", it.getString(0))
            }
        }
    }

    @Test fun preRecipeBackupOpensWithEmptyBook() {
        val backup = """{"format":"calorietraining/8","food":[],"product":[],"workout":[],
            "lifting":[],"workout_template":[],"template_set":[],"daily_goal":[{"id":"1","kcal":"2100"}],"measurement":[]}"""
        FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            store.readBackup(backup.reader())
            assertEquals(2100,store.goalsFor(LocalDate.now()).kcal)
            assertTrue(store.recipes().isEmpty())
        }
    }

    @Test fun migrationFrom22PreservesRecipesProductsAndFavorites() {
        val app = RuntimeEnvironment.getApplication()
        FoodStore(app).use { store ->
            store.saveRecipe(pilaf)
            store.saveMyProduct(MyProduct(name = "Рис", energy = "350"))
            store.setExerciseFavorite("Жим узкий", true)
            store.writableDatabase.execSQL("DROP TABLE IF EXISTS recipe_draft")
            store.writableDatabase.execSQL("DROP TABLE IF EXISTS food_favorite")
            store.writableDatabase.dropWeightGoalColumns()
            store.writableDatabase.dropStreakSchema()
            store.writableDatabase.version = 22
        }
        FoodStore(app).use { store ->
            assertEquals(26, store.readableDatabase.version)
            assertEquals("Плов", store.recipes().single().name)
            assertEquals("Рис", store.myProducts().single().name)
            assertEquals(setOf("Жим узкий"), store.exerciseHistory().favorites)
            assertEquals(0, draftCount(store))
        }
    }

    @Test fun backupOmitsDraftAndRestoringClearsIt() {
        FoodStore(RuntimeEnvironment.getApplication()).use { store ->
            store.writableDatabase.execSQL(
                "INSERT INTO recipe_draft(id,name,cooked,ingredients) VALUES(1,'Черновик','200','[]')")
            val backup = StringWriter().also(store::exportDiary).toString()
            val json = org.json.JSONObject(backup)
            assertEquals("calorietraining/23", json.getString("format"))
            assertFalse(json.has("recipe_draft"))
            assertFalse(backup.contains("Черновик"))
            store.readBackup(backup.reader())
            assertEquals(0, draftCount(store))
        }
    }

    private fun draftCount(store: FoodStore) =
        store.readableDatabase.rawQuery("SELECT count(*) FROM recipe_draft", null).use {
            it.moveToFirst()
            it.getInt(0)
        }
    @Test fun recipeHeaderBelowStatusBarInLightTheme() = checkHeader(ThemeMode.LIGHT, "recipe-light.png")
    @Test fun recipeHeaderBelowStatusBarInDarkTheme() = checkHeader(ThemeMode.DARK, "recipe-dark.png")

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h800dp")
    fun ingredientWeightIsBelowBothShortAndWrappedNames() {
        val short = rice.copy(name = "Грудка", grams = "850")
        val long = sauce.copy(name = "Греческий йогурт Натуральный 2%", grams = "250")
        val recipe = pilaf.copy(ingredients = listOf(short, long))
        val screen = compose.setScreenshotContent(ThemeMode.DARK) {
            RecipeContent(FoodUiState(recipe = recipe), {})
        }
        for (ingredient in recipe.ingredients) {
            val name = compose.onNodeWithText(ingredient.name)
            val weight = compose.onNodeWithText("${ingredient.grams}\u00A0г")
            val layouts = mutableListOf<TextLayoutResult>()
            name.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            weight.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val (nameLayout, weightLayout) = layouts
            assertEquals(ingredient == long, nameLayout.lineCount > 1)
            assertEquals(1, weightLayout.lineCount)
            val nameBounds = name.fetchSemanticsNode().boundsInRoot
            val weightBounds = weight.fetchSemanticsNode().boundsInRoot
            assertTrue(weightBounds.top >= nameBounds.bottom)
            assertEquals(nameBounds.left, weightBounds.left, .5f)
        }
        screen.captureScreen("recipe-ingredient-weight-row-dark.png").recycle()
    }

    private fun checkHeader(mode: ThemeMode, filename: String) {
        lateinit var view: View
        val screenshot = compose.setScreenshotContent(mode) {
            view = LocalView.current
            RecipeContent(FoodUiState(recipes = listOf(pilaf), recipe = pilaf), {})
        }
        val statusHeight = with(compose.density) { 48.dp.roundToPx() }
        compose.runOnIdle {
            view.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, statusHeight, 0, 0))
                .setVisible(WindowInsets.Type.statusBars(), true)
                .build())
        }
        screenshot.captureScreen(filename)
        assertTrue(compose.onNodeWithText("Рецепт").fetchSemanticsNode().boundsInRoot.top >= statusHeight)
    }

    @Test fun choosePortionFromRecipeBook() {
        var selected: FoodEvent? = null
        compose.setContent { MaterialTheme {
            RecipeContent(FoodUiState(recipes=listOf(pilaf)), { selected = it })
        } }
        compose.onNodeWithText("Плов").performClick()
        assertEquals(FoodEvent.LogRecipe(pilaf), selected)
    }
}
