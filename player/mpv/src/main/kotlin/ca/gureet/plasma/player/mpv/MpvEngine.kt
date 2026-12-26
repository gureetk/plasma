// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.player.mpv

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.SurfaceHolder
import android.view.SurfaceView
import ca.gureet.plasma.core.model.AudioOutput
import ca.gureet.plasma.core.model.Deinterlacing
import ca.gureet.plasma.core.model.VideoDecoding
import ca.gureet.plasma.player.AudioCodec
import ca.gureet.plasma.player.AudioInfo
import ca.gureet.plasma.player.EngineCount
import ca.gureet.plasma.player.EngineId
import ca.gureet.plasma.player.EngineLog
import ca.gureet.plasma.player.EngineState
import ca.gureet.plasma.player.EngineStats
import ca.gureet.plasma.player.MediaTrack
import ca.gureet.plasma.player.MediaTracks
import ca.gureet.plasma.player.NightMode
import ca.gureet.plasma.player.PlayRequest
import ca.gureet.plasma.player.PlayerEngine
import ca.gureet.plasma.player.VideoInfo
import ca.gureet.plasma.player.VolumeLevels
import ca.gureet.plasma.stream.fromHub
import dev.jdtech.mpv.MPVLib
import dev.jdtech.mpv.MPVLib.MpvEndFileReason
import dev.jdtech.mpv.MPVLib.MpvError
import dev.jdtech.mpv.MPVLib.MpvEvent
import dev.jdtech.mpv.MPVLib.MpvFormat
import java.util.concurrent.Executors
import kotlin.math.roundToLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The backup engine (brief 5.4): libmpv, for streams VLC can't play. Like VLC it draws only video,
 * into Plasma's one surface, and its own interface never shows. Hardware decoding renders straight
 * into the surface (`vo=mediacodec_embed`); copy-back and software decoding go through mpv's own
 * renderer (`vo=gpu`), which can also deinterlace (5.4.11).
 *
 * Calls are made on the main thread. mpv's events arrive on its own thread and are posted there.
 * Embedded hardware decoding can't fall back to software by itself (6.5), so a failure there is
 * reported and the player tries copy-back next.
 */
class MpvEngine private constructor(
    private val mpv: MPVLib,
    session: Int,
    userAgent: String?,
    log: EngineLog?,
    /** Save Player Logs (brief 5.17): mpv says everything of streams through the hub, for Android's log. */
    private val verbose: () -> Boolean,
) : PlayerEngine {
    override val id = EngineId.Mpv

    private val main = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow<EngineState>(EngineState.Idle)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    private val _video = MutableStateFlow<VideoInfo?>(null)
    override val video: StateFlow<VideoInfo?> = _video.asStateFlow()

    private val _hasPicture = MutableStateFlow(false)
    override val hasPicture: StateFlow<Boolean> = _hasPicture.asStateFlow()

    private val _audio = MutableStateFlow<AudioInfo?>(null)
    override val audio: StateFlow<AudioInfo?> = _audio.asStateFlow()

    private val _tracks = MutableStateFlow(MediaTracks())
    override val tracks: StateFlow<MediaTracks> = _tracks.asStateFlow()

    private val _position = MutableStateFlow(0L)
    override val position: StateFlow<Long> = _position.asStateFlow()

    private val _length = MutableStateFlow(0L)
    override val length: StateFlow<Long> = _length.asStateFlow()

    /** Works [length] out, about once a second while a stream plays, until it's known. */
    private val lengthOf = MpvLength()
    private var lengthLookedAt = 0L

    private val _canSeek = MutableStateFlow(true)
    override val canSeek: StateFlow<Boolean> = _canSeek.asStateFlow()

    private var view: SurfaceView? = null
    private var surfaceAttached = false

    /** The video output the stream opened last asks for, set once there's a surface to draw on. */
    private var videoOutput = VO_EMBED

    /** The volume asked for: applied again as each stream opens, so Home's picture stays muted. */
    private var volume = MAX_VOLUME

    /** The channel's own level, in dB: mpv takes it as it is, through its volume gain (5.4.6). */
    private var levelDb = 0

    /** Night Mode on the sound session mpv's output plays in (5.4.6). */
    private val nightMode = NightMode(session)

    /**
     * What mpv says it is to a stream that doesn't bring a user agent of its own: Plasma's, as the
     * stream hub and the other players say (the owner's report of 3 November), or mpv's own.
     * Providers often turn mpv's away, to stop restreaming.
     */
    private val defaultUserAgent: String = userAgent ?: mpv.getPropertyString("user-agent").orEmpty()

    /**
     * Where the stream opened last has got to. mpv says when a file starts, loads and ends, but not
     * which file: events for a stream opened before can still be on their way, so they count only
     * from this one's start, and an end is checked against what mpv is playing ([playingRequested]).
     */
    private var phase = Phase.Idle
    private var released = false

    /** mpv's playlist entry for the stream opened last, until it's stopped. */
    private var requested: Int? = null

    private enum class Phase { Idle, Requested, Starting, Loaded }

    /** When "time-pos" was last passed on, on mpv's event thread. */
    @Volatile private var lastTimePos = 0L

    /**
     * Changes of where the picture and the sound are, counted on mpv's event thread (Restart
     * Frozen Streams, #91). mpv says only when a value changes, so this moves on only while they do.
     */
    @Volatile private var moves = 0L

    /** The same changes apart, the picture's and the sound's, for Show Freeze Watch. */
    @Volatile private var pictureMoves = 0L
    @Volatile private var soundMoves = 0L

    private val observer = object : MPVLib.EventObserver {
        override fun eventProperty(property: String) = post { onChanged(property) }

        override fun eventProperty(property: String, value: Long) = post { onLong(property, value) }

        override fun eventProperty(property: String, value: Double) {
            if (property == "time-pos") pictureMoves++
            if (property == "audio-pts") soundMoves++
            if (property == "time-pos" || property == "audio-pts") moves++
            // Where the sound is matters only for that count.
            if (property == "audio-pts") return
            // mpv says where it is with every frame; a few times a second is plenty.
            if (property == "time-pos") {
                val now = SystemClock.uptimeMillis()
                if (now - lastTimePos < TIME_POS_EVERY_MS) return
                lastTimePos = now
            }
            post { onDouble(property, value) }
        }

        override fun eventProperty(property: String, value: Boolean) = post { onFlag(property, value) }

        override fun eventProperty(property: String, value: String) = post { onString(property, value) }

        override fun event(eventId: Int) = post { onEvent(eventId) }

        // The library hands over a file's end apart from mpv's other events, with why it ended.
        override fun eventEndFile(reason: Int, error: Int) = post { onEnd(reason, error) }
    }

    /**
     * mpv's warnings and errors, for Plasma's log, on mpv's own thread. Its other lines, which Save
     * Player Logs asks for, go only to Android's log, where mpv's library writes every line.
     */
    private val logObserver = log?.let { lines ->
        object : MPVLib.LogObserver {
            override fun logMessage(prefix: String, level: Int, text: String) {
                if (level in MPVLib.MpvLogLevel.MPV_LOG_LEVEL_FATAL..MPVLib.MpvLogLevel.MPV_LOG_LEVEL_WARN) lines.line(prefix, levelName(level), text.trimEnd())
            }
        }
    }

    init {
        mpv.addObserver(observer)
        logObserver?.let(mpv::addLogObserver)
        for ((property, format) in OBSERVED) mpv.observeProperty(property, format)
    }

    private fun post(block: () -> Unit) {
        main.post { if (!released) block() }
    }

    private fun onEvent(eventId: Int) {
        when (eventId) {
            MpvEvent.MPV_EVENT_START_FILE -> when {
                phase == Phase.Requested -> phase = Phase.Starting
                // An end meant for the stream before was taken for this one's: this one is starting after all.
                phase == Phase.Idle && playingRequested() -> {
                    phase = Phase.Starting
                    _state.value = EngineState.Opening
                }
            }
            MpvEvent.MPV_EVENT_FILE_LOADED -> if (phase == Phase.Starting) {
                phase = Phase.Loaded
                _canSeek.value = mpv.getPropertyBoolean("seekable") != false
                readTracks()
            }
            MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> if (phase == Phase.Loaded && _state.value != EngineState.Paused) _state.value = EngineState.Playing
            // The picture is there once mpv's video output is set up for it.
            MpvEvent.MPV_EVENT_VIDEO_RECONFIG -> if (phase == Phase.Loaded) {
                val width = mpv.getPropertyInt("video-params/dw") ?: 0
                val height = mpv.getPropertyInt("video-params/dh") ?: 0
                if (width > 0 && height > 0) showing((_video.value ?: VideoInfo(0, 0)).copy(width = width, height = height))
            }
        }
    }

    /** What mpv was opening or playing is over: mpv's [reason], and its number for the [error], if there was one. */
    private fun onEnd(reason: Int, error: Int) {
        when {
            phase != Phase.Starting && phase != Phase.Loaded -> Unit
            // The stream opened before this one ended; this one is on its way. mpv stops one only
            // for the next, so that's never this one failing, though mpv may still be between the
            // two: a quick channel change could look like a failure, and go to the next engine.
            reason == MpvEndFileReason.MPV_END_FILE_REASON_STOP || playingRequested() -> {
                phase = Phase.Requested
                _hasPicture.value = false
                _video.value = null
                _state.value = EngineState.Opening
            }
            // It ended before it loaded: mpv couldn't open it.
            phase == Phase.Starting -> {
                phase = Phase.Idle
                _hasPicture.value = false
                _state.value = EngineState.Failed(failure(error))
            }
            else -> {
                phase = Phase.Idle
                _hasPicture.value = false
                _state.value = EngineState.Ended
            }
        }
    }

    /** mpv is opening or playing the stream asked for last, not one before it. */
    private fun playingRequested(): Boolean {
        val entry = requested ?: return false
        return mpv.getPropertyInt("playlist-playing-pos") == 0 && mpv.getPropertyInt("playlist/0/id") == entry
    }

    /** [video] has its size: mpv's output is drawing it. */
    private fun showing(video: VideoInfo) {
        _video.value = video
        if (video.width > 0 && video.height > 0) _hasPicture.value = true
    }

    /** The track list, or the sound or subtitles picked from it, changed. */
    private fun onChanged(property: String) {
        if (phase == Phase.Loaded && property in TRACK_PROPERTIES) readTracks()
    }

    /** The sound and subtitle tracks of the stream, and which are on (4.10). */
    private fun readTracks() {
        val audio = mutableListOf<MediaTrack>()
        val subtitles = mutableListOf<MediaTrack>()
        var playing: String? = null
        var showing: String? = null
        for (index in 0 until (mpv.getPropertyInt("track-list/count") ?: 0)) {
            val base = "track-list/$index"
            val id = mpv.getPropertyInt("$base/id") ?: continue
            val type = mpv.getPropertyString("$base/type")
            if (type != "audio" && type != "sub") continue
            val track = MediaTrack(
                id = id.toString(),
                language = mpv.getPropertyString("$base/lang")?.takeIf { it.isNotBlank() },
                title = mpv.getPropertyString("$base/title")?.takeIf { it.isNotBlank() },
                codec = mpv.getPropertyString("$base/codec")?.takeIf { it.isNotBlank() },
                channels = if (type == "audio") mpv.getPropertyInt("$base/demux-channel-count")?.takeIf { it > 0 } else null,
                forced = type == "sub" && mpv.getPropertyBoolean("$base/forced") == true,
            )
            val selected = mpv.getPropertyBoolean("$base/selected") == true
            if (type == "audio") {
                audio += track
                if (selected) playing = track.id
            } else {
                subtitles += track
                if (selected) showing = track.id
            }
        }
        _tracks.value = MediaTracks(audio, subtitles, playing, showing)
    }

    private fun onFlag(property: String, value: Boolean) {
        if (phase != Phase.Loaded) return
        if (property == "paused-for-cache" && _state.value != EngineState.Paused) _state.value = if (value) EngineState.Buffering(0f) else EngineState.Playing
    }

    // With a window forced, mpv's output stays set up between streams, so the picture is known by
    // the video's size, which every stream sets anew.
    private fun onLong(property: String, value: Long) {
        if (phase != Phase.Loaded || value <= 0) return
        if (property == "audio-params/channel-count") {
            sound { it.copy(channels = value.toInt()) }
            return
        }
        val current = _video.value ?: VideoInfo(0, 0)
        showing(
            when (property) {
                "video-params/dw" -> current.copy(width = value.toInt())
                "video-params/dh" -> current.copy(height = value.toInt())
                else -> return
            },
        )
    }

    private fun onDouble(property: String, value: Double) {
        if (phase != Phase.Loaded || value < 0) return
        when (property) {
            "container-fps" -> if (value > 0) _video.value = (_video.value ?: VideoInfo(0, 0)).copy(frameRate = value.toFloat())
            "time-pos" -> {
                _position.value = (value * MILLIS_PER_SECOND).toLong()
                if (_length.value == 0L) lookForLength(_position.value)
            }
        }
    }

    /** Whether mpv knows how long the stream is yet, playing at [position] ([MpvLength]). */
    private fun lookForLength(position: Long) {
        val now = SystemClock.uptimeMillis()
        if (now - lengthLookedAt < LENGTH_EVERY_MS) return
        lengthLookedAt = now
        val duration = millisOf("duration") ?: return
        val read = millisOf("demuxer-cache-time") ?: return
        val idle = mpv.getPropertyBoolean("demuxer-cache-idle") == true
        lengthOf.look(duration, read, position, idle)?.let { _length.value = it }
    }

    /** mpv's [property], a time in seconds, in ms. */
    private fun millisOf(property: String): Long? = mpv.getPropertyDouble(property)?.let { (it * MILLIS_PER_SECOND).toLong() }

    private fun onString(property: String, value: String) {
        if (phase != Phase.Loaded) return
        when (property) {
            "video-codec" -> _video.value = (_video.value ?: VideoInfo(0, 0)).copy(codec = value)
            "audio-codec-name" -> sound { it.copy(codec = mpvCodec(value)) }
            // How the sound leaves mpv (#102): passed through, encoded to Dolby Digital, or decoded.
            "audio-out-params/format" -> {
                outFormat = value
                sound { it }
            }
        }
    }

    /** The sound as [change] makes it, with how it leaves mpv worked out again from [outFormat]. */
    private fun sound(change: (AudioInfo) -> AudioInfo) {
        val next = change(_audio.value ?: AudioInfo(AudioCodec.Other))
        _audio.value = next.copy(output = soundOut(outFormat, next.codec))
    }

    /** mpv's `audio-out-params/format` for what plays: "spdif-ac3", "s16"; empty before it says. */
    private var outFormat = ""

    /** The formats mpv passes through for the stream playing, as `audio-spdif` lists them (5.4.6). */
    private var passing = ""

    /** Whether Encode Surround encodes the stream playing's surround to Dolby Digital (#102). */
    private var encoding = false

    /** mpv's `af` as last set here: null before. */
    private var filters: String? = null

    /**
     * How the sound leaves mpv (5.4.6, #102): what passes through, and Encode Surround's filter.
     * mpv's volume can't turn down sound it sends on as Dolby or DTS, so with the volume at 0
     * (Home's picture, the small window while another app plays) it decodes, and the volume
     * silences it.
     */
    private fun routeSound() {
        val muted = volume == 0
        // The filter first: a new `audio-spdif` builds mpv's sound chain again, with it.
        val wanted = if (encoding && !muted) ENCODE_SURROUND else ""
        if (wanted != filters) {
            try {
                mpv.setPropertyString("af", wanted)
                filters = wanted
            } catch (refused: RuntimeException) {
                // A libmpv without the encoder: the sound is decoded, as before.
            }
        }
        mpv.setPropertyString("audio-spdif", if (muted) "" else passing)
    }

    // mpv draws its subtitles into the picture, so it has no use for a surface of their own.
    override fun attach(view: SurfaceView, subtitles: SurfaceView?) {
        detach()
        this.view = view
        view.holder.addCallback(surfaces)
        if (view.holder.surface?.isValid == true) attachSurface(view.holder)
    }

    override fun detach() {
        val attached = view ?: return
        attached.holder.removeCallback(surfaces)
        detachSurface()
        view = null
    }

    private val surfaces = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) = attachSurface(holder)

        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = setWindowSize(width, height)

        // mpv lets go of the surface before it's destroyed (5.4.4).
        override fun surfaceDestroyed(holder: SurfaceHolder) = detachSurface()
    }

    private fun attachSurface(holder: SurfaceHolder) {
        if (surfaceAttached) return
        mpv.attachSurface(holder.surface)
        // mpv draws only once it has a window to draw into.
        mpv.setOptionString("force-window", "yes")
        mpv.setPropertyString("vo", videoOutput)
        surfaceAttached = true
        val frame = holder.surfaceFrame
        setWindowSize(frame.width(), frame.height())
    }

    /**
     * mpv lets go of the surface but keeps its window, on no output: it builds the picture again
     * only in a window it has. Hardware decoding stops without a surface, and with it mpv closed
     * the window too, so a stream moving to the small window went on there as sound alone.
     */
    private fun detachSurface() {
        if (!surfaceAttached) return
        mpv.setPropertyString("vo", "null")
        mpv.detachSurface()
        surfaceAttached = false
    }

    override fun setWindowSize(width: Int, height: Int) {
        if (width > 0 && height > 0) mpv.setPropertyString("android-surface-size", "${width}x$height")
    }

    override fun open(request: PlayRequest) {
        _hasPicture.value = false
        _video.value = null
        _audio.value = null
        _tracks.value = MediaTracks()
        _position.value = request.startMs
        _length.value = 0
        lengthOf.reset()
        lengthLookedAt = 0
        _canSeek.value = true
        _state.value = EngineState.Opening
        phase = Phase.Requested
        // Hardware decoding draws straight into the surface; the others through mpv's renderer.
        val (hwdec, output) = when (request.decoding) {
            VideoDecoding.Hardware -> "mediacodec" to VO_EMBED
            VideoDecoding.HardwareCopyBack -> "mediacodec-copy" to VO_GPU
            VideoDecoding.Software -> "no" to VO_GPU
        }
        mpv.setPropertyString("hwdec", hwdec)
        // Embedded decoding can't fall back to software; it reports instead, and the player moves on.
        mpv.setPropertyString("hwdec-software-fallback", if (output == VO_EMBED) "no" else "yes")
        if (output != videoOutput) {
            videoOutput = output
            if (surfaceAttached) mpv.setPropertyString("vo", output)
        }
        // mpv deinterlaces only through its own renderer; in embedded mode the TV's chip does it (5.4.5).
        mpv.setPropertyString(
            "deinterlace",
            when (request.deinterlacing) {
                Deinterlacing.Auto -> "auto"
                Deinterlacing.Off -> "no"
                Deinterlacing.Always -> "yes"
            },
        )
        // The buffer is also a delay for live TV (5.4.8).
        val seconds = request.buffer.millis / MILLIS_PER_SECOND
        mpv.setPropertyDouble("demuxer-readahead-secs", seconds)
        mpv.setPropertyDouble("cache-pause-wait", seconds)
        // Passthrough sends Dolby and DTS untouched to the TV or sound system: only the formats it
        // takes, so mpv decodes the rest (5.4.6). Encode Surround (#102): surround that doesn't
        // pass through goes on as Dolby Digital.
        passing = if (request.audioOutput == AudioOutput.DecodeToPcm) "" else spdifCodecs(request.passthroughFormats)
        encoding = request.encodeSurround
        outFormat = ""
        routeSound()
        // Stereo Downmix: decoded sound in two channels; mpv's own choice otherwise, as many as the output takes safely.
        mpv.setPropertyString("audio-channels", if (request.stereoDownmix) STEREO else AUTO_SAFE)
        // Only streams that skip the hub need these; the hub sends the source's own (5.4.11).
        mpv.setPropertyString("user-agent", request.userAgent ?: defaultUserAgent)
        mpv.setPropertyString("referrer", request.referrer.orEmpty())
        mpv.setPropertyString("stream-lavf-o", reconnecting(request.live))
        mpv.setPropertyInt("volume", volume)
        mpv.setPropertyDouble("volume-gain", levelDb.toDouble())
        // Subtitles are off until the player picks them, and the sound is the stream's own (5.4.7).
        mpv.setPropertyString("sid", "no")
        mpv.setPropertyString("aid", "auto")
        mpv.setPropertyBoolean("pause", false)
        // A movie or episode carries on where it was left (brief 5.9); anything else from its start.
        mpv.setPropertyString("start", if (request.startMs > 0) (request.startMs / MILLIS_PER_SECOND).toString() else "none")
        // What mpv says of this stream (brief 6.10): it names the addresses it opens.
        mpv.requestLogMessages(logLevel(request.url, verbose()))
        mpv.command(arrayOf("loadfile", request.url, "replace"))
        // The playlist now holds only this stream, which tells its events from the stream before's.
        requested = mpv.getPropertyInt("playlist/0/id")
    }

    override fun play() {
        mpv.setPropertyBoolean("pause", false)
        if (_state.value == EngineState.Paused) _state.value = EngineState.Playing
    }

    override fun pause() {
        mpv.setPropertyBoolean("pause", true)
        if (phase == Phase.Loaded) _state.value = EngineState.Paused
    }

    override fun seekTo(ms: Long) {
        _position.value = ms
        lengthOf.jumped()
        if (phase == Phase.Loaded) mpv.command(arrayOf("seek", (ms / MILLIS_PER_SECOND).toString(), "absolute"))
    }

    override fun stop() {
        phase = Phase.Idle
        requested = null
        _hasPicture.value = false
        mpv.command(arrayOf("stop"))
        _state.value = EngineState.Idle
    }

    override fun setVolume(percent: Int) {
        val wasMuted = volume == 0
        volume = percent.coerceIn(0, MAX_VOLUME)
        mpv.setPropertyInt("volume", volume)
        // Muted, sound that passed through or was encoded is decoded, so the volume reaches it.
        if ((volume == 0) != wasMuted) routeSound()
    }

    override fun setLevel(db: Int) {
        levelDb = db.coerceIn(VolumeLevels.MIN_DB, VolumeLevels.MAX_DB)
        mpv.setPropertyDouble("volume-gain", levelDb.toDouble())
    }

    override fun setNightMode(on: Boolean) = nightMode.set(on)

    /** mpv keeps its audio delay from one stream to the next, in seconds. */
    override fun setAudioDelay(ms: Int) {
        mpv.setPropertyDouble("audio-delay", ms / MILLIS_PER_SECOND)
    }

    /**
     * How often mpv has said the picture or the sound moved on (#91): its playback position
     * (`time-pos`), which follows the frames shown, or the sound for a stream without a picture,
     * and the sound's own position (`audio-pts`). mpv has no count of frames shown, and both stand
     * still while nothing is seen or heard.
     */
    override fun output(): Long = moves

    /**
     * The picture alone (the owner's answer of 2 November): how often mpv's playback position
     * moved on, which follows the frames it shows while there's a picture, apart from its sound.
     */
    override fun pictureOutput(): Long = pictureMoves

    /**
     * Show Freeze Watch: how often the picture's place and the sound's moved on since mpv started,
     * as [output] counts them, and the frames mpv's output and decoder dropped from the stream.
     */
    override fun counts(): Map<EngineCount, Long> {
        if (released) return emptyMap()
        val dropped = listOfNotNull(mpv.getPropertyInt("frame-drop-count"), mpv.getPropertyInt("decoder-frame-drop-count"))
        return buildMap {
            put(EngineCount.PictureMoves, pictureMoves)
            put(EngineCount.SoundMoves, soundMoves)
            if (dropped.isNotEmpty()) put(EngineCount.PicturesDropped, dropped.sumOf { it.toLong() })
        }
    }

    /**
     * Show Stream Stats (5.4.9), from mpv's own properties: its version, the decoder it uses
     * (`hwdec-current`, "no" in software), the frames its output and decoder dropped, and how much
     * of the stream its demuxer holds ahead. mpv answers these from any thread.
     */
    override fun stats(): EngineStats? {
        if (released) return null
        val hwdec = mpv.getPropertyString("hwdec-current")?.takeIf { it.isNotBlank() }
        val dropped = listOfNotNull(mpv.getPropertyInt("frame-drop-count"), mpv.getPropertyInt("decoder-frame-drop-count"))
        return EngineStats(
            version = mpv.getPropertyString("mpv-version")?.removePrefix("mpv ")?.substringBefore(' ')?.takeIf { it.isNotBlank() },
            decoder = hwdec?.takeIf { it != NO_HWDEC },
            hardware = hwdec?.let { it != NO_HWDEC },
            droppedFrames = dropped.takeIf { it.isNotEmpty() }?.sumOf { it.toLong() },
            bufferMs = mpv.getPropertyDouble("demuxer-cache-duration")?.let { (it * MILLIS_PER_SECOND).toLong() },
        )
    }

    /**
     * How far ahead of the picture mpv plays the sound (`avsync`, in seconds): the sound's place
     * less the picture's, as mpv takes them from the stream's times. mpv keeps it near 0 as it
     * plays, and brings it back slowly when it isn't.
     */
    override fun soundAhead(): Long? {
        if (released || phase != Phase.Loaded) return null
        return mpv.getPropertyDouble("avsync")?.let { (it * MILLIS_PER_SECOND).roundToLong() }
    }

    override fun selectAudio(id: String) {
        mpv.setPropertyString("aid", id)
    }

    override fun selectSubtitles(id: String?) {
        if (id == null) {
            mpv.setPropertyString("sid", "no")
            return
        }
        // mpv draws subtitles only through its own renderer, so hardware decoding moves to
        // copy-back for them (5.4.4), and stays there for this stream.
        if (videoOutput == VO_EMBED) {
            videoOutput = VO_GPU
            mpv.setPropertyString("hwdec", "mediacodec-copy")
            mpv.setPropertyString("hwdec-software-fallback", "yes")
            if (surfaceAttached) mpv.setPropertyString("vo", VO_GPU)
        }
        mpv.setPropertyString("sid", id)
    }

    override fun release() {
        detach()
        nightMode.release()
        released = true
        mpv.removeObserver(observer)
        logObserver?.let(mpv::removeLogObserver)
        // Shutting mpv down can wait for its threads, so it happens off the main thread.
        val closer = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "plasma-mpv-release").apply { isDaemon = true } }
        closer.execute { mpv.destroy() }
        closer.shutdown()
    }

    companion object {
        private const val MAX_VOLUME = 100
        private const val MILLIS_PER_SECOND = 1000.0
        private const val TIME_POS_EVERY_MS = 250L
        private const val LENGTH_EVERY_MS = 1_000L
        private const val VO_EMBED = "mediacodec_embed"
        private const val VO_GPU = "gpu"

        /** `hwdec-current` while mpv decodes in software. */
        private const val NO_HWDEC = "no"

        /** `audio-channels` for Stereo Downmix, and mpv's own default (5.4.6). */
        private const val STEREO = "stereo"
        private const val AUTO_SAFE = "auto-safe"

        /** The properties whose change means the tracks, or which are on, have changed. */
        private val TRACK_PROPERTIES = setOf("track-list", "aid", "sid")

        /**
         * mpv's network options, the same for every stream.
         *
         * HLS and DASH open a connection for each playlist and segment, and mpv hands them the
         * stream's options too ([reconnecting]). A segment sent without its size then ends in what
         * FFmpeg takes for a drop, and mpv asked for it again and again, so a channel stopped a few
         * seconds in (#142). The demuxer's options come after the stream's and win, so HLS and DASH
         * go without, as they do in FFmpeg's other players; their playlists are fetched again anyway.
         *
         * mpv 0.42 checks https servers' certificates unless it's told not to, against a file of
         * authorities that it doesn't have on Android, so no https stream would open. It never
         * checked them before.
         */
        internal val NETWORK_OPTIONS = listOf(
            "demuxer-lavf-o" to "reconnect=0,reconnect_streamed=0,reconnect_live=0",
            "tls-verify" to "no",
        )

        /**
         * How a stream reconnects when its server drops it (5.4.8), as `stream-lavf-o`, for the
         * ones that go straight to mpv; the hub reconnects its own. FFmpeg takes a connection
         * closed in order for the end of a stream sent without its size. A [live] one has no end,
         * so it opens again then too, by an option Plasma's libmpv build adds to FFmpeg. A movie,
         * an episode and a catch-up programme end there.
         */
        internal fun reconnecting(live: Boolean): String = if (live) "$RECONNECT,reconnect_live=1" else RECONNECT

        private const val RECONNECT = "reconnect=1,reconnect_streamed=1"

        private val OBSERVED = TRACK_PROPERTIES.map { it to MpvFormat.MPV_FORMAT_NONE } + listOf(
            "paused-for-cache" to MpvFormat.MPV_FORMAT_FLAG,
            "video-params/dw" to MpvFormat.MPV_FORMAT_INT64,
            "video-params/dh" to MpvFormat.MPV_FORMAT_INT64,
            "container-fps" to MpvFormat.MPV_FORMAT_DOUBLE,
            "video-codec" to MpvFormat.MPV_FORMAT_STRING,
            "audio-codec-name" to MpvFormat.MPV_FORMAT_STRING,
            "audio-params/channel-count" to MpvFormat.MPV_FORMAT_INT64,
            "audio-out-params/format" to MpvFormat.MPV_FORMAT_STRING,
            "time-pos" to MpvFormat.MPV_FORMAT_DOUBLE,
            // Where the sound is, for Restart Frozen Streams (#91).
            "audio-pts" to MpvFormat.MPV_FORMAT_DOUBLE,
        )


        /**
         * libmpv, set up as Plasma's backup engine; null when it can't load on this TV. It loads
         * the first time it's needed, never with the app (brief 5.4.3). [userAgent] is what it says
         * it is to streams that skip the stream hub and don't bring their own. Its warnings and
         * errors go to [log]; [verbose] is Save Player Logs, read as each stream opens.
         */
        fun create(context: Context, userAgent: String? = null, log: EngineLog? = null, verbose: () -> Boolean = { false }): MpvEngine? {
            val mpv = try {
                MPVLib.create(context.applicationContext) ?: return null
            } catch (missing: LinkageError) {
                return null
            } catch (failed: RuntimeException) {
                return null
            }
            // The library asks mpv for every line short of debugging, the addresses it opens with
            // them, and writes them all to Android's log. Errors only until a stream says more.
            mpv.requestLogMessages(LOG_ERRORS)
            val session = context.getSystemService(AudioManager::class.java)?.generateAudioSessionId() ?: AudioManager.ERROR
            with(mpv) {
                // Video: MediaCodec into the surface, mpv's OpenGL ES renderer otherwise.
                setOptionString("vo", VO_EMBED)
                setOptionString("gpu-context", "android")
                setOptionString("opengl-es", "yes")
                setOptionString("hwdec", "mediacodec")
                setOptionString("hwdec-codecs", "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1")
                // Plasma sizes the surface to the picture as Picture Size says (5.4.4), so mpv's
                // renderer fills it, as hardware decoding does.
                setOptionString("keepaspect", "no")
                setOptionString("ao", "audiotrack,opensles")
                // Its sound plays in a session of its own, which Night Mode works on (5.4.6).
                if (session > 0) setOptionString("audiotrack-session-id", session.toString())
                // Plasma draws every control, and keeps mpv waiting between streams.
                setOptionString("input-default-bindings", "no")
                setOptionString("idle", "yes")
                setOptionString("keep-open", "no")
                setOptionString("force-window", "no")
                setOptionString("save-position-on-quit", "no")
                // Its cache stands in for VLC's network caching (5.4.11).
                setOptionString("cache", "yes")
                setOptionString("cache-pause-initial", "yes")
                setOptionString("demuxer-max-bytes", "32MiB")
                setOptionString("demuxer-max-back-bytes", "8MiB")
                NETWORK_OPTIONS.forEach { (name, value) -> setOptionString(name, value) }
                // Errors only on mpv's own terminal, which libmpv doesn't have. What reaches
                // Plasma and Android's log is what each stream asks for (logLevel).
                setOptionString("msg-level", "all=error")
            }
            return try {
                mpv.init()
                MpvEngine(mpv, session, userAgent, log, verbose)
            } catch (failed: RuntimeException) {
                null
            }
        }

        /** mpv's errors only, and worse. */
        private const val LOG_ERRORS = "error"

        /**
         * How much mpv says of a stream at [url] (brief 6.10): its warnings too, or with Save Player
         * Logs ([verbose]) everything short of debugging, for a stream through the hub, whose
         * address names no provider; errors only for one straight from its provider, as everything
         * else would name the address.
         */
        internal fun logLevel(url: String, verbose: Boolean): String = when {
            !fromHub(url) -> LOG_ERRORS
            verbose -> "v"
            else -> "warn"
        }

        /** That mpv couldn't play a stream, for Plasma's log, and why, from the library's number for the [error]. */
        internal fun failure(error: Int): String {
            val why = when (error) {
                MpvError.MPV_ERROR_SUCCESS -> null
                MpvError.MPV_ERROR_LOADING_FAILED -> "loading failed"
                MpvError.MPV_ERROR_AO_INIT_FAILED -> "no sound output"
                MpvError.MPV_ERROR_VO_INIT_FAILED -> "no video output"
                MpvError.MPV_ERROR_NOTHING_TO_PLAY -> "no picture or sound in it"
                MpvError.MPV_ERROR_UNKNOWN_FORMAT -> "unknown format"
                else -> "error $error"
            }
            return listOfNotNull("mpv couldn't play the stream", why).joinToString(": ")
        }

        /** A line's level as mpv names it, from the library's number for it. */
        internal fun levelName(level: Int): String = when {
            level <= MPVLib.MpvLogLevel.MPV_LOG_LEVEL_FATAL -> "fatal"
            level <= MPVLib.MpvLogLevel.MPV_LOG_LEVEL_ERROR -> "error"
            level <= MPVLib.MpvLogLevel.MPV_LOG_LEVEL_WARN -> "warn"
            else -> "info"
        }
    }
}
