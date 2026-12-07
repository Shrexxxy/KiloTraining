package app.calorietraining

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProfileSeriesTest {
    private val sunday = LocalDate.of(2026, 11, 22)

    @Test fun weekRetainsMissingCalorieDaysAndGoalHistory() = withStore {
        val monday = sunday.minusDays(6)
        seedProfileCalories(this, monday)
        val points = profileStats(ProfilePeriod.WEEK, 0, sunday).series.calories
        assertEquals((0L..6L).map(monday::plusDays), points.map { it.day })
        assertEquals(listOf("1800", null, "2400", null, "2000", null, null), points.map { it.kcal?.display() })
        assertEquals(listOf(2200, 2200, 2000, 2000, 2000, 2000, 2000), points.map { it.goal })
    }

    @Test fun macrosAveragePortionsAndRoundSharesToOneHundred() = withStore {
        save(sunday.minusDays(1), FoodDraft(name = "Обед", energy = "1650", macros = Macros("80", "40", "160")))
        save(sunday, FoodDraft(name = "Ужин", energy = "1650", macros = Macros("120", "60", "240")))
        val macros = profileStats(ProfilePeriod.WEEK, 0, sunday).series.macros
        assertEquals(listOf("100", "50", "200"), listOf(macros.protein, macros.fat, macros.carbs).map { it?.display() })
        assertEquals(listOf(24, 27, 49), macros.calorieShares)
    }

    @Test fun monthCountsWorkoutsByCalendarWeekIncludingEmptyWeeks() = withStore {
        listOf(26L, 24L, 8L).forEach { addBench(sunday.minusDays(it), "50") }
        val points = profileStats(ProfilePeriod.DAYS_30, 0, sunday).series.workouts
        assertEquals((4L downTo 0L).map { sunday.minusDays(6).minusWeeks(it) }, points.map { it.day })
        assertEquals(listOf(0, 2, 0, 1, 0), points.map { it.count })
    }

    @Test fun calendarYearHasTwelveMonthsAndIgnoresFutureFood() = withStore {
        save(sunday.withMonth(3), FoodDraft(name = "Обед", energy = "1000", macros = Macros(protein = "100")))
        save(sunday, FoodDraft(name = "Обед", energy = "2000", macros = Macros(protein = "140")))
        save(sunday.plusMonths(1), FoodDraft(name = "Обед", energy = "500", macros = Macros(protein = "10")))
        val series = profileStats(ProfilePeriod.YEAR, 0, sunday).series
        assertEquals((1..12).map { sunday.withDayOfYear(1).withMonth(it) }, series.calories.map { it.day })
        assertEquals(listOf("1000", "2000"), series.calories.mapNotNull { it.kcal?.display() })
        assertEquals("120", series.macros.protein?.display())
    }

    @Test fun yearlyCaloriesAndProteinUseGoalsEffectiveOnEachDay() = withStore {
        val march = LocalDate.of(2026, 3, 10)
        setGoals(LocalDate.of(2025, 12, 31), DailyGoals(1800, MacroGoals(protein = 100)))
        setGoals(march, DailyGoals(2000, MacroGoals(protein = 130)))
        setGoals(march.plusDays(2), DailyGoals())
        for (day in listOf(march.minusDays(1), march, march.plusDays(2))) {
            save(day, FoodDraft(name = "Обед", energy = "1900", macros = Macros(protein = "120")))
            save(day, FoodDraft(name = "Напиток", energy = "50", macros = Macros(protein = "0")))
        }
        val stats = profileStats(ProfilePeriod.YEAR, 0, sunday)
        val days = stats.deficitDays.filter { it.eaten != null }
        assertEquals(listOf(100, 130, null), days.map { it.proteinGoal })
        assertEquals(List(3) { "1950" }, days.map { it.eaten?.display() })
        assertEquals(1, days.totals().proteinMet)
        assertEquals(2, days.totals().proteinDays)
        assertEquals(1, stats.series.aboveGoalDays)
        assertEquals(1800, stats.series.calories.first().goal)
        assertEquals(null, stats.series.calories.last().goal)
    }

    @Test fun yearlyBenchUsesTheBestWorkingWeightInEachMonth() = withStore {
        addBench(sunday.withMonth(3), "55")
        addBench(sunday.withMonth(3).minusDays(1), "50")
        addBench(sunday, "60")
        val bench = profileStats(ProfilePeriod.YEAR, 0, sunday).series.bench
        assertEquals(listOf(3, 11), bench.map { it.day.monthValue })
        assertEquals(listOf("55", "60"), bench.map { it.weight.display() })
    }

    @Test fun completedWorkoutWithoutSetsStillCounts() = withStore {
        val session = newWorkout(sunday.atTime(19, 0), live = true)
        finishWorkout(session, sunday.atTime(19, 10))
        val stats = profileStats(ProfilePeriod.WEEK, 0, sunday)
        assertEquals(1, stats.current.workouts)
        assertEquals(0, stats.current.sets)
        assertEquals(mapOf(sunday to 1), stats.series.workoutDays)
        assertEquals(1, stats.series.workouts.last().count)
    }

    @Test fun benchUsesHighestWorkingSetInEachSessionInDateOrder() = withStore {
        addBench(sunday.minusDays(1), "52.5")
        val middleStart = sunday.minusDays(3).atTime(19, 0)
        val middle = newWorkout(middleStart, live = true)
        saveSet(middle, benchSet("55"))
        saveSet(middle, benchSet("53"))
        saveSet(middle, benchSet("80").copy(warmup = true))
        saveSet(middle, benchSet("90"), planned = true)
        finishWorkout(middle, middleStart.plusMinutes(20))
        addBench(sunday.minusDays(5), "50")
        val points = profileStats(ProfilePeriod.WEEK, 0, sunday).series.bench
        assertEquals(listOf(5L, 3L, 1L).map(sunday::minusDays), points.map { it.day })
        assertEquals(listOf("50", "55", "52,5"), points.map { it.weight.display() })
    }

    @Test fun bmiUsesLatestMeasuredWeightAndProfileHeight() = withStore {
        saveOnboarding(
            UserProfile(Sex.MALE, sunday.year - 32, 182, ActivityLevel.LIGHT, GoalKind.MAINTAIN),
            Measurement(sunday.minusDays(2), "95"), DailyGoals(2200)
        )
        saveMeasurement(Measurement(sunday.minusDays(1), "82"))
        saveMeasurement(Measurement(sunday, fat = "20"))
        val bmi = requireNotNull(profileStats(ProfilePeriod.WEEK, 0, sunday).series.bmi)
        assertEquals("24,8", bmi.value.display())
        assertEquals(BigDecimal("18.5") to BigDecimal("25"), bmi.zone)
    }

    private fun withStore(test: FoodStore.() -> Unit) {
        FoodStore(RuntimeEnvironment.getApplication()).use(test)
    }

    private fun FoodStore.addBench(day: LocalDate, weight: String): Long =
        newWorkout(day).also { saveSet(it, benchSet(weight)) }

    private fun benchSet(weight: String) = SetDraft(exercise = "Жим штанги лёжа", weight = weight, reps = "5")
}
