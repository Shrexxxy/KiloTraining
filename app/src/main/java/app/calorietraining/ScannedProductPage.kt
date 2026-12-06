package app.calorietraining

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.math.BigDecimal

/** Исходы поиска, при которых данные с упаковки вводит человек. */
internal val packageOutcomes = setOf(ScanOutcome.MISSING, ScanOutcome.NO_ENERGY, ScanOutcome.UNAVAILABLE)

private val weightChips = listOf("30", "60", "100", "150")
private const val DefaultWeight = "100"

/** Страница ввода товара со штрихкодом, которого нет ни в одном каталоге: данные с упаковки таблицей. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScannedProductPage(draft: FoodDraft, state: FoodUiState, onEvent: (FoodEvent) -> Unit, modifier: Modifier = Modifier) {
    val code = requireNotNull(draft.barcode)
    val outcome = requireNotNull(state.scanOutcome)
    val recipe = state.recipe != null
    // Вес по умолчанию подставляется в черновик при первой правке; до неё страница показывает его сама.
    val shown = draft.copy(weighted = true, grams = draft.grams.ifBlank { DefaultWeight })
    fun edit(value: FoodDraft) = onEvent(FoodEvent.Edit(value))
    var labelOpen by rememberSaveable(draft.id, draft.barcode) { mutableStateOf(false) }
    if (labelOpen) {
        LabelEntryScreen(shown, back = { labelOpen = false }, apply = {
            edit(it)
            labelOpen = false
        }, modifier)
        return
    }
    var mealSheet by rememberSaveable { mutableStateOf(false) }
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(code) {
        if (draft.name.isBlank()) {
            androidx.compose.runtime.withFrameNanos { }
            nameFocus.requestFocus()
        }
    }
    val colors = MaterialTheme.colorScheme
    Scaffold(modifier = modifier, containerColor = Color.Transparent, contentColor = colors.onSurface) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).imePadding().padding(horizontal = 20.dp)) {
            ScreenHeader(if (recipe) "Новый ингредиент" else "Новый продукт", onBack = { onEvent(FoodEvent.Close) })
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CodePlate(code, outcome, state.busy) { onEvent(FoodEvent.Barcode(code)) }
                DiaryTextField(shown.name, { edit(shown.copy(name = it)) }, Modifier.fillMaxWidth().focusRequester(nameFocus),
                    label = { Text("Название с упаковки") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next))
                NutritionTable(shown, ::edit)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { labelOpen = true }, enabled = !state.busy) {
                        Text("Ввести с этикетки", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { onEvent(FoodEvent.BrowseFoods) }, enabled = !state.busy) {
                        Text("Найти по названию", style = MaterialTheme.typography.bodySmall)
                    }
                }
                WeightBlock(shown, if (recipe) "Вес ингредиента" else "Съели", ::edit)
                if (!recipe) MealRow(shown) { mealSheet = true }
                state.error?.let { Text(it, color = colors.error) }
            }
            ScannedFooter(shown, state.busy, onSave = {
                // Вес по умолчанию попадает в черновик; пустое БЖУ в базе остаётся пустым.
                edit(shown)
                onEvent(FoodEvent.Save)
            })
        }
    }
    if (mealSheet) MealSheet(shown, state, onEvent, onDismiss = { mealSheet = false })
}

private fun Macros.filledWithZero() = Macros(protein.ifBlank { "0" }, fat.ifBlank { "0" }, carbs.ifBlank { "0" })

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CodePlate(code: String, outcome: ScanOutcome, busy: Boolean, retry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val note = when (outcome) {
        ScanOutcome.NO_ENERGY -> "в каталоге без калорий"
        ScanOutcome.UNAVAILABLE -> "каталог недоступен"
        else -> "нет в каталогах"
    }
    // На крупном шрифте текст о каталоге уходит под цифры, а не сжимается в узкий столбец.
    FlowRow(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.onSurfaceVariant.copy(alpha = .14f))
        .padding(horizontal = 12.dp, vertical = 4.dp), itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("▮▯▮", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Text(code, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
        Text("· $note", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        if (outcome == ScanOutcome.UNAVAILABLE) {
            TextButton(onClick = retry, enabled = !busy) { Text("Повторить поиск", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun NutritionTable(draft: FoodDraft, edit: (FoodDraft) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val nutrients = LocalNutrientColors.current
    val unitWidthPx = rememberTextMeasurer().measure("ккал", style = MaterialTheme.typography.bodySmall).size.width
    val unitWidth = with(LocalDensity.current) { unitWidthPx.toDp() }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(BorderStroke(1.dp, colors.outlineVariant), RoundedCornerShape(16.dp))) {
        Row(Modifier.fillMaxWidth().background(colors.onSurface.copy(alpha = .05f)).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Пищевая ценность", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            Text("на 100 г", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, softWrap = false)
        }
        TableRow("Энергия", "ккал", unitWidth, draft.energy, nutrients.kcal, "kcal", big = true) { edit(draft.copy(energy = it)) }
        TableRow("Белки", "г", unitWidth, draft.macros.protein, nutrients.protein, "protein") { edit(draft.copy(macros = draft.macros.copy(protein = it))) }
        TableRow("Жиры", "г", unitWidth, draft.macros.fat, nutrients.fat, "fat") { edit(draft.copy(macros = draft.macros.copy(fat = it))) }
        TableRow("Углеводы", "г", unitWidth, draft.macros.carbs, nutrients.carbs, "carbs") { edit(draft.copy(macros = draft.macros.copy(carbs = it))) }
    }
}

@Composable
private fun TableRow(label: String, unit: String, unitWidth: Dp, value: String, color: Color, tag: String, big: Boolean = false,
    change: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    HorizontalDivider(color = colors.outlineVariant)
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(8.dp).background(color, CircleShape))
            Text(label, style = if (big) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                fontWeight = if (big) FontWeight.Bold else FontWeight.Normal)
        }
        NumberField(value, color, "field-$tag", "$label, $unit", Modifier.width(88.dp),
            if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, TextAlign.End, ImeAction.Next, change)
        Text(unit, Modifier.width(unitWidth), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
            maxLines = 1, softWrap = false)
    }
}

@Composable
internal fun NumberField(value: String, accent: Color, tag: String, description: String, modifier: Modifier,
    style: androidx.compose.ui.text.TextStyle, align: TextAlign, ime: ImeAction, change: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val text = style.copy(color = colors.onSurface, fontWeight = FontWeight.Bold, textAlign = align)
    BasicTextField(value, change, modifier.testTag(tag).semantics { contentDescription = description }
        .onFocusChanged { focused = it.isFocused },
        textStyle = text, singleLine = true, cursorBrush = SolidColor(accent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ime),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().heightIn(min = 40.dp)
                .clip(RoundedCornerShape(10.dp)).background(colors.onSurface.copy(alpha = .06f))
                .border(if (focused) 2.dp else 1.dp, if (focused) accent else colors.outlineVariant, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                inner()
            }
        })
}

@Composable
private fun WeightBlock(draft: FoodDraft, title: String, edit: (FoodDraft) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).border(BorderStroke(1.dp, colors.outlineVariant), RoundedCornerShape(18.dp))
        .padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("вес порции", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            NumberField(draft.grams, LocalDiaryAccents.current.kcal, "field-grams", "Вес, г", Modifier.width(92.dp),
                MaterialTheme.typography.titleMedium, TextAlign.Center, ImeAction.Done) { edit(draft.copy(grams = it)) }
            Text("г", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            weightChips.forEach { grams ->
                val selected = draft.grams.trim() == grams
                Surface(Modifier.weight(1f), shape = RoundedCornerShape(10.dp),
                    color = if (selected) colors.onSurfaceVariant.copy(alpha = .24f) else Color.Transparent,
                    border = BorderStroke(1.dp, if (selected) colors.onSurfaceVariant else colors.outlineVariant)) {
                    Box(Modifier.testTag("weight-chip-$grams")
                        .selectable(selected = selected, role = Role.RadioButton, onClick = { edit(draft.copy(grams = grams)) })
                        .heightIn(min = 36.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                        Text(grams, style = MaterialTheme.typography.labelLarge,
                            color = if (selected) colors.onSurface else colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun MealRow(draft: FoodDraft, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(BorderStroke(1.dp, colors.outlineVariant), RoundedCornerShape(14.dp))
        .clickable(role = Role.Button, onClick = open).heightIn(min = 44.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(listOf(draft.meal.label, draft.mealTime).filter(String::isNotBlank).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium)
        Text("изменить", style = MaterialTheme.typography.bodySmall, color = LocalDiaryAccents.current.kcal)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MealSheet(draft: FoodDraft, state: FoodUiState, onEvent: (FoodEvent) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Когда и где", style = MaterialTheme.typography.titleMedium)
            FoodMealChips(draft.meal) { onEvent(FoodEvent.Edit(draft.copy(meal = it))) }
            DiaryTextField(draft.mealTime, { onEvent(FoodEvent.Edit(draft.copy(mealTime = it))) }, Modifier.fillMaxWidth(),
                label = { Text("Время еды") }, placeholder = { Text("ЧЧ:ММ") }, singleLine = true,
                isError = !validMealTime(draft.mealTime), supportingText = { Text("Можно оставить пустым") })
            VenueEditorFields(draft, state.venues, state.busy, onEvent)
            TextButton(onClick = onDismiss, Modifier.align(Alignment.End)) { Text("Готово") }
        }
    }
}

@Composable
private fun ScannedFooter(draft: FoodDraft, busy: Boolean, onSave: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val weight = draft.grams.amount()?.takeIf { it.signum() > 0 }
    val energy = draft.energy.amount()
    val total: BigDecimal? = if (energy != null && weight != null) (energy * weight).movePointLeft(2) else null
    val hint = when {
        draft.name.isBlank() || energy == null -> "Заполните название и энергию"
        weight == null -> "Укажите вес порции"
        !draft.macros.valid -> "Проверьте белки, жиры и углеводы"
        !validMealTime(draft.mealTime) -> "Проверьте время еды"
        else -> draft.macros.filledWithZero().forPortion(weight.movePointLeft(2)).let {
            "В порции · Б ${it.protein} · Ж ${it.fat} · У ${it.carbs}"
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Text(hint, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Text("${(draft.calories ?: total)?.display() ?: "—"} ккал", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        GlassButton(onSave, LocalDiaryAccents.current.kcal, Modifier.fillMaxWidth().heightIn(min = 52.dp),
            draft.calories != null && !busy, GlassButtonStyle.Liquid) { Text("Сохранить") }
    }
}
