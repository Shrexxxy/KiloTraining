package app.calorietraining

import android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.math.MathContext
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val russian = Locale.forLanguageTag("ru")
internal fun LocalDate.caption(): String {
    val pattern = if (year == LocalDate.now().year) "EEE, d MMMM" else "d MMMM yyyy"
    return format(DateTimeFormatter.ofPattern(pattern, russian)).replaceFirstChar { it.titlecase(russian) }
}

internal fun LocalDate.shortCaption(today: LocalDate): String {
    val pattern = if (year == today.year) "d MMM" else "d MMM yyyy"
    return format(DateTimeFormatter.ofPattern(pattern, russian))
}

internal fun LocalDate.relativeCaption(today: LocalDate): String? = when (this) {
    today -> "сегодня"
    today.plusDays(1) -> "завтра"
    else -> null
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) launchAutoBackup(applicationContext)
        val settings = ThemeSettings(this)
        val initialMode = settings.mode
        applyDiaryBars(when (initialMode) {
            ThemeMode.SYSTEM -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        })
        setContent {
            var mode by remember { mutableStateOf(initialMode) }
            DiaryTheme(mode) {
                DiaryApp(mode) { selected ->
                    settings.mode = selected
                    mode = selected
                }
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) VenuePhotoCache.clear()
    }
}

@Composable
fun FoodScreen(modifier: Modifier = Modifier, model: FoodViewModel = viewModel()) {
    val state by model.uiState.collectAsStateWithLifecycle()
    DiaryBackground(food = true) { FoodContent(state, model::onEvent, modifier, model::swipeDay) }
}

@Composable
fun FoodContent(
    state: FoodUiState,
    onEvent: (FoodEvent) -> Unit,
    modifier: Modifier = Modifier,
    onDaySwipe: ((Long) -> Unit)? = null,
) {
    Box(modifier) {
        FoodBody(state, onEvent, onDaySwipe = onDaySwipe)
        DelayedProgress(state.busy)
        if (state.busy && state.scanning) {
            Text("Ищем продукт…", Modifier.align(Alignment.Center), style = MaterialTheme.typography.titleMedium)
        }
        RecipeDraftDialog(state.recipeDraftName, onEvent)
    }
}

private data class FoodHeaderRequest(val day: LocalDate, val event: FoodEvent)

@Composable
private fun FoodBody(
    state: FoodUiState,
    onEvent: (FoodEvent) -> Unit,
    modifier: Modifier = Modifier,
    onDaySwipe: ((Long) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    if (state.scanning && ScanCamera(state.busy, onEvent)) return
    if (state.managingProducts) {
        MyProductsScreen(state.myProducts, { onEvent(FoodEvent.SaveProduct(it)) },
            { onEvent(FoodEvent.DeleteProduct(it)) }, { onEvent(FoodEvent.LeaveProducts) },
            modifier = modifier, error = state.error, busy = state.busy)
        return
    }
    state.newProduct?.let { product ->
        NewProductForm(product, state, onEvent, modifier)
        return
    }
    state.draft?.let { draft ->
        state.library?.let { foods ->
            val barcode = draft.barcode.takeIf { state.scanOutcome != null }
            fun choose(food: FoodDraft, fromProducts: Boolean) {
                onEvent(FoodEvent.Edit(food.copy(meal = draft.meal, mealTime = draft.mealTime,
                    barcode = barcode ?: food.barcode, venueName = draft.venueName, photoPath = draft.photoPath),
                    fromProducts = fromProducts))
            }
            FoodLibrary(if (state.recipe == null && barcode == null) foods else foods.filter { it.weighted },
                onChoose = { choose(it, false) }, onChooseLocal = { choose(it, true) },
                onClose = { onEvent(FoodEvent.BackToEditor) }, modifier = modifier,
                search = { onEvent(FoodEvent.FindFood(it)) }, online = state.online,
                onManage = { onEvent(FoodEvent.ManageProducts) }, favorites = state.favorites,
                toggleFavorite = { onEvent(FoodEvent.ToggleFavorite(it)) },
                onQueryChanged = { onEvent(FoodEvent.ClearFoodSearch) })
            return
        }
        val portionDay = state.portionDay
        if (portionDay == null) FoodEditor(draft, state, onEvent, modifier)
        else FoodPortion(draft, portionDay, state, onEvent, modifier)
        return
    }
    val meal = state.addingMeal
    if (meal != null && state.recipe == null) {
        AddMealFood(meal, state, onEvent, modifier)
        return
    }
    if (state.recipes != null) {
        RecipeContent(state, onEvent, modifier)
        return
    }
    val today = state.today
    val selectedDay = state.loadingDay ?: state.day
    var pendingHeaderEvent by remember { mutableStateOf<FoodHeaderRequest?>(null) }
    val snackbarHost = remember { SnackbarHostState() }
    LaunchedEffect(state.copiedMeal) {
        val copiedMeal = state.copiedMeal ?: return@LaunchedEffect
        val destination = copiedMeal.destination
        val date = destination.shortCaption(today)
        val relative = destination.relativeCaption(today)
        val target = if (relative == null) date else "$relative, $date"
        val result = try {
            snackbarHost.showSnackbar("Добавлено на $target", "Открыть", duration = SnackbarDuration.Long)
        } finally {
            onEvent(FoodEvent.ClearCopiedMeal(copiedMeal))
        }
        if (result == SnackbarResult.ActionPerformed) {
            pendingHeaderEvent = FoodHeaderRequest(selectedDay, FoodEvent.Day(destination))
        }
    }
    var returningToToday by remember { mutableStateOf(false) }
    val showTodayFade = returningToToday && state.day == today && state.loaded
    val dayOpacity = remember(showTodayFade) { Animatable(if (showTodayFade) .55f else 1f) }
    fun leaveDay() {
        pendingHeaderEvent = null
        returningToToday = false
    }

    LaunchedEffect(pendingHeaderEvent, state.busy, selectedDay) {
        val request = pendingHeaderEvent ?: return@LaunchedEffect
        if (request.day != selectedDay) {
            pendingHeaderEvent = null
            return@LaunchedEffect
        }
        if (state.busy) return@LaunchedEffect
        pendingHeaderEvent = null
        val event = request.event
        if (event is FoodEvent.Day && state.day == event.value) return@LaunchedEffect
        returningToToday = event is FoodEvent.Day && event.value == today
        onEvent(event)
    }
    LaunchedEffect(showTodayFade) {
        if (showTodayFade) {
            dayOpacity.animateTo(1f, tween(150, easing = LinearOutSlowInEasing))
            returningToToday = false
        }
    }
    LaunchedEffect(state.day, state.loadingDay, state.error) {
        if (state.error != null || state.day != today && state.loadingDay != today) returningToToday = false
    }
    var editingGoal by rememberSaveable(state.day.toEpochDay()) { mutableStateOf(false) }
    if (editingGoal) GoalDialog(
        state.day, state.goals, { editingGoal = false },
        showWeightTarget = state.hasProfile, initialTarget = state.targetWeight,
        initialKind = state.goalKind, currentWeight = state.latestWeight,
        busy = state.busy,
        disable = {
            editingGoal = false
            onEvent(FoodEvent.Goal(null, MacroGoals()))
        },
    ) { goals, target, kind ->
        editingGoal = false
        onEvent(FoodEvent.Goal(goals.kcal, goals.macros, target, updateTargetWeight = state.hasProfile, goalKind = kind))
    }
    val navigationClearance = LocalDiaryNavigationClearance.current
    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        snackbarHost = { SnackbarHost(snackbarHost, Modifier.padding(bottom = navigationClearance)) },
    ) { insets ->
        SubcomposeLayout(Modifier.fillMaxSize().padding(insets).padding(horizontal = 16.dp)) { constraints ->
            // Список прокручивается под шапкой, поэтому её высота нужна при первом же замере списка.
            val header = subcompose("header") {
                Column(Modifier.fillMaxWidth().pointerInput(Unit) { detectTapGestures { } }.testTag("nutrition-header")) {
                    ScreenTitleRow("Питание") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                            itemVerticalAlignment = Alignment.CenterVertically) {
                            val shown = state.day != today
                            Box(Modifier.alpha(if (shown) 1f else 0f).then(if (shown) Modifier else Modifier.clearAndSetSemantics {})) {
                                GlassTonalButton(onClick = {
                                    pendingHeaderEvent = FoodHeaderRequest(selectedDay, FoodEvent.Day(today))
                                },
                                    modifier = Modifier,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    enabled = shown && state.loaded) { Text("К сегодня") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                val actionColors = ButtonDefaults.textButtonColors(contentColor = LocalDiaryAccents.current.kcal)
                                TextButton(onClick = {
                                    pendingHeaderEvent = FoodHeaderRequest(selectedDay, FoodEvent.ManageProducts)
                                },
                                    contentPadding = PaddingValues(horizontal = 6.dp), colors = actionColors) {
                                    Text("Мои продукты")
                                }
                                TextButton(onClick = {
                                    pendingHeaderEvent = FoodHeaderRequest(selectedDay, FoodEvent.Recipes)
                                },
                                    contentPadding = PaddingValues(horizontal = 6.dp), colors = actionColors) {
                                    Text("Рецепты")
                                }
                            }
                        }
                    }
                    DiaryDaySelector(state.day, state.loaded, {
                        leaveDay()
                        onEvent(FoodEvent.Day(it))
                    })
                }
            }.single().measure(constraints.copy(minHeight = 0))
            val headerHeight = header.height.toDp()
            val list = subcompose("list") {
                FoodDayPager(state.day, onDaySwipe?.takeIf { state.loaded }?.let { swipe ->
                    { delta ->
                        leaveDay()
                        swipe(delta)
                    }
                },
                    Modifier.fillMaxSize().underHeaderFade(header.height) { dayOpacity.value },
                    swipeEnabled = state.day.minusDays(1) in state.dayPreviews && state.day.plusDays(1) in state.dayPreviews,
                ) { day, selected ->
                    val preview = if (selected) {
                        if (state.loaded) FoodDayPreview(state.rows, state.goals) else null
                    } else state.dayPreviews[day]
                    val rows = preview?.rows.orEmpty()
                    val total = remember(rows) { rows.sumOf { it.calories } }
                    val macros = remember(rows) { rows.dailyMacros() }
                    val byMeal = remember(rows) { rows.groupBy { it.meal } }
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = navigationClearance),
                        userScrollEnabled = selected,
                    ) {
                        item(key = "nutrition-header-space", contentType = "space") {
                            Spacer(Modifier.height(headerHeight + 6.dp))
                        }
                        if (preview != null) {
                            item(key = "nutrition-card", contentType = "nutrition-summary") {
                                KiloCard {
                                    Box(Modifier.padding(16.dp)) {
                                        NutritionCard(total, macros, preview.goals, rows.isNotEmpty(), day == today) {
                                            if (selected && !state.busy) {
                                                if (state.hasProfile) onEvent(FoodEvent.Day(state.day))
                                                editingGoal = true
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (preview != null || selected && !state.openingDay) {
                            Meal.entries.forEach { meal ->
                                val entries = byMeal[meal].orEmpty()
                                if (meal != Meal.UNSPECIFIED || entries.isNotEmpty()) {
                                    item(key = meal.name, contentType = "meal") {
                                        MealCard(day, today, meal, entries, total) { if (selected) onEvent(it) }
                                    }
                                }
                            }
                        }
                        if (selected && state.error != null && state.draft == null) item(key = "nutrition-error", contentType = "error") {
                            Text(state.error, color = colors.error)
                            TextButton(onClick = { onEvent(FoodEvent.Day(day)) }) { Text("Повторить") }
                        }
                    }
                }
            }.single().measure(constraints)
            layout(list.width, list.height) {
                list.placeRelative(0, 0)
                header.placeRelative(0, 0)
            }
        }
    }
}

private val HeaderFadeHeight = 24.dp

/** Скрывает список под шапкой и плавно открывает его в полосе под её нижним краем. */
private fun Modifier.underHeaderFade(headerHeight: Int, contentAlpha: () -> Float): Modifier =
    // Маска стирает содержимое, и под ним виден фон вкладки вместе с градиентом.
    graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
        alpha = contentAlpha()
    }.drawWithCache {
        val top = headerHeight.toFloat()
        val fade = Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = top, endY = top + HeaderFadeHeight.toPx())
        onDrawWithContent {
            drawContent()
            drawRect(fade, size = Size(size.width, top + HeaderFadeHeight.toPx()), blendMode = BlendMode.DstOut)
        }
    }

@Composable
private fun MealCard(day: LocalDate, today: LocalDate, meal: Meal, entries: List<FoodEntry>, total: BigDecimal, onEvent: (FoodEvent) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val barShape = RoundedCornerShape(3.dp)
    NeutralGlassCard {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            MealGroupHeader(day, today, meal, entries, true) { destination ->
                onEvent(FoodEvent.CopyMeal(day, destination, meal))
            }
            val fraction = if (total.signum() == 0) 0f else
                entries.sumOf { it.calories }.divide(total, MathContext.DECIMAL64).toFloat().coerceIn(0f, 1f)
            val calorieColor = LocalNutrientColors.current.kcal
            Box(Modifier.fillMaxWidth().height(5.dp).background(colors.outlineVariant, barShape)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(calorieColor, barShape))
            }
            entries.forEach { row ->
                Row(Modifier.fillMaxWidth().clickable { onEvent(FoodEvent.Edit(row.edit())) }
                    .heightIn(min = 48.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    row.photoPath?.let {
                        VenueThumbnail(it, 44.dp, description = "Фото блюда")
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(row.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        val portion = row.portionText() ?: if (row.grams.isEmpty()) "1 порция" else "${row.grams} г"
                        Text(listOf(row.venueName, row.mealTime, portion).filter(String::isNotBlank).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Text("${row.calories.ringNumber()} ккал", Modifier.padding(start = 8.dp),
                        color = calorieColor, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (meal != Meal.UNSPECIFIED) {
                TextButton(onClick = { onEvent(FoodEvent.AddInMeal(meal)) }) { Text("+ Добавить") }
            }
        }
    }
}

@Composable
internal fun GoalDialog(
    day: LocalDate, goals: DailyGoals, dismiss: () -> Unit,
    onboarding: Boolean = false, showWeightTarget: Boolean = false, initialTarget: String? = null,
    initialKind: GoalKind? = null, currentWeight: BigDecimal? = null,
    busy: Boolean = false, disable: (() -> Unit)? = null, save: (DailyGoals, String?, GoalKind?) -> Unit,
) {
    val (goal, macros) = goals
    val hasGoal = goals != DailyGoals()
    var kcal by rememberSaveable { mutableStateOf(goal?.toString().orEmpty()) }
    var protein by rememberSaveable { mutableStateOf(macros.protein?.toString().orEmpty()) }
    var fat by rememberSaveable { mutableStateOf(macros.fat?.toString().orEmpty()) }
    var carbs by rememberSaveable { mutableStateOf(macros.carbs?.toString().orEmpty()) }
    var target by rememberSaveable { mutableStateOf(initialTarget?.replace('.', ',').orEmpty()) }
    var chosenKind by rememberSaveable { mutableStateOf<GoalKind?>(null) }
    val targetAmount = target.targetWeightAmount()
    val directionProblem = goalDirectionProblem(chosenKind ?: initialKind, currentWeight, targetAmount)
    val validWeight = directionProblem == null && (target.isBlank() || targetAmount != null)
    val weightHelp = directionProblem ?: if (validWeight) "Для всех дат" else "Допустимый вес: 30–300 кг"
    val valid = validWeight && listOf(kcal, protein, fat).all { it.isEmpty() || (it.toIntOrNull() ?: 0) > 0 } &&
        (carbs.isEmpty() || (carbs.toIntOrNull() ?: -1) >= 0) && (!onboarding || kcal.isNotEmpty())
    AlertDialog(
        onDismissRequest = dismiss,
        modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Дневная цель") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text("Действует с ${day.caption()} до следующего изменения",
                    Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium)
                GoalField("Ккал в день", kcal, NutrientKind.KCAL) { kcal = it }
                GoalField("Белки, г", protein, NutrientKind.PROTEIN) { protein = it }
                GoalField("Жиры, г", fat, NutrientKind.FAT) { fat = it }
                GoalField("Углеводы, г", carbs, NutrientKind.CARBS) { carbs = it }
                if (showWeightTarget) {
                    DiaryTextField(target, { target = it }, label = { Text("Целевой вес, кг") },
                        singleLine = true, isError = !validWeight,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        supportingText = { Text(weightHelp) })
                    if (directionProblem != null) ChangeWeightGoalButton(currentWeight, targetAmount) { chosenKind = it }
                    if (target.isNotEmpty()) TextButton(onClick = { target = "" }) { Text("Очистить целевой вес") }
                }
                if (hasGoal && disable != null) {
                    TextButton(onClick = disable, enabled = !busy) { Text("Отключить цель") }
                }
            }
        },
        confirmButton = { Button(enabled = valid && !busy, onClick = {
            save(DailyGoals(kcal.toIntOrNull(), MacroGoals(protein.toIntOrNull(), fat.toIntOrNull(), carbs.toIntOrNull())),
                target.trim().takeIf { it.isNotEmpty() }, chosenKind)
        }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Отмена") } }
    )
}

@Composable
internal fun ChangeWeightGoalButton(current: BigDecimal?, target: BigDecimal?, change: (GoalKind) -> Unit) {
    if (current == null || target == null) return
    val alternative = when {
        target > current -> GoalKind.GAIN
        target < current -> GoalKind.LOSE
        else -> return
    }
    TextButton(onClick = { change(alternative) }) { Text("Сменить цель на «${alternative.label}»") }
}

@Composable
private fun GoalField(label: String, value: String, nutrient: NutrientKind, change: (String) -> Unit) {
    NutrientField(label, value, nutrient, Modifier, keyboardType = KeyboardType.Number, onValueChange = change)
}

@Composable
internal fun DateArrow(icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, enabled = enabled,
        modifier = Modifier.semantics { contentDescription = label },
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Icon(painterResource(icon), null, Modifier.size(24.dp))
    }
}

@Composable
private fun FoodPortion(draft: FoodDraft, day: LocalDate, state: FoodUiState,
    onEvent: (FoodEvent) -> Unit, modifier: Modifier = Modifier) {
    fun edit(value: FoodDraft) = onEvent(FoodEvent.Edit(value))
    val invalidTime = !validMealTime(draft.mealTime)
    val calories = draft.calories
    // В наборе приёма время и приём общие для всех позиций, поэтому здесь только вес.
    val basket = state.addingToBasket
    Scaffold(modifier, containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).imePadding().padding(horizontal = 20.dp)) {
            ScreenHeader("Порция", onBack = { onEvent(FoodEvent.Close) }, backEnabled = !state.busy)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(draft.name, style = MaterialTheme.typography.titleLarge)
                val basis = if (draft.weighted) "На 100 г" else "За порцию"
                val macros = draft.macros.forPortion(BigDecimal.ONE)
                Text(nutrientSummary("${draft.energy.shortNutritionAmount()} ккал", macros, prefix = "$basis · "),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (draft.venueName.isNotBlank() || draft.photoPath != null) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        draft.photoPath?.let { VenueThumbnail(it, 44.dp, description = "Фото блюда") }
                        if (draft.venueName.isNotBlank()) Text(draft.venueName)
                    }
                }
                if (basket) DishPhotoField(draft, state.busy, onEvent)
                if (!basket) {
                    FoodMealChips(draft.meal) { edit(draft.copy(meal = it)) }
                    DiaryDaySelector(day, !state.busy, { onEvent(FoodEvent.PortionDay(it)) })
                    DiaryTextField(draft.mealTime, { edit(draft.copy(mealTime = it)) }, Modifier.fillMaxWidth(),
                        label = { Text("Время еды") }, placeholder = { Text("ЧЧ:ММ") }, singleLine = true,
                        isError = invalidTime,
                        supportingText = { Text(if (invalidTime) "Введите время в формате ЧЧ:ММ" else "Можно оставить пустым") })
                }
                if (draft.weighted) {
                    PortionAmountInput(draft, "Вес порции, г", !state.busy, ::edit)
                    val typography = MaterialTheme.typography
                    val secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant
                    // Ошибка во времени блокирует сохранение, но не расчёт по введённому весу.
                    val portionCalories = if (invalidTime) draft.copy(mealTime = "").calories else calories
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("В порции", style = typography.labelLarge, color = secondaryColor)
                        if (portionCalories == null) {
                            draft.portionHint()?.let {
                                Text(it, style = typography.bodyLarge, color = secondaryColor)
                            }
                        } else {
                            Text(
                                nutrientSummary(
                                    energy = "${portionCalories.roundedNutrition(2)} ккал",
                                    macros = draft.portionMacros.filledWithZero(),
                                    showGrams = false,
                                    energyStyle = typography.titleLarge.toSpanStyle().copy(fontWeight = FontWeight.SemiBold),
                                ),
                                style = typography.bodyLarge,
                                color = secondaryColor,
                            )
                        }
                    }
                }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            GlassButton({ onEvent(FoodEvent.Save) }, LocalDiaryAccents.current.kcal,
                Modifier.fillMaxWidth().padding(vertical = 12.dp), calories != null && !state.busy, GlassButtonStyle.Liquid) {
                Text(if (!basket) "Сохранить" else if (state.basketEdit != null) "Готово" else "Добавить")
            }
        }
    }
}

@Composable
internal fun FoodMealChips(selectedMeal: Meal, onMeal: (Meal) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Meal.entries.filter { it != Meal.UNSPECIFIED }.forEach { meal ->
            val selected = meal == selectedMeal
            val colors = MaterialTheme.colorScheme
            val accent = colors.onSurfaceVariant
            Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.small,
                color = if (selected) accent.copy(alpha = .24f) else Color.Transparent,
                border = BorderStroke(1.dp, if (selected) accent else colors.outlineVariant)) {
                Box(Modifier.selectable(selected = selected, role = Role.RadioButton,
                    onClick = { onMeal(meal) })
                    .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center) {
                    CompactControlLabel {
                        Text(meal.label, style = MaterialTheme.typography.labelMedium,
                            color = if (selected) colors.onSurface else colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun FoodEditor(draft: FoodDraft, state: FoodUiState, onEvent: (FoodEvent) -> Unit, modifier: Modifier = Modifier) {
    if (draft.barcode != null && state.scanOutcome in packageOutcomes) {
        ScannedProductPage(draft, state, onEvent, modifier)
        return
    }
    fun edit(value: FoodDraft) = onEvent(FoodEvent.Edit(value))
    val scanCode = draft.barcode.takeIf { state.scanOutcome != null }
    var labelOpen by rememberSaveable(draft.id, draft.barcode) { mutableStateOf(false) }
    if (labelOpen) {
        LabelEntryScreen(draft, back = { labelOpen = false }, apply = {
            edit(it)
            labelOpen = false
        }, modifier)
        return
    }
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(scanCode) {
        if (scanCode != null && draft.name.isBlank()) {
            withFrameNanos { }
            nameFocus.requestFocus()
        }
    }
    Scaffold(modifier = modifier, containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).imePadding().padding(horizontal = 20.dp)) {
            ScreenHeader(
                title = if (state.recipe != null) "Ингредиент" else if (draft.id == null) "Новая запись" else "Изменить запись",
                onBack = { onEvent(if (state.confirmingDelete) FoodEvent.CancelDelete else FoodEvent.Close) },
            )
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.recipe == null) {
                    FoodMealChips(draft.meal) { edit(draft.copy(meal = it)) }
                }
                if (scanCode != null && state.scanOutcome != null) {
                    ScanResultCard(scanCode, state.scanOutcome)
                }
                if (draft.id != null && !state.confirmingDelete) {
                    TextButton(onClick = { onEvent(FoodEvent.AskDelete) }) {
                        Text("Удалить запись", color = MaterialTheme.colorScheme.error)
                    }
                }
                if (state.confirmingDelete) {
                    Text("Удалить запись «${draft.name}»?", style = MaterialTheme.typography.titleMedium)
                    Row {
                        TextButton(onClick = { onEvent(FoodEvent.CancelDelete) }) { Text("Оставить") }
                        TextButton(onClick = { onEvent(FoodEvent.Delete) }) {
                            Text("Удалить", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                if (draft.id == null && draft.barcode == null && (state.recipe != null || state.addingMeal == null)) {
                    TextButton(onClick = { onEvent(FoodEvent.BrowseFoods) }) {
                        Text("Найти продукт")
                    }
                }
                if (state.recipe != null) TextButton(onClick = { onEvent(FoodEvent.Scan) }) { Text("Сканировать штрихкод") }
                DiaryTextField(draft.name, { edit(draft.copy(name = it)) }, Modifier.fillMaxWidth().focusRequester(nameFocus),
                    label = { Text("Название") }, singleLine = true)
                if (state.recipe == null) VenueEditorFields(draft, state.venues, state.busy, onEvent)
                if (scanCode == null && draft.barcode != null && state.hint.isNotBlank()) Text(state.hint, style = MaterialTheme.typography.bodySmall)
                if (state.recipe == null) {
                    DiaryTextField(draft.mealTime, { edit(draft.copy(mealTime = it)) }, Modifier.fillMaxWidth(),
                        label = { Text("Время еды") }, placeholder = { Text("ЧЧ:ММ") }, singleLine = true,
                        isError = !validMealTime(draft.mealTime), supportingText = { Text("Можно оставить пустым") })
                }
                Text(if (draft.weighted) "КБЖУ на 100 г" else "КБЖУ за порцию",
                    style = MaterialTheme.typography.titleMedium)
                if (draft.barcode == null && state.recipe == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DiaryFilterChip(selected = !draft.weighted, label = { Text("За порцию") },
                        onClick = { if (draft.weighted) edit(draft.copy(weighted = false, energy = "", macros = Macros())) })
                    DiaryFilterChip(selected = draft.weighted, label = { Text("На 100 г") },
                        onClick = { if (!draft.weighted) edit(draft.copy(weighted = true, energy = "", macros = Macros())) })
                }
                if (draft.weighted) PortionAmountInput(draft, if (state.recipe == null) "Вес порции, г" else "Вес ингредиента, г", true, ::edit)
                if (draft.weighted && state.recipe == null) {
                    TextButton(onClick = { labelOpen = true }, enabled = !state.busy) { Text("Ввести с этикетки") }
                }
                Text("Если значение неизвестно, оставьте поле пустым", style = MaterialTheme.typography.bodySmall)
                key(draft.id, draft.weighted) {
                    NutritionAmountField(if (draft.weighted) "Ккал на 100 г" else "Ккал на порцию", draft.energy, NutrientKind.KCAL) {
                        edit(draft.copy(energy = it))
                    }
                    NutritionAmountField("Белки, г", draft.macros.protein, NutrientKind.PROTEIN) { edit(draft.copy(macros = draft.macros.copy(protein = it))) }
                    NutritionAmountField("Жиры, г", draft.macros.fat, NutrientKind.FAT) { edit(draft.copy(macros = draft.macros.copy(fat = it))) }
                    NutritionAmountField("Углеводы, г", draft.macros.carbs, NutrientKind.CARBS) { edit(draft.copy(macros = draft.macros.copy(carbs = it))) }
                }
                if (draft.calories != null) Text(nutrientSummary(macros = draft.portionMacros, prefix = "БЖУ порции · "))
                if (draft.weighted) draft.calories?.let { Text(nutrientSummary("${it.display()} ккал", prefix = "В порции: ")) }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            }
            GlassButton({ onEvent(FoodEvent.Save) }, LocalDiaryAccents.current.kcal,
                Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 52.dp),
                draft.calories != null && !state.confirmingDelete && !state.busy, GlassButtonStyle.Liquid) {
                Text("Сохранить")
            }
        }
    }
}

private fun String.shortNutritionAmount() = amount()?.roundedNutrition(2) ?: this

@Composable
private fun NutritionAmountField(label: String, value: String, nutrient: NutrientKind, change: (String) -> Unit) {
    var edited by rememberSaveable { mutableStateOf(false) }
    // Пока поле не тронули, округление касается только отображения.
    NutrientField(label, if (edited) value else value.shortNutritionAmount(), nutrient) {
        edited = true
        change(it)
    }
}

@Composable
internal fun AmountField(label: String, value: String, enabled: Boolean, change: (String) -> Unit) {
    DiaryTextField(value, change, modifier = Modifier.fillMaxWidth(), enabled = enabled,
        singleLine = true, label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}

@Preview(locale = "ru", showBackground = true)
@Composable
private fun DiaryPreview() {
    DiaryTheme(ThemeMode.SYSTEM) {
        FoodContent(FoodUiState(day = LocalDate.of(2026, 11, 20), loaded = true, rows = listOf(
            FoodEntry(1, "Овсяная каша", "140", "200", BigDecimal("280")),
            FoodEntry(2, "Йогурт", "90", "150", BigDecimal("135")),
            FoodEntry(3, "Творог с ягодами", "300", "", BigDecimal("300"))
        )), {})
    }
}
