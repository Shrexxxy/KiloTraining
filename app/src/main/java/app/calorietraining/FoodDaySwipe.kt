package app.calorietraining

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

@Composable
internal fun Modifier.foodDaySwipe(onSwipe: (Long) -> Unit): Modifier {
    val callback = rememberUpdatedState(onSwipe)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.type != PointerType.Touch) return@awaitEachGesture
            val velocity = VelocityTracker()
            velocity.addPosition(down.uptimeMillis, down.position)
            var dragging = false
            while (true) {
                // В основном проходе вложенный список первым получает движение пальца.
                val change = awaitPointerEvent().changes.singleOrNull() ?: return@awaitEachGesture
                if (change.id != down.id || change.isConsumed) return@awaitEachGesture
                val offset = change.position - down.position
                val horizontal = abs(offset.x) > 1.5f * abs(offset.y)
                if (!change.pressed) {
                    if (dragging && horizontal) {
                        velocity.addPosition(change.uptimeMillis, change.position)
                        val speed = velocity.calculateVelocity().x
                        val fling = abs(offset.x) >= 32.dp.toPx() &&
                            abs(speed) >= 1000.dp.toPx() && offset.x * speed > 0
                        if (abs(offset.x) >= size.width * .25f || fling) {
                            change.consume()
                            callback.value(if (offset.x < 0) 1L else -1L)
                        }
                    }
                    return@awaitEachGesture
                }
                velocity.addPosition(change.uptimeMillis, change.position)
                if (!dragging && offset.getDistance() > viewConfiguration.touchSlop) {
                    if (!horizontal) return@awaitEachGesture
                    dragging = true
                }
                if (dragging) change.consume()
            }
        }
    }
}

@Composable
internal fun Modifier.foodDaySlide(day: LocalDate): Modifier {
    val previous = remember { mutableStateOf(day) }
    val slide = remember { Animatable(0f) }
    LaunchedEffect(day) {
        val direction = day.compareTo(previous.value).coerceIn(-1, 1)
        previous.value = day
        if (direction != 0 && coroutineContext[MotionDurationScale]?.scaleFactor != 0f) {
            slide.snapTo(direction.toFloat())
            slide.animateTo(0f, tween(160, easing = LinearOutSlowInEasing))
        } else {
            slide.snapTo(0f)
        }
    }
    return clipToBounds().graphicsLayer { translationX = slide.value * 24.dp.toPx() }
}
