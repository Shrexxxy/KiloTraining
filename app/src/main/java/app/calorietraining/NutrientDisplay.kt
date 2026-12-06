package app.calorietraining

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

internal enum class NutrientKind(val tag: String, val color: (NutrientColors) -> Color) {
    KCAL("kcal", NutrientColors::kcal),
    PROTEIN("protein", NutrientColors::protein),
    FAT("fat", NutrientColors::fat),
    CARBS("carbs", NutrientColors::carbs),
}

@Composable
internal fun NutrientLabel(nutrient: NutrientKind, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val color = nutrient.color(LocalNutrientColors.current)
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(8.dp).background(color, CircleShape).testTag("nutrient-dot-${nutrient.tag}"))
        content()
    }
}

@Composable
internal fun NutrientField(
    label: String,
    value: String,
    nutrient: NutrientKind,
    modifier: Modifier = Modifier.fillMaxWidth(),
    keyboardType: KeyboardType = KeyboardType.Decimal,
    isError: Boolean = false,
    supportingText: (@Composable () -> Unit)? = null,
    onValueChange: (String) -> Unit,
) {
    DiaryTextField(value, onValueChange, modifier, label = { NutrientLabel(nutrient) { Text(label) } },
        singleLine = true, isError = isError, supportingText = supportingText,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        cursorColor = nutrient.color(LocalNutrientColors.current))
}

internal fun Macros.filledWithZero() = Macros(protein.ifBlank { "0" }, fat.ifBlank { "0" }, carbs.ifBlank { "0" })

@Composable
internal fun nutrientSummary(
    energy: String? = null,
    macros: Macros? = null,
    prefix: String = "",
    suffix: String = "",
    showGrams: Boolean = true,
    energyStyle: SpanStyle = SpanStyle(),
): AnnotatedString {
    val colors = LocalNutrientColors.current
    return buildAnnotatedString {
        append(prefix)
        if (energy != null) {
            withStyle(energyStyle.copy(color = colors.kcal)) { append(energy) }
            if (macros != null) append(" · ")
        }
        macros?.let {
            val (protein, fat, carbs) = it.labelParts(showGrams)
            withStyle(SpanStyle(color = colors.protein)) { append(protein) }
            append(" · ")
            withStyle(SpanStyle(color = colors.fat)) { append(fat) }
            append(" · ")
            withStyle(SpanStyle(color = colors.carbs)) { append(carbs) }
        }
        append(suffix)
    }
}
