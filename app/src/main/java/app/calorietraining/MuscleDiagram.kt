package app.calorietraining

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private const val ImageWidth = 487f
private const val ImageHeight = 978f

@Composable
internal fun MuscleDiagram(technique: ExerciseTechnique, primary: Color, secondary: Color) {
    val names = technique.primary.joinToString { it.label }
    MuscleDiagram("Основные мышцы: $names. Вид спереди и сзади.") { muscle ->
        when (muscle) {
            in technique.primary -> primary
            in technique.secondary -> secondary
            else -> Color.Transparent
        }
    }
}

@Composable
internal fun MuscleDiagram(
    description: String,
    figureHeight: Dp = 260.dp,
    showCaptions: Boolean = true,
    zoomable: Boolean = false,
    fill: (Muscle) -> Color,
) {
    val outline = MaterialTheme.colorScheme.onSurfaceVariant
    val context = LocalContext.current.applicationContext
    val colors = Muscle.entries.map(fill)
    val frontFill = remember(colors) { MuscleMap.fillImage(context, BodyView.Front) { colors[it.ordinal] } }
    val backFill = remember(colors) { MuscleMap.fillImage(context, BodyView.Back) { colors[it.ordinal] } }
    val source = Rect(0f, 0f, ImageWidth, ImageHeight)
    var zoomed by rememberSaveable { mutableStateOf<BodyView?>(null) }
    BoxWithConstraints {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().testTag("muscle-figure-full").semantics { contentDescription = description },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val canvas = Modifier.fillMaxWidth().height(figureHeight)
                fun open(view: BodyView) = if (zoomable) Modifier.clickable(role = Role.Button) { zoomed = view } else Modifier
                Figure("Спереди", BodyView.Front, frontFill, source, outline, canvas, FilterQuality.Low, showCaptions,
                    Modifier.weight(1f).then(open(BodyView.Front)))
                Figure("Сзади", BodyView.Back, backFill, source, outline, canvas, FilterQuality.Low, showCaptions,
                    Modifier.weight(1f).then(open(BodyView.Back)))
            }
        }
    }
    zoomed?.let { view ->
        val front = view == BodyView.Front
        MuscleZoom(if (front) "Спереди" else "Сзади", view, if (front) frontFill else backFill, source, outline) { zoomed = null }
    }
}

/** Выбранный вид на весь экран; закрывается «Назад», крестиком и системным «назад». */
@Composable
private fun MuscleZoom(caption: String, view: BodyView, fillImage: ImageBitmap, source: Rect, outline: Color, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                Box(Modifier.fillMaxWidth().height(52.dp)) {
                    Text(caption, Modifier.align(Alignment.Center), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterEnd)) {
                        Icon(painterResource(R.drawable.ic_close), "Закрыть вид")
                    }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = "$caption, крупно" }) {
                    Figure(caption, view, fillImage, source, outline, Modifier.fillMaxWidth().height(maxHeight),
                        FilterQuality.Medium, false, Modifier.fillMaxSize())
                }
                Button(onClick = onClose, Modifier.fillMaxWidth().padding(vertical = 8.dp)) { Text("Назад") }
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

