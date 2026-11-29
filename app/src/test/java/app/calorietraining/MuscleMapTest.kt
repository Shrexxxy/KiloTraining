package app.calorietraining

import android.graphics.BitmapFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MuscleMapTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private val frontMuscles = setOf(
        Muscle.Neck, Muscle.Traps, Muscle.FrontDelts, Muscle.SideDelts, Muscle.Chest, Muscle.Biceps, Muscle.Triceps,
        Muscle.Lats, Muscle.Forearms, Muscle.Abdominals, Muscle.Abductors, Muscle.Quadriceps, Muscle.Adductors,
        Muscle.Calves,
    )
    private val backMuscles = setOf(
        Muscle.Neck, Muscle.Traps, Muscle.SideDelts, Muscle.RearDelts, Muscle.MiddleBack, Muscle.Lats,
        Muscle.LowerBack, Muscle.Triceps, Muscle.Forearms, Muscle.Abductors, Muscle.Glutes, Muscle.Hamstrings,
        Muscle.Adductors, Muscle.Calves,
    )

    @Test fun frontMapHoldsExactlyTheFrontMusclesEachWithEnoughPixels() = assertMap(BodyView.Front, frontMuscles)

    @Test fun backMapHoldsExactlyTheBackMusclesEachWithEnoughPixels() = assertMap(BodyView.Back, backMuscles)

    @Test fun mapsAreMirroredAroundTheBodyAxis() {
        for ((view, axis) in listOf(BodyView.Front to 485, BodyView.Back to 484)) {
            val labels = MuscleMap.labels(app, view)
            val body = decode(view.body)
            var checked = 0
            for (y in 0 until labels.height) for (x in 0 until labels.width) {
                val mirror = axis - x
                if (mirror !in 0 until labels.width) continue
                checked++
                assertEquals("$view карта ($x, $y)", labels.codeAt(x, y), labels.codeAt(mirror, y))
                assertEquals("$view силуэт ($x, $y)", android.graphics.Color.alpha(body.getPixel(x, y)),
                    android.graphics.Color.alpha(body.getPixel(mirror, y)))
            }
            assertTrue(checked > 400 * labels.height)
        }
    }

    private fun assertMap(view: BodyView, expected: Set<Muscle>) {
        val labels = MuscleMap.labels(app, view)
        assertEquals(487, labels.width)
        assertEquals(978, labels.height)
        val counts = HashMap<Int, Int>()
        for (y in 0 until labels.height) for (x in 0 until labels.width) {
            val code = labels.codeAt(x, y)
            if (code != 0) counts.merge(code, 1, Int::plus)
        }
        val found = counts.keys.map { code -> checkNotNull(MuscleMap.muscleOf(code)) { "неизвестный код $code" } }.toSet()
        assertEquals(expected, found)
        for ((code, count) in counts) assertTrue("${MuscleMap.muscleOf(code)}: $count", count >= 200)
    }

    private fun decode(resource: Int) = BitmapFactory.decodeResource(app.resources, resource,
        BitmapFactory.Options().apply { inScaled = false })
}
