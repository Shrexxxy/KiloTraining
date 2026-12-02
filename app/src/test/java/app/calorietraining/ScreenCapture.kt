package app.calorietraining

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import java.io.File
import org.robolectric.shadows.ShadowDialog

internal fun ComposeContentTestRule.setScreenshotContent(
    mode: ThemeMode = ThemeMode.DARK,
    training: Boolean = false,
    content: @Composable () -> Unit,
): ScreenCapture = setScreenshotContent({ mode }, training, content)

internal fun ComposeContentTestRule.setScreenshotContent(
    mode: @Composable () -> ThemeMode,
    training: Boolean = false,
    content: @Composable () -> Unit,
): ScreenCapture {
    lateinit var view: View
    setContent {
        DiaryTheme(mode()) {
            view = LocalView.current
            DiaryBackground(training) { if (training) TrainingPalette(content) else content() }
        }
    }
    return ScreenCapture(this) { view }
}

internal class ScreenCapture(
    private val ui: ComposeContentTestRule,
    private val view: () -> View,
) {
    fun captureScreen(
        filename: String,
        includeDialog: Boolean = false,
        heightPx: Int? = null,
        includePopups: Boolean = false,
        hardware: Boolean = false,
    ): Bitmap {
        // Фото списков грузятся в фоне: снимок делаем после загрузки.
        ui.awaitUntil(10_000) { ui.onAllNodesWithTag("photoPlaceholder", useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
        // В Robolectric captureToImage ждёт перерисовки окна, которая здесь не вызывается.
        val bitmap = ui.runOnIdle {
            val root = view()
            val height = heightPx?.coerceIn(1, root.height) ?: root.height
            if (hardware) {
                require(!includeDialog && !includePopups)
                val node = RenderNode("Screenshot").apply {
                    setPosition(0, 0, root.width, height)
                    val canvas = beginRecording()
                    try {
                        root.draw(canvas)
                    } finally {
                        endRecording()
                    }
                }
                // Снимок для проверки RenderEffect должен пройти через аппаратный конвейер.
                val capture = HardwareRenderer::class.java.getDeclaredMethod(
                    "createHardwareBitmap", RenderNode::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                )
                val result = capture.invoke(null, node, root.width, height) as Bitmap
                return@runOnIdle result.copy(Bitmap.Config.ARGB_8888, false).also { result.recycle() }
            }
            Bitmap.createBitmap(root.width, height, Bitmap.Config.ARGB_8888).also {
                val canvas = Canvas(it)
                root.draw(canvas)
                if (includePopups) drawPopups(root, canvas)
                if (includeDialog) {
                    val window = requireNotNull(ShadowDialog.getLatestDialog().window)
                    val decor = window.decorView
                    if (window.attributes.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) {
                        canvas.drawColor((window.attributes.dimAmount * 255).toInt() shl 24)
                    }
                    canvas.translate((root.width - decor.width) / 2f, (root.height - decor.height) / 2f)
                    decor.draw(canvas)
                }
            }
        }
        val directory = File("build/screenshots").apply { mkdirs() }
        File(directory, filename).outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        return bitmap
    }

    /** Выпадающие меню живут в отдельных окнах, поэтому рисуем их поверх корня по координатам окна. */
    private fun drawPopups(root: View, canvas: Canvas) {
        val global = Class.forName("android.view.WindowManagerGlobal")
        val instance = global.getMethod("getInstance").invoke(null)
        val field = global.getDeclaredField("mViews").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val views = field.get(instance) as List<View>
        views.filter { it !== root.rootView && it.width > 0 && it.height > 0 }.forEach { popup ->
            val params = popup.layoutParams as? WindowManager.LayoutParams ?: return@forEach
            canvas.save()
            canvas.translate(params.x.toFloat(), params.y.toFloat())
            popup.draw(canvas)
            canvas.restore()
        }
    }
}

/** Проверяет цвета индикаторов на отрисованном экране. */
internal fun Bitmap.assertPastelNutrients(mode: ThemeMode) {
    val colors = if (mode == ThemeMode.DARK) {
        listOf("#A6DCC8", "#F2A0A0", "#F2C46D", "#8EC5F0")
    } else {
        listOf("#2B6E5C", "#B5484A", "#9A6A00", "#2D6FA8")
    }
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    for (hex in colors) {
        val color = android.graphics.Color.parseColor(hex)
        org.junit.Assert.assertTrue("Цвет $hex отсутствует на снимке в теме $mode", pixels.count { it == color } >= 8)
    }
}
