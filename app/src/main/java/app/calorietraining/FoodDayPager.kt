package app.calorietraining

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import java.time.LocalDate

@Composable
internal fun FoodDayPager(
    day: LocalDate,
    onSwipe: ((Long) -> Unit)?,
    modifier: Modifier = Modifier,
    swipeEnabled: Boolean = true,
    content: @Composable (LocalDate, Boolean) -> Unit,
) {
    if (onSwipe == null) {
        Box(modifier) { content(day, true) }
        return
    }

    // Дата, выбранная извне, открывается сразу в центре. После свайпа там уже тот же день.
    key(day) {
        val pager = remember { PagerState(currentPage = 1) { 3 } }
        val selectDay by rememberUpdatedState(onSwipe)
        LaunchedEffect(pager) {
            snapshotFlow { pager.settledPage }.collect { page ->
                if (page != 1) selectDay((page - 1).toLong())
            }
        }
        HorizontalPager(
            state = pager,
            modifier = modifier,
            userScrollEnabled = swipeEnabled && pager.settledPage == 1,
            flingBehavior = PagerDefaults.flingBehavior(
                state = pager,
                snapAnimationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                snapPositionalThreshold = .25f,
            ),
        ) { page ->
            val selected = page == 1
            val accessibility = if (selected) Modifier else Modifier.clearAndSetSemantics { hideFromAccessibility() }
            Box(Modifier.fillMaxSize().then(accessibility)) {
                content(day.plusDays((page - 1).toLong()), selected)
            }
        }
    }
}
