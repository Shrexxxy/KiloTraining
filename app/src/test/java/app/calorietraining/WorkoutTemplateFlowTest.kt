package app.calorietraining

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.StringWriter
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
class WorkoutTemplateFlowTest {
    @get:Rule(order = 0) internal val skip = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val day = LocalDate.now()

    @After fun resetFont() = RuntimeEnvironment.setFontScale(1f)

    private fun seed(title: String = "Верх А", started: Boolean = false): Long = FoodStore(app).use { store ->
        val source = store.newWorkout(day.minusDays(2))
        val bench = SetDraft(exercise = "Жим лёжа", weight = "60", reps = "8")
        store.saveSet(source, bench)
        store.saveSet(source, bench.copy(weight = "65"))
        store.saveSet(source, SetDraft(exercise = "Тяга блока", weight = "40", reps = "12"))
        store.saveTemplate(source, title)
        store.templates().first().id.also { if (started) store.startTemplate(it, day.minusDays(1)) }
    }

    private fun show(mode: ThemeMode = ThemeMode.DARK, font: Float = 1f): ScreenCapture {
        RuntimeEnvironment.setFontScale(font)
        return ui.setScreenshotContent(mode) { DiaryApp(mode, {}) }
    }

    private fun feed() = ui.onNode(hasText("Тренировки") and isSelectable()).performClick()
    private fun text(value: String) = ui.onNodeWithText(value)
    private fun waitFor(matcher: SemanticsMatcher) =
        ui.awaitUntil(10_000) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private fun sheet() {
        val start = hasText("Начать тренировку") and isEnabled()
        waitFor(start)
        ui.onNode(start).performClick()
        text("С чего начнём?").assertIsDisplayed()
    }

    private fun library() {
        text("Мои шаблоны").performClick()
        ui.onNodeWithContentDescription("Назад").assertIsDisplayed()
    }

    private fun assertChoices() {
        listOf("Без шаблона", "Верх А", "Низ Б", "Готовые программы", "скоро").forEach {
            text(it).assertIsDisplayed()
        }
        ui.onAllNodesWithText("2 упражнения · 3 подхода").assertCountEquals(2)
    }

    @Test fun feedShowsStartChoices() {
        seed()
        seed("Низ Б")
        show()
        feed()
        text("Из шаблона").assertDoesNotExist()
        sheet()
        assertChoices()
    }

    @Test fun homeShowsSameStartChoices() {
        seed()
        seed("Низ Б")
        show()
        waitFor(hasText("Дефицит"))
        ui.onRoot().performTouchInput { swipeUp() }
        sheet()
        assertChoices()
    }

    @Test fun startsEmptyWorkoutFromSheet() {
        seed()
        show()
        feed()
        sheet()
        text("Без шаблона").performClick()
        assertActive(planned = false)
    }

    @Test fun startsLiveWorkoutFromTemplateInSheet() {
        seed()
        show()
        feed()
        sheet()
        text("Верх А").performClick()
        assertActive(planned = true)
    }

    @Test fun emptySheetExplainsHowToSaveAndStillStarts() {
        show()
        feed()
        sheet()
        text(emptyHint).assertIsDisplayed()
        text("Без шаблона").performClick()
        assertActive(planned = false)
    }

    @Test fun libraryIsVisibleInFeedEvenWithoutTemplates() {
        show()
        feed()
        text("Из шаблона").assertDoesNotExist()
        library()
        text(emptyHint).assertIsDisplayed()
    }

    @Test fun deletingTemplateRemovesOnlyTemplateAndItsSets() {
        val id = seed(started = true)
        seed("Низ Б")
        val before = FoodStore(app).use { it.workouts() }
        show()
        feed()
        library()
        delete("Удалить")
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Верх А").fetchSemanticsNodes().isEmpty() }
        text("Верх А").assertDoesNotExist()
        ui.headerBack()
        sheet()
        ui.onNode(hasText("Верх А") and hasText("2 упражнения · 3 подхода")).assertDoesNotExist()
        text("Низ Б").assertIsDisplayed()
        FoodStore(app).use { store ->
            assertEquals("0", store.row("SELECT COUNT(*) FROM template_set WHERE template=$id").single())
            assertEquals("3", store.row("SELECT COUNT(*) FROM template_set").single())
            assertEquals(before, store.workouts())
            assertEquals(3, store.workouts(day.minusDays(1)).single().sets.size)
        }
    }

    @Test fun cancelDeleteKeepsTemplate() {
        seed()
        show()
        feed()
        library()
        delete("Отмена")
        text("Верх А").assertIsDisplayed()
    }

    @Test fun backupAfterDeleteRestoresExistingWorkouts() {
        seed(started = true)
        show()
        feed()
        library()
        delete("Удалить")
        waitFor(hasText(emptyHint))
        val backup = FoodStore(app).use { StringWriter().also(it::exportDiary).toString() }
        FoodStore(app, "restored").use { restored ->
            restored.readBackup(backup.reader())
            assertTrue(restored.templates().isEmpty())
            assertEquals("Верх А", restored.workouts(day.minusDays(1)).single().title)
            assertEquals(3, restored.workouts(day.minusDays(1)).single().sets.size)
        }
    }

    @Test fun renamedTemplateAppearsInLibraryAndSheet() {
        seed()
        show()
        feed()
        library()
        val rename = hasContentDescription("Переименовать") and isEnabled()
        waitFor(rename)
        ui.onNode(rename).performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("Грудь")
        text("Сохранить").performClick()
        waitFor(hasText("Грудь"))
        text("Верх А").assertDoesNotExist()
        ui.headerBack()
        sheet()
        text("Грудь").assertIsDisplayed()
        text("Верх А").assertDoesNotExist()
    }

    @Test fun compositionShowsExercisesAndStartsLiveWorkout() {
        seed()
        show()
        feed()
        library()
        waitFor(hasText("Верх А") and hasClickAction())
        text("Верх А").performClick()
        text("Жим лёжа").assertIsDisplayed()
        text("Тяга блока").assertIsDisplayed()
        text("65 кг × 8").assertIsDisplayed()
        // Пока тренировки перечитываются, кнопка выключена, а клик по ней молча пропадает.
        waitFor(hasText("Начать по шаблону") and isEnabled())
        text("Начать по шаблону").performClick()
        assertActive(planned = true)
    }

    private fun delete(action: String) {
        val delete = hasContentDescription("Удалить") and isEnabled()
        waitFor(delete)
        ui.onAllNodes(delete).onLast().performClick()
        text("Удалить шаблон «Верх А»?").assertIsDisplayed()
        text("Тренировки, начатые с него, останутся.").assertIsDisplayed()
        text(action).performClick()
    }

    private fun assertActive(planned: Boolean) {
        waitFor(hasText("Завершить тренировку"))
        FoodStore(app).use { store ->
            val workout = store.workouts(activeOnly = true).single()
            assertEquals(if (planned) "Верх А" else "", workout.title)
            assertEquals(if (planned) listOf("60", "65", "40") else emptyList<String>(), workout.sets.map { it.weight })
            assertTrue(workout.sets.all { it.planned })
        }
    }

    @Test fun screensDark() = screenshots(ThemeMode.DARK, 1f)
    @Test fun screensDarkLargeFont() = screenshots(ThemeMode.DARK, 2f)
    @Test fun screensLight() = screenshots(ThemeMode.LIGHT, 1f)
    @Test fun screensLightLargeFont() = screenshots(ThemeMode.LIGHT, 2f)

    private fun screenshots(mode: ThemeMode, font: Float) {
        seed()
        val screen = show(mode, font)
        val suffix = "${mode.name.lowercase()}-${font.toInt()}.png"
        feed()
        sheet()
        screen.captureScreen("templates-choices-$suffix", includePopups = true).recycle()
        text("С чего начнём?").assertIsDisplayed()
        ui.onNodeWithContentDescription("Закрыть").performClick()
        library()
        screen.captureScreen("templates-library-$suffix").recycle()
        text("Верх А").performClick()
        screen.captureScreen("templates-detail-$suffix").recycle()
        ui.headerBack()
        delete("Удалить")
        waitFor(hasText(emptyHint))
        ui.headerBack()
        sheet()
        screen.captureScreen("templates-empty-$suffix", includePopups = true).recycle()
    }

    private companion object {
        const val emptyHint = "Шаблонов пока нет. После тренировки нажмите «Сохранить как шаблон» — она появится здесь."
    }
}
