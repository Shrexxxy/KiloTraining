package app.calorietraining

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MuscleMasksTest {
    @Test fun everyMuscleHasAtLeastOneContour() {
        val drawn = (frontMuscleMasks + backMuscleMasks).map { it.muscle }.toSet()
        assertEquals(Muscle.entries.toSet(), drawn)
    }

    @Test fun everyContourHasAreaAndFitsTheImage() {
        for ((muscle, path) in frontMuscleMasks + backMuscleMasks) {
            val bounds = path.getBounds()
            assertTrue("$muscle: $bounds", bounds.width > 0f && bounds.height > 0f)
            assertTrue("$muscle: $bounds", bounds.left >= 0f && bounds.top >= 0f && bounds.right <= 487f && bounds.bottom <= 978f)
        }
    }

    @Test fun frontAndBackShowTheirAnatomicalMuscles() {
        assertEquals(setOf(
            Muscle.Neck, Muscle.Traps, Muscle.FrontDelts, Muscle.SideDelts, Muscle.Chest, Muscle.Biceps,
            Muscle.Forearms, Muscle.Abdominals, Muscle.Abductors, Muscle.Adductors, Muscle.Quadriceps, Muscle.Calves,
        ), frontMuscleMasks.map { it.muscle }.toSet())
        assertEquals(setOf(
            Muscle.Neck, Muscle.Traps, Muscle.SideDelts, Muscle.RearDelts, Muscle.MiddleBack, Muscle.Lats,
            Muscle.LowerBack, Muscle.Triceps, Muscle.Forearms, Muscle.Abductors, Muscle.Glutes, Muscle.Adductors,
            Muscle.Hamstrings, Muscle.Calves,
        ), backMuscleMasks.map { it.muscle }.toSet())
    }
}
