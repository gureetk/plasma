// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.player.mpv

import org.junit.Assert.assertEquals
import org.junit.Test

/** How mpv reconnects, and what it asks of https servers (brief 5.4.8 and #142). */
class MpvNetworkTest {
    private val options = MpvEngine.NETWORK_OPTIONS.toMap()

    @Test fun aChannelReconnectsHoweverItsServerDropsItAndAProgrammeEnds() {
        // A channel has no end, so a connection closed in order is a drop too.
        assertEquals("reconnect=1,reconnect_streamed=1,reconnect_live=1", MpvEngine.reconnecting(live = true))
        // For a movie, an episode or a catch-up programme sent without its size, that's its end.
        assertEquals("reconnect=1,reconnect_streamed=1", MpvEngine.reconnecting(live = false))
    }

    @Test fun hlsSegmentsDontReconnect() {
        // mpv hands a stream's options to HLS's own connections too. The demuxer's options win there
        // and turn each one off, since a segment sent without its size was asked for again and again.
        val off = MpvEngine.reconnecting(live = true).replace("=1", "=0")
        assertEquals(off, options["demuxer-lavf-o"])
    }

    @Test fun httpsServersCertificatesArentChecked() {
        // mpv has no list of authorities on Android, so with the check on, no https stream opens.
        assertEquals("no", options["tls-verify"])
    }
}
