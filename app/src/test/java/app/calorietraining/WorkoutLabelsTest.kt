package app.calorietraining

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutLabelsTest {
    @Test fun exerciseCountUsesRussianForms() {
        val cases = mapOf(
            0 to "0 упражнений",
            1 to "1 упражнение",
            2 to "2 упражнения",
            4 to "4 упражнения",
            5 to "5 упражнений",
            11 to "11 упражнений",
            12 to "12 упражнений",
            14 to "14 упражнений",
            21 to "21 упражнение",
            22 to "22 упражнения",
            25 to "25 упражнений",
            101 to "101 упражнение",
            111 to "111 упражнений",
        )
        assertEquals(cases, cases.mapValues { (count, _) -> exerciseCountCaption(count) })
    }

    @Test fun setLabelPreservesWeightAndReps() {
        assertEquals("60 кг × 8", workoutSetLabel("60", "8"))
        assertEquals("Свой вес × 8", workoutSetLabel("", "8"))
        assertEquals("62,5 кг × 8", workoutSetLabel("62,5", "8"))
    }
}
