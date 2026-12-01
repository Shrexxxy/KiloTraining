package app.calorietraining

import org.junit.Assert.assertEquals
import org.junit.Test

class GoalCalculationTest {
    @Test fun maintainsWeightWithMifflinStJeor() {
        val plan = calculateGoals(GoalInput(Sex.MALE, 1996, 180, 80.0, null,
            ActivityLevel.MODERATE, GoalKind.MAINTAIN, 2026))
        assertEquals(DailyGoals(2760, MacroGoals(128, 64, 418)), plan.goals)
    }

    @Test fun losesWeightWithMifflinStJeor() {
        val plan = calculateGoals(GoalInput(Sex.FEMALE, 2001, 165, 60.0, null,
            ActivityLevel.LIGHT, GoalKind.LOSE, 2026))
        assertEquals(DailyGoals(1570, MacroGoals(102, 48, 182)), plan.goals)
    }

    @Test fun gainsWeightWithKatchMcArdleWhenBodyFatIsKnown() {
        val plan = calculateGoals(GoalInput(Sex.MALE, 1996, 180, 80.0, 15.0,
            ActivityLevel.MODERATE, GoalKind.GAIN, 2026))
        assertEquals(DailyGoals(3140, MacroGoals(144, 70, 483)), plan.goals)
        assertEquals("Кэтча–МакАрдла", plan.formula)
    }

    @Test fun usesNewWeightLossMacros() {
        val plan = calculateGoals(GoalInput(Sex.MALE, 2001, 182, 82.0, null,
            ActivityLevel.LIGHT, GoalKind.LOSE, 2026))
        assertEquals(DailyGoals(2150, MacroGoals(139, 66, 250)), plan.goals)
    }

    @Test fun minimumFatCoversAtLeastTwentyPercentOfCalories() {
        val plan = calculateGoals(GoalInput(Sex.FEMALE, 1996, 165, 50.0, null,
            ActivityLevel.HIGH, GoalKind.LOSE, 2026))
        val goals = plan.goals
        org.junit.Assert.assertTrue(goals.macros.fat!! * 9 * 5 >= goals.kcal!!)
    }

    @Test fun respectsCalorieFloor() {
        val plan = calculateGoals(GoalInput(Sex.FEMALE, 1966, 150, 45.0, null,
            ActivityLevel.SEDENTARY, GoalKind.LOSE, 2026))
        assertEquals(DailyGoals(1200, MacroGoals(77, 36, 142)), plan.goals)
    }
}
