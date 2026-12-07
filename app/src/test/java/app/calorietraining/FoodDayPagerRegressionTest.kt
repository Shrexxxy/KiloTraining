package app.calorietraining

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.util.reflector.Direct
import org.robolectric.util.reflector.ForType
import org.robolectric.util.reflector.Reflector.reflector
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w393dp-h850dp")
class FoodDayPagerRegressionTest {
    @get:Rule val ui = createComposeRule()

    private val today = LocalDate.now()
    private val modelApp get() = RuntimeEnvironment.getApplication()
    private val recipes get() = ui.onNode(hasText("Рецепты") and hasClickAction())

    @Test fun heldSwipeLeftSettlesSmoothly() = checkSettle(.50f, 1)
    @Test fun heldSwipeRightSettlesSmoothly() = checkSettle(-.50f, -1)
    @Test fun heldShortSwipeReturnsSmoothly() = checkSettle(.15f, 0)

    private fun checkSettle(fraction: Float, direction: Long) {
        val day = mutableStateOf(today)
        val target = today.plusDays(direction)
        var completedSwipe: Long? = null
        var position = Float.NaN
        ui.setScreenshotContent {
            FoodDayPager(day.value, { completedSwipe = it },
                Modifier.fillMaxWidth().height(220.dp).testTag("day-pager")) { date, _ ->
                Box(Modifier.fillMaxSize()
                    .background(if (date == today) Color.DarkGray else Color(0xff223344))
                    .onGloballyPositioned { if (date == target) position = it.positionInRoot().x }) {
                    Text(date.toString(), color = Color.White)
                }
            }
        }
        val pager = ui.onNodeWithTag("day-pager")
        val left = pager.fetchSemanticsNode().boundsInRoot.left
        ui.mainClock.autoAdvance = false
        try {
            pager.holdSwipe(fraction)
            ui.mainClock.advanceTimeByFrame()
            fun distance() = ui.runOnIdle { abs(position - left) }
            val frames = mutableListOf(distance())
            assertTrue("Смещение при отпускании: ${frames.first()}", frames.first().isFinite() && frames.first() > 25f)
            ui.onRoot().performTouchInput { advanceEventTime(300); up() }
            while (frames.last() > 0f && frames.size < 60) {
                ui.mainClock.advanceTimeByFrame()
                frames += distance()
            }
            assertEquals("Страница должна доехать: $frames", 0f, frames.last(), .01f)
            assertTrue("Смещение должно уменьшаться монотонно: $frames",
                frames.zipWithNext().all { (before, after) -> after <= before })
            assertTrue("Больше двух кадров подряд без движения: $frames",
                frames.windowed(4).none { it.first() > 1f && it.first() == it.last() })
            val firstStep = frames.first() - frames.first { it < frames.first() }
            assertTrue("Слишком большой первый шаг от неподвижного пальца: $frames",
                firstStep <= frames.first() * .15f)
            repeat(30) { if (ui.runOnIdle { completedSwipe } == null) ui.mainClock.advanceTimeByFrame() }
            assertEquals(direction.takeIf { it != 0L }, ui.runOnIdle { completedSwipe })
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun flingLeftoverReachesOuterConnectionWithoutDelay() {
        val insideAt = mutableListOf<Long>()
        val aboveAt = mutableListOf<Long>()
        val inside = object : NestedScrollConnection {
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                insideAt += ui.mainClock.currentTime
                return Velocity.Zero
            }
        }
        val above = object : NestedScrollConnection {
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                aboveAt += ui.mainClock.currentTime
                return Velocity.Zero
            }
        }
        ui.setScreenshotContent {
            Box(Modifier.nestedScroll(above)) {
                FoodDayPager(today, { }, Modifier.fillMaxWidth().height(220.dp).testTag("day-pager")) { _, _ ->
                    Box(Modifier.fillMaxSize().nestedScroll(inside).verticalScroll(rememberScrollState())) {
                        Text("Короткий список без запаса прокрутки", color = Color.White)
                    }
                }
            }
        }
        ui.mainClock.autoAdvance = false
        try {
            ui.onNodeWithTag("day-pager").performTouchInput {
                swipeWithVelocity(center + Offset(0f, 60f), center + Offset(-40f, -60f), 4000f, 60)
            }
            repeat(90) { ui.mainClock.advanceTimeByFrame() }
            assertTrue("Соединение внутри страницы не получило остаток взмаха", insideAt.isNotEmpty())
            assertTrue("Соединение над листалкой не получило остаток взмаха", aboveAt.isNotEmpty())
            val delay = aboveAt.first() - insideAt.first()
            assertTrue("Остаток взмаха дошёл до верхнего соединения через $delay мс", delay < 50)
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun settledPageAndNewCenterLookTheSame() {
        val next = today.plusDays(1)
        val goals = DailyGoals(kcal = 2000)
        val state = mutableStateOf(FoodUiState(day = today, loaded = true,
            dayPreviews = previewsAroundToday() + (next to FoodDayPreview(emptyList(), goals))))
        var completedSwipe: Long? = null
        val screen = ui.setScreenshotContent {
            FoodContent(state.value, {}, onDaySwipe = { completedSwipe = it })
        }
        val list = ui.mealList()
        list.assertIsDisplayed()
        ui.mainClock.autoAdvance = false
        try {
            list.holdSwipe(.50f)
            ui.onRoot().performTouchInput { advanceEventTime(300); up() }
            repeat(60) { if (completedSwipe == null) ui.mainClock.advanceTimeByFrame() }
            assertEquals(1L, completedSwipe)
            val top = ui.onNodeWithTag("nutrition-header").fetchSemanticsNode().boundsInRoot.bottom.toInt()
            val before = screen.captureScreen("food-held-swipe-before-day.png")
            ui.runOnIdle { state.value = state.value.copy(day = next, goals = goals) }
            repeat(2) { ui.mainClock.advanceTimeByFrame() }
            val after = screen.captureScreen("food-held-swipe-after-day.png")
            val changed = before.changedPixels(after, top, before.height)
            before.recycle()
            after.recycle()
            assertTrue("Изменилось ${changed * 100}% пикселей", changed <= .03)
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    @Test
    @Config(shadows = [FoodDayQueries::class])
    fun savingReadsOnlyTheCurrentDayInsideTheWriteTransaction() {
        val model = showFood()
        val queries = mutableListOf<Pair<String, Boolean>>()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        FoodDayQueries.onRead = { date, inTransaction ->
            synchronized(queries) { queries += date to inTransaction }
            if (date != today.toString() && started.count > 0L) {
                started.countDown()
                check(release.await(30, TimeUnit.SECONDS))
            }
        }
        try {
            ui.runOnIdle {
                model.onEvent(FoodEvent.Edit(FoodDraft(name = "Овсянка", energy = "100")))
                model.onEvent(FoodEvent.Save)
            }
            ui.awaitUntil(10_000) { started.count == 0L }
            val reads = synchronized(queries) { queries.toList() }
            assertTrue("Чтение соседей в транзакции: $reads", reads.none { it.first != today.toString() && it.second })
            assertTrue("Текущий день прочитан после записи: $reads", (today.toString() to true) in reads)
            assertTrue("Текущий день виден во время чтения соседей",
                model.uiState.value.let { !it.busy && it.rows.any { row -> row.name == "Овсянка" } })
        } finally {
            release.countDown()
            FoodDayQueries.onRead = null
        }
    }

    @Test fun deferredRecipesDoNotFollowASwipe() {
        val state = mutableStateOf(FoodUiState(day = today, loaded = true, busy = true,
            dayPreviews = previewsAroundToday()))
        val release = CountDownLatch(1)
        var opened = false
        ui.setScreenshotContent {
            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) { check(release.await(30, TimeUnit.SECONDS)) }
                state.value = state.value.copy(busy = false)
            }
            FoodContent(state.value, { if (it == FoodEvent.Recipes) opened = true },
                onDaySwipe = { state.value = state.value.copy(day = state.value.day.plusDays(it)) })
        }
        try {
            recipes.performClick()
            ui.mealList().holdSwipe(.50f)
            ui.onRoot().performTouchInput { advanceEventTime(300); up() }
            ui.awaitUntil(10_000) { state.value.day == today.plusDays(1) }
            release.countDown()
            ui.awaitUntil(10_000) { !state.value.busy }
            assertFalse(ui.runOnIdle { opened })
        } finally {
            release.countDown()
        }
    }

    @Test fun deferredRecipesOpenWhenTheUserStaysOnTheSameDay() {
        val io = GatedRead()
        val model = showFood(io)
        val gate = io.pauseNext()
        try {
            ui.runOnIdle { model.onEvent(FoodEvent.Goal(2000, MacroGoals())) }
            ui.awaitUntil(10_000) { gate.started.count == 0L }
            recipes.performClick()
            ui.onNodeWithText("Мои рецепты").assertDoesNotExist()
            gate.release.countDown()
            ui.awaitUntil(10_000) { ui.onNodeWithText("Мои рецепты").isDisplayed() }
            assertEquals(today, model.uiState.value.day)
        } finally {
            gate.release.countDown()
        }
    }

    @Test fun leavingPendingTodayReturnDoesNotFadeTheNextSwipeToToday() {
        val yesterday = today.minusDays(1)
        val state = mutableStateOf(FoodUiState(
            day = yesterday.minusDays(1), loaded = true,
            dayPreviews = previewsAroundToday(),
        ))
        var returnRequested = false
        var queuedSwipe: Long? = null
        val release = CountDownLatch(1)
        val screen = ui.setScreenshotContent {
            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) { check(release.await(30, TimeUnit.SECONDS)) }
                state.value = state.value.copy(day = today.plusDays(requireNotNull(queuedSwipe)), busy = false)
                returnRequested = false
            }
            FoodContent(state.value, { event ->
                if (event == FoodEvent.Day(today)) {
                    returnRequested = true
                    state.value = state.value.copy(busy = true)
                }
            }, onDaySwipe = { delta ->
                if (returnRequested) queuedSwipe = delta
                else state.value = state.value.copy(day = state.value.day.plusDays(delta))
            })
        }
        try {
            ui.onNodeWithText("К сегодня").performClick()
            ui.awaitUntil(10_000) { returnRequested }
            ui.mealList().holdSwipe(-.50f)
            ui.onRoot().performTouchInput { advanceEventTime(300); up() }
            ui.awaitUntil(10_000) { queuedSwipe == -1L }
            release.countDown()
            ui.awaitUntil(10_000) {
                ui.onNodeWithText(yesterday.caption()).isDisplayed() && ui.mealList().isDisplayed()
            }
            ui.mainClock.autoAdvance = false
            ui.mealList().holdSwipe(.50f)
            ui.onRoot().performTouchInput { advanceEventTime(300); up() }
            repeat(60) {
                if (state.value.day != today) ui.mainClock.advanceTimeByFrame()
            }
            assertEquals(today, state.value.day)
            repeat(2) { ui.mainClock.advanceTimeByFrame() }
            val first = screen.captureScreen("food-swiped-today-first.png")
            ui.mainClock.advanceTimeBy(200)
            val settled = screen.captureScreen("food-swiped-today-settled.png")
            val top = ui.onNodeWithTag("nutrition-header").fetchSemanticsNode().boundsInRoot.bottom.toInt()
            val difference = first.changedPixels(settled, top, settled.height)
            assertTrue("Затухание обычного свайпа: ${difference * 100}% пикселей", difference <= .03)
            first.recycle()
            settled.recycle()
        } finally {
            release.countDown()
            ui.mainClock.autoAdvance = true
        }
    }

    private fun previewsAroundToday() = (-3L..2L).associate {
        today.plusDays(it) to FoodDayPreview(emptyList(), DailyGoals())
    }

    private fun showFood(io: CoroutineDispatcher = Dispatchers.IO): FoodViewModel {
        val model = FoodViewModel(modelApp, io, { null }) { emptyList() }
        ui.setScreenshotContent {
            FoodContent(model.uiState.collectAsState().value, model::onEvent, onDaySwipe = model::swipeDay)
        }
        ui.awaitUntil(10_000) {
            model.uiState.value.let { it.loaded && it.dayPreviews.size == 4 } && ui.mealList().isDisplayed()
        }
        return model
    }

    private fun SemanticsNodeInteraction.holdSwipe(fraction: Float) = performTouchInput {
        val start = Offset(width * if (fraction > 0) .78f else .22f, centerY)
        down(start)
        for (step in 1..8) moveTo(start - Offset(width * fraction * step / 8, 0f), delayMillis = 16)
    }

    private fun Bitmap.changedPixels(other: Bitmap, top: Int, bottom: Int): Double {
        val pixels = IntArray(width * (bottom - top))
        val next = IntArray(pixels.size)
        getPixels(pixels, 0, width, 0, top, width, bottom - top)
        other.getPixels(next, 0, width, 0, top, width, bottom - top)
        return pixels.indices.count { pixels[it] != next[it] }.toDouble() / pixels.size
    }

    private class GatedRead : CoroutineDispatcher() {
        private var next: Gate? = null

        fun pauseNext() = Gate().also { next = it }

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            val gate = next
            next = null
            Dispatchers.IO.dispatch(context) {
                if (gate != null) {
                    gate.started.countDown()
                    check(gate.release.await(30, TimeUnit.SECONDS))
                }
                block.run()
            }
        }

        class Gate {
            val started = CountDownLatch(1)
            val release = CountDownLatch(1)
        }
    }
}

@Implements(SQLiteDatabase::class)
class FoodDayQueries {
    @RealObject private lateinit var db: SQLiteDatabase

    @Implementation
    fun rawQuery(sql: String, args: Array<String>?): Cursor {
        if (sql.contains("FROM food f LEFT JOIN venue v ON f.venue_id = v.id WHERE day = ?") ||
            sql.contains("FROM goal WHERE start_day <= ?")
        ) {
            onRead?.invoke(requireNotNull(args).single(), db.inTransaction())
        }
        return reflector(DatabaseQueries::class.java, db).rawQuery(sql, args)
    }

    @ForType(SQLiteDatabase::class)
    interface DatabaseQueries {
        @Direct fun rawQuery(sql: String, args: Array<String>?): Cursor
    }

    companion object {
        @Volatile var onRead: ((String, Boolean) -> Unit)? = null
    }
}
