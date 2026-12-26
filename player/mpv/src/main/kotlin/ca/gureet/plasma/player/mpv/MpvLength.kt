// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.player.mpv

import kotlin.math.abs

/**
 * How long the movie or episode mpv plays is. When the file doesn't say, as with one its server
 * packs again while it sends it, mpv gives how far it has read as its `duration`: a few seconds
 * past the picture, growing as it plays. That isn't its length, so there's none until reading has
 * come to the file's end. VLC and the Android player give none either.
 *
 * All times are in ms.
 */
internal class MpvLength {
    private var looked = false
    private var measured = 0L
    private var measuredFrom = 0L

    /** Another stream opens. */
    fun reset() {
        looked = false
        jumped()
    }

    /** It jumped to another place: how long [measured] has stood is counted afresh. */
    fun jumped() {
        measured = 0
    }

    /**
     * The length, once it's known, from mpv's [duration], how far it has [read], where it plays
     * ([position]), and whether it has stopped reading ([idle]), at its end or with its cache full.
     */
    fun look(duration: Long, read: Long, position: Long, idle: Boolean): Long? {
        // The file's own length is there from the start, well past what's been read.
        val first = !looked
        looked = true
        val atEdge = abs(duration - read) <= EDGE_MS
        if (first && duration > read && !atEdge) return duration
        // With its cache full, mpv reads on as it plays, and the measure grows. One that stands
        // still while it plays is the end of the file.
        if (!idle || !atEdge || duration != measured) {
            measured = duration
            measuredFrom = position
            return null
        }
        return duration.takeIf { position - measuredFrom >= STILL_MS }
    }

    private companion object {
        /** A length this close to what's been read may be only a measure of it: a file's sound and picture can be read a few seconds apart. */
        const val EDGE_MS = 10_000L

        /** The measure has stood still for this much of the movie. */
        const val STILL_MS = 5_000L
    }
}
