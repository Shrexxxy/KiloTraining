package app.calorietraining

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.StringWriter
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class ExerciseOrderTest {
    @get:Rule val ui = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val day = LocalDate.of(2026, 11, 23)
    private val squat = "Приседания со штангой"
    private val bench = "Жим штанги лёжа"
    private val dumbbell = "Жим гантелей лёжа"
    private val pull = "Тяга вертикального блока"
    private val incline = "Жим гантелей на наклонной скамье"
    private val pullover = "Пуловер на блоке прямыми руками"
    private val favorite = "Добавить в избранное"
    private val unfavorite = "Убрать из избранного"
    private val shown = mutableStateOf(true)
    private var selected: String? = null

    @Test fun favoriteCustomExerciseKeepsItsStarWhenRenamed() {
        val old = "Жим узкий"
        val renamed = "Жим узким хватом"
        FoodStore(app).use { store ->
            val session = store.newWorkout(day)
            store.saveSet(session, SetDraft(exercise = old, weight = "40", reps = "8"))
            store.setExerciseFavorite(old, true)
            val set = store.workouts(day).single().sets.single()
            store.saveSet(session, set.copy(exercise = renamed))
            assertEquals(setOf(renamed), store.exerciseHistory().favorites)
        }
        show()
        awaitFirst(renamed)
    }
    @Test fun frequentThenCatalogOrderWithPlannedSetsIgnored() {
        record(squat, 3)
        record(bench, 1)
        record(dumbbell, 4, planned = true)
        show()
        awaitFirst(squat)
        assertOrder(squat, bench, pull, dumbbell, incline)
        ui.onNode(hasText("Грудь") and isSelectable()).performClick()
        awaitFirst(bench)
        assertOrder(bench, dumbbell, incline)
    }

    @Test fun countsWorkoutsInsteadOfSetsIncludingCustomExercises() {
        val custom = "Моя тяга"
        record(pull, 5, sets = 2)
        record(squat, 1, sets = 5)
        record(custom, 2)
        show()
        awaitFirst(pull)
        assertOrder(pull, custom, squat)
        ui.onNodeWithText(custom).performClick()
        assertEquals(custom, selected)
    }

    @Test fun filtersByMuscleThenOrdersSearchResultsByFrequency() {
        record(squat, 3)
        record(bench, 1)
        record(dumbbell, 2)
        show()
        awaitFirst(squat)
        ui.onNode(hasText("Грудь") and isSelectable()).performClick()
        awaitFirst(dumbbell)
        assertOrder(dumbbell, bench)
        ui.onNodeWithText("Название или группа мышц").performTextInput("жим")
        awaitFirst(dumbbell)
        assertOrder(dumbbell, bench)
    }

    @Test fun togglingReordersKeepsPickerOpenAndPersistsAcrossReopen() {
        record(squat, 3)
        show()
        awaitFirst(squat)
        list().performScrollToNode(hasText(pullover))
        val button = star(pullover, favorite)
        val size = button.fetchSemanticsNode().size
        with(ui.density) {
            assertTrue(size.width >= 48.dp.roundToPx())
            assertTrue(size.height >= 48.dp.roundToPx())
        }
        button.performClick()
        awaitFirst(pullover)
        assertNull(selected)
        ui.onNodeWithText("Каталог упражнений").assertExists()
        ui.onNodeWithContentDescription("Назад").performClick()
        FoodStore(app).use { assertEquals(listOf(pullover), favorites(backup(it))) }
        ui.runOnIdle { shown.value = true }
        awaitFirst(pullover)
        star(pullover, unfavorite).performClick()
        awaitFirst(squat)
        list().performScrollToNode(hasText(pullover))
        star(pullover, favorite).assertExists()
    }

    @Test fun upgradingDatabase21KeepsDiaryAndCreatesEmptyFavorites() {
        val name = "order-v21.db"
        FoodStore(app, name).use {
            it.save(day, FoodDraft(name = "Суп", energy = "100"))
            it.writableDatabase.execSQL("DROP TABLE IF EXISTS exercise_favorite")
            it.writableDatabase.execSQL("DROP TABLE recipe_draft")
            it.writableDatabase.execSQL("DROP TABLE IF EXISTS food_favorite")
            it.writableDatabase.dropWeightGoalColumns()
            it.writableDatabase.dropStreakSchema()
            it.writableDatabase.version = 21
        }
        FoodStore(app, name).use {
            assertEquals(27, it.readableDatabase.version)
            it.readableDatabase.rawQuery("SELECT name FROM exercise_favorite", null).use { rows ->
                assertFalse(rows.moveToFirst())
            }
            assertEquals("Суп", it.entries(day).single().name)
        }
    }

    @Test fun format21RoundTripAndFormat19ClearsFavoritesPreservingDiary() {
        FoodStore(app, "order-source.db").use { source ->
            source.save(day, FoodDraft(name = "Суп", energy = "100"))
            val modern = backup(source)
                .put("exercise_favorite", org.json.JSONArray().put(JSONObject().put("name", pullover)))
            FoodStore(app, "order-destination.db").use { destination ->
                FoodStore(app, "order-import20.db").use { staging ->
                    staging.readBackup(modern.toString().reader())
                    destination.replaceFrom(staging)
                }
                val restored = backup(destination)
                assertEquals("calorietraining/24", restored.getString("format"))
                assertEquals(listOf(pullover), favorites(restored))
                restored.put("format", "calorietraining/19").remove("exercise_favorite")
                restored.remove("food_favorite")
                restored.withoutStreak()
                FoodStore(app, "order-import19.db").use { staging ->
                    staging.readBackup(restored.toString().reader())
                    destination.replaceFrom(staging)
                }
                assertEquals(emptyList<String>(), favorites(backup(destination)))
                assertEquals("Суп", destination.entries(day).single().name)
            }
        }
    }

    @Test fun darkScreenshot() = screenshot(ThemeMode.DARK, 1f, "dark")
    @Test fun lightScreenshot() = screenshot(ThemeMode.LIGHT, 1f, "light")
    @Test fun darkLargeScreenshot() = screenshot(ThemeMode.DARK, 2f, "dark-font2")
    @Test fun lightLargeScreenshot() = screenshot(ThemeMode.LIGHT, 2f, "light-font2")

    private fun screenshot(mode: ThemeMode, scale: Float, suffix: String) {
        record(squat, 3)
        record(bench, 1)
        val screen = show(mode, scale, Modifier.padding(horizontal = 16.dp))
        awaitFirst(squat)
        star(squat, favorite).performClick()
        ui.awaitUntil(10_000) { ui.onAllNodes(hasContentDescription(unfavorite)).fetchSemanticsNodes().isNotEmpty() }
        screen.captureScreen("exercise-order-$suffix.png").recycle()
    }

    private fun show(mode: ThemeMode = ThemeMode.DARK, scale: Float = 1f, modifier: Modifier = Modifier) =
        ui.setScreenshotContent(mode, training = true) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                if (shown.value) ExercisePicker({ selected = it }, { shown.value = false }, modifier)
            }
        }

    private fun record(name: String, sessions: Int, sets: Int = 1, planned: Boolean = false) {
        FoodStore(app).use { store ->
            repeat(sessions) { offset ->
                val session = store.newWorkout(day.minusDays(offset.toLong()))
                repeat(sets) {
                    store.saveSet(session, SetDraft(exercise = name, weight = "40", reps = "8"), planned)
                }
            }
        }
    }

    private fun awaitFirst(name: String) {
        try {
            ui.awaitUntil(10_000) {
                val stars = ui.onAllNodes(hasContentDescription(favorite) or hasContentDescription(unfavorite))
                    .fetchSemanticsNodes().filter { it.boundsInRoot.height > 0 }
                val matchingStar = ui.onAllNodes(
                    (hasContentDescription(favorite) or hasContentDescription(unfavorite)) and isEnabled() and hasAnySibling(hasText(name)),
                ).fetchSemanticsNodes().singleOrNull()
                matchingStar != null && stars.minByOrNull { it.boundsInRoot.center.y }?.id == matchingStar.id
            }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError("Первым должно быть упражнение «$name»\n" + list().printToString(), error)
        }
    }

    private fun assertOrder(vararg names: String) {
        val tops = names.map { ui.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.top }
        assertTrue(tops.zipWithNext().all { (first, second) -> first < second })
    }

    private fun list() = ui.onNode(hasScrollToIndexAction())

    private fun star(name: String, description: String) =
        ui.onNode(hasContentDescription(description) and hasAnySibling(hasText(name)))

    private fun backup(store: FoodStore) = JSONObject(StringWriter().also(store::exportDiary).toString())

    private fun favorites(backup: JSONObject): List<String> = backup.getJSONArray("exercise_favorite").let { rows ->
        List(rows.length()) { rows.getJSONObject(it).getString("name") }
    }
}
