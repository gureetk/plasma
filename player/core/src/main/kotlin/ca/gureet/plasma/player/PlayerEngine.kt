// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.player

import android.view.SurfaceView
import ca.gureet.plasma.core.model.AudioOutput
import ca.gureet.plasma.core.model.BufferSize
import ca.gureet.plasma.core.model.Deinterlacing
import ca.gureet.plasma.core.model.VideoDecoding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The engines Plasma can play with (brief 5.4): VLC, mpv, and Media3, the Android player. */
enum class EngineId { Vlc, Mpv, Media3 }

/** What an engine is asked to play (brief 6.5, `PlayRequest`). */
data class PlayRequest(
    /** A local stream hub URL for live TS; the provider's URL for HLS and VOD. */
    val url: String,
    val live: Boolean = true,
    val buffer: BufferSize = BufferSize.Medium,
    val decoding: VideoDecoding = VideoDecoding.Hardware,
    val deinterlacing: Deinterlacing = Deinterlacing.Auto,
    /** Auto has been settled by now: passthrough when the TV or sound system takes Dolby or DTS. */
    val audioOutput: AudioOutput = AudioOutput.Passthrough,
    /**
     * Stereo Downmix (Settings › Audio, 5.4.6): decoded sound leaves the engine in two channels.
     * Settings decodes everything while it's on, so nothing passes through.
     */
    val stereoDownmix: Boolean = false,
    /** Only for streams that go straight to the engine; the hub sends its own (5.4.11). */
    val userAgent: String? = null,
    val referrer: String? = null,
    /** Where a movie or episode starts, in ms: where it was left (brief 5.9). */
    val startMs: Long = 0,
    /** Tunneled Playback (Settings › Playback › Advanced, brief 4.27): the Android player only. */
    val tunneling: Boolean = false,
    /**
     * With [audioOutput] Passthrough, the formats sent untouched (5.4.6): every one when Audio
     * Output says Passthrough, what the TV or sound system reports with Auto. For an engine that's
     * told which to pass (mpv); the others ask the TV themselves. None: all of it is decoded.
     */
    val passthroughFormats: Set<SurroundFormat> = emptySet(),
    /**
     * Encode Surround to Dolby Digital (Settings › Audio, 5.4.6): sound of 3 channels or more that
     * can't pass through as it is goes to the sound system as Dolby Digital 5.1. mpv only (#102).
     */
    val encodeSurround: Boolean = false,
)

sealed interface EngineState {
    data object Idle : EngineState

    data object Opening : EngineState

    data class Buffering(val percent: Float) : EngineState

    data object Playing : EngineState

    data object Paused : EngineState

    data object Ended : EngineState

    /** The engine couldn't play what it was given (brief 5.4.9, an engine fault). */
    data class Failed(val detail: String) : EngineState
}

/** The picture an engine reports (brief 6.5, `VideoInfo`). */
data class VideoInfo(
    val width: Int,
    val height: Int,
    /** Sample aspect ratio, so anamorphic SD shows correctly (5.4.4). */
    val sarNum: Int = 1,
    val sarDen: Int = 1,
    /** Frames per second, when the stream says. */
    val frameRate: Float? = null,
    val codec: String? = null,
)

/** The sound's format, as far as passing it through goes (brief 5.4.6). */
enum class AudioCodec {
    Ac3,
    EAc3,
    Dts,
    TrueHd,

    /** AAC, MPEG audio and the rest: always decoded. */
    Other,
    ;

    /** The format Settings › Audio's passthrough list calls it, if it can pass through. */
    val surround: SurroundFormat?
        get() = when (this) {
            Ac3 -> SurroundFormat.DolbyDigital
            EAc3 -> SurroundFormat.DolbyDigitalPlus
            Dts -> SurroundFormat.Dts
            TrueHd -> SurroundFormat.DolbyTrueHd
            Other -> null
        }
}

/** How the sound leaves an engine for the TV or sound system (brief 5.4.6). */
enum class SoundOut {
    Decoded,

    /** As it came: Dolby or DTS, untouched. */
    Passthrough,

    /** Encoded to Dolby Digital by Encode Surround (#102). */
    DolbyDigital,
}

/**
 * The sound an engine reports for what it plays, and how it leaves the engine ([output]), where the
 * engine says (mpv); null where it doesn't, and Settings and the sound route tell instead.
 */
data class AudioInfo(val codec: AudioCodec, val channels: Int? = null, val output: SoundOut? = null)

/**
 * What an engine knows of the stream it opened last, for Show Stream Stats (Settings › Playback ›
 * Advanced, brief 5.4.9); null where it can't tell.
 */
data class EngineStats(
    /** The engine's own version: "3.6.2". */
    val version: String? = null,
    /** The decoder: its own name ("c2.amlogic.avc.decoder"), or the engine's word for it ("mediacodec"). */
    val decoder: String? = null,
    /** Decoded by the TV's hardware (true), or in software (false). */
    val hardware: Boolean? = null,
    /** Pictures dropped since the stream opened. */
    val droppedFrames: Long? = null,
    /** How far ahead of the picture the engine holds the stream, in ms. */
    val bufferMs: Long? = null,
)

/**
 * Show Stream Stats (5.4.9): what the [engine] knows of the stream, and how often the stream hub
 * connected again to it ([reconnects]; null for a stream that doesn't go through the hub).
 */
data class PlayerStats(val engine: EngineStats?, val reconnects: Int?)

/**
 * One of an engine's own running totals for the stream it opened last, for Show Freeze Watch
 * (Settings › Playback › Advanced, the owner's ask of 2 November): each engine counts what it can.
 */
enum class EngineCount {
    /** VLC: pictures decoded, whether or not they're shown. */
    PicturesDecoded,

    /** VLC: pictures shown, its last one shown again included; the Android player: frames rendered. */
    PicturesShown,

    /** Pictures dropped: VLC's lost (too late, or too far ahead), mpv's and the Android player's dropped. */
    PicturesDropped,

    /** Sound buffers played: VLC's, and the Android player's handed to the TV. */
    SoundPlayed,

    /** VLC: sound buffers thrown away, as too late or too early. */
    SoundDropped,

    /** mpv: changes of the picture's place (`time-pos`), and of the sound's (`audio-pts`). */
    PictureMoves,
    SoundMoves,

    /** VLC: breaks in the stream its reader found, and packets it found damaged. */
    Discontinuities,
    Corrupted,
}

/**
 * A sound or subtitle track in what's playing (brief 4.10, 5.4.6 and 5.4.7), as the engine reports
 * it. [id] is the engine's own, for [PlayerEngine.selectAudio] and [PlayerEngine.selectSubtitles].
 */
data class MediaTrack(
    val id: String,
    /** The language the stream gives it, as a code ("eng", "en", "fre"); null when it gives none. */
    val language: String? = null,
    /** The stream's own name for it: "English", "AD", "Commentary". */
    val title: String? = null,
    /** "ac3", "aac", "dvbsub", "telx"… */
    val codec: String? = null,
    /** Sound only: how many channels, when it's known. */
    val channels: Int? = null,
    /** Subtitles only: shown just where the spoken language isn't the viewer's (forced subtitles). */
    val forced: Boolean = false,
)

/** The tracks of what's playing, and which are on. */
data class MediaTracks(
    val audio: List<MediaTrack> = emptyList(),
    val subtitles: List<MediaTrack> = emptyList(),
    /** The sound track playing, by id. */
    val audioId: String? = null,
    /** The subtitle track showing, by id; null when subtitles are off. */
    val subtitleId: String? = null,
) {
    val playingAudio: MediaTrack? get() = audio.firstOrNull { it.id == audioId }
    val showingSubtitles: MediaTrack? get() = subtitles.firstOrNull { it.id == subtitleId }
}

/** A channel's own volume level, from −6 to +6 dB in 1 dB steps (brief 5.4.6). */
object VolumeLevels {
    const val MIN_DB = -6
    const val MAX_DB = 6
}

/**
 * The only thing the rest of Plasma knows about an engine (brief 6.5). Engines draw into the one
 * [SurfaceView] of the video layer (5.4.4) and are invisible otherwise: no engine interface ever
 * shows. Calls are made on the main thread.
 */
interface PlayerEngine {
    val id: EngineId

    val state: StateFlow<EngineState>

    val video: StateFlow<VideoInfo?>

    /** True once a picture is on screen for what was last opened. */
    val hasPicture: StateFlow<Boolean>

    /** The sound playing, once the engine knows it. */
    val audio: StateFlow<AudioInfo?>

    /** The sound and subtitle tracks of what's playing, and which are on (brief 4.10). */
    val tracks: StateFlow<MediaTracks>

    /** How far into a movie or episode it is, in ms (brief 4.9); 0 before it starts. */
    val position: StateFlow<Long>

    /** How long a movie or episode is, in ms, once the engine knows; 0 till then, and for live TV. */
    val length: StateFlow<Long>

    /**
     * Whether it can jump in what it opened last. False once the engine finds it can't, as when a
     * movie's server sends it only from its start; true till then.
     */
    val canSeek: StateFlow<Boolean> get() = CAN_SEEK

    /**
     * A count that moves on as the engine shows pictures and plays sound for what it opened last,
     * from what it really reports (Restart Frozen Streams, the owner's #91). Only whether it
     * changes matters: it stands still while nothing new is seen or heard, whatever the stream
     * does. The player asks for it about once a second, on the main thread, while a live channel
     * plays. Null when the engine can't tell, and the player goes by [position] instead.
     */
    fun output(): Long? = null

    /**
     * A count that moves on only as the engine shows new pictures, apart from its sound, for
     * Restart Frozen Streams' picture alone (the owner's answer of 2 November): asked for as
     * [output] is. Null when the engine can't tell a picture shown from one stuck: VLC, whose
     * counts say it shows pictures while one stays frozen on screen.
     */
    fun pictureOutput(): Long? = null

    /**
     * Its own running totals for the stream opened last, for Show Freeze Watch (the owner's ask of
     * 2 November): asked for about once a second, on the main thread, while the overlay shows. An
     * engine that reads them off its own thread answers with its last look. Empty when it can't tell.
     */
    fun counts(): Map<EngineCount, Long> = emptyMap()

    /**
     * What it knows of the stream opened last, for Show Stream Stats (5.4.9): asked for about once
     * a second, on the main thread, while the stats show. Null when the engine can't tell.
     */
    fun stats(): EngineStats? = null

    /**
     * How far ahead of the picture it shows the sound it plays is, in ms, or behind below 0, as the
     * engine measures it itself: mpv's `avsync`. Asked for about once a second, on the main thread,
     * while a live channel plays and while Show Freeze Watch shows. Null when it doesn't say, or
     * while there's no sound or no picture.
     */
    fun soundAhead(): Long? = null

    /**
     * The subtitles on screen, for engines that hand them out rather than draw them: the Android
     * player's cues, which Plasma draws over the picture (brief 5.4.4). None for VLC and mpv.
     */
    val cues: StateFlow<List<SubtitleCue>> get() = NO_CUES

    /**
     * Draw into [view]. Moving or resizing it later never restarts playback. [subtitles] is a
     * transparent surface over it, the same size, for engines that can't draw subtitles into the
     * picture (VLC with hardware decoding, brief 5.4.4).
     */
    fun attach(view: SurfaceView, subtitles: SurfaceView? = null)

    fun detach()

    /** The video layer's size in pixels, after it moves or resizes. */
    fun setWindowSize(width: Int, height: Int)

    fun open(request: PlayRequest)

    fun play()

    fun pause()

    fun stop()

    /** Jumps to [ms] into the movie or episode playing. */
    fun seekTo(ms: Long)

    /** 0 to 100; 0 for the muted picture behind Home (Settings › Launcher & Home). */
    fun setVolume(percent: Int)

    /**
     * A channel's own level in dB, [VolumeLevels.MIN_DB] to [VolumeLevels.MAX_DB], on sound the
     * engine decodes (brief 5.4.6). It stays until it's set again; set before a stream opens, it
     * applies from its first sound.
     */
    fun setLevel(db: Int)

    /**
     * Night Mode (Settings › Audio, brief 5.4.6): loud and quiet passages of the sound the engine
     * decodes evened out, on its own sound session. It stays until it's set again.
     */
    fun setNightMode(on: Boolean) = Unit

    /**
     * Audio Delay (5.4.6): the sound [ms] later than the picture, or earlier when it's below 0,
     * from now on. It stays until it's set again; set before a stream opens, it applies from its
     * first sound. The Android player has nothing for it.
     */
    fun setAudioDelay(ms: Int) = Unit

    /** Plays the sound track [id], one of [tracks]' audio. */
    fun selectAudio(id: String)

    /** Shows the subtitle track [id], one of [tracks]' subtitles; null turns subtitles off. */
    fun selectSubtitles(id: String?)

    fun release()
}

/**
 * Where an engine's own lines go, for Plasma's log (brief 5.17): each with the part of the engine
 * that said it ([module], such as mpv's "cplayer" or "ffmpeg/demuxer"), and its level. Called on
 * the engine's own thread, so it mustn't wait.
 */
fun interface EngineLog {
    fun line(module: String, level: String, text: String)
}

/** For an engine that doesn't say whether it can jump. */
private val CAN_SEEK: StateFlow<Boolean> = MutableStateFlow(true).asStateFlow()

/** The cues of an engine that draws its own subtitles. */
private val NO_CUES: StateFlow<List<SubtitleCue>> = MutableStateFlow<List<SubtitleCue>>(emptyList()).asStateFlow()
