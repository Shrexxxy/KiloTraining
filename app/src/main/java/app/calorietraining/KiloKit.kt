package app.calorietraining

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/**
 * Общие карточки и меню дневника.
 * Кнопки, тени и градиенты разделов — Glass.kt, размытие фона — FrostedBackdrop.kt.
 * Палитра, цвета КБЖУ и типографика — DiaryTheme.kt.
 * Поля и чипы — DiaryTextField.kt, ScannedProductPage.kt и DiaryFilterChip.kt.
 * Шапки — ScreenHeader.kt, ScreenTitle.kt и MealGroupHeader.kt.
 * Карточки упражнений и подходов — WorkoutCards.kt.
 */
@Composable
internal fun KiloCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val fill = kiloCardColor(LocalDiaryDark.current).copy(alpha = .82f)
    GlassFrame(modifier, onClick, enabled, MaterialTheme.shapes.large) {
        Box(Modifier.background(fill)) { content() }
    }
}

internal fun kiloCardColor(dark: Boolean): Color = if (dark) Color(0xFF181C1C) else Color.White

@Composable
internal fun KiloMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!expanded) return
    val shadowInset = 8.dp
    val insetPx = with(LocalDensity.current) { shadowInset.roundToPx() }
    val shape = MaterialTheme.shapes.large
    val fill = kiloCardColor(LocalDiaryDark.current)
    Popup(KiloMenuPosition(insetPx), onDismissRequest, PopupProperties(focusable = true)) {
        GlassFrame(Modifier.padding(shadowInset).testTag("kilo-menu"), null, true, shape) {
            Column(
                Modifier.width(IntrinsicSize.Max).background(fill).verticalScroll(rememberScrollState()).padding(6.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun KiloMenuItem(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: Painter? = null,
    value: String? = null,
    destructive: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp),
        enabled = enabled,
        leadingIcon = icon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(20.dp)) } },
        trailingIcon = value?.let { { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 1) } },
        colors = MenuDefaults.itemColors(
            textColor = if (destructive) colors.error else colors.onSurface,
            leadingIconColor = colors.onSurfaceVariant,
            trailingIconColor = colors.onSurfaceVariant,
        ),
    )
}

@Composable
internal fun KiloMenuDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
}

private data class KiloMenuPosition(val inset: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        val left = anchorBounds.left - inset
        val right = anchorBounds.right + inset - popupContentSize.width
        val horizontal = if (layoutDirection == LayoutDirection.Ltr) listOf(left, right) else listOf(right, left)
        val x = horizontal.firstOrNull { it in 0..maxX } ?: horizontal.first().coerceIn(0, maxX)
        val below = anchorBounds.bottom - inset
        val above = anchorBounds.top + inset - popupContentSize.height
        val y = listOf(below, above).firstOrNull { it in 0..maxY } ?: below.coerceIn(0, maxY)
        return IntOffset(x, y)
    }
}
