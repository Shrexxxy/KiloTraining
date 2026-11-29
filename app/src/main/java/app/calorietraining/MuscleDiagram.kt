package app.calorietraining

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Часть фигуры, которая показывается. */
internal enum class FigurePart { Whole, Upper, Lower }

private const val ImageWidth = 487f
private const val ImageHeight = 978f
private const val UpperEnd = 0.52f
private const val LowerStart = 0.42f
private val shoulderArea = Rect(95f, 165f, 180f, 275f)
private val maxZoomHeight = 140.dp
private const val ZoomFactor = 2.5f

/** При `fitToMuscles` фигура обрезается: верх, если нет мышц ног; низ, если есть только они. */
@Composable
internal fun MuscleDiagram(technique: ExerciseTechnique, primary: Color, secondary: Color, fitToMuscles: Boolean = false) {
    val names = technique.primary.joinToString { it.label }
    val all = technique.primary + technique.secondary
    val part = when {
        !fitToMuscles -> FigurePart.Whole
        all.none { it in legMuscles } -> FigurePart.Upper
        all.all { it in legMuscles } -> FigurePart.Lower
        else -> FigurePart.Whole
    }
    MuscleDiagram("Основные мышцы: $names. Вид спереди и сзади.", part) { muscle ->
        when (muscle) {
            in technique.primary -> primary
            in technique.secondary -> secondary
            else -> Color.Transparent
        }
    }
}

@Composable
internal fun MuscleDiagram(description: String, part: FigurePart = FigurePart.Whole, figureHeight: Dp = 260.dp, showCaptions: Boolean = true, fill: (Muscle) -> Color) {
    val outline = MaterialTheme.colorScheme.onSurfaceVariant
    val context = LocalContext.current.applicationContext
    val colors = Muscle.entries.map(fill)
    val frontFill = remember(colors) { MuscleMap.fillImage(context, BodyView.Front) { colors[it.ordinal] } }
    val backFill = remember(colors) { MuscleMap.fillImage(context, BodyView.Back) { colors[it.ordinal] } }
    val withDeltoids = deltoids.any { colors[it.ordinal].alpha > 0f }
    val source = when (part) {
        FigurePart.Whole -> Rect(0f, 0f, ImageWidth, ImageHeight)
        FigurePart.Upper -> Rect(0f, 0f, ImageWidth, ImageHeight * UpperEnd)
        FigurePart.Lower -> Rect(0f, ImageHeight * LowerStart, ImageWidth, ImageHeight)
    }
    BoxWithConstraints {
        val column = (maxWidth - 8.dp) / 2
        val scale = if (part == FigurePart.Whole) minOf(column / ImageWidth, figureHeight / ImageHeight) else column / ImageWidth
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().testTag(when (part) {
                    FigurePart.Upper -> "muscle-figure-upper"
                    FigurePart.Lower -> "muscle-figure-lower"
                    FigurePart.Whole -> "muscle-figure-full"
                }).semantics { contentDescription = description },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val canvas = if (part == FigurePart.Whole) Modifier.fillMaxWidth().height(figureHeight)
                    else Modifier.fillMaxWidth().aspectRatio(source.width / source.height)
                Figure("Спереди", BodyView.Front, frontFill, source, outline, canvas, FilterQuality.Low, showCaptions, Modifier.weight(1f))
                Figure("Сзади", BodyView.Back, backFill, source, outline, canvas, FilterQuality.Low, showCaptions, Modifier.weight(1f))
            }
            if (withDeltoids) {
                val zoom = minOf(maxZoomHeight, scale * shoulderArea.height * ZoomFactor)
                Row(Modifier.fillMaxWidth().testTag("muscle-shoulder-zoom"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val canvas = Modifier.fillMaxWidth().height(zoom)
                    Figure("Плечо спереди", BodyView.Front, frontFill, shoulderArea, outline, canvas, FilterQuality.High, showCaptions, Modifier.weight(1f))
                    Figure("Плечо сзади", BodyView.Back, backFill, shoulderArea, outline, canvas, FilterQuality.High, showCaptions, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Figure(
    caption: String,
    view: BodyView,
    fillImage: ImageBitmap,
    source: Rect,
    outline: Color,
    canvasModifier: Modifier,
    quality: FilterQuality,
    showCaption: Boolean,
    modifier: Modifier,
) {
    val lines = ImageBitmap.imageResource(view.lines)
    val body = ImageBitmap.imageResource(view.body)
    val tint = remember(outline) { ColorFilter.tint(outline) }
    val layerPaint = remember { Paint() }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(canvasModifier) {
            val factor = minOf(size.width / source.width, size.height / source.height)
            val left = (size.width - source.width * factor) / 2f
            val top = (size.height - source.height * factor) / 2f
            translate(left, top) {
                scale(factor, factor, Offset.Zero) {
                    translate(-source.left, -source.top) {
                        clipRect(source.left, source.top, source.right, source.bottom) {
                            // Отдельный слой ограничивает действие силуэта заливкой мышц.
                            drawContext.canvas.withSaveLayer(source, layerPaint) {
                                drawImage(fillImage, filterQuality = quality)
                                drawImage(body, blendMode = BlendMode.DstIn, filterQuality = quality)
                            }
                            drawImage(lines, colorFilter = tint, filterQuality = quality)
                        }
                    }
                }
            }
        }
        if (showCaption) Text(caption, style = MaterialTheme.typography.labelMedium, color = outline)
    }
}

private val deltoids = listOf(Muscle.FrontDelts, Muscle.SideDelts, Muscle.RearDelts)

private val legMuscles = setOf(
    Muscle.Abductors, Muscle.Adductors, Muscle.Calves, Muscle.Glutes, Muscle.Hamstrings, Muscle.Quadriceps,
)
