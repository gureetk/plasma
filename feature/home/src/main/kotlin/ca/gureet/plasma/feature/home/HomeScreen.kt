// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.feature.home

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import ca.gureet.plasma.core.design.FocusStyle
import ca.gureet.plasma.core.design.InItsTurn
import ca.gureet.plasma.core.design.LocalAccent
import ca.gureet.plasma.core.design.LocalLighterEffects
import ca.gureet.plasma.core.design.LocalFocused
import ca.gureet.plasma.core.design.LocalReduceMotion
import ca.gureet.plasma.core.design.LocalScreenShown
import ca.gureet.plasma.core.design.LocalShowChannelNumbers
import ca.gureet.plasma.core.design.PlasmaColors
import ca.gureet.plasma.core.design.PlasmaMotion
import ca.gureet.plasma.core.design.PlasmaShapes
import ca.gureet.plasma.core.design.PlasmaSurface
import ca.gureet.plasma.core.design.PlasmaText
import ca.gureet.plasma.core.design.PlasmaType
import ca.gureet.plasma.core.design.SelectKeys
import ca.gureet.plasma.core.design.Turns
import ca.gureet.plasma.core.design.absolute
import ca.gureet.plasma.core.design.fade
import ca.gureet.plasma.core.design.itemMotion
import ca.gureet.plasma.core.design.moveLift
import ca.gureet.plasma.core.design.rememberMoveLift
import ca.gureet.plasma.core.design.rememberStepBack
import ca.gureet.plasma.core.design.stepBack
import ca.gureet.plasma.core.design.component.AppArtwork
import ca.gureet.plasma.core.design.component.BlurredImage
import ca.gureet.plasma.core.design.component.FadeBetween
import ca.gureet.plasma.core.design.component.GraphiteFill
import ca.gureet.plasma.core.design.component.ImageBadge
import ca.gureet.plasma.core.design.component.LiveMark
import ca.gureet.plasma.core.design.component.LogoImage
import ca.gureet.plasma.core.design.component.LogoPlate
import ca.gureet.plasma.core.design.component.LogoSize
import ca.gureet.plasma.core.design.component.MoveArrow
import ca.gureet.plasma.core.design.component.OptionsSheet
import ca.gureet.plasma.core.design.component.PlasmaImage
import ca.gureet.plasma.core.design.component.PlasmaRow
import ca.gureet.plasma.core.design.component.PosterTile
import ca.gureet.plasma.core.design.component.ProgramSheet
import ca.gureet.plasma.core.design.component.ProgressBar
import ca.gureet.plasma.core.design.component.RowPlace
import ca.gureet.plasma.core.design.component.SheetHost
import ca.gureet.plasma.core.design.component.SheetOption
import ca.gureet.plasma.core.design.component.TopBar
import ca.gureet.plasma.core.design.component.TopTab
import ca.gureet.plasma.core.design.component.brightness
import ca.gureet.plasma.core.design.component.carry
import ca.gureet.plasma.core.design.component.drawnDownTo
import ca.gureet.plasma.core.design.component.paintedOnce
import ca.gureet.plasma.core.design.component.paintedOnceAt
import ca.gureet.plasma.core.design.component.keepInView
import ca.gureet.plasma.core.design.component.rememberNow
import ca.gureet.plasma.core.design.component.rememberRowPlace
import ca.gureet.plasma.core.design.icon.PlasmaIcon
import ca.gureet.plasma.core.design.icon.PlasmaIcons
import ca.gureet.plasma.core.design.plasmaStyle
import ca.gureet.plasma.core.design.px
import ca.gureet.plasma.core.design.unspoken
import ca.gureet.plasma.core.model.Formats
import ca.gureet.plasma.core.model.HomeRow
import ca.gureet.plasma.feature.home.R
import ca.gureet.plasma.player.VideoFrame
import ca.gureet.plasma.player.VideoSlot
import java.time.Duration
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ca.gureet.plasma.core.design.R as DesignR

// ---- State ---------------------------------------------------------------------------------------

/** What's behind the hero. */
sealed interface HeroBackdrop {
    /** The live channel: the video layer (a still until the player arrives in M1). */
    data class Video(val frame: VideoFrame) : HeroBackdrop

    /** Artwork. A 2:3 poster is [blurred]: shown enlarged, blurred and darkened. */
    data class Art(val image: String?, val alignment: Alignment = Alignment.Center, val blurred: Boolean = false) : HeroBackdrop
}

/**
 * A photo in Home's banner, for Live Preview on Home › Photos (#171): its picture, and whether it
 * shows whole, being too narrow to fill the banner.
 */
@Immutable
data class HeroPhoto(val image: String, val whole: Boolean = false)

/** The four kinds of hero item, in their fixed order (brief 4.1). */
enum class HeroKind { Live, ContinueWatching, NewMovie, Reminder }

/** One item in the Home hero carousel. The first is always the last channel, live. */
data class HeroItem(
    val id: String,
    val kind: HeroKind,
    val title: String,
    val backdrop: HeroBackdrop,
    val logo: String? = null,
    val logoName: String = "",
    /** Live: the channel number, never with a thousands separator. */
    val channelNumber: String? = null,
    /** Live sports: the score ("2–1") and match minute ("64′"), only when the guide provides them. */
    val score: String? = null,
    val minute: String? = null,
    /** The meta line: the programme subtitle, or "S2, E4 · Atlas Station". */
    val subtitle: String? = null,
    val progress: Float? = null,
    /** Live: when the programme ends ("22:00") and what's next. */
    val endsAt: String? = null,
    val next: String? = null,
    /** Other kinds: the line beside the progress bar ("18 min left", "Tonight 21:00 on Atlas One"). */
    val note: String? = null,
)

data class ChannelThumb(
    val channelId: String,
    val name: String,
    val logo: String?,
    /** A picture of the channel; a source's channels have none, and show their logo large instead. */
    val still: String?,
    val stillAlignment: Alignment,
    val progress: Float,
    /** For screen readers: "Wildframe 4K, Kingdoms of Ice". */
    val description: String,
    /** What's on now, under the logo of a channel without a [still]. */
    val nowTitle: String? = null,
)

enum class ContinueKind {
    /** 16:9 art, cropped to fill. */
    Art,

    /** Only a 2:3 poster: sharp on the left over a blurred enlargement (brief 4.2). */
    Poster,

    /** A catch-up programme: the picture with the channel logo on it. */
    CatchUp,
}

data class ContinueItem(
    val id: String,
    val title: String,
    val meta: String,
    val image: String?,
    val kind: ContinueKind,
    val progress: Float,
    val imageAlignment: Alignment = Alignment.Center,
    /** Zooms the art in around [zoomPivot], for art that needs a closer crop. */
    val imageZoom: Float = 1f,
    val zoomPivot: TransformOrigin = TransformOrigin.Center,
    val logo: String? = null,
    /** "JELLYFIN", or another app's name, for items from other apps (brief 5.19). */
    val sourceTag: String? = null,
    /**
     * Another app's item offers Hide All from This App; a Jellyfin server's is hidden one at a
     * time (5.19).
     */
    val offersHideAll: Boolean = true,
    /** OK plays it in Plasma, so its options say Resume; another app's item opens in its app. */
    val resumes: Boolean = sourceTag == null,
)

data class PosterItem(val id: String, val title: String, val poster: String?)

data class AppItem(val packageName: String, val label: String, val banner: String?, val icon: String? = null)

/**
 * A program in Upcoming Events (the owner's #80): one with a reminder or a recording set, one about
 * to start on a favorite, or sport on now or soon.
 */
data class UpcomingItem(
    /** "channelId@start in epoch seconds", as the Guide and Live TV give a program. */
    val id: String,
    val channelId: String,
    val channelName: String,
    val logo: String?,
    val title: String,
    val start: ZonedDateTime,
    val end: ZonedDateTime,
    val reminder: Boolean = false,
    val recording: Boolean = false,
    /** It's on a favorite or it's sport, so it stays in the row without a reminder or a recording. */
    val fromGuide: Boolean = false,
) {
    /** Whether it's on at [at]. */
    fun isOn(at: ZonedDateTime): Boolean = !start.isAfter(at) && end.isAfter(at)
}

/** A recording in Recently Recorded (the owner's #80): its picture, or its channel's logo, and when it aired. */
data class RecordedItem(
    val id: String,
    val title: String,
    val channelName: String,
    val logo: String?,
    /** Its program's picture; without one, the channel's logo shows large. */
    val image: String?,
    val aired: ZonedDateTime,
    val length: Duration,
    val imageAlignment: Alignment = Alignment.Center,
    /** How far it's been watched, while it's started and not finished. */
    val progress: Float? = null,
    /** Never played: a dot before its title (brief 2.9). */
    val unwatched: Boolean = false,
    /** News: when it aired has the time too, as a news channel airs bulletins of one name all day. */
    val news: Boolean = false,
)

data class HomeUiState(
    val profileName: String,
    val profileInitial: String,
    val hero: List<HeroItem>,
    val favorites: List<ChannelThumb>,
    val continueWatching: List<ContinueItem>,
    val newMovies: List<PosterItem>,
    val apps: List<AppItem>,
    /** Settings › Launcher & Home › Show Android Apps: Off takes the Apps row away (brief 5.13). */
    val showApps: Boolean = true,
    /** Settings › Launcher & Home › Show TV Guide: Off takes the Guide off the dock, as off the top bar (the owner's #78). */
    val showGuide: Boolean = true,
    /** New in Series: series with new episodes, the latest first (the owner's #80). */
    val newSeries: List<PosterItem> = emptyList(),
    /** Upcoming Events, soonest first (the owner's #80). */
    val upcoming: List<UpcomingItem> = emptyList(),
    /** Recently Recorded: the newest finished recordings first (the owner's #80). */
    val recorded: List<RecordedItem> = emptyList(),
    /**
     * The rows under the dock, in Settings › Launcher & Home › Home Rows' order, those turned on
     * (the owner's #80). The first sits under the dock; a row with nothing to show is left out.
     */
    val rows: List<HomeRow> = HomeRow.defaults,
    /**
     * Live Preview on Home › Photos (#171): the photo in the banner, in place of the hero. Nothing
     * plays, and Up from the dock goes past the banner to the top bar.
     */
    val photo: HeroPhoto? = null,
)

enum class DockTarget { LiveTv, Guide, Movies, Series, CatchUp, Recordings }

/** What Home asks the app to do. */
class HomeActions(
    val onTab: (TopTab) -> Unit = {},
    val onSettings: () -> Unit = {},
    val onProfile: () -> Unit = {},
    val onDock: (DockTarget) -> Unit = {},
    val onHero: (HeroItem) -> Unit = {},
    val onChannel: (String) -> Unit = {},
    val onContinue: (String) -> Unit = {},
    val onMovie: (String) -> Unit = {},
    val onSeeAllMovies: () -> Unit = {},
    val onApp: (String) -> Unit = {},
    val onAllApps: () -> Unit = {},
    /** Remove from Favorites on a favorite's options (4.1). */
    val onRemoveFavorite: (channelId: String) -> Unit = {},
    /** Move: the favorite now comes after [after], or first when that's null (4.1). */
    val onMoveFavorite: (channelId: String, after: String?) -> Unit = { _, _ -> },
    /** Remove from Continue Watching on one of Plasma's own items, kept by the app (4.1). */
    val onRemoveContinue: (id: String) -> Unit = {},
    /** Hide from Plasma on another app's item, or Hide All from This App when [wholeApp] (5.19). */
    val onHideOther: (id: String, wholeApp: Boolean) -> Unit = { _, _ -> },
    /** A movie in New in Movies shows without a poster: the app may find its own (the owner's #81). */
    val onPosterless: (movieId: String) -> Unit = {},
    /** A series in New in Series shows without a poster: the app may find its own (#228). */
    val onSeriesPosterless: (seriesId: String) -> Unit = {},
    /** A series in New in Series opens its page, and See All opens Series (the owner's #80). */
    val onSeries: (String) -> Unit = {},
    val onSeeAllSeries: () -> Unit = {},
    /** OK on a program in Upcoming Events that's on now: its channel, full screen (the owner's #80). */
    val onUpcoming: (channelId: String) -> Unit = {},
    /** Remind Me and Record on a program in Upcoming Events, or their undoing, by its [programId]. */
    val onRemind: (channelId: String, programId: String, on: Boolean) -> Unit = { _, _, _ -> },
    val onRecord: (channelId: String, programId: String, on: Boolean) -> Unit = { _, _, _ -> },
    /** OK on a recording in Recently Recorded plays it, and See All opens Recordings (the owner's #80). */
    val onRecording: (RecordedItem) -> Unit = {},
    val onSeeAllRecordings: () -> Unit = {},
)

/**
 * Where focus starts when Home opens: the dock; the first row under it (Favorite Channels, unless
 * Home Rows puts another first); the rows below it (board 02); or nowhere.
 */
enum class HomeFocus { Dock, FirstRow, Rows, None }

/** Menu or long-press OK on a favorite, a Continue Watching item or a program in Upcoming Events: its options. */
private sealed interface HomeSheet {
    data class Favorite(val channelId: String) : HomeSheet
    data class Continue(val id: String) : HomeSheet
    data class Upcoming(val id: String) : HomeSheet
}

/** A program's bell and red dot as set on Home, shown until the app's own catch up. */
private data class Marks(val reminder: Boolean, val recording: Boolean)

/** Where focus goes when the items in [gone] leave a row from [id]: the next one that stays, or else the nearest before. */
private fun List<String>.nextAfter(id: String, gone: Set<String>): String? {
    val i = indexOf(id)
    return (drop(i + 1) + take(i.coerceAtLeast(0)).reversed()).firstOrNull { it !in gone }
}

// ---- Screen --------------------------------------------------------------------------------------

/**
 * Home scrolls between resting positions instead of freely: the top (board 01); a little further
 * down so the first row fits, with focus on it; and the rows below it (board 02), where the row
 * with focus takes the second place on the screen with the row before it on top, and the rows
 * above those fade out.
 */
private enum class HomeSection { Top, First, Rows }

/** The first row sits under the dock, where Favorite Channels does on board 01. */
private const val FIRST_ROW_PX = 880

/** The second row starts here at least: 1186 − 1040 puts it at y 146, as Continue Watching on board 02. */
private const val ROWS_TOP_PX = 1186

/** Where the rows' top one sits on the screen (board 02). */
private const val ROWS_SCREEN_PX = 146

/** How far down the screen the gradient over the rows' backdrop turns solid: 520 px of board 02's 1080. */
private const val ROWS_SOLID_PX = 520
private const val ROWS_SOLID_FROM = ROWS_SOLID_PX / 1080f

/**
 * How long after a key nothing below the screen's edge is made ([Turns]): the key's motion is
 * over by then, and a held key repeats well within it.
 */
private const val TURNS_AFTER_KEY_MS = 300L

/** How much of what's below the screen's edge is made at a frame, in tiles' worth ([Turns]). */
private const val TILES_A_FRAME = 2

/**
 * What a piece that's more than a plain tile weighs in a frame's turns: a row's shell, and a tile
 * with a wide picture and lines of text under it. It has its frame to itself.
 */
private const val HEAVY_PIECE = TILES_A_FRAME

/** Until when the turns keep out of the keys' way, by the system's clock. */
private class KeysWay {
    var until = 0L
}

/**
 * How many frames running nothing below the edge has to have waited for a turn, for it all to be
 * made ([HomeScreen]'s `onBelowMade`).
 */
private const val BELOW_MADE_QUIET_FRAMES = 2

/** How many frames focus is waited for as Home opens afresh, where a sheet on its way out still holds it. */
private const val FRAMES_TO_LET_GO = 10

/** How far Home scrolls for Favorite Channels to fit, and at least for any first row. */
private const val FIRST_SCROLL_PX = 120

/** What's left under the first row once it fits, as under Favorite Channels. */
private const val BELOW_FIRST_PX = 65
private const val SCREEN_PX = 1080

/** Scrolled further than this for a tall first row, the hero would run under the top bar: it fades. */
private const val HERO_ROOM_PX = 150

/**
 * A row's height on the page and the step to the next one's top, in board pixels: Continue
 * Watching's and New in Movies' as on board 02; the others the same way.
 */
private class RowSize(val height: Int, val step: Int)

private fun rowSize(row: HomeRow, continueEmpty: Boolean): RowSize = when (row) {
    HomeRow.Favorites -> RowSize(255, 284)
    // Nothing started yet: its heading and a line on what shows there.
    HomeRow.ContinueWatching -> if (continueEmpty) RowSize(89, 124) else RowSize(359, 394)
    HomeRow.NewMovies, HomeRow.NewSeries -> RowSize(311, 338)
    HomeRow.UpcomingEvents -> RowSize(157, 190)
    HomeRow.RecentlyRecorded -> RowSize(359, 394)
    HomeRow.Apps -> RowSize(208, 236)
}

/**
 * Home (boards 01 and 02, brief 4.1–4.2): the last channel's live video behind a hero, the dock,
 * then the rows in Settings › Launcher & Home › Home Rows' order (the owner's #80): the first under
 * the dock, where Favorite Channels sits on board 01, the others further down, as board 02 draws
 * Continue Watching, New in Movies and Apps. The top bar stays pinned. [heroAutoAdvance] is off in
 * screenshot tests.
 *
 * Where it's kept made under the screens that open over it (#127), it reads how it shows from
 * [LocalScreenShown]: under another screen it goes back to how it opens, and each coming to the
 * front is an opening, with focus on the Live TV tile. Only its rows stay where they had been moved
 * along to. Asked to open afresh in front, as Home pressed on Home does, it goes back to how it
 * opens in sight, and its rows to their start.
 *
 * With [belowInTurns], the rows below the screen's edge are made in turns ([Turns], #127): each
 * row, and then each of its tiles, two tiles' worth at a frame ([TILES_A_FRAME]), with a row's
 * shell and a wide tile each a frame to itself ([HEAVY_PIECE]). Otherwise they're all made in
 * the frame their contents come, which holds Home for as long as they all take, with nothing of
 * them to see. A row in sight where Home is going is made at once and whole, and so is the row
 * the next Down can land on: nothing that can be seen ever waits, and no key finds its row not
 * made. The pieces of the rows nearest the screen go first, whenever they ask: the row the next
 * Down shows may be the last to get its contents. The remote comes first: no piece is made in the
 * frame that answers a key, nor for [TURNS_AFTER_KEY_MS] after one, so that the key and what it
 * moves have their frames to themselves. It's for a Home that opens at its top ([HomeFocus.Dock]).
 *
 * [onBelowMade], from when it's handed over, is called once everything below the screen's edge
 * is made: once nothing has waited for a turn for two frames running, and with the rows made at
 * once, at the second frame after it's handed over. Whoever knows that the rows' contents are in
 * hands it over then (Plasma's guide window waits for it as Plasma starts).
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    initialFocus: HomeFocus = HomeFocus.Dock,
    heroAutoAdvance: Boolean = true,
    belowInTurns: Boolean = false,
    onBelowMade: (() -> Unit)? = null,
) {
    val shown = LocalScreenShown.current
    // The row with focus; null while focus is on the hero or the dock.
    var focusedRow by remember { mutableStateOf<HomeRow?>(null) }
    var heroIndex by remember { mutableIntStateOf(0) }
    var heroFocused by remember { mutableStateOf(false) }
    // The focused item's art, which the picture behind the rows shows. With Lighter Effects
    // (Settings › Appearance, #127) it follows once focus has rested, so a move along a row doesn't
    // fetch and blur a picture for every poster passed.
    var focusedArt by remember { mutableStateOf(state.continueWatching.firstOrNull()?.image) }
    val restedArt = if (LocalLighterEffects.current) rememberRested(PlasmaMotion.BACKDROP_REST_MS) { focusedArt } else null
    var sheet by remember { mutableStateOf<HomeSheet?>(null) }
    // Removed here at once, and kept out until the app's own favorites have caught up.
    var removedFavorites by remember { mutableStateOf(emptySet<String>()) }
    var hiddenContinue by remember { mutableStateOf(emptySet<String>()) }
    // Upcoming Events' programs taken out here, and their marks changed here, until the app's own catch up.
    var droppedUpcoming by remember { mutableStateOf(emptySet<String>()) }
    var upcomingMarks by remember { mutableStateOf(emptyMap<String, Marks>()) }
    // The item a sheet closes back to: the one it was for, or its neighbor once that has gone.
    var returnTo by remember { mutableStateOf<String?>(null) }
    val sheetReturn = remember { FocusRequester() }
    // Move (4.1): the favorite being carried, the order it's carried through, and the row's order
    // when it lifted.
    var moving by remember { mutableStateOf<String?>(null) }
    var moveOrder by remember { mutableStateOf<List<String>?>(null) }
    var moveBase by remember { mutableStateOf<List<String>?>(null) }
    // Each row's place: how far along it is, and where focus comes back into it.
    val places = HomeRow.entries.associateWith { rememberRowPlace() }
    val favoritesRow = places.getValue(HomeRow.Favorites).list

    // Kept made under another screen (#127), Home goes back to how it opens, there where nobody
    // sees it: at its top, the hero on its first item, nothing open or half done. Its next coming
    // to the front is then an opening, as each was when Home was made from nothing every time.
    val firstArt by rememberUpdatedState(state.continueWatching.firstOrNull()?.image)
    LaunchedEffect(shown.under) {
        if (!shown.under) return@LaunchedEffect
        focusedRow = null
        heroIndex = 0
        heroFocused = false
        focusedArt = firstArt
        sheet = null
        removedFavorites = emptySet()
        hiddenContinue = emptySet()
        droppedUpcoming = emptySet()
        upcomingMarks = emptyMap()
        returnTo = null
        moving = null
        moveOrder = null
        moveBase = null
    }
    // And it goes there at once: a slide back to the top that nobody sees would be so many frames
    // of work behind the screen in front.
    val settling: AnimationSpec<Dp> = if (shown.under) snap() else PlasmaMotion.screen()
    val fading: AnimationSpec<Float> = if (shown.under) snap() else PlasmaMotion.screen()

    LaunchedEffect(state.favorites) {
        removedFavorites = removedFavorites.filterTo(mutableSetOf()) { id -> state.favorites.any { it.channelId == id } }
    }
    val kept = state.favorites.filter { it.channelId !in removedFavorites }
    // While a favorite moves, and once it's dropped until the app's own order changes, the row
    // goes in the moved order.
    val stateOrder = kept.map { it.channelId }
    LaunchedEffect(stateOrder) {
        if (moving == null && moveBase != null && stateOrder != moveBase) {
            moveOrder = null
            moveBase = null
        }
    }
    val favorites = moveOrder?.takeIf { moving != null || stateOrder == moveBase }?.let { order ->
        val byId = kept.associateBy { it.channelId }
        order.mapNotNull(byId::get)
    } ?: kept
    val continueWatching = state.continueWatching.filter { it.id !in hiddenContinue }
    LaunchedEffect(state.upcoming) {
        droppedUpcoming = droppedUpcoming.filterTo(mutableSetOf()) { id -> state.upcoming.any { it.id == id } }
        upcomingMarks = upcomingMarks.filter { (id, marks) -> state.upcoming.any { it.id == id && (it.reminder != marks.reminder || it.recording != marks.recording) } }
    }
    val upcoming = state.upcoming.filter { it.id !in droppedUpcoming }.map { item ->
        upcomingMarks[item.id]?.let { item.copy(reminder = it.reminder, recording = it.recording) } ?: item
    }

    /** Move on a favorite's options: it lifts, and Left and Right carry it along the row. */
    fun startMove(channelId: String) {
        moveOrder = stateOrder
        moveBase = stateOrder
        moving = channelId
    }

    fun moveBy(delta: Int) {
        val order = moveOrder ?: return
        favoritesRow.carry(order, order.indexOf(moving ?: return), delta)?.let { moveOrder = it }
    }

    /** OK: the favorite stays where it is, and the app keeps the order. */
    fun drop() {
        val id = moving ?: return
        val order = moveOrder ?: return
        moving = null
        if (order != moveBase) {
            actions.onMoveFavorite(id, order.getOrNull(order.indexOf(id) - 1))
        } else {
            moveOrder = null
            moveBase = null
        }
    }

    /** Back: the favorite goes back where it was, and the row keeps it in view there. */
    fun cancelMove() {
        val id = moving ?: return
        favoritesRow.keepInView(stateOrder.indexOf(id), stateOrder.size)
        moving = null
        moveOrder = null
        moveBase = null
    }

    /**
     * Remind Me or Record on a program in Upcoming Events, or their undoing: the bell and the red
     * dot follow at once. A program nothing keeps in the row any more goes, and focus moves on.
     */
    fun mark(item: UpcomingItem, reminder: Boolean, recording: Boolean) {
        if (reminder != item.reminder) actions.onRemind(item.channelId, item.id, reminder)
        if (recording != item.recording) actions.onRecord(item.channelId, item.id, recording)
        if (!reminder && !recording && !item.fromGuide) {
            returnTo = upcoming.map { it.id }.nextAfter(item.id, setOf(item.id))
            droppedUpcoming = droppedUpcoming + item.id
        } else {
            upcomingMarks = upcomingMarks + (item.id to Marks(reminder, recording))
        }
    }

    val homeTab = remember { FocusRequester() }
    val hero = remember { FocusRequester() }
    val liveTvTile = remember { FocusRequester() }
    // Each row's first item, where focus lands the first time it comes into the row.
    val firstOf = remember { HomeRow.entries.associateWith { FocusRequester() } }
    // Each row as a whole: asked for focus, it gives it to the item that had it there last.
    val rowFocus = remember { HomeRow.entries.associateWith { FocusRequester() } }

    // The rows that show, in their order: each with something to show. Continue Watching stays to
    // say what goes there; Apps keeps All Apps.
    val rows = state.rows.distinct().filter { row ->
        when (row) {
            HomeRow.Favorites -> favorites.isNotEmpty()
            HomeRow.ContinueWatching -> true
            HomeRow.NewMovies -> state.newMovies.isNotEmpty()
            HomeRow.NewSeries -> state.newSeries.isNotEmpty()
            HomeRow.UpcomingEvents -> upcoming.isNotEmpty()
            HomeRow.RecentlyRecorded -> state.recorded.isNotEmpty()
            HomeRow.Apps -> state.showApps
        }
    }
    val sizes = rows.map { rowSize(it, continueEmpty = continueWatching.isEmpty()) }
    // Each row's top from the first's: the second row starts at y 1186, or under a taller first.
    val steps = sizes.runningFold(0) { at, size -> at + size.step }
    val rowsTop = maxOf(ROWS_TOP_PX, FIRST_ROW_PX + (sizes.firstOrNull()?.step ?: 0))

    /** Where row [i] (the second or later) starts on the page. */
    fun rowTop(i: Int): Int = rowsTop + steps[i] - steps[1]

    /**
     * Up from the second row goes back to the first, under the dock. Scrolled up out of view, the
     * first row is further away than the top bar, which focus would go to by itself (a short row
     * such as Apps, first). It comes back to the item it had last, or to the Live TV tile when the
     * first row has nothing to focus (Continue Watching with nothing started).
     */
    fun upToTheFirstRow(event: KeyEvent): Boolean {
        if (event.key != Key.DirectionUp) return false
        if (event.type == KeyEventType.KeyDown) {
            val first = rows.first()
            val empty = first == HomeRow.ContinueWatching && continueWatching.isEmpty()
            runCatching { (if (empty) liveTvTile else rowFocus.getValue(first)).requestFocus() }
        }
        return true
    }

    val rowIndex = focusedRow?.let(rows::indexOf)?.takeIf { it >= 0 }
    val section = when (rowIndex) {
        null -> HomeSection.Top
        0 -> HomeSection.First
        else -> HomeSection.Rows
    }
    // The first row in full: as far as Favorite Channels takes Home, or further for a taller row.
    val firstScroll = maxOf(FIRST_SCROLL_PX, FIRST_ROW_PX + (sizes.firstOrNull()?.height ?: 0) + BELOW_FIRST_PX - SCREEN_PX)
    // Below it, the row on top: the second row, or the one before the row with focus, so the row
    // with focus takes the second place (as Apps did on the owner's 28 October build).
    val topRow = ((rowIndex ?: 1) - 1).coerceAtLeast(1)
    val target = when (section) {
        HomeSection.Top -> 0
        HomeSection.First -> firstScroll
        HomeSection.Rows -> rowTop(topRow) - ROWS_SCREEN_PX
    }
    val scroll by animateDpAsState(target.px, settling, label = "homeScroll")
    // The rows below the screen's edge are made in turns, and their tiles after them (#127),
    // while Home is in front. A row in sight where Home is going has no turn to wait for.
    val turns = remember { Turns() }
    // Until when they keep out of the keys' way: not state, since nothing is composed by it.
    val keysWay = remember { KeysWay() }
    LaunchedEffect(turns, belowInTurns, shown.inFront) {
        if (belowInTurns && shown.inFront) turns.give(TILES_A_FRAME, quietInMs = { keysWay.until - SystemClock.uptimeMillis() })
    }
    // Everything below is made once nothing has waited for a turn for two frames running: a row
    // that has just had its turn has its tiles ask in the frame it's made in, and a lazy row's
    // tiles ask as the row is laid out. With the rows made at once nothing ever waits.
    val whenBelowMade = rememberUpdatedState(onBelowMade)
    LaunchedEffect(turns, onBelowMade != null) {
        if (onBelowMade == null) return@LaunchedEffect
        var quietFrames = 0
        while (quietFrames < BELOW_MADE_QUIET_FRAMES) {
            turns.untilNoneWaits()
            withFrameNanos { }
            quietFrames = if (turns.waitingCount == 0) quietFrames + 1 else 0
        }
        whenBelowMade.value?.invoke()
    }

    // Down from the dock lands on the second row where the first has nothing to focus (Continue
    // Watching with nothing started): that row is within a key's reach from Home's top.
    val secondInReach = rows.firstOrNull() == HomeRow.ContinueWatching && continueWatching.isEmpty()

    /**
     * Row [i]'s turns, the second row's or a later one's: none where it's in sight, or where the
     * next Down can land on it, so that a key never finds its row not made yet.
     */
    fun turnsFor(i: Int): Turns? = turns.at(i).takeIf { belowInTurns && rowTop(i) - target >= SCREEN_PX && !(i == 1 && secondInReach) }
    // The fades are read where they're drawn, so Home doesn't compose again at each of their
    // frames as it moves between the top and the rows (#127).
    val topAlpha = animateFloatAsState(if (section == HomeSection.Rows) 0f else 1f, fading, label = "homeTop")
    val heroAlpha = animateFloatAsState(if (section == HomeSection.First && firstScroll > HERO_ROOM_PX) 0f else 1f, fading, label = "heroAlpha")
    val rowsBackdrop by remember { derivedStateOf { topAlpha.value < 1f } }
    // Whether Home has come to rest in its rows: read where the rows' backdrop is drawn, which is
    // then drawn again when this changes and not at each step of the fade on the way (#127).
    val restsInRows by remember { derivedStateOf { topAlpha.value == 0f } }

    // At each coming to the front, as when Home is made (#127).
    LaunchedEffect(initialFocus, shown.coming) {
        // Rows are lazy: their tiles join the layout in the first frame, after this effect starts.
        withFrameNanos { }
        // A row's first item: Continue Watching has none until something's started.
        val withItems = rows.filter { it != HomeRow.ContinueWatching || continueWatching.isNotEmpty() }
        when (initialFocus) {
            HomeFocus.Dock -> liveTvTile.requestFocus()
            HomeFocus.FirstRow -> withItems.firstOrNull()?.let { firstOf.getValue(it).requestFocus() }
            HomeFocus.Rows -> withItems.firstOrNull { it != rows.firstOrNull() }?.let { firstOf.getValue(it).requestFocus() }
            HomeFocus.None -> Unit
        }
    }

    // Home pressed on Home: it goes back to how it opens there and then. Nothing stays open or half
    // done, and the page slides to its top as Back takes it there, focus on the Live TV tile. What
    // was taken out or marked here stays so.
    val afreshBefore = remember { shown.afresh }
    LaunchedEffect(shown.afresh) {
        if (shown.afresh == afreshBefore) return@LaunchedEffect
        // The slide has its frames to itself, as what a key moves has.
        keysWay.until = maxOf(keysWay.until, SystemClock.uptimeMillis() + TURNS_AFTER_KEY_MS)
        cancelMove()
        sheet = null
        returnTo = null
        // A sheet holds focus until it's on its way out, a frame or two from now. Whatever holds it
        // longer isn't Home's to shut, and Home stays as it is under that.
        var frames = 0
        while (!liveTvTile.requestFocus()) {
            if (frames++ == FRAMES_TO_LET_GO) return@LaunchedEffect
            withFrameNanos { }
        }
        heroIndex = 0
        // The first row is in sight at the top, and goes back at once: a key straight after finds
        // it there. The rows below it go back once the slide has taken them out of sight; or if
        // focus goes down again before that, all but the one it's in.
        val firstRow = rows.firstOrNull()
        if (firstRow != null) launch(start = CoroutineStart.UNDISPATCHED) { places.getValue(firstRow).backToStartInSight() }
        snapshotFlow { scroll <= 0.px || focusedRow != null }.first { it }
        for ((row, place) in places) if (row != firstRow && row != focusedRow) place.backToStart()
        if (focusedRow == null) focusedArt = firstArt
    }

    // The row with focus has gone, its last item with it: focus goes back to the Live TV tile.
    LaunchedEffect(focusedRow != null && rowIndex == null) {
        if (focusedRow != null && rowIndex == null && sheet == null) {
            focusedRow = null
            runCatching { liveTvTile.requestFocus() }
        }
    }

    // The hero moves on every 10 s while it's on screen and doesn't have focus, counted from its
    // first item again as Home opens afresh.
    LaunchedEffect(heroAutoAdvance, heroFocused, section, state.hero.size, shown.inFront, shown.afresh) {
        if (!heroAutoAdvance || !shown.inFront || heroFocused || section != HomeSection.Top || state.hero.size < 2) return@LaunchedEffect
        while (true) {
            delay(PlasmaMotion.HERO_ADVANCE_MS)
            heroIndex = (heroIndex + 1) % state.hero.size
        }
    }

    // Back anywhere below the dock returns to the top, on the Live TV tile.
    BackHandler(enabled = section != HomeSection.Top) {
        liveTvTile.requestFocus()
    }

    val item = state.hero.getOrNull(heroIndex)
    val rowContext = RowsContext(
        state = state,
        actions = actions,
        favorites = favorites,
        continueWatching = continueWatching,
        upcoming = upcoming,
        firstOf = firstOf,
        rowFocus = rowFocus,
        returnTo = returnTo,
        sheetReturn = sheetReturn,
        places = places,
        moving = moving,
        onBackdrop = { focusedArt = it },
        onFavoriteOptions = { id ->
            returnTo = id
            sheet = HomeSheet.Favorite(id)
        },
        onContinueOptions = { id ->
            returnTo = id
            sheet = HomeSheet.Continue(id)
        },
        // OK on a program on now plays its channel; on one later, Remind Me and Record, as in the Guide.
        onUpcoming = { program, live ->
            if (live) {
                actions.onUpcoming(program.channelId)
            } else {
                returnTo = program.id
                sheet = HomeSheet.Upcoming(program.id)
            }
        },
        onUpcomingOptions = { program ->
            returnTo = program.id
            sheet = HomeSheet.Upcoming(program.id)
        },
    )

    Box(
        modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                // What's made in turns below the screen's edge keeps out of a key's way for a
                // while after every key.
                keysWay.until = maxOf(keysWay.until, SystemClock.uptimeMillis() + TURNS_AFTER_KEY_MS)
                // While a favorite moves, Left and Right carry it, OK drops it and Back puts it
                // back; nothing else acts until it's dropped (board 04's move mode).
                if (moving == null) return@onPreviewKeyEvent false
                val down = event.type == KeyEventType.KeyDown
                val released = event.type == KeyEventType.KeyUp
                when {
                    event.key == Key.DirectionLeft -> if (down) moveBy(-1)
                    event.key == Key.DirectionRight -> if (down) moveBy(+1)
                    event.key in SelectKeys -> if (released) drop()
                    event.key == Key.Back || event.key == Key.Escape -> if (released) cancelMove()
                }
                true
            },
    ) {
        // Board 02: a blurred, darkened enlargement of the focused item's art behind the rows.
        if (rowsBackdrop) {
            // Once Home is in its rows, the picture and its gradient are painted down to where the
            // gradient turns solid and no further: from there down it's the screen's own color
            // with or without them, and the GPU has less to paint at each frame (#127). On the
            // way there and back they're painted whole, over what's leaving.
            Box(Modifier.fillMaxSize().fade { 1f - topAlpha.value }.drawnDownTo(ROWS_SOLID_FROM) { restsInRows }) {
                RowsBackdrop { if (restedArt != null) restedArt.value else focusedArt }
                // The gradient, down to where it turns solid, is painted once and kept: the same
                // gradient as over the whole screen, of which this is the top. The solid rest is
                // plain color, which is only painted on the way there and back.
                val screenHeight = with(LocalDensity.current) { SCREEN_PX.px.toPx() }
                Box(
                    Modifier.fillMaxWidth().height(ROWS_SOLID_PX.px).paintedOnce().background(
                        Brush.verticalGradient(
                            0f to PlasmaColors.bg(0.5f),
                            300f / 1080f to PlasmaColors.bg(0.85f),
                            ROWS_SOLID_FROM to PlasmaColors.Bg,
                            startY = 0f,
                            endY = screenHeight,
                        ),
                    ),
                )
                Box(Modifier.fillMaxSize().padding(top = ROWS_SOLID_PX.px).background(PlasmaColors.Bg))
            }
        }

        // Everything below the top bar scrolls together.
        Box(Modifier.fillMaxSize().offset { IntOffset(0, -scroll.roundToPx()) }) {
            Box(Modifier.fade { topAlpha.value }) {
                val photo = state.photo
                if (photo != null) {
                    HeroPhotoLayer(photo)
                } else if (item != null) {
                    HeroBackdropLayer(item.backdrop) { topAlpha.value }
                }
                // Left-to-right behind the hero text, where no photo is shown, and over it the
                // fade into the dock (board 01): painted once into one layer and kept, where each
                // was worked out again for the whole screen at every frame Home's top was drawn
                // (#127).
                Box(
                    Modifier
                        .size(1920.px, 1080.px)
                        .paintedOnce()
                        .then(
                            if (photo == null) {
                                Modifier.background(
                                    Brush.horizontalGradient(
                                        0f to PlasmaColors.bg(0.95f),
                                        0.24f to PlasmaColors.bg(0.82f),
                                        0.46f to PlasmaColors.bg(0.38f),
                                        0.64f to Color.Transparent,
                                    ),
                                )
                            } else {
                                Modifier
                            },
                        )
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                410f / 1080f to Color.Transparent,
                                600f / 1080f to PlasmaColors.bg(0.9f),
                                700f / 1080f to PlasmaColors.Bg,
                            ),
                        ),
                )
                // A first row taller than Favorite Channels takes Home up past the hero's room
                // under the top bar: the hero steps aside while it has focus.
                Box(
                    Modifier.graphicsLayer {
                        alpha = heroAlpha.value
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
                ) {
                    if (item != null) {
                        Hero(
                            item = item,
                            count = state.hero.size,
                            index = heroIndex,
                            focused = heroFocused,
                            onIndex = { heroIndex = it },
                            onFocused = {
                                heroFocused = it
                                if (it) focusedRow = null
                            },
                            onClick = { actions.onHero(item) },
                            modifier = Modifier
                                .focusRequester(hero)
                                .focusProperties {
                                    up = homeTab
                                    down = liveTvTile
                                },
                        )
                    }
                }
                Dock(
                    onDock = actions.onDock,
                    showGuide = state.showGuide,
                    firstTile = liveTvTile,
                    // Without a hero, as with photos (#171), Up goes on to the top bar.
                    up = if (item != null) hero else homeTab,
                    modifier = Modifier
                        .offset(y = 640.px)
                        .onFocusChanged { if (it.hasFocus) focusedRow = null },
                )
                rows.firstOrNull()?.let { first ->
                    key(first) {
                        HomeRowView(
                            first,
                            rowContext,
                            null,
                            Modifier
                                .offset(y = FIRST_ROW_PX.px)
                                .onFocusChanged { if (it.hasFocus) focusedRow = first },
                        )
                    }
                }
            }
            // The rows below the first, the ones above the top one faded out.
            rows.forEachIndexed { i, row ->
                if (i > 0) {
                    key(row) {
                        val alpha = animateFloatAsState(if (section == HomeSection.Rows && i < topRow) 0f else 1f, fading, label = "rowAlpha")
                        // Below the screen's edge the row waits its turn, and its tiles theirs.
                        val below = turnsFor(i)
                        InItsTurn(below, weight = HEAVY_PIECE) {
                            HomeRowView(
                                row,
                                rowContext,
                                below,
                                Modifier
                                    .offset(y = rowTop(i).px)
                                    .fade { alpha.value }
                                    .then(if (i == 1) Modifier.onPreviewKeyEvent { upToTheFirstRow(it) } else Modifier)
                                    .onFocusChanged { if (it.hasFocus) focusedRow = row },
                            )
                        }
                    }
                }
            }
        }

        // The dark band behind the top bar stays put while the page scrolls. It's painted once and
        // kept, and that layer fades with Home's top (#127).
        Box(
            Modifier.fillMaxWidth().height(270.px).paintedOnceAt { topAlpha.value }.background(
                Brush.verticalGradient(
                    0f to PlasmaColors.bg(0.94f),
                    120f / 270f to PlasmaColors.bg(0.6f),
                    1f to Color.Transparent,
                ),
            ),
        )
        TopBar(
            current = TopTab.Home,
            profileInitial = state.profileInitial,
            profileName = state.profileName,
            onTab = actions.onTab,
            onSettings = actions.onSettings,
            onProfile = actions.onProfile,
            currentTabFocusRequester = homeTab,
            focusDown = if (item != null) hero else liveTvTile,
        )

        // A sheet closes back on its item, or on the Live TV tile when the item's row has emptied.
        val back = if (returnTo != null) sheetReturn else liveTvTile
        val favoriteOpen = (sheet as? HomeSheet.Favorite)?.let { s -> favorites.firstOrNull { it.channelId == s.channelId } }
        SheetHost(favoriteOpen, returnFocus = back) { favorite ->
            OptionsSheet(
                title = favorite.name,
                onDismiss = { sheet = null },
                leading = { LogoPlate(favorite.logo, favorite.name, 150.px, 66.px, logoSize = LogoSize.Plate) },
                options = listOfNotNull(
                    SheetOption(
                        stringResource(R.string.remove_favorite),
                        onClick = {
                            returnTo = favorites.map { it.channelId }.nextAfter(favorite.channelId, setOf(favorite.channelId))
                            removedFavorites = removedFavorites + favorite.channelId
                            actions.onRemoveFavorite(favorite.channelId)
                        },
                        icon = PlasmaIcons.Star,
                    ),
                    // With another favorite to move past.
                    if (favorites.size > 1) SheetOption(stringResource(R.string.move), onClick = { startMove(favorite.channelId) }, icon = PlasmaIcons.Move) else null,
                ),
            )
        }

        val continuingOpen = (sheet as? HomeSheet.Continue)?.let { s -> continueWatching.firstOrNull { it.id == s.id } }
        SheetHost(continuingOpen, returnFocus = back) { continuing ->
            fun hide(ids: Set<String>) {
                returnTo = continueWatching.map { it.id }.nextAfter(continuing.id, ids)
                hiddenContinue = hiddenContinue + ids
            }
            OptionsSheet(
                title = continuing.title,
                subtitle = continuing.meta,
                onDismiss = { sheet = null },
                options = if (continuing.sourceTag == null) {
                    listOf(
                        SheetOption(stringResource(R.string.resume), onClick = { actions.onContinue(continuing.id) }, icon = PlasmaIcons.Play),
                        SheetOption(
                            stringResource(R.string.remove_from_continue_watching),
                            onClick = {
                                hide(setOf(continuing.id))
                                actions.onRemoveContinue(continuing.id)
                            },
                            icon = PlasmaIcons.Hide,
                        ),
                    )
                } else {
                    // Another app's item can only be hidden here (brief 5.19).
                    val fromApp = continueWatching.filter { it.sourceTag == continuing.sourceTag }.map { it.id }.toSet()
                    listOfNotNull(
                        SheetOption(stringResource(if (continuing.resumes) R.string.resume else R.string.open), onClick = { actions.onContinue(continuing.id) }, icon = PlasmaIcons.Play),
                        SheetOption(
                            stringResource(R.string.hide_from_plasma),
                            onClick = {
                                hide(setOf(continuing.id))
                                actions.onHideOther(continuing.id, false)
                            },
                            icon = PlasmaIcons.Hide,
                        ),
                        SheetOption(
                            stringResource(R.string.hide_all_from_app),
                            onClick = {
                                hide(fromApp)
                                actions.onHideOther(continuing.id, true)
                            },
                            icon = PlasmaIcons.Hide,
                        ).takeIf { continuing.offersHideAll },
                    )
                },
            )
        }

        // Remind Me and Record on a program in Upcoming Events (brief 4.7's sheet); one on now offers Record alone.
        val programOpen = (sheet as? HomeSheet.Upcoming)?.let { s -> upcoming.firstOrNull { it.id == s.id } }
        SheetHost(programOpen, returnFocus = back) { program ->
            val now by rememberNow()
            ProgramSheet(
                title = program.title,
                subtitle = listOf(program.channelName, upcomingWhen(program, now)).joinToString(" · "),
                reminder = program.reminder,
                recording = program.recording,
                onDismiss = { sheet = null },
                onReminder = { mark(program, !program.reminder, program.recording) },
                onRecording = { mark(program, program.reminder, !program.recording) },
                canRemind = !program.isOn(now),
            )
        }
    }
}

/** CSS `blur(60px)` as a Compose blur radius (Android blurs with sigma ≈ 0.58 × radius). */
private val CssBlur60 = 104.px

/** CSS `blur(28px)`. */
private val CssBlur28 = 48.px

/**
 * [value] as it was when it last stayed the same for [restMs]: it follows once the changes stop,
 * and what it passed through on the way is never shown. [value] is read apart from the caller, so
 * a change composes only what reads the result.
 */
@Composable
internal fun <T> rememberRested(restMs: Long, value: () -> T): State<T> {
    val current by rememberUpdatedState(value)
    val rested = remember { mutableStateOf(value()) }
    LaunchedEffect(restMs) {
        snapshotFlow { current() }.collectLatest { now ->
            if (now != rested.value) {
                delay(restMs)
                rested.value = now
            }
        }
    }
    return rested
}

// ---- Hero ----------------------------------------------------------------------------------------

/**
 * Photos in the banner (#171), as the screensaver shows them: each panning slowly and fading to
 * the next, or kept still by Reduce Motion; one too narrow for the banner fits within it, over a
 * blurred copy of itself. The fade into the dock stays over it. A photo's fade is drawn on the
 * photo itself, and its blurred copy is blurred once and kept (#127).
 */
@Composable
private fun HeroPhotoLayer(photo: HeroPhoto) {
    // No pan while Home is kept under another screen (#127): it's a clock that never stops, and
    // would wake Plasma at every frame of whatever plays over Home. It starts again as Home comes
    // back, from where a Home just made starts it.
    val pan = !LocalReduceMotion.current && !LocalScreenShown.current.under
    FadeBetween(photo, Modifier.size(1920.px, 1080.px), tween(PHOTO_FADE_MS), label = "heroPhoto") { shown, alpha ->
        Picture(
            shown.image,
            Alignment.Center,
            pan = pan,
            whole = shown.whole,
            panMs = PHOTO_PAN_MS,
            wholeIn = Modifier.size(1920.px, PHOTO_ROOM_PX.px),
            alpha = alpha,
        )
    }
}

/** A photo's fade into the next, slow as the screensaver's. */
private const val PHOTO_FADE_MS = 2_500

/** One slow pan across a photo, there and back again, in about its time in the banner. */
private const val PHOTO_PAN_MS = 20_000

/** The banner's room above the dock, where a photo shown whole fits. */
private const val PHOTO_ROOM_PX = 620

/**
 * The focused item's art behind the rows (board 02), enlarged, blurred and darkened, one item's
 * fading into the next's. [image] is read here, so moving along a row composes this again and not
 * all of Home; and each picture is blurred once, into a layer that's kept, which its fades only
 * draw (#127).
 */
@Composable
private fun RowsBackdrop(image: () -> String?) {
    FadeBetween(image(), animationSpec = PlasmaMotion.screen(), label = "rowsBackdrop") { art, alpha ->
        BlurredImage(
            art,
            CssBlur60,
            Modifier.absolute((-120).px, (-420).px, 2160.px, 1215.px),
            placeholder = Color.Transparent,
            opacity = 0.45f,
            alpha = alpha,
            drawnSize = DpSize(2160.px, 1215.px),
        )
    }
}

/** The video (or art) behind the hero: full width, nudged up so the action shows behind the hero. */
@Composable
private fun HeroBackdropLayer(backdrop: HeroBackdrop, alpha: () -> Float) {
    val area = Modifier.offset(y = (-330).px).size(1920.px, 1080.px)
    when (backdrop) {
        // Read here, so only the video's slot composes again as Home's top fades.
        is HeroBackdrop.Video -> VideoSlot(backdrop.frame, area, alpha = alpha())
        is HeroBackdrop.Art -> FadeBetween(backdrop, area, PlasmaMotion.screen(), label = "heroArt") { art, shown ->
            if (art.blurred) {
                BlurredImage(
                    art.image,
                    CssBlur60,
                    Modifier.fillMaxSize(),
                    alignment = art.alignment,
                    colorFilter = brightness(0.6f),
                    alpha = shown,
                )
            } else {
                // One picture, so fading what it draws is fading it, with no layer in between (#127).
                PlasmaImage(
                    art.image,
                    Modifier.fillMaxSize().graphicsLayer {
                        this.alpha = shown.value
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
                    alignment = art.alignment,
                )
            }
        }
    }
}

@Composable
private fun Hero(
    item: HeroItem,
    count: Int,
    index: Int,
    focused: Boolean,
    onIndex: (Int) -> Unit,
    onFocused: (Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    PlasmaSurface(
        onClick = onClick,
        modifier = modifier
            .offset(96.px, 300.px)
            .width(940.px)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || count < 2) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionRight -> { onIndex((index + 1) % count); true }
                    Key.DirectionLeft -> { onIndex((index - 1 + count) % count); true }
                    else -> false
                }
            },
        style = FocusStyle.Plain,
        shape = RoundedCornerShape(0.dp),
        onFocusChanged = onFocused,
    ) {
        // Focus lifts the hero slightly; the dots brighten (review notes, 01 Home).
        val lift by animateDpAsState(if (LocalFocused.current) (-6).px else 0.dp, PlasmaMotion.focus(), label = "heroLift")
        AnimatedContent(
            targetState = item,
            // A crossfade on the spot, 200 ms in and 150 out (brief 2.6): the text's box doesn't
            // animate its size between items.
            transitionSpec = { (fadeIn(PlasmaMotion.screen()) togetherWith fadeOut(PlasmaMotion.overlayOut())).using(null) },
            contentKey = { it.id },
            label = "heroItem",
        ) { shown ->
            HeroText(shown, Modifier.offset { IntOffset(0, lift.roundToPx()) })
        }
    }
    HeroDots(count, index, focused, Modifier.offset(1724.px, 560.px))
}

@Composable
private fun HeroText(item: HeroItem, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.px)) {
            if (item.logo != null) {
                LogoImage(item.logo, item.logoName, LogoSize.Hero)
                Box(Modifier.size(1.px, 30.px).background(PlasmaColors.white(0.24f)))
            }
            val eyebrow = plasmaStyle(20f, 600, trackingPx = 1.6f)
            when (item.kind) {
                HeroKind.Live -> LiveMark(stringResource(DesignR.string.live))
                HeroKind.ContinueWatching -> PlasmaText(stringResource(R.string.hero_continue_watching), eyebrow)
                HeroKind.NewMovie -> PlasmaText(stringResource(R.string.hero_new_movie), eyebrow)
                HeroKind.Reminder -> PlasmaText(stringResource(R.string.hero_reminder), eyebrow)
            }
            if (item.channelNumber != null && LocalShowChannelNumbers.current) {
                PlasmaText(
                    stringResource(R.string.channel_number, item.channelNumber),
                    plasmaStyle(22f, 500, tabular = true),
                    color = PlasmaColors.Text2,
                )
            }
        }
        PlasmaText(
            item.title,
            PlasmaType.Display,
            Modifier.padding(top = 20.px),
            color = Color.White,
            maxLines = 2,
        )
        Row(
            Modifier.padding(top = 14.px),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.px),
        ) {
            val meta = plasmaStyle(26f, 400)
            if (item.score != null) PlasmaText(item.score, plasmaStyle(26f, 600, tabular = true), color = PlasmaColors.Text)
            if (item.minute != null) PlasmaText(item.minute, plasmaStyle(26f, 400, tabular = true), color = PlasmaColors.TextSoft)
            if ((item.score != null || item.minute != null) && item.subtitle != null) PlasmaText("·", meta, Modifier.unspoken(), color = PlasmaColors.Text4)
            if (item.subtitle != null) PlasmaText(item.subtitle, meta, color = PlasmaColors.TextSoft)
        }
        Row(
            Modifier.padding(top = 24.px),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.px),
        ) {
            if (item.progress != null) {
                ProgressBar(item.progress, Modifier.width(280.px), height = 4.px, track = PlasmaColors.white(0.22f))
            }
            val caption = plasmaStyle(22f, 500, tabular = true)
            val parts = buildList {
                if (item.endsAt != null) add(stringResource(R.string.ends_at, item.endsAt))
                if (item.next != null) add(stringResource(R.string.next_title, item.next))
                if (item.note != null) add(item.note)
            }
            parts.forEachIndexed { i, part ->
                if (i > 0) PlasmaText("·", caption, Modifier.unspoken(), color = PlasmaColors.Text4)
                PlasmaText(part, caption, color = PlasmaColors.Text2)
            }
        }
    }
}

/** Carousel dots, right-aligned at about y 563: the current item is a 22 px pill. */
@Composable
private fun HeroDots(count: Int, index: Int, focused: Boolean, modifier: Modifier) {
    if (count < 2) return
    Row(
        modifier.width(100.px),
        horizontalArrangement = Arrangement.spacedBy(9.px, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val idle = PlasmaColors.white(if (focused) 0.6f else 0.35f)
        repeat(count) { i ->
            val active = i == index
            val width by animateDpAsState(if (active) 22.px else 7.px, PlasmaMotion.focus(), label = "dot")
            Box(Modifier.size(width, 7.px).background(if (active) PlasmaColors.Text else idle, CircleShape))
        }
    }
}

// ---- Dock ----------------------------------------------------------------------------------------

private data class DockEntry(val target: DockTarget, val icon: PlasmaIcons, val label: Int)

private val DockEntries = listOf(
    DockEntry(DockTarget.LiveTv, PlasmaIcons.LiveTv, R.string.dock_live_tv),
    DockEntry(DockTarget.Guide, PlasmaIcons.Guide, R.string.dock_guide),
    DockEntry(DockTarget.Movies, PlasmaIcons.Movies, R.string.dock_movies),
    DockEntry(DockTarget.Series, PlasmaIcons.Series, R.string.dock_series),
    DockEntry(DockTarget.CatchUp, PlasmaIcons.History, R.string.dock_catch_up),
    DockEntry(DockTarget.Recordings, PlasmaIcons.Record, R.string.dock_recordings),
)

/**
 * Six graphite tiles at y 640, gap 29 (board 01). Up always goes to the hero. The dock doesn't
 * remember its last tile: the hero, Back and opening Home all land on Live TV (brief 3.5, 4.1).
 * With Show TV Guide off, TV Guide leaves it, and the other five share its width.
 */
@Composable
private fun Dock(onDock: (DockTarget) -> Unit, showGuide: Boolean, firstTile: FocusRequester, up: FocusRequester, modifier: Modifier) {
    Row(
        modifier.padding(start = 96.px).width(1728.px).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(29.px),
    ) {
        DockEntries.filter { it.target != DockTarget.Guide || showGuide }.forEachIndexed { i, entry ->
            DockTile(
                icon = entry.icon,
                label = stringResource(entry.label),
                onClick = { onDock(entry.target) },
                modifier = Modifier.weight(1f),
                tileModifier = (if (i == 0) Modifier.focusRequester(firstTile) else Modifier)
                    .focusProperties { this.up = up },
            )
        }
    }
}

@Composable
private fun DockTile(icon: PlasmaIcons, label: String, onClick: () -> Unit, modifier: Modifier, tileModifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        PlasmaSurface(
            onClick = onClick,
            // The label sits under the tile, so the tile carries it for TalkBack.
            modifier = tileModifier.fillMaxWidth().height(158.px),
            description = label,
            style = FocusStyle.Tile,
            shape = PlasmaShapes.DockTile,
            onFocusChanged = { focused = it },
            contentAlignment = Alignment.Center,
        ) {
            GraphiteFill()
            val size by animateDpAsState(if (focused) 56.px else 52.px, PlasmaMotion.focus(), label = "dockIcon")
            PlasmaIcon(icon, size, tint = if (focused) Color.White else PlasmaColors.TextSoft2)
        }
        val shift by animateDpAsState(if (focused) 8.px else 0.dp, PlasmaMotion.focus(), label = "dockLabel")
        PlasmaText(
            label,
            plasmaStyle(24f, if (focused) 600 else 500),
            Modifier.padding(top = 18.px).offset { IntOffset(0, shift.roundToPx()) },
            color = if (focused) PlasmaColors.Text else PlasmaColors.Text2,
        )
    }
}

// ---- The rows ------------------------------------------------------------------------------------

/** What Home's rows draw from, and what they tell Home. */
private class RowsContext(
    val state: HomeUiState,
    val actions: HomeActions,
    val favorites: List<ChannelThumb>,
    val continueWatching: List<ContinueItem>,
    val upcoming: List<UpcomingItem>,
    val firstOf: Map<HomeRow, FocusRequester>,
    val rowFocus: Map<HomeRow, FocusRequester>,
    val returnTo: String?,
    val sheetReturn: FocusRequester,
    /** Each row's place: how far along it is, and where focus comes back into it. */
    val places: Map<HomeRow, RowPlace>,
    /** The favorite being moved, if one is. */
    val moving: String?,
    val onBackdrop: (String?) -> Unit,
    val onFavoriteOptions: (String) -> Unit,
    val onContinueOptions: (String) -> Unit,
    val onUpcoming: (UpcomingItem, live: Boolean) -> Unit,
    val onUpcomingOptions: (UpcomingItem) -> Unit,
)

/**
 * One of Home's rows, wherever it sits. With [turns], its tiles are made in their turns, each with
 * its room kept in the row meanwhile ([TileInTurn]): for a row below the screen's edge.
 */
@Composable
private fun HomeRowView(row: HomeRow, rows: RowsContext, turns: Turns?, modifier: Modifier) {
    val first = rows.firstOf.getValue(row)
    val whole = rows.rowFocus.getValue(row)
    val rowPlace = rows.places.getValue(row)
    val actions = rows.actions
    when (row) {
        HomeRow.Favorites -> FavoriteChannels(
            rows.favorites,
            first = first,
            rowFocus = whole,
            onChannel = actions.onChannel,
            onOptions = rows.onFavoriteOptions,
            returnTo = rows.returnTo,
            sheetReturn = rows.sheetReturn,
            rowPlace = rowPlace,
            moving = rows.moving,
            turns = turns,
            modifier = modifier,
        )
        HomeRow.ContinueWatching -> ContinueRow(rows.continueWatching, first, whole, rowPlace, actions.onContinue, rows.onContinueOptions, rows.onBackdrop, rows.returnTo, rows.sheetReturn, turns, modifier)
        // Without a poster, a movie's name on the plate, as on Movies (the owner's #77), while the app looks for its own (#81).
        HomeRow.NewMovies -> PosterRow(
            stringResource(R.string.new_in_movies), rows.state.newMovies, first, whole, rowPlace, actions.onMovie, actions.onSeeAllMovies, rows.onBackdrop, actions.onPosterless, turns, modifier,
        )
        HomeRow.NewSeries -> PosterRow(
            stringResource(R.string.new_in_series), rows.state.newSeries, first, whole, rowPlace, actions.onSeries, actions.onSeeAllSeries, rows.onBackdrop, actions.onSeriesPosterless, turns, modifier,
        )
        HomeRow.UpcomingEvents -> UpcomingRow(rows.upcoming, first, whole, rowPlace, rows.onUpcoming, rows.onUpcomingOptions, rows.returnTo, rows.sheetReturn, turns, modifier)
        HomeRow.RecentlyRecorded -> RecordedRow(rows.state.recorded, first, whole, rowPlace, actions.onRecording, actions.onSeeAllRecordings, rows.onBackdrop, turns, modifier)
        HomeRow.Apps -> AppsRow(rows.state.apps, first, whole, rowPlace, actions, rows.onBackdrop, turns, modifier)
    }
}

/**
 * A row's tile in its turn ([InItsTurn]), with its room kept in the row until then, [width] by
 * [height]: the row is as long, and each tile where it will be, before any is made. [weight] is
 * what it takes of a frame: 1 for a plain tile, [HEAVY_PIECE] for a wide one with text under it.
 */
@Composable
private fun TileInTurn(turns: Turns?, width: Dp, height: Dp, weight: Int = 1, tile: @Composable () -> Unit) {
    InItsTurn(turns, weight, waiting = { Spacer(Modifier.size(width, height)) }, content = tile)
}

// ---- Favorite Channels ---------------------------------------------------------------------------

@Composable
private fun FavoriteChannels(
    items: List<ChannelThumb>,
    first: FocusRequester,
    rowFocus: FocusRequester,
    onChannel: (String) -> Unit,
    onOptions: (String) -> Unit,
    returnTo: String?,
    sheetReturn: FocusRequester,
    rowPlace: RowPlace,
    /** The favorite being moved, if one is. */
    moving: String?,
    turns: Turns?,
    modifier: Modifier,
) {
    val reduceMotion = LocalReduceMotion.current
    Column(modifier) {
        val carried = moving?.let { id -> items.firstOrNull { it.channelId == id } }
        if (carried == null) {
            PlasmaText(stringResource(R.string.favorite_channels), PlasmaType.Section, Modifier.padding(start = 96.px))
        } else {
            // "Moving Arena Sports 1 · Press OK to drop it here" takes the heading's place: the
            // row sits too low for it to go below, as it does on Apps.
            Row(Modifier.padding(start = 96.px), horizontalArrangement = Arrangement.spacedBy(14.px)) {
                PlasmaText(stringResource(DesignR.string.moving, carried.name), PlasmaType.Section, Modifier.alignBy(FirstBaseline))
                PlasmaText(stringResource(DesignR.string.moving_hint), plasmaStyle(22f, 500), Modifier.alignBy(FirstBaseline), color = PlasmaColors.Text2)
            }
        }
        // An emptied row has nothing to fall back on, and focus passes it by.
        PlasmaRow(
            gap = 28.px,
            modifier = Modifier.padding(top = 20.px).focusRequester(rowFocus),
            place = rowPlace,
            focusFallback = if (items.isEmpty()) FocusRequester.Default else first,
        ) {
            items(items.size, key = { items[it].channelId }) { i ->
                val item = items[i]
                // A favorite moved or taken out: the others slide to their places (brief 2.6).
                val place = Modifier.itemMotion(this, reduceMotion)
                TileInTurn(turns, 352.px, 198.px, HEAVY_PIECE) {
                    FavoriteTile(
                        place,
                        item,
                        onClick = { onChannel(item.channelId) },
                        onLongClick = { onOptions(item.channelId) },
                        moving = item.channelId == moving,
                        dimmed = moving != null && item.channelId != moving,
                        canMoveLeft = i > 0,
                        canMoveRight = i < items.lastIndex,
                        modifier = Modifier
                            .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                            .then(if (item.channelId == returnTo) Modifier.focusRequester(sheetReturn) else Modifier),
                    )
                }
            }
        }
    }
}

/**
 * A favorite channel. While it moves it's lifted (scale 1.12, up 6 px, a faint edge) with arrows
 * where Left and Right can carry it, and the other favorites step back (board 04's move mode).
 */
@Composable
private fun FavoriteTile(
    /** The tile's place in the row: how it moves there (`itemMotion`). */
    itemModifier: Modifier,
    item: ChannelThumb,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    moving: Boolean,
    dimmed: Boolean,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    modifier: Modifier,
) {
    val movingName = if (moving) stringResource(DesignR.string.moving_named, item.name) else null
    // Lifting to move, it rises 6 px over 150 ms (at once with Reduce Motion), and the others step back.
    val lift = rememberMoveLift(moving)
    val stepBack = rememberStepBack(dimmed, DIMMED)
    Box(itemModifier.size(352.px, 198.px).zIndex(if (moving) 2f else 0f)) {
        PlasmaSurface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier
                .fillMaxSize()
                .moveLift(lift)
                .stepBack(stepBack),
            description = movingName,
            style = if (moving) FocusStyle.Avatar else FocusStyle.Tile,
            shape = PlasmaShapes.Thumbnail,
            color = PlasmaColors.Surface2,
        ) {
            if (item.still != null) {
                LiveThumbnail(item.still, item.stillAlignment, item.logo, item.name, item.progress)
            } else {
                LogoThumbnail(item.logo, item.name, item.nowTitle, item.progress)
            }
            if (moving) Box(Modifier.fillMaxSize().border(1.px, PlasmaColors.white(0.12f), PlasmaShapes.Thumbnail))
        }
        if (moving) {
            if (canMoveLeft) MoveArrow(PlasmaIcons.ChevronLeft, stringResource(DesignR.string.move_left), Modifier.align(Alignment.CenterStart).offset((-36).px, (-6).px))
            if (canMoveRight) MoveArrow(PlasmaIcons.ChevronRight, stringResource(DesignR.string.move_right), Modifier.align(Alignment.CenterEnd).offset(36.px, (-6).px))
        }
    }
}

/** Favorites step back to this while another one moves (board 04's move mode). */
private const val DIMMED = 0.6f

/**
 * A live channel without a picture, as a source's channels are: its logo, large, on a graphite
 * card, as Search draws a program without art, with what's on under it and its progress (the
 * owner's #77). Without a logo, its name.
 */
@Composable
private fun LogoThumbnail(logo: String?, name: String, nowTitle: String?, progress: Float) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(PlasmaColors.Surface3, PlasmaColors.Plate)))) {
        LogoImage(
            logo,
            name,
            LogoSize.Fallback,
            Modifier.align(Alignment.Center).offset(y = if (nowTitle != null) (-16).px else 0.dp),
            fallbackStyle = plasmaStyle(26f, 700),
        )
        if (nowTitle != null) {
            PlasmaText(
                nowTitle,
                plasmaStyle(21f, 500),
                Modifier.align(Alignment.BottomStart).padding(start = 18.px, end = 18.px, bottom = 20.px),
                color = if (LocalFocused.current) PlasmaColors.Text else PlasmaColors.TextSoft2,
            )
            ProgressBar(progress, Modifier.align(Alignment.BottomStart).fillMaxWidth(), height = 4.px, track = PlasmaColors.white(0.18f), rounded = false)
        }
    }
}

/** A live channel thumbnail: the picture, a dark fade at the top with the logo on it, and progress. */
@Composable
internal fun LiveThumbnail(
    still: String?,
    alignment: Alignment,
    logo: String?,
    name: String,
    progress: Float?,
    logoSize: LogoSize = LogoSize.Thumbnail,
    scrimTop: Float = 0.62f,
    scrimEnd: Float = 0.52f,
    progressHeight: Dp = 4.px,
    progressTrack: Color = PlasmaColors.white(0.18f),
) {
    Box(Modifier.fillMaxSize()) {
        PlasmaImage(still, Modifier.fillMaxSize(), alignment = alignment)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to PlasmaColors.black(scrimTop), scrimEnd to Color.Transparent)))
        // Logos sit centred on y 29, so differently shaped logos line up (board 01).
        Box(Modifier.padding(start = 16.px).height(58.px), contentAlignment = Alignment.CenterStart) {
            LogoImage(logo, name, logoSize)
        }
        if (progress != null) {
            ProgressBar(
                progress,
                Modifier.align(Alignment.BottomStart).fillMaxWidth(),
                height = progressHeight,
                track = progressTrack,
                rounded = false,
            )
        }
    }
}

// ---- Continue Watching (board 02) ----------------------------------------------------------------

@Composable
private fun ContinueRow(
    continuing: List<ContinueItem>,
    first: FocusRequester,
    rowFocus: FocusRequester,
    rowPlace: RowPlace,
    onContinue: (String) -> Unit,
    onOptions: (String) -> Unit,
    onBackdrop: (String?) -> Unit,
    returnTo: String?,
    sheetReturn: FocusRequester,
    turns: Turns?,
    modifier: Modifier,
) {
    val reduceMotion = LocalReduceMotion.current
    Column(modifier) {
        PlasmaText(stringResource(R.string.continue_watching), PlasmaType.Section, Modifier.padding(start = 96.px))
        if (continuing.isEmpty()) {
            // Nothing started yet: a word on what shows here, where the row would be.
            PlasmaText(
                stringResource(R.string.continue_watching_empty),
                plasmaStyle(23f, 500),
                Modifier.padding(start = 96.px, top = 24.px),
                color = PlasmaColors.Text3,
            )
        } else {
            PlasmaRow(gap = 28.px, modifier = Modifier.padding(top = 24.px).focusRequester(rowFocus), place = rowPlace, focusFallback = first) {
                items(continuing.size, key = { continuing[it].id }) { i ->
                    val item = continuing[i]
                    // One hidden or removed: the rest slide along to fill its place (brief 2.6).
                    val place = Modifier.itemMotion(this, reduceMotion)
                    TileInTurn(turns, 400.px, 225.px, HEAVY_PIECE) {
                        ContinueTile(
                            place,
                            item,
                            onClick = { onContinue(item.id) },
                            onLongClick = { onOptions(item.id) },
                            onFocused = { onBackdrop(item.image) },
                            modifier = Modifier
                                .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                                .then(if (item.id == returnTo) Modifier.focusRequester(sheetReturn) else Modifier),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueTile(
    /** The tile's place in the row: how it moves there (`itemMotion`). */
    itemModifier: Modifier,
    item: ContinueItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Column(itemModifier.width(400.px)) {
        PlasmaSurface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier.size(400.px, 225.px),
            description = item.title,
            style = FocusStyle.Tile,
            shape = PlasmaShapes.Thumbnail,
            color = PlasmaColors.Surface2,
            pivot = TransformOrigin(0.5f, 0f),
            onFocusChanged = {
                focused = it
                if (it) onFocused()
            },
        ) {
            when (item.kind) {
                ContinueKind.Poster -> {
                    BlurredImage(
                        item.image,
                        CssBlur28,
                        Modifier.absolute((-60).px, (-330).px, 520.px, 780.px),
                        colorFilter = brightness(0.72f),
                        drawnSize = DpSize(520.px, 780.px),
                    )
                    PlasmaImage(
                        item.image,
                        Modifier
                            .offset(32.px, 20.px)
                            .size(124.px, 186.px)
                            .shadow(10.px, RoundedCornerShape(8.px))
                            .clip(RoundedCornerShape(8.px)),
                    )
                }
                ContinueKind.CatchUp -> LiveThumbnail(
                    item.image,
                    item.imageAlignment,
                    item.logo,
                    item.title,
                    progress = null,
                    logoSize = LogoSize.Card,
                    scrimTop = 0.55f,
                    scrimEnd = 0.45f,
                )
                ContinueKind.Art -> PlasmaImage(
                    item.image,
                    Modifier.fillMaxSize(),
                    alignment = item.imageAlignment,
                    zoom = item.imageZoom,
                    zoomPivot = item.zoomPivot,
                )
            }
            if (item.sourceTag != null) {
                ImageBadge(item.sourceTag, Modifier.align(Alignment.TopEnd).padding(top = 14.px, end = 14.px))
            }
            ProgressBar(
                item.progress,
                Modifier.align(Alignment.BottomStart).fillMaxWidth(),
                height = 5.px,
                color = LocalAccent.current,
                rounded = false,
            )
        }
        // The focused tile grows downward from its top edge, so its caption moves down to make room.
        val shift by animateDpAsState(if (focused) 16.px else 0.dp, PlasmaMotion.focus(), label = "continueCaption")
        Column(Modifier.padding(top = 14.px).offset { IntOffset(0, shift.roundToPx()) }, verticalArrangement = Arrangement.spacedBy(3.px)) {
            PlasmaText(
                item.title,
                plasmaStyle(24f, if (focused) 600 else 500),
                color = if (focused) PlasmaColors.Text else PlasmaColors.TextSoft,
            )
            PlasmaText(item.meta, plasmaStyle(21f, 500, tabular = true), color = PlasmaColors.Text2)
        }
    }
}

// ---- New in Movies and New in Series (board 02) --------------------------------------------------

/** Posters with "See All" by the heading and at the end: New in Movies (board 02), and New in Series the same way. */
@Composable
private fun PosterRow(
    title: String,
    posters: List<PosterItem>,
    first: FocusRequester,
    rowFocus: FocusRequester,
    rowPlace: RowPlace,
    onOpen: (String) -> Unit,
    onSeeAll: () -> Unit,
    onBackdrop: (String?) -> Unit,
    onNoImage: ((String) -> Unit)?,
    turns: Turns?,
    modifier: Modifier,
) {
    Column(modifier) {
        Row(Modifier.padding(start = 96.px), horizontalArrangement = Arrangement.spacedBy(14.px)) {
            PlasmaText(title, PlasmaType.Section, Modifier.alignBy(FirstBaseline))
            PlasmaText(stringResource(R.string.see_all), plasmaStyle(22f, 500), Modifier.alignBy(FirstBaseline), color = PlasmaColors.Text2)
        }
        PlasmaRow(gap = 24.px, modifier = Modifier.padding(top = 22.px).focusRequester(rowFocus), place = rowPlace, focusFallback = first) {
            itemsIndexed(posters, key = { _, poster -> poster.id }) { i, poster ->
                // Without a poster, its name on the plate, as on Movies and Series (the owner's #77).
                TileInTurn(turns, 168.px, 252.px) {
                    PosterTile(
                        image = poster.poster,
                        title = poster.title,
                        caption = null,
                        onClick = { onOpen(poster.id) },
                        modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                        width = 168.px,
                        height = 252.px,
                        pivot = TransformOrigin.Center,
                        showCaption = false,
                        onFocusChanged = { if (it) onBackdrop(poster.poster) },
                        onNoImage = onNoImage?.let { find -> { find(poster.id) } },
                    )
                }
            }
            item(key = "see-all") { TileInTurn(turns, 168.px, 252.px) { SeeAllTile(onSeeAll, 168.px, 252.px, PlasmaShapes.Poster) } }
        }
    }
}

/** The tile at a row's end that opens the whole list: graphite, with "See All". */
@Composable
private fun SeeAllTile(onClick: () -> Unit, width: Dp, height: Dp, shape: Shape) {
    PlasmaSurface(
        onClick = onClick,
        modifier = Modifier.size(width, height),
        style = FocusStyle.Tile,
        shape = shape,
        contentAlignment = Alignment.Center,
    ) {
        GraphiteFill()
        PlasmaText(stringResource(R.string.see_all), plasmaStyle(22f, 500), color = PlasmaColors.TextSoft)
    }
}

// ---- Upcoming Events (the owner's #80) -----------------------------------------------------------

/**
 * Upcoming Events: a card for each program, soonest first. OK on one that's on plays its channel;
 * on one later it opens Remind Me and Record, as the Guide does; Menu opens them on any.
 */
@Composable
private fun UpcomingRow(
    items: List<UpcomingItem>,
    first: FocusRequester,
    rowFocus: FocusRequester,
    rowPlace: RowPlace,
    onOpen: (UpcomingItem, live: Boolean) -> Unit,
    onOptions: (UpcomingItem) -> Unit,
    returnTo: String?,
    sheetReturn: FocusRequester,
    turns: Turns?,
    modifier: Modifier,
) {
    val now by rememberNow()
    val reduceMotion = LocalReduceMotion.current
    Column(modifier) {
        PlasmaText(stringResource(R.string.upcoming_events), PlasmaType.Section, Modifier.padding(start = 96.px))
        PlasmaRow(gap = 24.px, modifier = Modifier.padding(top = 20.px).focusRequester(rowFocus), place = rowPlace, focusFallback = first) {
            itemsIndexed(items, key = { _, program -> program.id }) { i, program ->
                val live = program.isOn(now)
                // A program cancelled out of the row: the rest slide along (brief 2.6).
                val place = Modifier.itemMotion(this, reduceMotion)
                TileInTurn(turns, 448.px, 100.px, HEAVY_PIECE) {
                    UpcomingCard(
                        program,
                        now,
                        onClick = { onOpen(program, live) },
                        onLongClick = { onOptions(program) },
                        modifier = place
                            .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                            .then(if (program.id == returnTo) Modifier.focusRequester(sheetReturn) else Modifier),
                    )
                }
            }
        }
    }
}

/**
 * A 448 × 100 card, as Recordings' Coming Up draws one (board 17): the title, then the channel's
 * logo and when, with ● LIVE and its progress while it's on; the bell and the red dot on the right.
 * The logo sits on the card, so focus lifts it and lightens it rather than filling it white.
 */
@Composable
private fun UpcomingCard(item: UpcomingItem, now: ZonedDateTime, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier) {
    val live = item.isOn(now)
    val whenText = upcomingWhen(item, now)
    val liveText = stringResource(DesignR.string.live)
    val description = listOfNotNull(
        item.title,
        item.channelName,
        liveText.takeIf { live },
        whenText,
        stringResource(R.string.reminder_set).takeIf { item.reminder },
        stringResource(R.string.recording_now).takeIf { item.recording },
    ).joinToString(", ")
    PlasmaSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.size(448.px, 100.px),
        description = description,
        style = FocusStyle.Tile,
        shape = PlasmaShapes.Card,
        color = PlasmaColors.Surface1,
        focusedScale = 1.04f,
        contentAlignment = Alignment.CenterStart,
    ) {
        if (LocalFocused.current) Box(Modifier.fillMaxSize().background(PlasmaColors.Surface3))
        Row(Modifier.padding(horizontal = 22.px), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.px)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.px)) {
                PlasmaText(item.title, plasmaStyle(24f, 600), color = PlasmaColors.Text)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.px)) {
                    // A tall logo hangs past the line rather than making it taller, as on board 17.
                    Box(Modifier.height(24.px), contentAlignment = Alignment.Center) {
                        LogoImage(item.logo, item.channelName, LogoSize.Inline, Modifier.wrapContentHeight(unbounded = true))
                    }
                    if (live) LiveMark(liveText, style = plasmaStyle(17f, 600, trackingPx = 1.4f), dot = 8.px, gap = 7.px)
                    PlasmaText(whenText, plasmaStyle(20f, 500, tabular = true), color = PlasmaColors.Text2)
                }
            }
            UpcomingMarks(item.reminder, item.recording)
        }
        if (live) {
            val length = Duration.between(item.start, item.end).toMillis().coerceAtLeast(1)
            val progress = Duration.between(item.start, now).toMillis().toFloat() / length
            ProgressBar(progress, Modifier.align(Alignment.BottomStart).fillMaxWidth(), height = 4.px, track = PlasmaColors.white(0.12f), rounded = false)
        }
    }
}

/**
 * The bell of a reminder and the red dot of a recording, each on a 40 px tinted square, as the
 * Coming Up cards mark theirs (board 17).
 */
@Composable
private fun UpcomingMarks(reminder: Boolean, recording: Boolean) {
    if (!reminder && !recording) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.px)) {
        if (reminder) {
            Box(Modifier.size(40.px).background(PlasmaColors.white(0.08f), RoundedCornerShape(10.px)), contentAlignment = Alignment.Center) {
                PlasmaIcon(PlasmaIcons.Bell, 22.px, tint = PlasmaColors.TextSoft, stroke = 2f)
            }
        }
        if (recording) {
            Box(Modifier.size(40.px).background(PlasmaColors.Live.copy(alpha = 0.14f), RoundedCornerShape(10.px)), contentAlignment = Alignment.Center) {
                Box(Modifier.size(14.px).background(PlasmaColors.Live, CircleShape))
            }
        }
    }
}

/**
 * When a program in Upcoming Events is: "Ends 22:00" while it's on; "Tonight, 21:00–22:00" this
 * evening and in the small hours after it; "Today, 15:00–16:00" earlier today; otherwise the day
 * and start time, "Thu 22 Oct, 20:00" (as Recordings writes what's coming up).
 */
@Composable
private fun upcomingWhen(item: UpcomingItem, now: ZonedDateTime): String {
    val start = item.start.withZoneSameInstant(now.zone)
    val end = item.end.withZoneSameInstant(now.zone)
    if (item.isOn(now)) return stringResource(R.string.ends_at, Formats.time(end))
    val days = ChronoUnit.DAYS.between(now.toLocalDate(), start.toLocalDate())
    val times = Formats.range(start, end)
    return when {
        days == 0L && start.hour >= EVENING || days == 1L && start.hour < SMALL_HOURS -> stringResource(DesignR.string.tonight_at, times)
        days == 0L -> stringResource(DesignR.string.today_at, times)
        else -> stringResource(DesignR.string.date_at, Formats.date(start), Formats.time(start))
    }
}

/** "Tonight" runs from 18:00 to 05:00 the next morning. */
private const val EVENING = 18
private const val SMALL_HOURS = 5

// ---- Recently Recorded (the owner's #80) ---------------------------------------------------------

/** The newest finished recordings, as Continue Watching draws its tiles; OK plays one, See All opens Recordings. */
@Composable
private fun RecordedRow(
    recorded: List<RecordedItem>,
    first: FocusRequester,
    rowFocus: FocusRequester,
    rowPlace: RowPlace,
    onPlay: (RecordedItem) -> Unit,
    onSeeAll: () -> Unit,
    onBackdrop: (String?) -> Unit,
    turns: Turns?,
    modifier: Modifier,
) {
    val now by rememberNow()
    Column(modifier) {
        Row(Modifier.padding(start = 96.px), horizontalArrangement = Arrangement.spacedBy(14.px)) {
            PlasmaText(stringResource(R.string.recently_recorded), PlasmaType.Section, Modifier.alignBy(FirstBaseline))
            PlasmaText(stringResource(R.string.see_all), plasmaStyle(22f, 500), Modifier.alignBy(FirstBaseline), color = PlasmaColors.Text2)
        }
        PlasmaRow(gap = 28.px, modifier = Modifier.padding(top = 24.px).focusRequester(rowFocus), place = rowPlace, focusFallback = first) {
            itemsIndexed(recorded, key = { _, recording -> recording.id }) { i, recording ->
                TileInTurn(turns, 400.px, 225.px, HEAVY_PIECE) {
                    RecordedTile(
                        recording,
                        now,
                        onClick = { onPlay(recording) },
                        onFocused = { onBackdrop(recording.image) },
                        modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                    )
                }
            }
            item(key = "see-all") { TileInTurn(turns, 400.px, 225.px) { SeeAllTile(onSeeAll, 400.px, 225.px, PlasmaShapes.Thumbnail) } }
        }
    }
}

/**
 * A recording: its picture with the channel's logo on it, or the logo large on graphite without
 * one, with how far it's been watched; under it, a dot while it's unwatched (brief 2.9), its title,
 * and when it aired and for how long.
 */
@Composable
private fun RecordedTile(item: RecordedItem, now: ZonedDateTime, onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val meta = recordedMeta(item, now)
    val description = listOfNotNull(item.title, item.channelName, meta, stringResource(R.string.unwatched).takeIf { item.unwatched }).joinToString(", ")
    Column(Modifier.width(400.px)) {
        PlasmaSurface(
            onClick = onClick,
            modifier = modifier.size(400.px, 225.px),
            description = description,
            style = FocusStyle.Tile,
            shape = PlasmaShapes.Thumbnail,
            color = PlasmaColors.Surface2,
            pivot = TransformOrigin(0.5f, 0f),
            onFocusChanged = {
                focused = it
                if (it) onFocused()
            },
        ) {
            if (item.image != null) {
                LiveThumbnail(item.image, item.imageAlignment, item.logo, item.channelName, progress = null, logoSize = LogoSize.Card, scrimTop = 0.55f, scrimEnd = 0.45f)
            } else {
                LogoThumbnail(item.logo, item.channelName, nowTitle = null, progress = 0f)
            }
            if (item.progress != null) {
                ProgressBar(item.progress, Modifier.align(Alignment.BottomStart).fillMaxWidth(), height = 5.px, color = LocalAccent.current, rounded = false)
            }
        }
        // The focused tile grows downward from its top edge, so its caption moves down to make room.
        val shift by animateDpAsState(if (focused) 16.px else 0.dp, PlasmaMotion.focus(), label = "recordedCaption")
        Column(Modifier.padding(top = 14.px).offset { IntOffset(0, shift.roundToPx()) }, verticalArrangement = Arrangement.spacedBy(3.px)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.px)) {
                if (item.unwatched) Box(Modifier.size(9.px).background(PlasmaColors.Text, CircleShape))
                PlasmaText(
                    item.title,
                    plasmaStyle(24f, if (focused) 600 else 500),
                    color = if (focused) PlasmaColors.Text else PlasmaColors.TextSoft,
                )
            }
            PlasmaText(meta, plasmaStyle(21f, 500, tabular = true), color = PlasmaColors.Text2)
        }
    }
}

/**
 * When a recording aired, and for how long, as Recordings writes it: "Yesterday · 2 h 10 min", or
 * for news "Yesterday, 20:30 · 30 min".
 */
@Composable
private fun recordedMeta(item: RecordedItem, now: ZonedDateTime): String {
    val aired = item.aired.withZoneSameInstant(now.zone)
    val time = Formats.time(aired)
    val days = ChronoUnit.DAYS.between(aired.toLocalDate(), now.toLocalDate())
    val day = if (item.news) {
        when (days) {
            0L -> stringResource(DesignR.string.today_at, time)
            1L -> stringResource(DesignR.string.yesterday_at, time)
            else -> stringResource(DesignR.string.date_at, Formats.date(aired), time)
        }
    } else {
        when (days) {
            0L -> stringResource(DesignR.string.today)
            1L -> stringResource(DesignR.string.yesterday)
            else -> Formats.date(aired)
        }
    }
    return listOf(day, Formats.duration(item.length)).joinToString(" · ")
}

// ---- Apps (board 02) -----------------------------------------------------------------------------

/** Home's Apps row (board 02): the apps in the user's order, then All Apps. */
@Composable
private fun AppsRow(apps: List<AppItem>, first: FocusRequester, rowFocus: FocusRequester, rowPlace: RowPlace, actions: HomeActions, onBackdrop: (String?) -> Unit, turns: Turns?, modifier: Modifier) {
    Column(modifier) {
        PlasmaText(stringResource(R.string.apps), PlasmaType.Section, Modifier.padding(start = 96.px))
        PlasmaRow(gap = 24.px, modifier = Modifier.padding(top = 20.px).focusRequester(rowFocus), place = rowPlace, focusFallback = first) {
            itemsIndexed(apps, key = { _, app -> app.packageName }) { i, app ->
                TileInTurn(turns, 268.px, 151.px) {
                    PlasmaSurface(
                        onClick = { actions.onApp(app.packageName) },
                        modifier = Modifier
                            .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                            .size(268.px, 151.px),
                        description = app.label,
                        style = FocusStyle.Tile,
                        shape = PlasmaShapes.Poster,
                        color = PlasmaColors.Surface2,
                        onFocusChanged = { if (it) onBackdrop(app.banner) },
                    ) {
                        AppArtwork(app.banner, app.icon, app.label, Modifier.fillMaxSize())
                    }
                }
            }
            item(key = "all-apps") {
                TileInTurn(turns, 268.px, 151.px) {
                    PlasmaSurface(
                        onClick = actions.onAllApps,
                        // With no apps on the row, All Apps is where focus comes in.
                        modifier = Modifier
                            .then(if (apps.isEmpty()) Modifier.focusRequester(first) else Modifier)
                            .size(268.px, 151.px),
                        style = FocusStyle.Tile,
                        shape = PlasmaShapes.Poster,
                        contentAlignment = Alignment.Center,
                    ) {
                        GraphiteFill()
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.px)) {
                            PlasmaIcon(PlasmaIcons.AllApps, 40.px, tint = PlasmaColors.TextSoft2)
                            PlasmaText(stringResource(R.string.all_apps), plasmaStyle(22f, 500), color = PlasmaColors.TextSoft)
                        }
                    }
                }
            }
        }
    }
}
