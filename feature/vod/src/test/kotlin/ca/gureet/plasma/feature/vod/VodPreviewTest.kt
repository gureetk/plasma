// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.feature.vod

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.IntSize
import ca.gureet.plasma.core.design.PlasmaColors
import ca.gureet.plasma.core.design.component.LocalImageResolver
import ca.gureet.plasma.core.design.component.PreviewImageResolver
import ca.gureet.plasma.core.design.px
import ca.gureet.plasma.core.testing.ScreenshotTest
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The title with focus, enlarged beside Movies' and Series' grids (docs/decisions.md, An enlarged poster beside the grid). */
class VodPreviewTest : ScreenshotTest() {
    /** The titles whose details were asked for, in order. */
    private val asked = mutableListOf<String>()

    private val actions = VodBrowseActions(details = ::details)

    private fun details(id: String): Flow<VodDetails?> = flow {
        asked += id
        emit(VodSamples.details(id))
    }

    private fun about(id: String) = checkNotNull(VodSamples.details(id)).synopsis

    /** To the right of the grid, where only the preview is. */
    private val besideTheGrid = SemanticsMatcher("beside the grid") { it.boundsInRoot.left > GRID_ENDS_PX }

    private fun shows(text: String) = compose.onNode(hasText(text) and besideTheGrid).assertExists()

    private fun gone(text: String) = compose.onNode(hasText(text) and besideTheGrid).assertDoesNotExist()

    private fun showsRating(rating: String) = compose.onNode(hasContentDescription("Rated $rating out of 10") and besideTheGrid).assertExists()

    private fun focusedOn(name: String) = compose.onNodeWithContentDescription(name).assertIsFocused()

    /** Lets [ms] go by, a frame at a time, with nothing else running the clock on. */
    private fun letPass(ms: Long) = compose.mainClock.advanceTimeBy(ms)

    @Test fun theTitleTheScreenOpensOnIsReadAboutAtOnce() {
        screen { VodBrowseScreen(VodSamples.movies, actions) }

        shows("The Last Lighthouse")
        shows("2025")
        shows("Drama")
        // What's left of a movie that was started, not its length.
        shows("1 h 02 min left")
        showsRating("8.2")
        shows(about("lighthouse"))
        assertEquals(listOf("lighthouse"), asked)
    }

    @Test fun theNameFollowsEachPressAndTheRestComesOnceFocusRests() {
        screen { VodBrowseScreen(VodSamples.movies, actions) }
        compose.mainClock.autoAdvance = false

        press(Key.DirectionLeft)
        letPass(FRAMES_MS)
        // What came with the grid is there: the name, the year and the rating.
        shows("Neon Tide")
        shows("2026")
        showsRating("7.1")
        // The last one's is gone, and nothing is asked about this one yet.
        gone("The Last Lighthouse")
        gone(about("lighthouse"))
        gone("Thriller")
        assertEquals(listOf("lighthouse"), asked)

        letPass(REST_MS)
        shows(about("neon"))
        shows("Thriller")
        shows("1 h 52 min")
        assertEquals(listOf("lighthouse", "neon"), asked)
    }

    @Test fun aHeldKeyReadsOnlyAboutTheTitlesItRestsOn() {
        screen { VodBrowseScreen(VodSamples.movies, actions) }
        // On to Glass Orchard, past Ember Road as the key repeats, and to Low Orbit at the row's end.
        hold(Key.DirectionRight, 700)
        focusedOn("Low Orbit")
        shows("Low Orbit")
        letPass(REST_MS)
        shows(about("loworbit"))
        assertEquals(listOf("lighthouse", "orchard", "loworbit"), asked)
    }

    /** Notes each enlarged poster it's asked for: whose, how large, and whether focus had rested on it. */
    private class NotingResolver : PreviewImageResolver {
        val asked = mutableListOf<Triple<String, IntSize, Boolean>>()

        @Composable
        override fun painter(model: String): Painter = remember { ColorPainter(PlasmaColors.Surface2) }

        @Composable
        override fun preview(model: String, size: IntSize, rested: Boolean): Painter {
            SideEffect { asked += Triple(model, size, rested) }
            return painter(model)
        }
    }

    @Test fun theSharperPosterWaitsForFocusToRest() {
        val images = NotingResolver()
        fun poster(id: String, rested: Boolean) =
            Triple(checkNotNull(VodSamples.movies.titles.getValue("recent").first { it.id == id }.poster), IntSize(400, 600), rested)
        screen { CompositionLocalProvider(LocalImageResolver provides images) { VodBrowseScreen(VodSamples.movies, actions) } }
        assertEquals(listOf(poster("lighthouse", rested = true)), images.asked.distinct())

        images.asked.clear()
        compose.mainClock.autoAdvance = false
        press(Key.DirectionLeft)
        letPass(FRAMES_MS)
        // The copy the grid has, at once.
        assertEquals(listOf(poster("neon", rested = false)), images.asked.distinct())
        letPass(REST_MS)
        assertEquals(listOf(poster("neon", rested = false), poster("neon", rested = true)), images.asked.distinct())
    }

    @Test fun detailsStillBeingReadShowWhenTheyCome() {
        val known = MutableStateFlow<VodDetails?>(null)
        screen { VodBrowseScreen(VodSamples.movies, VodBrowseActions(details = { known })) }
        shows("The Last Lighthouse")
        gone("Drama")
        gone(about("lighthouse"))

        known.value = VodSamples.details("lighthouse")
        compose.waitForIdle()
        shows("Drama")
        shows(about("lighthouse"))
    }

    @Test fun focusNeverGoesIntoIt() {
        screen { VodBrowseScreen(VodSamples.movies, actions) }
        press(Key.DirectionRight, times = 5)
        focusedOn("Low Orbit")
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        focusedOn("Paper Kingdoms")
    }

    @Test fun fromTheCategoriesItsTheTitleFocusWouldGoTo() {
        screen { VodBrowseScreen(VodSamples.movies, actions) }
        press(Key.DirectionLeft, times = 2)
        focused().assert(hasText("Recently Added"))
        letPass(REST_MS)
        shows("Neon Tide")
        shows(about("neon"))

        // The next category's first title comes with its posters, and is read about once focus has
        // rested there: a user going down the list asks nothing about the categories on the way.
        compose.mainClock.autoAdvance = false
        press(Key.DirectionDown)
        focused().assert(hasText("Continue Watching"))
        letPass(CATEGORY_MS)
        shows("The Last Lighthouse")
        gone(about("lighthouse"))
        assertEquals(listOf("lighthouse", "neon"), asked)
        letPass(REST_MS)
        shows(about("lighthouse"))
        assertEquals(listOf("lighthouse", "neon", "lighthouse"), asked)
    }

    @Test fun anotherOrderKeepsTheTitleItShows() {
        screen { VodBrowseScreen(VodSamples.movies, actions) }
        press(Key.ProgramYellow)
        focusedOn("The Last Lighthouse")
        shows(about("lighthouse"))
        assertEquals(listOf("lighthouse"), asked)
    }

    @Test fun noneForALockedCategoryOrAnEmptyOne() {
        val base = VodSamples.movies
        var state by mutableStateOf(base.copy(selectedCategoryId = "drama", locked = setOf("drama")))
        screen { VodBrowseScreen(state, actions) }
        compose.onNodeWithText("Drama is locked").assertExists()
        gone("The Last Lighthouse")

        // Unlocked, it has its first title.
        state = base.copy(selectedCategoryId = "drama")
        compose.waitForIdle()
        shows("The Last Lighthouse")

        state = base.copy(selectedCategoryId = "drama", titles = mapOf("drama" to emptyList()))
        compose.waitForIdle()
        gone("The Last Lighthouse")
        compose.onNodeWithText("No movies in this category yet.").assertExists()
    }

    @Test fun aSeriesSaysItsYearsItsGenreAndItsSeasons() {
        screen { VodBrowseScreen(VodSamples.series.copy(focusedId = "kingsway"), actions) }
        val kingsway = checkNotNull(VodSamples.details("kingsway"))
        shows("Kingsway")
        shows(checkNotNull(kingsway.years))
        shows(checkNotNull(kingsway.genre))
        shows("${kingsway.seasons} Seasons")
        shows(kingsway.synopsis)
    }

    @Test fun aSeriesInProgressSaysWhichEpisodeAndWhatsLeftOfIt() {
        screen { VodBrowseScreen(VodSamples.series.copy(focusedId = "atlas"), actions) }
        shows("Atlas Station")
        shows("Resume S2, E4")
        shows("18 min left")
        gone("3 Seasons")
    }

    /** Thirty rows of movies, so there are some above and below. */
    private val manyMovies = VodSamples.movies.let { base ->
        val some = base.titles.getValue("recent")
        val many = List(MANY) { i -> some[i % some.size].copy(id = "m$i", title = "Movie $i", added = (MANY - i).toLong()) }
        base.copy(titles = mapOf("recent" to many), focusedId = "m27")
    }

    /** Where a poster's middle is, in board pixels: as it grows, that stays where it is. */
    private fun middleOf(name: String): Float = with(compose.onNodeWithContentDescription(name).getUnclippedBoundsInRoot()) { (top + bottom) / 2 / 1.px }

    @Test fun theFocusedRowIsTheMiddleOneOfThree() {
        screen { VodBrowseScreen(manyMovies, actions) }
        focusedOn("Movie 27")
        assertMiddle("Movie 27", MIDDLE_ROW_PX)
        // One whole row above, and one below.
        assertMiddle("Movie 22", MIDDLE_ROW_PX - ROW_PX)
        assertMiddle("Movie 32", MIDDLE_ROW_PX + ROW_PX)

        press(Key.DirectionDown)
        focusedOn("Movie 32")
        assertMiddle("Movie 32", MIDDLE_ROW_PX)
        // A held key brings the grid along to the same place: down one row, then more as it repeats.
        hold(Key.DirectionDown, 600)
        val row = List(MANY / 5) { "Movie ${it * 5 + 2}" }.first { name -> runCatching { focusedOn(name) }.isSuccess }
        assertTrue("Holding Down stopped at $row", row !in listOf("Movie 32", "Movie 37", "Movie 147"))
        assertMiddle(row, MIDDLE_ROW_PX)
        shows(row)

        // The first row is at the top, with nothing above it.
        hold(Key.DirectionUp, 4_000)
        focusedOn("Movie 2")
        assertMiddle("Movie 2", MIDDLE_ROW_PX - ROW_PX)
    }

    private fun assertMiddle(name: String, px: Float) {
        val middle = middleOf(name)
        assertTrue("$name's middle is at $middle px, not $px", abs(middle - px) < 2f)
    }

    private companion object {
        /** The grid's right edge, in pixels; the preview starts at 1424. */
        const val GRID_ENDS_PX = 1_382f

        /** Long enough for a press to show, and well short of [REST_MS]. */
        const val FRAMES_MS = 50L

        /** Past the 0.3 s focus rests for before a title's details are asked for. */
        const val REST_MS = 400L

        /** Past the 0.3 s focus rests on a category before its posters show, short of a title's own wait after it. */
        const val CATEGORY_MS = 400L

        const val MANY = 150
        const val ROW_PX = 274f

        /** The first row starts at 226 px and a poster is 252 px high; the middle row is the one under it. */
        const val MIDDLE_ROW_PX = 226f + 252f / 2 + ROW_PX
    }
}
