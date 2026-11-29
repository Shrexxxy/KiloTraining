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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** При `upperOnly` фигура обрезается по поясу, если среди мышц упражнения нет ни одной мышцы ног. */
@Composable
internal fun MuscleDiagram(technique: ExerciseTechnique, primary: Color, secondary: Color, upperOnly: Boolean = false) {
    val names = technique.primary.joinToString { it.label }
    val worksLegs = (technique.primary + technique.secondary).any { it in legMuscles }
    MuscleDiagram("Основные мышцы: $names. Вид спереди и сзади.", upperOnly && !worksLegs) { muscle ->
        when (muscle) {
            in technique.primary -> primary
            in technique.secondary -> secondary
            else -> Color.Transparent
        }
    }
}

@Composable
internal fun MuscleDiagram(description: String, upperOnly: Boolean = false, figureHeight: Dp = 260.dp, showCaptions: Boolean = true, fill: (Muscle) -> Color) {
    val outline = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().testTag(if (upperOnly) "muscle-figure-upper" else "muscle-figure-full")
            .semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BodyFigure("Спереди", R.drawable.muscle_front, R.drawable.muscle_front_body, frontMuscleMasks,
            fill, outline, upperOnly, figureHeight, showCaptions, Modifier.weight(1f))
        BodyFigure("Сзади", R.drawable.muscle_back, R.drawable.muscle_back_body, backMuscleMasks,
            fill, outline, upperOnly, figureHeight, showCaptions, Modifier.weight(1f))
    }
}

@Composable
private fun BodyFigure(
    caption: String,
    lineResource: Int,
    bodyResource: Int,
    masks: List<MuscleMask>,
    fill: (Muscle) -> Color,
    outline: Color,
    upperOnly: Boolean,
    figureHeight: Dp,
    showCaption: Boolean,
    modifier: Modifier,
) {
    val lines = ImageBitmap.imageResource(lineResource)
    val body = ImageBitmap.imageResource(bodyResource)
    val tint = remember(outline) { ColorFilter.tint(outline) }
    val layerPaint = remember { Paint() }
    val width = lines.width.toFloat()
    val shown = if (upperOnly) lines.height * 0.52f else lines.height.toFloat()
    val visible = remember(width, shown) { Rect(0f, 0f, width, shown) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        val canvasModifier = if (upperOnly) Modifier.fillMaxWidth().aspectRatio(width / shown)
            else Modifier.fillMaxWidth().height(figureHeight)
        Canvas(canvasModifier) {
            val factor = minOf(size.width / width, size.height / shown)
            val left = (size.width - width * factor) / 2f
            val top = (size.height - shown * factor) / 2f
            translate(left, top) {
                scale(factor, factor, Offset.Zero) {
                    clipRect(right = width, bottom = shown) {
                        // Отдельный слой ограничивает действие силуэта заливкой мышц.
                        drawContext.canvas.withSaveLayer(visible, layerPaint) {
                            for ((muscle, path) in masks) drawPath(path, fill(muscle))
                            drawImage(body, blendMode = BlendMode.DstIn)
                        }
                        drawImage(lines, colorFilter = tint)
                    }
                }
            }
        }
        if (showCaption) Text(caption, style = MaterialTheme.typography.labelMedium, color = outline)
    }
}

private val legMuscles = setOf(
    Muscle.Abductors, Muscle.Adductors, Muscle.Calves, Muscle.Glutes, Muscle.Hamstrings, Muscle.Quadriceps,
)
