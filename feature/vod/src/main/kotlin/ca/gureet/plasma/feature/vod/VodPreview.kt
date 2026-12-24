// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.feature.vod

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import ca.gureet.plasma.core.design.PlasmaColors
import ca.gureet.plasma.core.design.PlasmaMotion
import ca.gureet.plasma.core.design.PlasmaShapes
import ca.gureet.plasma.core.design.PlasmaText
import ca.gureet.plasma.core.design.SwapFade
import ca.gureet.plasma.core.design.component.PictureArrival
import ca.gureet.plasma.core.design.component.PictureCover
import ca.gureet.plasma.core.design.component.PreviewImage
import ca.gureet.plasma.core.design.component.ProgressBar
import ca.gureet.plasma.core.design.component.TechBadge
import ca.gureet.plasma.core.design.component.wordsStandIn
import ca.gureet.plasma.core.design.icon.PlasmaIcon
import ca.gureet.plasma.core.design.icon.PlasmaIcons
import ca.gureet.plasma.core.design.keptWhileStill
import ca.gureet.plasma.core.design.plasmaStyle
import ca.gureet.plasma.core.design.px
import ca.gureet.plasma.core.design.rememberSwapFade
import ca.gureet.plasma.core.design.swapFade
import ca.gureet.plasma.core.model.Formats
import java.time.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

/** The enlarged poster, in board pixels: 2:3, as the grid's are. */
internal const val PREVIEW_WIDTH_PX = 400
internal const val PREVIEW_POSTER_HEIGHT_PX = 600

/** Room for a title on two lines, the lines under it and three of its description, or four under a title on one. */
private const val PREVIEW_WORDS_HEIGHT_PX = 266

/** A title set on the plate of the enlarged poster, where the grid's has it at 20 px. */
private const val PREVIEW_WORDS_PX = 40f

private val TitleStyle = plasmaStyle(34f, 600, trackingPx = -0.6f, lineHeight = 1.15f).copy(lineBreak = LineBreak.Heading)
private val LineStyle = plasmaStyle(22f, 500, tabular = true)
private val RatingStyle = plasmaStyle(21f, 600, tabular = true)
private val SynopsisStyle = plasmaStyle(22f, 400, lineHeight = 1.45f)

/** What's known of the title [id]. */
private class Known(val id: String, val details: VodDetails)

/**
 * The [title] with focus, enlarged beside the grid it's in (docs/decisions.md, An enlarged poster
 * beside the grid): its poster, then its name, its year, rating and badges, and what it's about.
 *
 * What came with the grid changes with every press, held keys included: the poster, the name, the
 * year (or the episode to go on with) and the rating. The rest is asked of [details] once focus has
 * rested on the title for [PlasmaMotion.DETAILS_DWELL_MS] and fades in when it's known; as focus
 * moves on it's gone at once, and no longer asked for. The first title has no such wait where
 * [atOnce] says so.
 *
 * It only shows: focus never goes into it, and TalkBack, which has just read the poster's own
 * title, isn't sent to it.
 */
@Composable
internal fun VodPreview(
    title: () -> VodTitle?,
    details: (id: String) -> Flow<VodDetails?>,
    modifier: Modifier = Modifier,
    atOnce: () -> Boolean = { true },
) {
    val shown = title() ?: return
    var restedOn by remember { mutableStateOf(Snapshot.withoutReadObservation { shown.id.takeIf { atOnce() } }) }
    var known by remember { mutableStateOf<Known?>(null) }
    val titleNow by rememberUpdatedState(title)
    val detailsOf by rememberUpdatedState(details)
    LaunchedEffect(Unit) {
        snapshotFlow { titleNow()?.id }.collectLatest { id ->
            if (id == null) return@collectLatest
            if (id != restedOn) {
                delay(PlasmaMotion.DETAILS_DWELL_MS)
                restedOn = id
            }
            detailsOf(id).collect { if (it != null) known = Known(id, it) }
        }
    }
    val later = known?.takeIf { it.id == shown.id }?.details
    val fade = rememberSwapFade(shown.id.takeIf { later != null })
    Column(modifier) {
        PreviewPoster(shown, rested = shown.id == restedOn)
        // Kept as a layer while the poster in the grid grows (#127).
        Column(Modifier.padding(top = 20.px).keptWhileStill().size(PREVIEW_WIDTH_PX.px, PREVIEW_WORDS_HEIGHT_PX.px)) {
            PlasmaText(shown.title, TitleStyle, color = PlasmaColors.Text, maxLines = 2)
            PreviewLine(shown, later, fade)
            PreviewRating(shown, later, fade)
            if (later != null && later.synopsis.isNotBlank()) PreviewSynopsis(later.synopsis, fade)
        }
    }
}

/** The enlarged poster, or the title set on its plate while there's none (#228), with how far it's been watched along its bottom edge. */
@Composable
private fun PreviewPoster(title: VodTitle, rested: Boolean) {
    // A poster that covers the plate has nothing painted under it (#127).
    val cover = remember { PictureCover() }
    val arrival = remember { PictureArrival() }
    Box(
        Modifier
            .size(PREVIEW_WIDTH_PX.px, PREVIEW_POSTER_HEIGHT_PX.px)
            .clip(PlasmaShapes.Card)
            .drawBehind { if (!cover.covers) drawRect(PlasmaColors.Surface2) },
    ) {
        PreviewImage(title.poster, rested, DpSize(PREVIEW_WIDTH_PX.px, PREVIEW_POSTER_HEIGHT_PX.px), cover = cover, arrival = arrival)
        if (wordsStandIn(title.poster, arrival.there)) {
            // The name is under the poster too, and read from there.
            PlasmaText(
                title.title,
                plasmaStyle(PREVIEW_WORDS_PX, 600, lineHeight = 1.18f, trackingPx = -0.4f),
                Modifier.align(Alignment.Center).padding(horizontal = 36.px).clearAndSetSemantics { },
                color = PlasmaColors.Text2,
                align = TextAlign.Center,
                maxLines = 5,
            )
        }
        if (title.progress != null) {
            ProgressBar(title.progress, Modifier.align(Alignment.BottomStart).fillMaxWidth(), height = 6.px, track = PlasmaColors.white(0.25f), rounded = false, key = title.id)
        }
    }
}

/** "2025 · Drama · 2 h 14 min", "Resume S2, E4 · 18 min left", "2023–2026 · Crime · 3 Seasons": all but the first part [later]. */
@Composable
private fun PreviewLine(title: VodTitle, later: VodDetails?, fade: SwapFade) {
    val first = title.firstPart(later)
    val rest = if (later == null) emptyList() else title.laterParts(later, hasFirst = first != null)
    Row(
        Modifier.padding(top = 7.px).heightIn(min = 28.px),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.px),
    ) {
        if (first != null) PlasmaText(first, LineStyle, color = PlasmaColors.Text2)
        if (rest.isEmpty()) return@Row
        Row(Modifier.weight(1f, fill = false).swapFade(fade), horizontalArrangement = Arrangement.spacedBy(8.px)) {
            rest.forEachIndexed { i, part ->
                if (i > 0 || first != null) PlasmaText("·", LineStyle, color = PlasmaColors.Text4)
                // Short of room, the genre is cut short, not the time.
                PlasmaText(part.text, LineStyle, if (part.gives) Modifier.weight(1f, fill = false) else Modifier, color = PlasmaColors.Text2)
            }
        }
    }
}

/** A part of [PreviewLine]; one that [gives] is cut short where they don't all fit. */
private class LinePart(val text: String, val gives: Boolean = false)

/** What the line under the name says with every press: its year or years, or the episode to go on with. */
@Composable
private fun VodTitle.firstPart(later: VodDetails?): String? = when (caption) {
    is VodCaption.Movie -> caption.year?.toString()
    is VodCaption.ResumeEpisode -> stringResource(R.string.resume_episode, caption.season, caption.episode)
    is VodCaption.NextEpisode -> stringResource(R.string.next_episode_caption, caption.season, caption.episode)
    // Its list often has only the year it began; its episodes say when it ended.
    is VodCaption.Series -> later?.years ?: caption.years
}

/** What it says once focus has rested on the title. */
@Composable
private fun VodTitle.laterParts(later: VodDetails, hasFirst: Boolean): List<LinePart> {
    val years = if (hasFirst) null else later.years?.let { LinePart(it) }
    return when (caption) {
        is VodCaption.Movie -> {
            val time = leftMinutes?.let { stringResource(R.string.left, minutes(it)) } ?: (caption.minutes ?: later.minutes)?.let(::minutes)
            listOfNotNull(years, genre(later.genre ?: caption.genre), time?.let { LinePart(it) })
        }
        is VodCaption.ResumeEpisode -> listOf(LinePart(stringResource(R.string.left, minutes(caption.leftMinutes))))
        is VodCaption.NextEpisode -> listOfNotNull(genre(later.genre))
        is VodCaption.Series -> {
            val seasons = (caption.seasons ?: later.seasons)?.let { pluralStringResource(R.plurals.seasons, it, it) }
            listOfNotNull(genre(later.genre ?: caption.genre), seasons?.let { LinePart(it) })
        }
    }
}

private fun genre(name: String?): LinePart? = name?.let { LinePart(it, gives = true) }

private fun minutes(count: Int): String = Formats.duration(Duration.ofMinutes(count.toLong()))

/** A star and the rating out of ten, then the badges once they're known; nothing at all where neither is. */
@Composable
private fun PreviewRating(title: VodTitle, later: VodDetails?, fade: SwapFade) {
    val listed = title.rating.takeIf { it > 0f }
    val rating = listed ?: later?.rating?.takeIf { it > 0f }
    val badges = later?.badges.orEmpty()
    if (rating == null && badges.isEmpty()) return
    Row(Modifier.padding(top = 11.px).height(28.px), verticalAlignment = Alignment.CenterVertically) {
        if (rating != null) {
            val said = stringResource(R.string.preview_rating, Formats.rating(rating))
            Row(
                (if (listed == null) Modifier.swapFade(fade) else Modifier).padding(end = 16.px).clearAndSetSemantics { contentDescription = said },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.px),
            ) {
                PlasmaIcon(PlasmaIcons.Star, 20.px, tint = PlasmaColors.TextSoft3)
                PlasmaText(Formats.rating(rating), RatingStyle, color = PlasmaColors.TextSoft3)
            }
        }
        if (badges.isNotEmpty()) {
            Row(Modifier.swapFade(fade), horizontalArrangement = Arrangement.spacedBy(7.px)) {
                for (badge in badges) TechBadge(badge, borderColor = PlasmaColors.white(0.42f))
            }
        }
    }
}

/** What the title is about: as many lines as there's room for under its name, four at most. */
@Composable
private fun ColumnScope.PreviewSynopsis(text: String, fade: SwapFade) {
    PlasmaText(text, SynopsisStyle, Modifier.padding(top = 14.px).weight(1f, fill = false).swapFade(fade), color = PlasmaColors.Text2, maxLines = 4)
}
