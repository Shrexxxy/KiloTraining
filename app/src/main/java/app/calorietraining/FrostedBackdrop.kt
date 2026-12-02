package app.calorietraining

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

private val FrostRadius = 24.dp
internal val LocalFoodBackdrop = staticCompositionLocalOf<FrostedBackdrop?> { null }

internal fun frostOpacity(dark: Boolean): Float = if (dark) .60f else .54f

@Composable
internal fun rememberFrostedBackdrop(): FrostedBackdrop? {
    val sdk = Build.VERSION.SDK_INT
    if (sdk < Build.VERSION_CODES.S) return null
    val source = rememberGraphicsLayer()
    return remember(source, sdk) { FrostedBackdrop(source, refreshAndroid12 = sdk == Build.VERSION_CODES.S) }
}

internal class FrostedBackdrop(private val source: GraphicsLayer, private val refreshAndroid12: Boolean) {
    private var origin by mutableStateOf(Offset.Unspecified)
    private var sourceSize by mutableStateOf(IntSize.Zero)

    val recording = Modifier.onGloballyPositioned {
        origin = it.positionInRoot()
        sourceSize = it.size
    }.drawWithContent {
        if (drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            source.record { this@drawWithContent.drawContent() }
            drawLayer(source)
        } else {
            drawContent()
        }
    }

    @Composable
    fun glass(
        shape: Shape,
        background: FrostedBackdrop? = null,
        fallback: Color = Color.Transparent,
        sourceLayout: () -> Any? = { null },
    ): Modifier {
        val blur = rememberGraphicsLayer()
        var position by remember { mutableStateOf(Offset.Unspecified) }
        val refresh = if (refreshAndroid12) Android12FrostRefresh else Modifier
        return refresh.onGloballyPositioned { position = it.positionInRoot() }.drawWithCache {
            // Список может переместить свои слои, не перезаписывая слой-источник.
            sourceLayout()
            val sourceOrigin = origin
            val glassOrigin = position
            if (sourceOrigin == Offset.Unspecified || glassOrigin == Offset.Unspecified) {
                return@drawWithCache onDrawWithContent { drawContent() }
            }
            val offset = glassOrigin - sourceOrigin
            val backgroundOrigin = background?.origin ?: Offset.Unspecified
            val radius = FrostRadius.toPx()
            // Запас нужен ядру размытия у края, но за контур стекла результат не выходит.
            val padding = 2 * radius
            val left = floor(offset.x - padding).toInt().coerceAtLeast(0)
            val top = floor(offset.y - padding).toInt().coerceAtLeast(0)
            val right = ceil(offset.x + size.width + padding).toInt().coerceAtMost(sourceSize.width)
            val bottom = ceil(offset.y + size.height + padding).toInt().coerceAtMost(sourceSize.height)
            if (left >= right || top >= bottom) return@drawWithCache onDrawWithContent { drawContent() }

            val outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
            val effect = BlurEffect(radius, radius, TileMode.Clamp)
            val sampleSize = IntSize(right - left, bottom - top)
            onDrawWithContent {
                if (drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                    if (refreshAndroid12) {
                        blur.renderEffect = null
                        blur.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                    } else {
                        blur.renderEffect = effect
                    }
                    blur.record(size = sampleSize) {
                        if (background != null && backgroundOrigin.isSpecified) {
                            val shift = backgroundOrigin - sourceOrigin
                            translate(shift.x - left, shift.y - top) { drawLayer(background.source) }
                        } else if (fallback != Color.Transparent) {
                            drawRect(fallback)
                        }
                        translate(-left.toFloat(), -top.toFloat()) { drawLayer(source) }
                    }
                    clipPath(outline) {
                        translate(left - offset.x, top - offset.y) { drawLayer(blur) }
                    }
                }
                drawContent()
            }
        }
    }
}

private data object Android12FrostRefresh : ModifierNodeElement<Android12FrostRefreshNode>() {
    override fun create() = Android12FrostRefreshNode()
    override fun update(node: Android12FrostRefreshNode) = Unit
    override fun InspectorInfo.inspectableProperties() { name = "android12FrostRefresh" }
}

private class Android12FrostRefreshNode : Modifier.Node(), DrawModifierNode {
    private var observer: ObserverHandle? = null

    override fun onAttach() {
        val frames = Channel<Unit>(Channel.CONFLATED)
        // Android 12 может сохранить размытие, когда прокрутка меняет только дочерние слои.
        observer = Snapshot.registerApplyObserver { _, _ -> frames.trySend(Unit) }
        coroutineScope.launch { for (change in frames) invalidateDraw() }
    }

    override fun onDetach() {
        observer?.dispose()
        observer = null
    }

    override fun ContentDrawScope.draw() = drawContent()
}
