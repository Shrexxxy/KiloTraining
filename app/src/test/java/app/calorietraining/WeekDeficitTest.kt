package app.calorietraining

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class WeekDeficitTest {
    private val today = LocalDate.of(2026, 12, 8)
    private val yesterday = today.minusDays(1)
    private val wednesday = LocalDate.of(2026, 12, 2)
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

    @Test fun calendarWeekStartsOnMondayAndHistoryStillCoversThirtyFinishedDays() {
        val food = mapOf(today.minusDays(8) to listOf(entry(1387)), yesterday to listOf(entry(3047)),
            today to listOf(entry(500)))
        val monday = history(day = yesterday, food = food)
        assertEquals(yesterday, monday.calendar.monday)
        assertNull(monday.week.deficit)
        assertNull(monday.week.fatGrams)
        assertEquals(yesterday, CalendarWeek(today).monday)
        assertEquals(yesterday, CalendarWeek(yesterday.plusDays(6)).monday)
        val tuesday = history(food = food)
        assertEquals((-520).toBigDecimal(), tuesday.week.deficit)
        assertEquals(-70, tuesday.week.fatGrams)
        assertEquals(620.toBigDecimal(), tuesday.month.deficit)
        assertEquals((1L..30L).map(today::minusDays), tuesday.days.map { it.day })
    }

    @Test fun fatEstimateUsesKilogramsAndOneDecimalWhenNeeded() {
        assertEquals("≈ 2 кг жира", fatEstimate(2000))
        assertEquals("≈ 1,9 кг жира", fatEstimate(1920))
    }

    @Test fun balanceHasNoFatEstimate() {
        val week = history(food = mapOf(yesterday to listOf(entry(2527)))).week
        assertEquals(BigDecimal.ZERO, week.deficit)
        assertNull(week.fatGrams)
    }

    @Test fun comparesProteinOnlyOnDaysWithFoodAndAKnownGoal() {
        val thursday = today.plusDays(2)
        val food = (0L..2L).associate { yesterday.plusDays(it) to listOf(entry(2200, 150)) }
        val goals = mapOf(yesterday to DailyGoals(macros = MacroGoals(protein = 139)),
            today to DailyGoals(macros = MacroGoals(protein = 151)),
            thursday to DailyGoals(macros = MacroGoals(protein = 139)))
        val week = history(day = thursday, food = food, goals = goals).week
        assertEquals(1, week.proteinMet)
        assertEquals(2, week.proteinDays)
        assertEquals(0, week.proteinGrams.compareTo(450.toBigDecimal()))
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
        day: LocalDate = today,
        profile: UserProfile? = this.profile,
        weights: List<Measurement> = listOf(weight),
        food: Map<LocalDate, List<FoodEntry>> = emptyMap(),
        goals: Map<LocalDate, DailyGoals> = emptyMap(),
        workouts: Map<LocalDate, List<Workout>> = emptyMap(),
    ) = calculateDeficitHistory(day, profile, weights, food, goals, workouts)

    private fun entry(calories: Int, protein: Int? = null) =
        FoodEntry(1, "Обед", "", "", BigDecimal.valueOf(calories.toLong()),
            macros = Macros(protein = protein?.toString().orEmpty()))
}
