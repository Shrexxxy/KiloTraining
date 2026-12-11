package app.calorietraining

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

@Composable
internal fun ScreenHeader(
    title: String,
    onBack: () -> Unit,
    backEnabled: Boolean = true,
    subtitle: String? = null,
    handleSystemBack: Boolean = true,
    singleLine: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    BackHandler(enabled = handleSystemBack) { if (backEnabled) onBack() }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DateArrow(R.drawable.ic_chevron_left, "Назад", backEnabled, onBack)
        Column(Modifier.weight(1f)) {
            val compact = singleLine && LocalDensity.current.fontScale <= 1.4f
            Text(title, style = if (singleLine) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold, maxLines = if (compact) 1 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        actions()
    }
}

@Composable
internal fun CompactControlLabel(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    if (density.fontScale <= 1.4f) content()
    else CompositionLocalProvider(LocalDensity provides Density(density.density, 1.4f), content = content)
}
