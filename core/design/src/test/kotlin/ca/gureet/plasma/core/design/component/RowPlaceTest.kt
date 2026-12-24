// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.core.design.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import ca.gureet.plasma.core.design.PlasmaColors
import ca.gureet.plasma.core.design.PlasmaSurface
import ca.gureet.plasma.core.design.px
import ca.gureet.plasma.core.testing.ScreenshotTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A row's place ([RowPlace]): focus comes back to the tile that had it last, until the row is
 * taken back to its start. Then it comes in at the first tile, as it did at first, and from there
 * the row keeps its place again.
 */
class RowPlaceTest : ScreenshotTest() {
    private lateinit var place: RowPlace
    private lateinit var scope: CoroutineScope
    private val above = FocusRequester()

    /** A tile with a row of [tiles] under it: by default more than the screen has room for. */
    private fun show(tiles: Int = TILES) {
        screen {
            place = rememberRowPlace()
            scope = rememberCoroutineScope()
            val first = remember { FocusRequester() }
            Column(Modifier.fillMaxSize().background(PlasmaColors.Bg)) {
                PlasmaSurface(onClick = {}, modifier = Modifier.padding(start = 96.px).size(200.px).focusRequester(above), description = "Above") {}
                PlasmaRow(gap = 24.px, modifier = Modifier.padding(top = 40.px), place = place, focusFallback = first) {
                    items(tiles) { i ->
                        PlasmaSurface(onClick = {}, modifier = Modifier.size(300.px).then(if (i == 0) Modifier.focusRequester(first) else Modifier), description = "Tile $i") {}
                    }
                }
            }
        }
        compose.runOnIdle { above.requestFocus() }
        compose.waitForIdle()
        focusedOn("Above")
    }

    private fun focusedOn(description: String) = focused().assert(hasContentDescription(description))

    private fun assertAtItsStart() = compose.runOnIdle {
        assertEquals("The first tile in sight", 0, place.list.firstVisibleItemIndex)
        assertEquals("How far past its edge the row is", 0, place.list.firstVisibleItemScrollOffset)
    }

    /** Down into the row and along it, and back up to the tile above. */
    private fun leaveItMovedAlong() {
        press(Key.DirectionDown)
        focusedOn("Tile 0")
        press(Key.DirectionRight, times = 4)
        focusedOn("Tile 4")
        press(Key.DirectionUp)
        focusedOn("Above")
        compose.runOnIdle { assertTrue("Moved along", place.list.firstVisibleItemIndex > 0) }
    }

    @Test fun focusComesBackToTheTileThatHadItLast() {
        show()
        leaveItMovedAlong()
        press(Key.DirectionDown)
        focusedOn("Tile 4")
    }

    @Test fun backAtItsStartItComesInAtTheFirstTileAndKeepsItsPlaceAgainFromThere() {
        show()
        leaveItMovedAlong()
        compose.runOnIdle { place.backToStart() }
        assertAtItsStart()
        press(Key.DirectionDown)
        focusedOn("Tile 0")
        press(Key.DirectionRight, times = 2)
        press(Key.DirectionUp)
        press(Key.DirectionDown)
        focusedOn("Tile 2")
    }

    /** A row that all fits on the screen stays where it is, and forgets its tile all the same. */
    @Test fun aRowThatAllFitsForgetsItsTileToo() {
        show(tiles = 3)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        focusedOn("Tile 1")
        // Up from the second tile, there's only the one above.
        press(Key.DirectionUp)
        focusedOn("Above")
        assertAtItsStart()
        compose.runOnIdle { place.backToStart() }
        press(Key.DirectionDown)
        focusedOn("Tile 0")
    }

    @Test fun inSightItsStartFadesInWhereItHadMovedAlong() {
        show()
        leaveItMovedAlong()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { scope.launch { place.backToStartInSight() } }
        compose.mainClock.advanceTimeByFrame()
        // There at once, and nothing of it seen in full before it fades in.
        assertAtItsStart()
        compose.runOnIdle { assertTrue("Faded at first, at ${place.fade.alpha}", place.fade.alpha < 0.5f) }
        compose.mainClock.advanceTimeBy(FADED_IN_MS)
        compose.runOnIdle { assertEquals(1f, place.fade.alpha, 0f) }
    }

    @Test fun atItsStartAlreadyItDoesNotFade() {
        show()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { scope.launch { place.backToStartInSight() } }
        repeat(4) {
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle { assertEquals(1f, place.fade.alpha, 0f) }
        }
        assertAtItsStart()
    }

    private companion object {
        const val TILES = 14

        /** Longer than what changes in place takes to fade in (brief 2.6). */
        const val FADED_IN_MS = 400L
    }
}
