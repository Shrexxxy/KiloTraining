package app.calorietraining

import android.content.Context
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class CableKickbackCatalogTest {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication()
    private val name = "Отведение ноги назад в кроссовере"
    private val similarName = "Отведение ноги в кроссовере"
    private val search = "Название или группа мышц"

    @Test fun findsLastCatalogExerciseByNameAndSynonymInCableLegs() {
        assertEquals(81, exerciseCatalog.size)
        assertEquals(name, exerciseCatalog.last().name)
        val photo = exerciseCatalog.last()
        for (query in listOf(name, similarName, "кикбэк")) {
            assertEquals(listOf(photo), searchExercises(query, "Ноги", Equipment.Cable))
        }
        assertTrue(searchExercises(similarName, "Руки", Equipment.Cable).isEmpty())
        assertTrue(searchExercises(similarName, "Ноги", Equipment.Machine).isEmpty())
        assertEquals(listOf(Muscle.Glutes), photo.technique.primary)
        assertEquals(listOf(Muscle.Hamstrings), photo.technique.secondary)
    }

    @Test fun catalogSelectionFillsNewSetForm() {
        val today = LocalDate.now()
        FoodStore(app).use { store ->
            val workout = store.newWorkout(today)
            store.saveSet(workout, SetDraft(exercise = "Жим штанги лёжа", weight = "60", reps = "8"))
        }
        ui.setContent { DiaryTheme(ThemeMode.DARK) { DiaryApp(ThemeMode.DARK, {}) } }
        ui.onNode(hasText("Тренировки") and isSelectable()).performClick()
        val caption = hasContentDescription(today.caption(), substring = true)
        ui.awaitUntil(10_000) { ui.onAllNodes(caption).fetchSemanticsNodes().isNotEmpty() }
        val list = ui.onNode(hasScrollToIndexAction())
        list.performScrollToNode(caption)
        ui.onAllNodes(caption).onFirst().performClick()
        ui.onNodeWithText("Редактировать").performClick()
        list.performScrollToNode(hasText("Добавить упражнение"))
        ui.onNodeWithText("Добавить упражнение").performClick()
        ui.onNodeWithContentDescription("Выбрать из каталога").performClick()
        ui.onNode(hasText("Ноги") and isSelectable()).performScrollTo().performClick()
        ui.onNode(hasText("Блок") and isSelectable()).performScrollTo().performClick()
        ui.onNodeWithText(search).performTextInput(similarName)
        ui.onNodeWithText("Найдено: 1").assertIsDisplayed()
        ui.onNodeWithText(name).performClick()
        ui.onNodeWithText("Новое упражнение").assertIsDisplayed()
        ui.onNodeWithText(name).assertIsDisplayed()
        ui.onNodeWithText("Записать подход").assertExists()
    }

    @Test fun packagedFramesAndHistoryIconAreAvailableOffline() {
        goOffline()
        val photo = requireNotNull(photoForExercise(name))
        val first = requireNotNull(BitmapFactory.decodeResource(app.resources, photo.first))
        val second = requireNotNull(BitmapFactory.decodeResource(app.resources, photo.second))
        try {
            assertEquals(512, first.width)
            assertEquals(first.width, second.width)
            assertEquals(first.height, second.height)
            assertFalse(first.sameAs(second))
        } finally {
            first.recycle()
            second.recycle()
        }
        assertEquals(photo.first, workoutExerciseIconResource(name))
        assertNull(workoutExerciseIconResource(similarName))
    }

    @Test fun similarCustomExerciseAndOldSetKeepTheirNames() {
        val date = LocalDate.now().minusDays(7)
        val workout = FoodStore(app).use { store ->
            store.saveCustomMuscles(similarName, listOf(Muscle.Glutes), emptyList())
            store.newWorkout(date).also {
                store.saveSet(it, SetDraft(exercise = similarName, weight = "12", reps = "9"))
            }
        }
        FoodStore(app).use { store ->
            val set = store.workouts(session = workout).single().sets.single()
            assertEquals(similarName, set.exercise)
            assertEquals("12", set.weight)
            assertEquals("9", set.reps)
            assertEquals(listOf(Muscle.Glutes), store.customMuscles().getValue(similarName.searchKey()).primary)
            assertFalse(name.searchKey() in store.customMuscles())
        }
        assertNull(photoForExercise(similarName))
    }

    @Test fun darkCardAndViewer() = captureCardAndViewer(ThemeMode.DARK, "dark")
    @Test fun lightCardAndViewer() = captureCardAndViewer(ThemeMode.LIGHT, "light")

    private fun captureCardAndViewer(mode: ThemeMode, suffix: String) {
        goOffline()
        val screen = ui.setScreenshotContent(mode, training = true) { ExercisePicker({}, {}) }
        ui.onNodeWithText(search).performTextInput(similarName)
        ui.onNode(hasContentDescription("Мышцы и техника") and hasAnySibling(hasText(name))).performClick()
        ui.onNodeWithContentDescription("Основные мышцы: ягодицы", substring = true).assertIsDisplayed()
        val first = ui.onNodeWithContentDescription("Открыть фото: ${name}, кадр 1").assertIsDisplayed()
        ui.onNodeWithContentDescription("Открыть фото: ${name}, кадр 2").assertIsDisplayed()
        screen.captureScreen("cable-kickback-card-$suffix.png").recycle()

        first.performClick()
        val firstPage = ui.onNodeWithContentDescription("Фото: ${name}, кадр 1").assertIsDisplayed()
        screen.captureScreen("cable-kickback-frame-1-$suffix.png", includeDialog = true).recycle()
        firstPage.performTouchInput { swipeLeft() }
        val secondPage = ui.onNodeWithContentDescription("Фото: ${name}, кадр 2").assertIsDisplayed()
        screen.captureScreen("cable-kickback-frame-2-$suffix.png", includeDialog = true).recycle()
        secondPage.performTouchInput { doubleClick() }
        secondPage.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Масштаб 250%"))
    }

    private fun goOffline() {
        val connectivity = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        shadowOf(connectivity).setActiveNetworkInfo(null)
        assertNull(connectivity.activeNetwork)
    }
}
