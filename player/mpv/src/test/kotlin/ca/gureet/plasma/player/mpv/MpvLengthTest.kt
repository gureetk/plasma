// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.player.mpv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A movie's length in mpv, which gives how far it has read for one that doesn't say (brief 4.9). */
class MpvLengthTest {
    private val length = MpvLength()

    @Test fun aFilesOwnLengthIsThereAtOnce() {
        assertEquals(600_000L, length.look(duration = 600_000, read = 39_100, position = 0, idle = false))
    }

    @Test fun howFarMpvHasReadIsNoLength() {
        // As measured with a movie sent without its length: read to 39 s after 1 s, 48 s after 2 s.
        for ((position, read) in listOf(1_200L to 39_100L, 2_400L to 47_900L, 3_600L to 56_500L, 9_600L to 101_000L)) {
            assertNull(length.look(duration = read, read = read, position = position, idle = false))
        }
        // With its cache full it reads on only as it plays.
        for (second in 10L..60L) {
            assertNull(length.look(duration = 100_000 + second * 1_000, read = 100_000 + second * 1_000, position = second * 1_000, idle = true))
        }
    }

    @Test fun aMovieThatWaitsForItsServerHasntEnded() {
        for (second in 0L..30L) assertNull(length.look(duration = 40_000, read = 40_000, position = second * 1_000, idle = false))
    }

    @Test fun readToItsEndItsLengthIsKnown() {
        assertNull(length.look(duration = 180_000, read = 180_000, position = 1_000, idle = true))
        assertNull(length.look(duration = 180_000, read = 180_000, position = 4_000, idle = true))
        assertEquals(180_000L, length.look(duration = 180_000, read = 180_000, position = 6_000, idle = true))
    }

    @Test fun aJumpIsntPlaying() {
        assertNull(length.look(duration = 100_000, read = 100_000, position = 1_000, idle = true))
        length.jumped()
        assertNull(length.look(duration = 100_000, read = 100_000, position = 31_000, idle = true))
        // Back again, what's been read is far past the place, and still no length.
        length.jumped()
        assertNull(length.look(duration = 400_000, read = 60_000, position = 2_000, idle = true))
        assertNull(length.look(duration = 400_000, read = 60_000, position = 9_000, idle = true))
    }

    @Test fun eachStreamIsLookedAtAfresh() {
        assertNull(length.look(duration = 40_000, read = 40_000, position = 1_000, idle = false))
        length.reset()
        assertEquals(600_000L, length.look(duration = 600_000, read = 40_000, position = 1_000, idle = false))
    }
}
