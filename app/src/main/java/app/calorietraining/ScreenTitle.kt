package app.calorietraining

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.max

/**
 * Заголовок вкладки: один отступ и стиль для всех вкладок. Кнопка справа; если рядом с заголовком
 * не помещается (крупный шрифт), уходит на вторую строку. Её размер учитывается всегда, даже когда
 * кнопка скрыта, поэтому высота шапки не меняется при её появлении.
 */
@Composable
internal fun ScreenTitleRow(title: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Layout(
        content = {
            Text(title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
            action?.invoke()
        },
        modifier = modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val actionPlaceable = measurables.getOrNull(1)?.measure(Constraints(maxWidth = width))
        val actionWidth = actionPlaceable?.width ?: 0
        val titleMeasurable = measurables[0]
        val sameRow = titleMeasurable.maxIntrinsicWidth(Constraints.Infinity) + actionWidth <= width
        val titlePlaceable = titleMeasurable.measure(Constraints(maxWidth = if (sameRow) width - actionWidth else width))
        val minRow = 48.dp.roundToPx()
        val firstRow = max(minRow, titlePlaceable.height).let { if (sameRow) max(it, actionPlaceable?.height ?: 0) else it }
        val height = if (sameRow) firstRow else firstRow + (actionPlaceable?.height ?: 0)
        layout(width, height) {
            titlePlaceable.placeRelative(0, (firstRow - titlePlaceable.height) / 2)
            actionPlaceable?.let {
                val y = if (sameRow) (firstRow - it.height) / 2 else firstRow
                it.placeRelative(width - it.width, y)
            }
        }
    }
}
