package app.calorietraining

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import kotlin.math.hypot

/** Оформление карточек экрана: нейтральное (Главная, Питание, Профиль) или тонированное цветом раздела. */
internal enum class GlassCardStyle { Tinted, Neutral }

private val LocalGlassCardStyle = staticCompositionLocalOf { GlassCardStyle.Tinted }

/** Задаёт оформление для всех [GlassCard] внутри [content]. */
@Composable
internal fun WithGlassCardStyle(style: GlassCardStyle, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalGlassCardStyle provides style, content = content)
}

@Composable
internal fun DiaryBackground(
    training: Boolean = false,
    food: Boolean = false,
    home: Boolean = false,
    profile: Boolean = false,
    backdrop: FrostedBackdrop? = null,
    overlay: @Composable (BoxScope.() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val mintAndCobalt = home || profile
    val dark = LocalDiaryDark.current
    val colors = MaterialTheme.colorScheme
    val accents = LocalDiaryAccents.current
    val backgroundTop = if (dark) DarkDiaryBackgroundTop else colors.background
    val flat = trainingBackground(dark)
    val background = Modifier.drawWithCache {
        if (training) {
            val (top, bottom) = trainingGlows(dark, accents)
            val radius = hypot(size.width, size.height) * .6f
            val spots = listOf(
                Brush.radialGradient(listOf(top, Color.Transparent), Offset(size.width, 0f), radius),
                Brush.radialGradient(listOf(bottom, Color.Transparent), Offset(0f, size.height * .9f), radius),
            )
            return@drawWithCache onDrawBehind {
                drawRect(flat)
                spots.forEach { drawRect(it) }
            }
        }
        if (food || mintAndCobalt) {
            val base = if (dark) Color(0xFF101313) else Color(0xFFF2F5F4)
            val top = accents.kcal.copy(alpha = if (dark) .18f else .12f).compositeOver(base)
            val bottom = if (mintAndCobalt) accents.workout.copy(alpha = if (dark) .12f else .08f).compositeOver(base) else base
            val gradient = Brush.verticalGradient(0f to top, (if (mintAndCobalt) .50f else .55f) to base, 1f to bottom)
            return@drawWithCache onDrawBehind { drawRect(gradient) }
        }
        val base = Brush.verticalGradient(listOf(backgroundTop, colors.surface))
        val (carbs, kcal, fat, protein) = diaryGlows(dark, baseAccents(dark))
        val glows = listOf(
            Brush.radialGradient(listOf(carbs, Color.Transparent), Offset(0f, size.height * .30f), size.width * .55f),
            Brush.radialGradient(listOf(kcal, Color.Transparent), Offset(size.width, 0f), size.width * .60f),
            Brush.radialGradient(listOf(fat, Color.Transparent), Offset(size.width, size.height * .75f), size.width * .65f),
            Brush.radialGradient(listOf(protein, Color.Transparent), Offset(0f, size.height), size.width * .60f),
        )
        onDrawBehind {
            drawRect(base)
            glows.forEach { drawRect(it) }
        }
    }
    @Composable fun Background() {
        val surface = Modifier.fillMaxSize().testTag("diary-background")
        val recording = backdrop?.recording ?: Modifier
        Box(recording.then(surface).then(background)) {
            content()
        }
    }

    @Composable fun Palette(block: @Composable () -> Unit) {
        CompositionLocalProvider(
            LocalContentColor provides colors.onSurface,
            LocalGlassCardStyle provides if (mintAndCobalt || food) GlassCardStyle.Neutral else GlassCardStyle.Tinted,
        ) {
            if (home || food) FoodPalette(block) else block()
        }
    }
    if (overlay == null) {
        Palette { Background() }
    } else {
        Box(Modifier.fillMaxSize()) {
            Palette {
                Background()
                overlay()
            }
        }
    }
}

/** Цвета цветных пятен фона вместе с прозрачностью: углеводы, ккал, жиры, белки. */
internal fun diaryGlows(dark: Boolean, accents: DiaryAccents): List<Color> = listOf(
    accents.carbs.copy(alpha = if (dark) .11f else .12f),
    accents.kcal.copy(alpha = if (dark) .13f else .14f),
    accents.fat.copy(alpha = .10f),
    accents.protein.copy(alpha = if (dark) .11f else .12f),
)

/** Стальные пятна фона вкладки «Тренировки»: сверху справа и снизу слева. */
internal fun trainingGlows(dark: Boolean, accents: DiaryAccents): List<Color> =
    listOf(accents.workout.copy(alpha = if (dark) .20f else .12f), accents.workout.copy(alpha = if (dark) .11f else .07f))

/** Заливка стекла без бликов; лежит поверх фона. */
internal fun glassFill(accent: Color, dark: Boolean, surfaceContainer: Color): Color {
    val start = if (dark) DarkGlassStart.copy(alpha = .42f) else surfaceContainer.copy(alpha = .70f)
    val end = if (dark) DarkGlassEnd.copy(alpha = .38f) else surfaceContainer.copy(alpha = .58f)
    return lerp(accent.copy(alpha = .10f).compositeOver(start), end, .5f)
}

/** Карточка в оформлении экрана ([GlassCardStyle]); [accent] учитывается только в тонированном. */
@Composable
internal fun GlassCard(
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) = when (LocalGlassCardStyle.current) {
    GlassCardStyle.Neutral -> NeutralGlassCard(modifier, onClick, enabled, content)
    GlassCardStyle.Tinted -> TintedGlassCard(accent, modifier, onClick, enabled, content)
}

/** Нейтральная карточка: белое стекло с рамкой outlineVariant, от цвета раздела не зависит. */
@Composable
internal fun NeutralGlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = LocalDiaryDark.current
    val shape = MaterialTheme.shapes.large
    val colors = MaterialTheme.colorScheme
    val fill = (if (dark) Color(0xFF181C1C) else Color.White).copy(alpha = .82f)
    GlassFrame(modifier, onClick, enabled, shape) {
        Box(Modifier.background(fill).border(1.dp, colors.outlineVariant, shape)) { content() }
    }
}

/** Тонированная карточка: заливка, блик и край окрашены [accent]. */
@Composable
internal fun TintedGlassCard(
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = LocalDiaryDark.current
    val shape = MaterialTheme.shapes.large
    val colors = MaterialTheme.colorScheme
    val white = if (dark) colors.onSurface else colors.surfaceContainer
    val fill = glassFill(accent, dark, colors.surfaceContainer)
    val reflection = Brush.verticalGradient(
        0f to white.copy(alpha = if (dark) .06f else .60f),
        .40f to Color.Transparent,
    )
    val edge = accent.copy(alpha = .40f).compositeOver(white.copy(alpha = if (dark) .10f else .90f))
    GlassFrame(modifier, onClick, enabled, shape) {
        Box(
            Modifier.background(fill)
                .background(reflection)
                .border(1.dp, edge, shape)
                .border(1.dp, Brush.verticalGradient(0f to white.copy(alpha = .12f), .22f to Color.Transparent), shape),
        ) { content() }
    }
}

/** Общая рамка карточки: тень, клик, disabled и тег; заливку и край рисует [inside]. */
@Composable
private fun GlassFrame(
    modifier: Modifier,
    onClick: (() -> Unit)?,
    enabled: Boolean,
    shape: Shape,
    inside: @Composable () -> Unit,
) {
    val frame = Modifier.testTag("glass-card")
    val contentColor = MaterialTheme.colorScheme.onSurface
    Box(modifier, propagateMinConstraints = true) {
        Box(Modifier.matchParentSize()
            .drawWithCache {
                val outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
                onDrawWithContent {
                    // Полупрозрачная заливка иначе пропускает тень внутри контура.
                    clipPath(outline, ClipOp.Difference) { this@onDrawWithContent.drawContent() }
                }
            }
            .dropShadow(shape, Shadow(3.dp, Color.Black.copy(alpha = .24f), offset = DpOffset(0.dp, 2.dp))))
        if (onClick == null) {
            Surface(frame, shape = shape, color = Color.Transparent, contentColor = contentColor, content = inside)
        } else {
            Surface(onClick, frame, enabled = enabled, shape = shape, color = Color.Transparent,
                contentColor = contentColor, content = inside)
        }
    }
}

@Composable
internal fun GlassTonalButton(
    onClick: () -> Unit,
    modifier: Modifier,
    contentPadding: PaddingValues,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    FilledTonalButton(onClick = onClick, modifier = modifier, contentPadding = contentPadding, enabled = enabled,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = LocalDiaryAccents.current.workout.copy(alpha = .16f),
            contentColor = colors.onSurface,
        ),
        border = BorderStroke(1.dp, colors.outlineVariant),
        content = content,
    )
}

internal enum class GlassButtonStyle { Smoky, Liquid }

/** Стиль стеклянной кнопки в дереве семантики: по нему тесты отличают «Жидкую» от дымчатой. */
internal val GlassButtonStyleKey = SemanticsPropertyKey<GlassButtonStyle>("GlassButtonStyle")

internal fun Modifier.glassCapsuleShadow(style: GlassButtonStyle = GlassButtonStyle.Smoky): Modifier {
    val liquid = style == GlassButtonStyle.Liquid
    return this
        .drawWithCache {
            val outline = Path().apply { addOutline(CircleShape.createOutline(size, layoutDirection, this@drawWithCache)) }
            onDrawWithContent {
                // Стекло пропускает фон, поэтому тень нужна только снаружи капсулы.
                clipPath(outline, ClipOp.Difference) { this@onDrawWithContent.drawContent() }
            }
        }
        .dropShadow(CircleShape, Shadow(if (liquid) 10.dp else 6.dp,
            Color.Black.copy(alpha = if (liquid) .30f else .20f), offset = DpOffset(0.dp, 3.dp)))
}

@Composable
internal fun glassCapsuleSurface(
    accent: Color = Color.Transparent,
    style: GlassButtonStyle = GlassButtonStyle.Smoky,
    opacity: Float = .40f,
): Modifier {
    val dark = LocalDiaryDark.current
    val liquid = style == GlassButtonStyle.Liquid
    val base = MaterialTheme.colorScheme.surface.copy(alpha = if (liquid) .28f else opacity)
    val fill = accent.copy(alpha = if (accent == Color.Transparent) 0f else .09f).compositeOver(base)
    val reflection = when {
        liquid && dark -> .22f
        liquid -> .90f
        dark -> .08f
        else -> .30f
    }
    return Modifier.clip(CircleShape)
        .background(fill)
        .background(Brush.verticalGradient(0f to Color.White.copy(alpha = reflection),
            (if (liquid) .46f else .38f) to Color.Transparent))
        .border(1.dp, Color.White.copy(alpha = if (dark) .11f else .50f), CircleShape)
        .border(1.dp, Brush.verticalGradient(0f to Color.White.copy(alpha = reflection), .18f to Color.Transparent), CircleShape)
}

@Composable
internal fun GlassButton(
    onClick: () -> Unit,
    accent: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: GlassButtonStyle = GlassButtonStyle.Smoky,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    Box(propagateMinConstraints = true) {
        Box(Modifier.matchParentSize().glassCapsuleShadow(style))
        Button(
            onClick = onClick, enabled = enabled,
            modifier = modifier.heightIn(min = 48.dp).then(glassCapsuleSurface(accent, style))
                .semantics { this[GlassButtonStyleKey] = style },
            shape = CircleShape,
            contentPadding = contentPadding,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.Transparent, contentColor = accent,
                disabledContainerColor = Color.Transparent, disabledContentColor = accent.copy(alpha = .55f),
            ),
            content = content,
        )
    }
}

@Preview
@Composable
private fun GlassButtonLightPreview() = GlassButtonPreview(ThemeMode.LIGHT)

@Preview
@Composable
private fun GlassButtonDarkPreview() = GlassButtonPreview(ThemeMode.DARK)

@Composable
private fun GlassButtonPreview(mode: ThemeMode) {
    DiaryTheme(mode) {
        DiaryBackground(home = true) {
            Box(Modifier.padding(16.dp)) {
                GlassButton({}, LocalDiaryAccents.current.kcal, style = GlassButtonStyle.Liquid) {
                    Text("Добавить приём пищи")
                }
            }
        }
    }
}
