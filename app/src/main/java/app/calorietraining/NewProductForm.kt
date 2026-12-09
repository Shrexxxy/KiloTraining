package app.calorietraining

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp

/** Форма карточки продукта: только название, производитель, штрихкод и КБЖУ, записи в дневнике она не создаёт. */
@Composable
internal fun NewProductForm(product: MyProduct, state: FoodUiState, onEvent: (FoodEvent) -> Unit,
    modifier: Modifier = Modifier) {
    fun edit(value: MyProduct) = onEvent(FoodEvent.EditNewProduct(value))
    var portionsReady by remember { mutableStateOf(true) }
    var labelOpen by rememberSaveable(product.barcode) { mutableStateOf(false) }
    if (labelOpen) {
        val draft = FoodDraft(name = product.name, weighted = true, energy = product.energy, macros = product.macros)
        LabelEntryScreen(draft, back = { labelOpen = false }, apply = {
            edit(product.copy(energy = it.energy, macros = it.macros))
            labelOpen = false
        }, modifier)
        return
    }
    Scaffold(modifier = modifier, containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).imePadding().padding(horizontal = 20.dp)) {
            ScreenHeader("Новый продукт", onBack = { onEvent(FoodEvent.CloseNewProduct) }, backEnabled = !state.busy)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                product.barcode?.let { code ->
                    state.scanOutcome?.let { outcome ->
                        CodePlate(code, outcome, state.busy) { onEvent(FoodEvent.Barcode(code)) }
                    } ?: Text("Штрихкод $code", style = MaterialTheme.typography.bodyMedium)
                }
                DiaryTextField(product.name, { edit(product.copy(name = it)) }, Modifier.fillMaxWidth(),
                    label = { Text("Название") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                DiaryTextField(product.brand, { edit(product.copy(brand = it)) }, Modifier.fillMaxWidth(),
                    label = { Text("Производитель") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                Text(if (product.weighted) "КБЖУ на 100 г" else "КБЖУ за порцию", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DiaryFilterChip(selected = !product.weighted, label = { Text("За порцию") },
                        onClick = { if (product.weighted) edit(product.copy(weighted = false, energy = "", macros = Macros())) })
                    DiaryFilterChip(selected = product.weighted, label = { Text("На 100 г") },
                        onClick = { if (!product.weighted) edit(product.copy(weighted = true, energy = "", macros = Macros())) })
                }
                if (product.weighted) {
                    TextButton(onClick = { labelOpen = true }, enabled = !state.busy) { Text("Ввести с этикетки") }
                }
                Text("Если значение неизвестно, оставьте поле пустым", style = MaterialTheme.typography.bodySmall)
                NutrientField(if (product.weighted) "Ккал на 100 г" else "Ккал на порцию", product.energy, NutrientKind.KCAL) {
                    edit(product.copy(energy = it))
                }
                NutrientField("Белки, г", product.macros.protein, NutrientKind.PROTEIN) {
                    edit(product.copy(macros = product.macros.copy(protein = it)))
                }
                NutrientField("Жиры, г", product.macros.fat, NutrientKind.FAT) {
                    edit(product.copy(macros = product.macros.copy(fat = it)))
                }
                NutrientField("Углеводы, г", product.macros.carbs, NutrientKind.CARBS) {
                    edit(product.copy(macros = product.macros.copy(carbs = it)))
                }
                if (product.weighted) PortionListEditor(product.portions, { edit(product.copy(portions = it)) }, { portionsReady = it })
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            GlassButton({ onEvent(FoodEvent.SaveNewProduct) }, LocalDiaryAccents.current.kcal,
                Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 52.dp),
                product.fillsCard() && !state.busy && (portionsReady || !product.weighted), GlassButtonStyle.Liquid) {
                Text("Сохранить")
            }
        }
    }
}
