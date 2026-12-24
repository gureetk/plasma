// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.core.design.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import ca.gureet.plasma.core.design.HeldWays
import ca.gureet.plasma.core.design.LocalHeldKeys
import ca.gureet.plasma.core.design.SwapFade
import ca.gureet.plasma.core.design.keepsHeldKeys
import ca.gureet.plasma.core.design.px
import ca.gureet.plasma.core.design.swapFade
import kotlin.math.roundToInt

/**
 * Scrolls just enough to bring the focused item into view with [contextPx] more past it, at either
 * end: one more row of a list (Live TV's groups), or nothing more for a grid that shows whole rows.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class ContextBringIntoViewSpec(private val contextPx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val leading = offset - contextPx
        val trailing = offset + size + contextPx - containerSize
        return when {
            leading < 0f -> leading
            trailing > 0f -> trailing
            else -> 0f
        }
    }
}

/** Scrolls so the focused item's leading edge sits [fraction] of the way into the container. */
@OptIn(ExperimentalFoundationApi::class)
private class FractionBringIntoViewSpec(private val fraction: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        offset - fraction * containerSize
}

/** Where a [PlasmaColumn] or [PlasmaGrid] keeps the focused item while there's room: 30 % of the way down. */
const val LIST_PIVOT = 0.3f

/**
 * Puts item [index] where the list keeps focus ([pivot] of the way down) in the next frame, at once
 * rather than easing there: for a held arrow (the owner's ask, 1 November), which moves focus on
 * faster than an ease could follow. Focus can then go to the item without the list moving again.
 */
fun LazyListState.jumpToPivot(index: Int, pivot: Float = LIST_PIVOT) =
    requestScrollToItem(index, layoutInfo.beforeContentPadding - (layoutInfo.viewportSize.height * pivot).roundToInt())

/** [LazyListState.jumpToPivot] for a grid: the row of item [index] goes [pivot] of the way down. */
fun LazyGridState.jumpToPivot(index: Int, pivot: Float = LIST_PIVOT) =
    requestScrollToItem(index, layoutInfo.beforeContentPadding - (layoutInfo.viewportSize.height * pivot).roundToInt())

/**
 * A vertical list that keeps the focused item about 30 % of the way down while there's room to
 * scroll (brief 6.6), so focus never runs to the bottom edge and scrolling doesn't jump. With
 * [pivot] null it scrolls only when the focused item would leave the list, keeping [context] more
 * in view past it (a channel list down the side). Focus comes back to the item that had it last,
 * or the first time to [focusFallback].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlasmaColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    gap: Dp = 0.px,
    contentPadding: PaddingValues = PaddingValues(),
    pivot: Float? = LIST_PIVOT,
    context: Dp = 0.px,
    focusFallback: FocusRequester = FocusRequester.Default,
    content: LazyListScope.() -> Unit,
) {
    val contextPx = with(LocalDensity.current) { context.toPx() }
    val spec = remember(pivot, contextPx) { if (pivot != null) FractionBringIntoViewSpec(pivot) else ContextBringIntoViewSpec(contextPx) }
    val held = LocalHeldKeys.current
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        LazyColumn(
            // A held Up or Down stops at the list's ends (the owner's ask, 1 November).
            modifier = modifier.keepsHeldKeys(held, HeldWays.Vertical).focusRestorer(focusFallback),
            state = state,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(gap),
            content = content,
        )
    }
}

/**
 * A grid of posters that keeps the focused row [pivot] of the way down while there's room to
 * scroll, like [PlasmaColumn]: about 30 %, or where the middle one of three whole rows starts
 * (Movies and Series). Focus comes back to the poster that had it last. With [pivot] null it
 * scrolls only as far as the focused row needs, for a grid that shows two whole rows at a time
 * (Recordings, board 17).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlasmaGrid(
    columns: Int,
    columnGap: Dp,
    rowGap: Dp,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(),
    pivot: Float? = LIST_PIVOT,
    content: LazyGridScope.() -> Unit,
) {
    val spec = remember(pivot) { if (pivot != null) FractionBringIntoViewSpec(pivot) else ContextBringIntoViewSpec(0f) }
    val held = LocalHeldKeys.current
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            // A held arrow stops at the grid's edges (the owner's ask, 1 November).
            modifier = modifier.keepsHeldKeys(held, HeldWays.All).focusRestorer(),
            state = state,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(columnGap),
            verticalArrangement = Arrangement.spacedBy(rowGap),
            content = content,
        )
    }
}

/**
 * Scrolls so the focused item's leading edge sits [pivotPx] from the container's edge. The list
 * clamps at its end, so the last items come into view normally.
 */
@OptIn(ExperimentalFoundationApi::class)
private class LeadingEdgeBringIntoViewSpec(private val pivotPx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - pivotPx
}

/**
 * Where a [PlasmaRow] has been left: how far along it is ([list]), and that focus comes back to
 * the tile that had it last. A screen that opens afresh takes its rows [backToStart].
 */
@Stable
class RowPlace internal constructor(val list: LazyListState) {
    /** The row's start, fading in where the row had been. */
    internal val fade = SwapFade()

    /**
     * Focus next comes in as it did the first time, past the tile that had it last. It's read as
     * focus comes in, and nothing is drawn by it, so it isn't state.
     */
    internal var forgotten = false

    /** Takes the row back to how it came: at its start, with focus next coming in there. */
    fun backToStart() {
        forgotten = true
        list.requestScrollToItem(0)
    }

    /**
     * [backToStart] for a row in sight. Where it had been moved along, its start fades in, as what
     * changes in place does (brief 2.6): nothing of what's between is made or shown on the way.
     */
    suspend fun backToStartInSight() {
        val movedAlong = list.canScrollBackward
        backToStart()
        if (movedAlong) fade.fadeIn()
    }
}

@Composable
fun rememberRowPlace(): RowPlace {
    val list = rememberLazyListState()
    return remember(list) { RowPlace(list) }
}

/**
 * Once the row has gone [RowPlace.backToStart], focus coming into it goes to [first]. It's put
 * before the row's focus restorer, and so has its say over it.
 */
private fun Modifier.comesInAtStart(place: RowPlace, first: FocusRequester): Modifier = focusProperties {
    if (place.forgotten) {
        onEnter = {
            place.forgotten = false
            if (first != FocusRequester.Default) first.requestFocus()
        }
    }
}

/**
 * A row of tiles that runs from the screen's left edge to its right, starting at x 96 and peeking
 * past the right edge. Moving right keeps the focused tile at the left (x 96) until the row reaches
 * its end (brief 4.2). Focus comes back to the tile that had it last, or the first time to
 * [focusFallback] (the current episode, say) when that's on screen. A screen that can take the row
 * back to its start hands it its [place].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlasmaRow(
    gap: Dp,
    modifier: Modifier = Modifier,
    place: RowPlace? = null,
    state: LazyListState = place?.list ?: rememberLazyListState(),
    startPadding: Dp = 96.px,
    endPadding: Dp = 96.px,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    focusFallback: FocusRequester = FocusRequester.Default,
    content: LazyListScope.() -> Unit,
) {
    val pivot = with(LocalDensity.current) { startPadding.toPx() }
    val spec = remember(pivot) { LeadingEdgeBringIntoViewSpec(pivot) }
    val held = LocalHeldKeys.current
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        LazyRow(
            // A held Left or Right stops at the row's ends (the owner's ask, 1 November).
            modifier = modifier
                .keepsHeldKeys(held, HeldWays.Horizontal)
                .then(if (place != null) Modifier.comesInAtStart(place, focusFallback) else Modifier)
                .focusRestorer(focusFallback)
                .then(if (place != null) Modifier.swapFade(place.fade) else Modifier),
            state = state,
            contentPadding = PaddingValues(start = startPadding, end = endPadding),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = verticalAlignment,
            content = content,
        )
    }
}
