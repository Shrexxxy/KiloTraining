package app.calorietraining

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.math.BigDecimal

/** «1 продукт», «2 продукта», «5 продуктов». */
internal fun productsCount(count: Int): String {
    val tail = count % 100
    val word = when {
        tail in 11..14 -> "продуктов"
        count % 10 == 1 -> "продукт"
        count % 10 in 2..4 -> "продукта"
        else -> "продуктов"
    }
    return "$count $word"
}

internal fun basketSummary(count: Int, calories: BigDecimal) = "${productsCount(count)} · ${calories.ringNumber()} ккал"

private fun FoodDraft.basketLine() = listOfNotNull(
    grams.takeIf { weighted && it.isNotBlank() }?.let { weight ->
        val unit = portionUnit
        val grams = "${weight.amount()?.display() ?: weight} г"
        if (unit == null) grams else "${portionQtyText} ${unit.label} ($grams)"
    },
    "${(calories ?: BigDecimal.ZERO).ringNumber()} ккал").joinToString(" · ")

/** Плашка набора приёма внизу «Добавить»: итог, раскрытие позиций и одно время еды, «Сохранить». */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BasketBar(state: FoodUiState, open: Boolean, onOpen: (Boolean) -> Unit, event: (FoodEvent) -> Unit,
    modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val invalidTime = !validMealTime(state.basketTime)
    val largeText = LocalDensity.current.fontScale > 1.4f
    val expandedHeight = if (largeText) 0.4f else 0.6f
    Surface(modifier.fillMaxWidth(), color = colors.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), tonalElevation = 3.dp) {
        Column(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
            if (open) Column(Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * expandedHeight).dp)
                .verticalScroll(rememberScrollState())) {
                DiaryTextField(state.basketTime, { event(FoodEvent.BasketTime(it)) }, Modifier.fillMaxWidth(),
                    label = { Text("Время еды") }, placeholder = { Text("ЧЧ:ММ") }, singleLine = true, isError = invalidTime,
                    supportingText = { Text(if (invalidTime) "Введите время в формате ЧЧ:ММ" else "Одно время на весь приём") })
                Column(Modifier.fillMaxWidth()) {
                    state.basket.forEachIndexed { index, item ->
                        Row(Modifier.fillMaxWidth().testTag("basket-item-$index")
                            .clickable(enabled = !state.busy, onClickLabel = "Изменить вес") { event(FoodEvent.BasketEdit(index)) }
                            .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            item.photoPath?.let {
                                VenueThumbnail(it, 40.dp, description = "Фото: ${item.name}")
                                Spacer(Modifier.width(12.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleSmall,
                                    maxLines = if (largeText) Int.MAX_VALUE else 1)
                                Text(item.basketLine(), style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant)
                            }
                            IconButton(onClick = { event(FoodEvent.BasketRemove(index)) }, enabled = !state.busy) {
                                Icon(painterResource(R.drawable.ic_close), "Убрать ${item.name}")
                            }
                        }
                    }
                }
            }
            val details: @Composable (Modifier) -> Unit = { placement ->
                Column(placement.clickable(role = Role.Button,
                    onClickLabel = if (open) "Свернуть набор" else "Показать набор") { onOpen(!open) }
                    .heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
                    // При крупном шрифте итог переносится между количеством и калориями, а не внутри них.
                    val summary = basketSummary(state.basket.size, state.basketCalories)
                    FlowRow(Modifier.clearAndSetSemantics { text = AnnotatedString(summary) },
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(productsCount(state.basket.size), style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold)
                        val calories = "${state.basketCalories.ringNumber()} ккал"
                        Text(if (largeText) calories else "· $calories", style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (open) "Свернуть" else "Время, вес, удаление", style = MaterialTheme.typography.labelLarge,
                            color = if (open) colors.primary else colors.onSurfaceVariant)
                        Icon(painterResource(R.drawable.ic_chevron_down), null,
                            Modifier.size(20.dp).rotate(if (open) 0f else 180f),
                            tint = if (open) colors.primary else colors.onSurfaceVariant)
                    }
                }
            }
            val save: @Composable (Modifier) -> Unit = { placement ->
                GlassButton({ event(FoodEvent.SaveBasket) }, LocalDiaryAccents.current.kcal,
                    placement.heightIn(min = 48.dp), !state.busy && !invalidTime, GlassButtonStyle.Liquid) {
                    Text("Сохранить")
                }
            }
            if (largeText) {
                details(Modifier.fillMaxWidth())
                save(Modifier.fillMaxWidth())
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    details(Modifier.weight(1f))
                    save(Modifier)
                }
            }
        }
    }
}

/** Выход с непустым набором: записать приём, выбросить или остаться. */
@Composable
internal fun LeaveBasketDialog(state: FoodUiState, event: (FoodEvent) -> Unit, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Сохранить приём?") },
        text = { Text(basketSummary(state.basket.size, state.basketCalories)) },
        confirmButton = {
            TextButton(onClick = { dismiss(); event(FoodEvent.SaveBasket) },
                enabled = !state.busy && validMealTime(state.basketTime)) { Text("Сохранить") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = dismiss) { Text("Отмена") }
                TextButton(onClick = { dismiss(); event(FoodEvent.DiscardBasket) }) { Text("Не сохранять") }
            }
        },
    )
}
