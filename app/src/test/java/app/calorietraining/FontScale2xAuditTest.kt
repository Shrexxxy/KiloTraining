package app.calorietraining

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val Scale = 2f

/** Снимки всех экранов при шрифте 2,0 на узком и широком экране; формы и экраны с нижними кнопками на обычной высоте. */
internal abstract class FontScale2xFormsBase(private val width: Int) {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication()
    private val day = LocalDate.of(2026, 12, 9)
    private val clock = WorkoutTestClock().apply { set("2026-12-09T12:34:00") }

    @After fun resetFontScale() = RuntimeEnvironment.setFontScale(1f)

    private fun shot(name: String, training: Boolean = false, dialog: Boolean = false, act: ScreenCapture.() -> Unit = {},
        content: @Composable () -> Unit) {
        // Окна диалогов берут плотность из конфигурации, а не из композиции.
        RuntimeEnvironment.setFontScale(Scale)
        val screen = ui.setScreenshotContent(ThemeMode.LIGHT, training) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, Scale)) { content() }
        }
        ui.waitForIdle()
        screen.act()
        ui.waitForIdle()
        screen.captureScreen(file(name), includeDialog = dialog).recycle()
    }

    private fun file(name: String) = "font-2x-089-after-w$width-$name.png"

    private fun assertTextFits(label: String, oneLine: Boolean = false) {
        val layouts = mutableListOf<TextLayoutResult>()
        ui.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertCompleteLayout(label, layout, oneLine)
    }

    private fun assertCompleteLayout(label: String, layout: TextLayoutResult, oneLine: Boolean) {
        val lastLine = layout.lineCount - 1
        // Размер узла округляется до целых пикселей, а границы строк остаются дробными.
        val right = (0..lastLine).maxOf(layout::getLineRight)
        assertTrue("Текст обрезан по ширине: $label ($right > ${layout.size.width})", right <= layout.size.width + 1f)
        assertTrue("Текст виден не целиком: $label", layout.getLineEnd(lastLine, visibleEnd = true) == label.length)
        assertTrue("Текст заменён многоточием: $label", !layout.isLineEllipsized(lastLine))
        if (oneLine) assertTrue("Текст перенесён: $label", layout.lineCount == 1)
    }

    private fun food(state: FoodUiState, name: String, act: ScreenCapture.() -> Unit = {}) =
        shot(name, act = act) { DiaryBackground(food = true) { FoodContent(state, {}) } }

    private val coffee = FoodDraft(name = "Кофе", weighted = true, grams = "250", energy = "40", meal = Meal.BREAKFAST)
    private val cheese = FoodDraft(name = "Сыр", brand = "Брест-Литовск", weighted = true, grams = "30", energy = "360",
        meal = Meal.BREAKFAST)
    private val yogurt = FoodDraft(name = "Йогурт", weighted = true, grams = "125", energy = "90", meal = Meal.BREAKFAST)
    private val adding = FoodUiState(loaded = true, addingMeal = Meal.BREAKFAST,
        frequent = listOf(FoodDraft(name = "Овсяная каша с ягодами и орехами", weighted = true, energy = "140")),
        recent = listOf(FoodDraft(name = "Банан", weighted = true, energy = "89")),
        myProducts = listOf(MyProduct(name = "Кофе", energy = "40"),
            MyProduct(name = "Сыр", brand = "Брест-Литовск", energy = "360"),
            MyProduct(name = "Творог 5%", brand = "Простоквашино", energy = "121")),
        venues = listOf(Venue(1, "Кафе на набережной", null, 1)))

    @Test fun addAll() = food(adding, "add-all") {
        assertTextFits("Добавить · Завтрак")
    }

    @Test fun addFavorites() = food(adding.copy(favorites = listOf(
        FavoriteFood(FoodDraft(name = "Компот", weighted = true, energy = "59"), repeat = false),
        FavoriteFood(FoodDraft(name = "Овсяная каша", weighted = true, energy = "140"), repeat = true))), "add-favorites") {
        ui.onNode(hasText("Избранное") and isSelectable()).performClick()
        for (label in listOf("Всё", "Избранное", "Рецепты")) {
            val layouts = mutableListOf<TextLayoutResult>()
            ui.onNode(hasText(label) and hasParent(isSelectable()), useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertCompleteLayout(label, layouts.single(), oneLine = true)
        }
    }

    @Test fun addBasketExpanded() = food(adding.copy(basket = listOf(coffee, cheese, yogurt), basketTime = "08:15"),
        "add-basket-expanded") { ui.onNode(hasText("3 продукта", substring = true) and hasClickAction()).performClick() }

    @Test fun addBasketCollapsed() = food(adding.copy(basket = listOf(coffee, cheese, yogurt), basketTime = "08:15"),
        "add-basket-collapsed")

    private fun portionState(draft: FoodDraft) =
        FoodUiState(day = day, today = day, loaded = true, draft = draft, portionDay = day)

    private val sugar = FoodDraft(name = "Сахар", weighted = true, energy = "400", macros = Macros("0", "0", "100"),
        mealTime = "12:00", portions = listOf(PortionUnit("Кружка", BigDecimal(300)), PortionUnit("Штука", BigDecimal(25))))
    private val fractional = sugar.withUnit(sugar.units.single { it.label == "ст. л." }).withQuantity("1,5")

    @Test fun portionGrams() = food(portionState(sugar.copy(grams = "150")), "portion-grams")
    @Test fun portionUnit() = food(portionState(fractional), "portion-unit")

    @Test fun portionResultCanBeReadAboveSaveButton() = food(portionState(fractional), "portion-unit-result") {
        val grams = ui.onNodeWithText("22,5 г")
        grams.performScrollTo().assertIsDisplayed()
        val calories = ui.onNodeWithText("90 ккал", substring = true)
        calories.performScrollTo().assertIsDisplayed()
        val save = ui.onNodeWithText("Сохранить").assertIsDisplayed()
        assertTrue(calories.fetchSemanticsNode().boundsInRoot.bottom <= save.fetchSemanticsNode().boundsInRoot.top)
    }

    @Test fun editEntry() = food(FoodUiState(loaded = true, addingMeal = Meal.LUNCH, draft = FoodDraft(name = "Гречка",
        weighted = true, energy = "110", grams = "150", meal = Meal.LUNCH, mealTime = "13:00", macros = Macros("4", "1", "22"))),
        "edit-entry")

    @Test fun newProduct() = food(adding.copy(newProduct = MyProduct(name = "Творог 5%", brand = "Простоквашино",
        weighted = true, energy = "121", macros = Macros("16", "5", "3"),
        portions = listOf(PortionUnit("Пачка", BigDecimal(180)), PortionUnit("Ложка", BigDecimal(25))))), "new-product")

    @Test fun myProducts() = shot("my-products") {
        DiaryBackground(food = true) {
            MyProductsScreen(listOf(MyProduct(id = 1, name = "Кофе с молоком и сиропом", brand = "Домашний", energy = "50"),
                MyProduct(id = 2, name = "Сыр", energy = "360")), {}, {}, {})
        }
    }

    @Test fun productCard() = shot("product-card", act = { ui.onNodeWithText("Кофе с молоком").performClick() }) {
        DiaryBackground(food = true) {
            MyProductsScreen(listOf(MyProduct(id = 1, name = "Кофе с молоком", energy = "50", macros = Macros("2", "2", "4"),
                portions = listOf(PortionUnit("Кружка", BigDecimal(400)), PortionUnit("Ложка", BigDecimal(10))))), {}, {}, {})
        }
    }

    @Test fun recipes() = food(FoodUiState(loaded = true, addingMeal = Meal.LUNCH, recipes = listOf(
        Recipe(name = "Овсянка с яблоком и корицей", cooked = "350"), Recipe(name = "Рис с овощами", cooked = "630"))), "recipes")

    @Test fun recipe() = food(FoodUiState(loaded = true, recipes = emptyList(), recipe = Recipe(name = "Суп")), "recipe")

    @Test fun scanResult() = food(FoodUiState(scanOutcome = ScanOutcome.MISSING, draft = FoodDraft(weighted = true,
        barcode = "4607112814141", meal = Meal.LUNCH, mealTime = "14:50", name = "Кефир", energy = "50")), "scan-result")

    @Test fun venue() = food(FoodUiState(loaded = true, addingMeal = Meal.LUNCH, venueTab = true,
        openVenue = Venue(1, "Кафе на набережной", null, 1),
        venueDishes = listOf(FoodDraft(name = "Салат с курицей и сыром", energy = "180"))), "venue")

    @Test fun venues() = food(FoodUiState(loaded = true, addingMeal = Meal.LUNCH, venueTab = true, venues = listOf(
        Venue(1, "Кафе на набережной", null, 2), Venue(2, "Столовая", null, 4))), "venues")

    @Test fun onboardingStep1() = onboardingSteps(0)
    @Test fun onboardingStep2() = onboardingSteps(1)
    @Test fun onboardingStep3() = onboardingSteps(2)
    @Test fun onboardingStep4() = onboardingSteps(3)
    @Test fun onboardingStep5() = onboardingSteps(4)

    private fun onboardingSteps(step: Int) {
        shot("onboarding-${step + 1}", act = { repeat(step) { ui.onNodeWithText("Далее").performClick() } }) {
            OnboardingScreen(OnboardingData(UserProfile(Sex.MALE, 1990, 180, ActivityLevel.LIGHT, GoalKind.LOSE, "75"),
                Measurement(day, "82,5", "20"), false), day, { _, _, _ -> }, {}, {}, {})
        }
    }

    @Test fun backup() = shot("backup") {
        DiaryBackground { BackupScreen(BackupViewModel(app), {}, clock) }
    }

    private fun liveModel(): Pair<WorkoutViewModel, Long> {
        val past = "Подъём гантелей в стороны"
        val press = "Жим гантелей сидя"
        val id = FoodStore(app, clock = clock).use { store ->
            val old = store.fixture("Плечи раньше", "2026-12-04T18:00")
            repeat(3) { store.saveSet(old, SetDraft(group = press, exercise = press, weight = "20", reps = "8")) }
            val current = store.fixture("Плечи", "2026-12-09T12:00", live = true)
            repeat(3) { store.saveSet(current, SetDraft(group = press, exercise = press, weight = "24", reps = "8"), planned = true) }
            repeat(2) { store.saveSet(current, SetDraft(group = past, exercise = past, weight = "10", reps = "12"), planned = true) }
            current
        }
        return WorkoutViewModel(app, clock) to id
    }

    private fun workout(name: String, open: Boolean, act: ScreenCapture.() -> Unit = {}) {
        val (model, id) = liveModel()
        shot(name, training = true, act = {
            ui.awaitUntil(10_000) { !model.uiState.value.busy && model.uiState.value.list.isNotEmpty() }
            if (open) {
                ui.runOnIdle { model.event(WorkoutEvent.Open(id)) }
                ui.awaitUntil(10_000) { model.uiState.value.history?.session == id }
            }
            act()
        }) {
            val state = model.uiState.collectAsState().value
            CompositionLocalProvider(LocalDiaryNavigationClearance provides DiaryNavigationClearance) {
                Box(Modifier.fillMaxSize()) {
                    WorkoutContent(state, model::event)
                    DiaryNavigationBar("Тренировки", state, modifier = Modifier.align(Alignment.BottomCenter)) {}
                }
            }
        }
    }

    @Test fun workoutFeedLive() = workout("workout-feed-live", open = false)
    @Test fun workoutActive() = workout("workout-active", open = true)

    private fun ScreenCapture.openNewExercise() {
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("+ Добавить упражнение"))
        ui.onNodeWithText("+ Добавить упражнение").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Новое упражнение").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun ScreenCapture.openPicker() {
        openNewExercise()
        ui.onNodeWithContentDescription("Выбрать из каталога").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Каталог упражнений").fetchSemanticsNodes().isNotEmpty() }
        ui.awaitUntil(10_000) {
            ui.onAllNodes(hasContentDescription("Добавить в избранное") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun workoutNewExerciseEmpty() = workout("workout-new-exercise-empty", open = true) { openNewExercise() }
    @Test fun workoutPicker() = workout("workout-picker", open = true) { openPicker() }

    @Test fun workoutNewExercise() = workout("workout-new-exercise", open = true) {
        openPicker()
        ui.onNode(hasSetTextAction()).performTextInput("Шраги")
        ui.onNodeWithText("Шраги с гантелями").performClick()
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("Новое упражнение").fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun navIdle() = shot("nav-idle", act = {
        listOf("Главная", "Питание", "Тренировки", "Профиль").forEach { assertTextFits(it, oneLine = true) }
    }) {
        Box(Modifier.fillMaxSize()) {
            DiaryNavigationBar("Профиль", WorkoutState(clock = clock), modifier = Modifier.align(Alignment.BottomCenter)) {}
        }
    }

    @Test fun navLive() {
        val started = Workout(1, emptyList(), "Силовая", 0, day = day, startedAt = LocalDateTime.parse("2026-12-09T12:21:26"),
            live = true)
        shot("nav-live", act = { assertTextFits("12:34", oneLine = true) }) {
            Box(Modifier.fillMaxSize()) {
                DiaryNavigationBar("Главная", WorkoutState(list = listOf(started), clock = clock),
                    modifier = Modifier.align(Alignment.BottomCenter)) {}
            }
        }
    }

    @Test fun summarySlides() {
        val workouts = FoodStore(app).use { store ->
            for ((week, weight) in listOf(3L to "16", 2L to "18", 1L to "20", 0L to "24")) {
                val id = store.fixture("Грудь и руки", LocalDateTime.parse("2026-12-07T18:00").minusWeeks(week).toString())
                store.saveSet(id, SetDraft(exercise = "Сгибание рук молотком", weight = weight, reps = "8"))
                store.saveSet(id, SetDraft(exercise = "Жим штанги лёжа", weight = "60", reps = (10 + week).toString()))
            }
            store.workouts()
        }
        val state = WorkoutState(list = workouts, opened = workouts.first().id)
        RuntimeEnvironment.setFontScale(Scale)
        val screen = ui.setScreenshotContent(ThemeMode.LIGHT, training = true) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, Scale)) {
                WorkoutContent(state, {})
            }
        }
        ui.awaitUntil(5_000) { ui.onAllNodesWithText("Итоги").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Итоги").performClick()
        listOf("Тренировка завершена", "По сравнению с прошлым разом", "Общий объём", "Что дальше").forEachIndexed { index, title ->
            ui.awaitUntil(5_000) { ui.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
            ui.waitForIdle()
            screen.captureScreen(file("summary-${index + 1}"), includeDialog = true).recycle()
            if (index < 3) ui.onNodeWithText("Дальше").performClick()
        }
    }

    @Test fun deficit() {
        val history = FoodStore(app).use { store ->
            for (offset in 1L..40L) store.save(day.minusDays(offset), FoodDraft(name = "Обед", energy = (1500 + offset * 20).toString()))
            store.deficitHistory(day)
        }
        shot("deficit") { DiaryBackground(home = true) { DeficitScreen(history) {} } }
    }
}

/** Длинные прокручиваемые экраны снимаются на высоком окне целиком. */
internal abstract class FontScale2xLongBase(private val width: Int) {
    @get:Rule(order = 0) internal val skipOnboarding = SkipOnboardingRule()
    @get:Rule(order = 1) val ui = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication()
    private val today = LocalDate.of(2026, 12, 7)
    private val clock = WorkoutTestClock().apply { set("2026-12-07T19:11:00") }

    @After fun resetFontScale() = RuntimeEnvironment.setFontScale(1f)

    private fun app(name: String, live: Boolean = false, act: () -> Unit = {}) {
        FoodStore(app, clock = clock).use { store ->
            store.setGoals(today, DailyGoals(2120, MacroGoals(120, 70, 250)))
            store.save(today, FoodDraft(name = "Обед", energy = "1115", macros = Macros("65", "40", "124")))
            store.saveMeasurement(Measurement(today.minusDays(2), "82.8", "20"))
            store.saveMeasurement(Measurement(today.minusDays(1), "82.4"))
            if (live) store.newWorkout(LocalDateTime.parse("2026-12-07T18:50"), live = true)
            else store.saveSet(store.newWorkout(today.minusDays(2)), SetDraft(exercise = "Присед", reps = "10"))
        }
        RuntimeEnvironment.setFontScale(Scale)
        val screen = ui.setScreenshotContent(ThemeMode.LIGHT) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, Scale)) {
                DiaryApp(ThemeMode.LIGHT, clock, {})
            }
        }
        ui.awaitUntil(10_000) { ui.onAllNodesWithText("82,4 кг").fetchSemanticsNodes().isNotEmpty() }
        act()
        ui.waitForIdle()
        screen.captureScreen("font-2x-089-after-w$width-$name.png").recycle()
    }

    private fun tab(title: String) = ui.onNode(hasText(title) and isSelectable())

    private fun waitFor(text: String) = ui.awaitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test fun home() = app("home")
    @Test fun homeLive() = app("home-live", live = true)

    @Test fun nutrition() = app("nutrition") { tab("Питание").performClick(); waitFor("Завтрак") }

    @Test fun workouts() = app("workouts") { tab("Тренировки").performClick(); waitFor("Тренировки") }

    private fun profile(name: String, period: String?) = app(name) {
        tab("Профиль").performClick()
        ui.awaitUntil(10_000) { ui.onNodeWithTag("profile-overview").isDisplayed() }
        if (period != null) {
            ui.openProfileSection("DEFICIT")
            ui.onNodeWithText(period).performClick()
            ui.awaitUntil(10_000) { ui.onAllNodes(hasText(period) and isSelected()).fetchSemanticsNodes().isNotEmpty() }
        }
        ui.waitForIdle()
    }

    @Test fun profileDefault() = profile("profile-30", null)
    @Test fun profileWeek() = profile("profile-7", "7 дней")
    @Test fun profileYear() = profile("profile-year", "Год")

    @Test fun settings() = app("settings") {
        tab("Профиль").performClick()
        waitFor("Дефицит")
        ui.onNodeWithContentDescription("Настройки").performClick()
        waitFor("Сервер продуктов")
    }

    @Test fun nutritionEmpty() {
        RuntimeEnvironment.setFontScale(Scale)
        val screen = ui.setScreenshotContent(ThemeMode.LIGHT) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, Scale)) {
                DiaryBackground(food = true) { FoodContent(FoodUiState(loaded = true), {}) }
            }
        }
        ui.waitForIdle()
        screen.captureScreen("font-2x-089-after-w$width-nutrition-empty.png").recycle()
    }

    @Test fun nutritionFilled() {
        fun food(id: Long, name: String, kcal: Int, meal: Meal, time: String) =
            FoodEntry(id, name, kcal.toString(), "", kcal.toBigDecimal(), meal, time, Macros("8", "5", "16"))
        val rows = listOf(food(1, "Овсяная каша с ягодами и орехами", 240, Meal.BREAKFAST, "08:10"),
            food(2, "Творог", 180, Meal.BREAKFAST, "08:10"), food(4, "Гречка", 220, Meal.LUNCH, "13:00"),
            food(7, "Омлет", 280, Meal.DINNER, "19:10"))
        RuntimeEnvironment.setFontScale(Scale)
        val screen = ui.setScreenshotContent(ThemeMode.LIGHT) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, Scale)) {
                DiaryBackground(food = true) {
                    FoodContent(FoodUiState(rows = rows, goals = DailyGoals(2200, MacroGoals(140, 70, 250)), loaded = true), {})
                }
            }
        }
        ui.waitForIdle()
        screen.captureScreen("font-2x-089-after-w$width-nutrition-filled.png").recycle()
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h800dp")
internal class FontScale2xForms360Test : FontScale2xFormsBase(360)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w411dp-h891dp")
internal class FontScale2xForms411Test : FontScale2xFormsBase(411)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w360dp-h2600dp")
internal class FontScale2xLong360Test : FontScale2xLongBase(360)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w411dp-h2600dp")
internal class FontScale2xLong411Test : FontScale2xLongBase(411)
