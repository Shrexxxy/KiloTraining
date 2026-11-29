package app.calorietraining

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb

/** Вид фигуры: рисунок линий, силуэт и карта мышц. */
internal enum class BodyView(val lines: Int, val body: Int, val labels: Int) {
    Front(R.drawable.muscle_front, R.drawable.muscle_front_body, R.drawable.muscle_front_labels),
    Back(R.drawable.muscle_back, R.drawable.muscle_back_body, R.drawable.muscle_back_labels),
}

/** Карта мышц вида: код мышцы в каждом пикселе, 0 - не мышца. */
internal class MuscleLabels(val width: Int, val height: Int, val codes: ByteArray) {
    /** Код пикселя в диапазоне 0..255. */
    fun codeAt(x: Int, y: Int): Int = codes[y * width + x].toInt() and 0xFF

    /** Мышца в пикселе или `null`, если там не мышца. */
    fun muscleAt(x: Int, y: Int): Muscle? = MuscleMap.muscleOf(codeAt(x, y))
}

internal object MuscleMap {
    private val muscleCodes: Map<Muscle, Int> = mapOf(
        Muscle.Abdominals to 12, Muscle.Abductors to 24, Muscle.Adductors to 36, Muscle.Biceps to 48,
        Muscle.Calves to 60, Muscle.Chest to 72, Muscle.Forearms to 84, Muscle.Glutes to 96,
        Muscle.Hamstrings to 108, Muscle.Lats to 120, Muscle.LowerBack to 132, Muscle.MiddleBack to 144,
        Muscle.Neck to 156, Muscle.Quadriceps to 168, Muscle.FrontDelts to 180, Muscle.SideDelts to 192,
        Muscle.RearDelts to 204, Muscle.Traps to 216, Muscle.Triceps to 228,
    )
    private val byCode: Map<Int, Muscle> = muscleCodes.entries.associate { it.value to it.key }
    private val labelCache = HashMap<BodyView, MuscleLabels>()
    private val fillCache = object : LinkedHashMap<List<Int>, ImageBitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<Int>, ImageBitmap>) = size > 12
    }

    fun codeOf(muscle: Muscle): Int = muscleCodes.getValue(muscle)

    fun muscleOf(code: Int): Muscle? = byCode[code]

    /** Карта вида; декодируется один раз за процесс. */
    @Synchronized
    fun labels(context: Context, view: BodyView): MuscleLabels = labelCache.getOrPut(view) {
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = BitmapFactory.decodeResource(context.resources, view.labels, options)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val codes = ByteArray(pixels.size) { ((pixels[it] shr 16) and 0xFF).toByte() }
        MuscleLabels(bitmap.width, bitmap.height, codes).also { bitmap.recycle() }
    }

    /** Картинка заливки вида: пиксель мышцы получает её цвет, остальное прозрачно. Кэш по набору цветов. */
    @Synchronized
    fun fillImage(context: Context, view: BodyView, fill: (Muscle) -> Color): ImageBitmap {
        val palette = IntArray(256)
        for ((muscle, code) in muscleCodes) palette[code] = fill(muscle).toArgb()
        val key = listOf(view.ordinal) + muscleCodes.values.map { palette[it] }
        return fillCache.getOrPut(key) {
            val labels = labels(context, view)
            val pixels = IntArray(labels.codes.size) { palette[labels.codes[it].toInt() and 0xFF] }
            Bitmap.createBitmap(pixels, labels.width, labels.height, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }
}
