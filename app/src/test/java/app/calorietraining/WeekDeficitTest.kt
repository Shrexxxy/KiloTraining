package app.calorietraining

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class WeekDeficitTest {
    private val today = LocalDate.of(2026, 12, 1)
    private val yesterday = today.minusDays(1)
    private val wednesday = LocalDate.of(2026, 11, 25)
    private val profile = UserProfile(Sex.MALE, 2001, 182, ActivityLevel.LIGHT, GoalKind.LOSE)
    private val weight = Measurement(today.minusDays(40), "82")

    @Test fun maintenanceUsesTheLatestWeightForEachDayAndIgnoresGoalFactor() {
        val history = history(weights = listOf(Measurement(wednesday, "81"), weight, Measurement(today, "90")))
        val days = history.days.associateBy { it.day }
        assertEquals(2527, days.getValue(wednesday.minusDays(1)).maintenance)
        assertEquals(2513, days.getValue(wednesday).maintenance)
        assertEquals(2513, days.getValue(yesterday).maintenance)
    }

    @Test fun maintenanceIsUnknownBeforeFirstWeightOrWithoutProfile() {
        val history = history(weights = listOf(Measurement(yesterday, "82", "15")))
        assertEquals(2579, history.days.first().maintenance)
        assertNull(history.days[1].maintenance)
        assertTrue(history(profile = null).days.all { it.maintenance == null })
    }

    @Test fun sumsOnlyFinishedDaysWithFoodAndIncludesSurplus() {
        val food = (1L..6L).associate { today.minusDays(it) to listOf(entry(2200)) }
        val history = history(food = food + (today to listOf(entry(500))))
        assertEquals(1962.toBigDecimal(), history.week.deficit)
        assertEquals(250, history.week.fatGrams)
        assertNull(history.days[6].deficit)
        assertEquals((1L..30L).map(today::minusDays), history.days.map { it.day })
        val surplus = history(food = food + (yesterday to listOf(entry(5000)))).week
        assertEquals((-838).toBigDecimal(), surplus.deficit)
        assertNull(surplus.fatGrams)
    }

    @Test fun comparesProteinWithTheRecordedGoalOfEachDay() {
        val food = listOf(150, 120, 139, 140, 100, 160, 20).mapIndexed { index, protein ->
            today.minusDays(index + 1L) to listOf(entry(2200, protein))
        }.toMap()
        val goals = (1L..6L).associate { today.minusDays(it) to DailyGoals(macros = MacroGoals(protein = 139)) }
        val week = history(food = food, goals = goals).week
        assertEquals(4, week.proteinMet)
        assertEquals(6, week.proteinDays)
        assertEquals(0, week.proteinGrams.compareTo(829.toBigDecimal()))
        val changed = history(food = food, goals = goals + (yesterday to DailyGoals(macros = MacroGoals(protein = 151)))).week
        assertEquals(3, changed.proteinMet)
    }

    @Test fun countsCompletedSetsCapsWorkByDurationAndKeepsCaloriesOutOfDeficit() {
        fun workout(count: Int, minutes: Int?) = Workout(1,
            List(count) { SetDraft() } + SetDraft(planned = true), minutes = minutes, day = yesterday)
        val food = mapOf(yesterday to listOf(entry(2200)))
        val long = history(food = food, workouts = mapOf(yesterday to listOf(workout(33, 100))))
        assertEquals(202.95, long.days.first().workoutCalories!!, 0.001)
        assertEquals(200, long.week.workoutCalories)
        val short = history(food = food, workouts = mapOf(yesterday to listOf(workout(30, 10))))
        assertEquals(82.0, short.days.first().workoutCalories!!, 0.001)
        assertEquals(80, short.week.workoutCalories)
        assertEquals(history(food = food).week.deficit, short.week.deficit)
        val unknownDuration = history(workouts = mapOf(yesterday to listOf(workout(33, null))))
        assertEquals(200, unknownDuration.week.workoutCalories)
    }

    private fun history(
        profile: UserProfile? = this.profile,
        weights: List<Measurement> = listOf(weight),
        food: Map<LocalDate, List<FoodEntry>> = emptyMap(),
        goals: Map<LocalDate, DailyGoals> = emptyMap(),
        workouts: Map<LocalDate, List<Workout>> = emptyMap(),
    ) = calculateDeficitHistory(today, profile, weights, food, goals, workouts)

    private fun entry(calories: Int, protein: Int? = null) =
        FoodEntry(1, "Обед", "", "", BigDecimal.valueOf(calories.toLong()),
            macros = Macros(protein = protein?.toString().orEmpty()))
}
