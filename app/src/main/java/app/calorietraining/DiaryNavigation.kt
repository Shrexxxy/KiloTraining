package app.calorietraining

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.delay
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos

private const val TimerPulsePeriodMs = 2000
private val NavigationBottomMargin = 16.dp
internal val DiaryNavigationClearance = 80.dp + NavigationBottomMargin
internal val LocalDiaryNavigationClearance = staticCompositionLocalOf { 0.dp }

/** Цвета меню зависят от вкладки; считаются снаружи фона раздела, чтобы индикатор не менял цвет вместе с ним. */
@Composable
internal fun navigationScheme(tab: String): ColorScheme =
    if (tab == "Тренировки") trainingColorScheme(
        MaterialTheme.colorScheme, diaryAccents(LocalDiaryDark.current, training = true), LocalDiaryDark.current,
    ) else if (tab == "Питание") foodScheme(MaterialTheme.colorScheme, LocalDiaryDark.current) else MaterialTheme.colorScheme

/** Нижнее меню дневника; у вкладки «Тренировки» при идущей тренировке вместо подписи таймер. */
@Composable
internal fun DiaryNavigationBar(
    tab: String,
    workout: WorkoutState,
    navScheme: ColorScheme = navigationScheme(tab),
    modifier: Modifier = Modifier,
    backdrop: FrostedBackdrop? = null,
    onSelect: (String) -> Unit,
) {
    val training = tab == "Тренировки"
    val active = workout.activeWorkout?.takeIf { it.startedAt != null }
    val accents = diaryAccents(LocalDiaryDark.current, training = true)
    val glass = backdrop?.glass(CircleShape) ?: Modifier
    val opacity = if (backdrop == null) .94f else frostOpacity(LocalDiaryDark.current)
    val sideMargin = if (LocalDensity.current.fontScale > 1.4f) 4.dp else 14.dp
    Box(modifier.navigationBarsPadding().padding(horizontal = sideMargin).padding(bottom = NavigationBottomMargin)) {
        Box(Modifier.matchParentSize().glassCapsuleShadow())
        NavigationBar(
            modifier = Modifier.testTag("diary-navigation").then(glass).then(glassCapsuleSurface(opacity = opacity)),
            windowInsets = WindowInsets(0),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
        ) {
            listOf("Главная" to R.drawable.ic_nav_home, "Питание" to R.drawable.ic_nav_food, "Тренировки" to R.drawable.ic_nav_workout,
                "Профиль" to R.drawable.ic_nav_profile).forEach { (title, icon) ->
                val running = if (title == "Тренировки") active else null
                val seconds = running?.let { elapsedSeconds(it, workout.clock) } ?: 0L
                NavigationBarItem(selected = tab == title, onClick = { onSelect(title) },
                    modifier = if (running == null) Modifier else Modifier.semantics {
                        contentDescription = "Тренировки, идёт ${minutesPhrase(seconds / 60)}"
                    },
                    icon = { Icon(painterResource(icon), contentDescription = null) },
                    label = {
                        val modifier = if (running == null) Modifier else {
                            val pulseTime by rememberInfiniteTransition(label = "Пульс таймера").animateFloat(
                                initialValue = 0f,
                                targetValue = TimerPulsePeriodMs.toFloat(),
                                animationSpec = infiniteRepeatable(tween(TimerPulsePeriodMs, easing = LinearEasing)),
                                label = "Время пульса",
                            )
                            Modifier.testTag("nav-workout-timer").graphicsLayer { alpha = pulseAlpha(pulseTime) }
                        }
                        CompactControlLabel {
                            Text(if (running == null) title else formatRestElapsed(seconds),
                                modifier = modifier,
                                color = if (running == null) Color.Unspecified else accents.workout,
                                style = MaterialTheme.typography.labelSmall, fontSize = 10.sp,
                                letterSpacing = 0.sp, maxLines = 1, softWrap = false)
                        }
                    },
                    colors = NavigationBarItemDefaults.colors(indicatorColor = navScheme.primary.copy(alpha = .12f),
                        selectedIconColor = navScheme.onPrimaryContainer,
                        selectedTextColor = if (training) navScheme.primary else NavigationBarItemDefaults.colors().selectedTextColor))
            }
        }
    }
}

/** Прозрачность таймера в зависимости от времени в миллисекундах. */
internal fun pulseAlpha(ms: Float): Float =
    (0.725 + 0.275 * cos(2 * PI * (ms % TimerPulsePeriodMs) / TimerPulsePeriodMs)).toFloat()

/** Секунды с начала тренировки; обновляются раз в секунду по часам состояния. */
@Composable
private fun elapsedSeconds(workout: Workout, clock: Clock): Long {
    val start = workout.startedAt ?: return 0
    val seconds by produceState(Duration.between(start, LocalDateTime.now(clock)).seconds.coerceAtLeast(0), start, clock) {
        while (true) {
            value = Duration.between(start, LocalDateTime.now(clock)).seconds.coerceAtLeast(0)
            delay(1000)
        }
    }
    return seconds
}

private fun minutesPhrase(minutes: Long): String {
    val word = when {
        minutes % 100 in 11..14 -> "минут"
        minutes % 10 == 1L -> "минуту"
        minutes % 10 in 2..4 -> "минуты"
        else -> "минут"
    }
    return "$minutes $word"
}
