// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.feature.vod

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import ca.gureet.plasma.core.design.component.CountedItem
import ca.gureet.plasma.core.design.component.TopTab
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Movies or Series: the two share one browse layout (brief 4.13 and 4.15). */
enum class VodKind { Movies, Series }

/**
 * How a category is ordered (brief 4.13). The yellow key and the ⌄ button step through them.
 * [Newest] is "Newest first" for movies and "Latest episode first" for series.
 */
enum class VodSort { Newest, AZ, Year, Rating }

/**
 * What's known of a title in a line, the rest left out: under its name in its options, and part by
 * part in the preview beside the grid ([VodPreview]).
 */
@Immutable
sealed interface VodCaption {
    /** "2025 · Drama · 2 h 14 min" */
    data class Movie(val year: Int?, val genre: String?, val minutes: Int?) : VodCaption

    /** "Resume S2, E4 · 18 min left" */
    data class ResumeEpisode(val season: Int, val episode: Int, val leftMinutes: Int) : VodCaption

    /** "Up next: S2, E5", the episode after one that was watched. */
    data class NextEpisode(val season: Int, val episode: Int) : VodCaption

    /** "2024–2026 · 3 Seasons", or "2024 · Drama" before its seasons are known. */
    data class Series(val years: String?, val seasons: Int?, val genre: String? = null) : VodCaption
}

/** A movie or series on a poster. */
@Immutable
data class VodTitle(
    val id: String,
    val title: String,
    val poster: String?,
    val caption: VodCaption,
    /** "NEW EPISODE", "NEW SEASON" */
    val badge: String? = null,
    /** Part watched, drawn along the poster's bottom edge. */
    val progress: Float? = null,
    /** Minutes left of a movie that's been started; a series has its episode's in its [caption]. */
    val leftMinutes: Int? = null,
    val year: Int = 0,
    val rating: Float = 0f,
    /** When it arrived (for a series, its latest episode); higher is newer. */
    val added: Long = 0,
    val inMyList: Boolean = false,
    val watched: Boolean = false,
)

/**
 * What the preview beside the grid adds to a title once focus has rested on it (docs/decisions.md,
 * An enlarged poster beside the grid): what its grid doesn't have, read for it alone. What isn't
 * known is left out.
 */
@Immutable
data class VodDetails(
    val genre: String? = null,
    /** A movie's running time. */
    val minutes: Int? = null,
    /** A movie's year, or a series' years: "2023–2026". */
    val years: String? = null,
    val seasons: Int? = null,
    /** "13+", "4K", "HDR", "5.1" */
    val badges: List<String> = emptyList(),
    /** Blank when the provider has none. */
    val synopsis: String = "",
    /** Out of ten. */
    val rating: Float? = null,
)

@Immutable
data class VodBrowseUiState(
    val kind: VodKind,
    /** None until a source's movies or series have loaded. */
    val categories: List<CountedItem>,
    val selectedCategoryId: String,
    /** The titles of the categories that have loaded; one still loading is left out. */
    val titles: Map<String, List<VodTitle>>,
    val profileName: String,
    val profileInitial: String,
    val sort: VodSort = VodSort.Newest,
    /** The poster that had focus last, so coming back lands on it. */
    val focusedId: String? = null,
    /** The categories locked with the parental PIN now (brief 5.12): their titles stay hidden until it's entered. */
    val locked: Set<String> = emptySet(),
    /**
     * The categories the user made of this kind (the owner's ask, 1 November), shown or hidden,
     * empty or not: Add to Category puts a title in one, or takes it out.
     */
    val ownCategories: List<OwnCategory> = emptyList(),
)

/** A category the user made, and the titles in it, by id. */
@Immutable
data class OwnCategory(val id: String, val name: String, val titleIds: Set<String>, val hidden: Boolean = false)

class VodBrowseActions(
    val onTab: (TopTab) -> Unit = {},
    val onSettings: () -> Unit = {},
    val onProfile: () -> Unit = {},
    val onOpen: (String) -> Unit = {},
    /** The category showing changed: the app loads its titles, when it loads them as they're needed. */
    val onCategory: (id: String) -> Unit = {},
    /** From the sheet that long-press or Menu opens on a poster (brief 4.13). */
    val onMyList: (id: String, inList: Boolean) -> Unit = { _, _ -> },
    val onWatched: (id: String, watched: Boolean) -> Unit = { _, _ -> },
    /** Enter PIN on a locked category (brief 5.12). */
    val onUnlock: (categoryId: String, name: String) -> Unit = { _, _ -> },
    /** A title shows without a poster: the app may find its own (the owner's #81). */
    val onPosterless: (id: String) -> Unit = {},
    /** Add to Category: the title [id] goes into the user's category [categoryId], or comes out of it when [add] is false. */
    val onOwnCategory: (id: String, categoryId: String, add: Boolean) -> Unit = { _, _, _ -> },
    /**
     * What's known of the title [id], for the preview beside the grid: null while it's still being
     * read. It's collected while focus rests on the title, and only then.
     */
    val details: (id: String) -> Flow<VodDetails?> = { flowOf(null) },
)

/**
 * A detail page's backdrop: the art, how far it's shifted to keep the subject clear of the text
 * (board pixels; boards 14 and 16 move it right and up), and the dark tone from the art that the
 * scrims fade into.
 */
@Immutable
data class Backdrop(
    val image: String?,
    val color: Color,
    val shiftXPx: Int = 0,
    val shiftYPx: Int = 0,
    /** Only a poster to go on: shown enlarged, blurred and darkened, as on Home (4.2). */
    val blurred: Boolean = false,
)

/** Someone in Cast & Crew; [role] is blank when the provider doesn't say. */
@Immutable
data class Person(val name: String, val role: String)

@Immutable
data class MovieDetailUiState(
    val id: String,
    val title: String,
    /** The provider's logo art; without it, the title is set as large text. */
    val titleArt: String?,
    val backdrop: Backdrop,
    val genres: List<String>,
    val year: Int?,
    /** Its running time, once the provider has said. */
    val minutes: Int?,
    val badges: List<String>,
    /** Up to three lines; blank when the provider has none. */
    val synopsis: String,
    val cast: List<Person>,
    val director: String?,
    /** Minutes left when it's been started; null shows Play instead of Resume (4.14). */
    val leftMinutes: Int? = null,
    val inMyList: Boolean = false,
    val hasTrailer: Boolean = true,
    val moreLikeThis: List<VodTitle> = emptyList(),
    val audio: List<String> = emptyList(),
    val subtitles: List<String> = emptyList(),
    /** File Info: the engine line first ("Plays with the Android player · Dolby Vision"), then label–value pairs. */
    val playsWith: String? = null,
    val fileInfo: List<Pair<String, String>> = emptyList(),
)

class MovieDetailActions(
    val onBack: () -> Unit = {},
    /** Resume, or From the Beginning when `fromStart`. */
    val onPlay: (fromStart: Boolean) -> Unit = {},
    val onTrailer: () -> Unit = {},
    val onMyList: (inList: Boolean) -> Unit = {},
    val onTitle: (String) -> Unit = {},
    /** A name in Cast & Crew: search for it. */
    val onPerson: (String) -> Unit = {},
    /** A title in More Like This shows without a poster: the app may find its own (the owner's #81). */
    val onPosterless: (id: String) -> Unit = {},
)

@Immutable
data class EpisodeItem(
    val number: Int,
    /** Its own title; without one, it's "Episode 4". */
    val title: String?,
    val still: String?,
    /** Its running time, when the provider says. */
    val minutes: Int?,
    val watched: Boolean = false,
    /** Minutes left when it's been started and not finished. */
    val leftMinutes: Int? = null,
)

/** A season and its episodes; season 0 holds the specials. */
@Immutable
data class SeasonItem(val number: Int, val episodes: List<EpisodeItem>)

/** Whether a series' episodes are there to show (brief 4.16). */
enum class EpisodesStatus { Ready, Loading, Failed }

/** Which episode Resume (or Play) starts. */
@Immutable
data class EpisodeRef(val season: Int, val episode: Int)

@Immutable
data class SeriesDetailUiState(
    val id: String,
    val title: String,
    val titleArt: String?,
    val backdrop: Backdrop,
    val genres: List<String>,
    /** "2024–2026"; null when the provider doesn't say. */
    val years: String?,
    val badges: List<String>,
    /** Up to three lines; blank when the provider has none. */
    val synopsis: String,
    val seasons: List<SeasonItem>,
    val inMyList: Boolean = false,
    val hasTrailer: Boolean = true,
    /** With no seasons to show: whether they're still loading, or couldn't be. */
    val episodes: EpisodesStatus = EpisodesStatus.Ready,
)

/**
 * The episode Resume or Play starts: the one in progress, else the one after the last watched,
 * else the very first. Null when there are no episodes.
 */
internal fun upNext(seasons: List<SeasonItem>): EpisodeRef? {
    val all = seasons.flatMap { season -> season.episodes.map { EpisodeRef(season.number, it.number) to it } }
    if (all.isEmpty()) return null
    all.firstOrNull { it.second.leftMinutes != null }?.let { return it.first }
    val lastWatched = all.indexOfLast { it.second.watched }
    return all.getOrNull(lastWatched + 1)?.first ?: all.first().first
}

class SeriesDetailActions(
    val onBack: () -> Unit = {},
    /** OK on an episode, or Resume: from where it was left, or from its start when `fromStart`. */
    val onPlay: (episode: EpisodeRef, fromStart: Boolean) -> Unit = { _, _ -> },
    val onTrailer: () -> Unit = {},
    val onMyList: (inList: Boolean) -> Unit = {},
    /** Mark as Watched or Unwatched, from the sheet that long-press or Menu opens on an episode. */
    val onEpisodeWatched: (episode: EpisodeRef, watched: Boolean) -> Unit = { _, _ -> },
    /** Green: mark the whole season watched, or unwatched when it already is. */
    val onMarkSeasonWatched: (season: Int, watched: Boolean) -> Unit = { _, _ -> },
)
