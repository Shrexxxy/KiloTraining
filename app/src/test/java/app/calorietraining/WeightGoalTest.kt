package app.calorietraining

import android.database.SQLException
import java.io.StringWriter
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WeightGoalTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val today = LocalDate.of(2026, 12, 2)
    private val goals = DailyGoals(2500, MacroGoals(139, 66, 0))

    @Test fun targetDirectionMustMatchSelectedGoal() {
        val lose = GoalKind.LOSE
        val gain = GoalKind.GAIN
        assertEquals("Для цели «Похудеть» целевой вес должен быть меньше текущего (82 кг)",
            goalDirectionProblem(lose, "82.0".toBigDecimal(), "90".toBigDecimal()))
        assertNull(goalDirectionProblem(lose, "82".toBigDecimal(), "75".toBigDecimal()))
        assertEquals("Для цели «Набрать массу» целевой вес должен быть больше текущего (70,5 кг)",
            goalDirectionProblem(gain, "70.50".toBigDecimal(), "65".toBigDecimal()))
        assertNull(goalDirectionProblem(gain, "70".toBigDecimal(), "78".toBigDecimal()))
        assertNull(goalDirectionProblem(GoalKind.MAINTAIN, "82".toBigDecimal(), "90".toBigDecimal()))
        assertNull(goalDirectionProblem(GoalKind.MAINTAIN, "82".toBigDecimal(), "82".toBigDecimal()))
        assertNull(goalDirectionProblem(lose, "82".toBigDecimal(), null))
        assertNull(goalDirectionProblem(lose, null, "90".toBigDecimal()))
        assertNotNull(goalDirectionProblem(lose, "82.0".toBigDecimal(), "82".toBigDecimal()))
        assertNotNull(goalDirectionProblem(gain, "70.0".toBigDecimal(), "70".toBigDecimal()))
    }

    @Test fun losingProfileStillAchievesTargetAfterCrossingIt() {
        fixture("achieved", target = "78", current = "77").use { store ->
            val progress = store.weightGoalState(today).progress
            assertTrue(progress.achieved)
            assertNull(progress.forecast)
        }
    }

    @Test fun forecastUsesFirstLatestAndWindowReferenceAndIgnoresFutureMeasurements() {
        val result = progress("78", 80 to "88", 40 to "86", 30 to "84", 0 to "82", -1 to "76")
        assertEquals("88", result.start?.display())
        assertEquals("82", result.current?.display())
        assertEquals("78", result.target?.display())
        assertEquals(today.plusDays(60), result.forecast)
    }

    @Test fun forecastUsesFallbackAndBoundsForBothDirections() {
        assertEquals(today.plusDays(100), progress("78", 25 to "85", 0 to "82").forecast)
        assertEquals(today.plusDays(100), progress("78", 50 to "82", 30 to "82").forecast)
        assertEquals(today.plusDays(240), progress("78", 30 to "82", 0 to "82").forecast)
        assertEquals(today.plusDays(240), progress("78", 90 to "90", 30 to "80", 0 to "82").forecast)
        assertEquals(today.plusDays(30), progress("78", 30 to "89", 0 to "82").forecast)
        assertEquals(today.plusDays(60), progress("86", 30 to "80", 0 to "82").forecast)
        assertEquals(today.plusDays(60), progress("78", 60 to "78", 30 to "84", 0 to "82").forecast)
    }

    @Test fun crossingTargetCompletesItAndMissingValuesDoNotForecast() {
        val hit = progress("78", 30 to "85", 1 to "77")
        assertTrue(hit.achieved)
        assertNull(hit.forecast)
        assertTrue(progress("86", 30 to "80", 0 to "87").achieved)
        assertTrue(progress("82", 30 to "82").achieved)
        assertFalse(progress("78", -1 to "79").achieved)
        assertNull(progress("78", -1 to "79").current)
        assertNull(progress(null, 30 to "85", 0 to "82").forecast)
    }

    @Test fun adviceRequires25CompletedFoodDaysAndLessThanHalfAKilo() {
        fixture("threshold", current = "81.51").use { store ->
            store.logDays(today.minusDays(24), 24, 2500)
            store.save(today, FoodDraft(name = "Сегодня", energy = "5000"))
            assertNull(store.weightGoalState(today).adjustment)
            store.logDays(today.minusDays(25), 1, 2500)
            assertEquals(-100, store.weightGoalState(today).adjustment)
            store.saveWeight(today, "81.50")
            assertNull(store.weightGoalState(today).adjustment)
        }
    }

    @Test fun adviceChecksTheNormOnEveryLoggedDayAndAValidNewNorm() {
        fixture("norms").use { store ->
            store.logDays(today.minusDays(25), 25, 2300)
            assertEquals(-100, store.weightGoalState(today).adjustment)
            store.setGoals(today.minusDays(25), DailyGoals(2200))
            store.setGoals(today.minusDays(24), goals)
            assertNull(store.weightGoalState(today).adjustment)
            store.setGoals(today.minusDays(25), DailyGoals())
            assertNull(store.weightGoalState(today).adjustment)
            store.setGoals(today.minusDays(25), goals)
            store.setGoals(today, DailyGoals(100))
            assertNull(store.weightGoalState(today).adjustment)
            store.setGoals(today, DailyGoals())
            assertNull(store.weightGoalState(today).adjustment)
        }
    }

    @Test fun gainingOffersIncreaseOnlyWhenRecordedDaysMeetNorm() {
        fixture("gain", target = "86", current = "82.49", kind = GoalKind.GAIN).use { store ->
            store.logDays(today.minusDays(25), 25, 2500)
            assertEquals(100, store.weightGoalState(today).adjustment)
            store.setGoals(today.minusDays(1), DailyGoals(2600))
            assertNull(store.weightGoalState(today).adjustment)
            store.setGoals(today.minusDays(1), goals)
            assertTrue(store.applyWeightGoalRecommendation(today))
            assertEquals(goals.copy(kcal = 2600), store.goalsFor(today))
        }
    }

    @Test fun applyIsAtomicRechecksEligibilityAndThrottlesAfterReopenEditAndRestore() {
        val name = "cooldown"
        val backup = StringWriter()
        fixture(name).use { store ->
            store.logDays(today.minusDays(25), 25, 2300)
            val future = today.plusDays(60)
            store.setGoals(future, DailyGoals(2200))
            assertEquals(-100, store.weightGoalState(today).adjustment)
            assertEquals(goals, store.goalsFor(today))

            store.saveWeight(today, "81")
            assertFalse(store.applyWeightGoalRecommendation(today))
            assertEquals(goals, store.goalsFor(today))
            store.saveWeight(today, "82")
            assertTrue(store.applyWeightGoalRecommendation(today))
            assertFalse(store.applyWeightGoalRecommendation(today))
            assertEquals(goals, store.goalsFor(today.minusDays(1)))
            assertEquals(goals.copy(kcal = 2400), store.goalsFor(today))
            assertEquals(DailyGoals(2200), store.goalsFor(future))
            assertEquals(today.toString(), store.lastAdjustment())

            val edited = profile("79")
            store.saveOnboarding(edited, Measurement(today, "82"), store.goalsFor(today))
            assertEquals(today.toString(), store.lastAdjustment())
            store.logDays(today, 30, 2300)
            store.saveWeight(today.plusDays(29), "82")
            store.exportDiary(backup)
        }
        FoodStore(app, name).use { verifyCooldown(it) }
        FoodStore(app, "staged-cooldown").use { staged ->
            staged.readBackup(backup.toString().reader())
            FoodStore(app, "restored-cooldown").use { store ->
                store.replaceFrom(staged)
                verifyCooldown(store)
            }
        }
    }

    @Test fun writeFailureRollsBackNewDailyGoal() {
        fixture("rollback").use { store ->
            store.logDays(today.minusDays(25), 25, 2300)
            store.writableDatabase.execSQL("""CREATE TRIGGER forbid_adjustment
                BEFORE UPDATE OF last_weight_goal_adjustment_day ON user_profile
                BEGIN SELECT RAISE(ABORT, 'fixture'); END""")
            assertThrows(SQLException::class.java) { store.applyWeightGoalRecommendation(today) }
            assertEquals(goals, store.goalsFor(today))
            assertNull(store.lastAdjustment())
        }
    }

    private fun verifyCooldown(store: FoodStore) {
        assertEquals(today.toString(), store.lastAdjustment())
        assertNull(store.weightGoalState(today.plusDays(29)).adjustment)
        assertEquals(-100, store.weightGoalState(today.plusDays(30)).adjustment)
    }

    private fun progress(target: String?, vararg readings: Pair<Int, String>) =
        calculateWeightGoal(today, target, readings.map { (days, value) ->
            Measurement(today.minusDays(days.toLong()), value)
        })

    private fun fixture(
        name: String, target: String = "78", current: String = "82", kind: GoalKind = GoalKind.LOSE,
    ) =
        FoodStore(app, name).apply {
            saveOnboarding(profile(target).copy(kind = kind), Measurement(today.minusDays(30), "82"), goals)
            saveWeight(today, current)
        }

    private fun profile(target: String) = UserProfile(Sex.MALE, 1996, 180, ActivityLevel.MODERATE, GoalKind.LOSE,
        targetWeight = target)

    private fun FoodStore.lastAdjustment() =
        row("SELECT last_weight_goal_adjustment_day FROM user_profile").single()

    private fun FoodStore.logDays(first: LocalDate, count: Int, calories: Int) {
        repeat(count) { save(first.plusDays(it.toLong()), FoodDraft(name = "Обед", energy = calories.toString())) }
    }
}
