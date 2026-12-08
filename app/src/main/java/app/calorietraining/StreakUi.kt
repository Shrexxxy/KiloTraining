package app.calorietraining

import android.database.SQLException
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val FLAME = "M12 2C12 6 6 8 6 14a6 6 0 0 0 12 0c0-3-1.5-4.5-3-6 0 2-1 3-2 3 1-3 0-7-1-9z"

internal fun streakDays(days: Int): String {
    val word = when {
        days % 100 in 11..14 -> "дней"
        days % 10 == 1 -> "день"
        days % 10 in 2..4 -> "дня"
        else -> "дней"
    }
    return "$days $word"
}

private fun StreakState.caption() = when (phase) {
    StreakPhase.LIT -> "горит"
    StreakPhase.GRAY -> "серый, запись ещё не сделана"
    StreakPhase.DARK -> "погас"
}

private val streakFlame = Color(0xFFFF8A3D)

/** Огонёк и число дней в заголовке карточки «Сегодня». */
@Composable
internal fun StreakBadge(state: StreakState, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (state.phase == StreakPhase.LIT) streakFlame else scheme.onSurfaceVariant.copy(alpha = .55f)
    val path = remember { PathParser().parsePathString(FLAME).toPath() }
    Row(
        Modifier.testTag("streak-badge").semantics { contentDescription = "Огонёк: ${streakDays(state.days)}, ${state.caption()}" }
            .clickable(onClick = onClick).minimumInteractiveComponentSize().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Canvas(Modifier.size(20.dp)) {
            scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
                // Погасший огонёк рисуется только контуром.
                if (state.phase == StreakPhase.DARK) drawPath(path, tint.copy(alpha = .6f), style = Stroke(width = 1.6f))
                else drawPath(path, tint, style = Fill)
            }
        }
        Text(state.days.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            color = if (state.phase == StreakPhase.LIT) streakFlame else scheme.onSurfaceVariant)
    }
}

/** Плашка в карточке «Сегодня» в день, когда серия дошла до 7, 30 или 100. */
@Composable
internal fun StreakCongrats(days: Int) {
    Row(
        Modifier.testTag("streak-congrats").background(streakFlame.copy(alpha = .14f), MaterialTheme.shapes.medium)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("🔥")
        Text("Серия ${streakDays(days)}! Так держать", style = MaterialTheme.typography.labelMedium)
    }
}

private val russian = Locale.forLanguageTag("ru")

private fun LocalDateTime.date() = format(DateTimeFormatter.ofPattern("d MMMM", russian))

private fun LocalDateTime.time() = format(DateTimeFormatter.ofPattern("HH:mm"))

/** Окно огонька: серия, запас восстановителей и, у погасшего огонька, кнопка «Восстановить». */
@Composable
internal fun StreakDialog(state: StreakState, close: () -> Unit, restore: suspend () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val dark = state.phase == StreakPhase.DARK
    MaterialTheme(colorScheme = diaryColorScheme(LocalDiaryDark.current)) {
        AlertDialog(
            onDismissRequest = { if (!busy) close() },
            modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth(),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            title = { Text(if (dark) "Огонёк погас" else "Серия: ${streakDays(state.days)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (dark) {
                        Text("Серия до гашения: ${streakDays(state.days)}")
                        state.darkSince?.let { Text("Погас ${it.date()} в ${it.time()}") }
                        state.restoreUntil?.let { Text("Восстановить можно до ${it.date()} ${it.time()}") }
                    } else if (state.phase == StreakPhase.GRAY) {
                        Text("Сегодня записей ещё нет: серия не сгорит до конца дня")
                    }
                    Text("Восстановителей: ${state.restorers} (базовых ${state.baseLeft}, бонусных ${state.bonusLeft})")
                    if (failed) Text("Не удалось восстановить", color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                if (dark) TextButton(enabled = state.canRestore && !busy, onClick = {
                    busy = true
                    failed = false
                    scope.launch {
                        try {
                            restore()
                        } catch (_: SQLException) {
                            failed = true
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("Восстановить") }
                else TextButton(onClick = close) { Text("Закрыть") }
            },
            dismissButton = if (dark) ({ TextButton(enabled = !busy, onClick = close) { Text("Закрыть") } }) else null,
        )
    }
}
