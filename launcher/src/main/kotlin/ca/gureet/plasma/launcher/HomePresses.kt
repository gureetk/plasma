// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.launcher

/**
 * Where Home was pressed: on Plasma, or in another app. On Plasma's own Home, a press takes Home
 * back to how it opens; from another app it brings Home back as it was left.
 *
 * What opens Plasma doesn't say which. Plasma has left the front by the time it's opened either
 * way: as the TV's Home app for the moment the opening takes, and with the override for as long as
 * the TV's launcher takes to come up, seconds where it has to start. So each press is noted as
 * it's made, when the TV tells its apps of it ([pressed]). It's on Plasma while Plasma is in front,
 * and so is a second one that comes while the first still waits for Plasma to come up.
 *
 * Times are by the boot clock, in milliseconds. It's for the main thread, which the screen's comings
 * and goings, the TV's word and the openings all come on.
 */
internal class HomePresses {
    private var inFront = false

    /** When Plasma's screen last came to the front, and last left it. */
    private var cameAt = NEVER
    private var leftAt = NEVER

    /** The TV tells its apps of Home, so what it doesn't tell of isn't a press. */
    private var told = false

    /** When it last told of one; whether that was on Plasma, until an opening answers it. */
    private var pressedAt = NEVER
    private var waiting: Boolean? = null

    /** When an opening last answered a press, and what it answered. */
    private var answeredAt = NEVER
    private var answer = false

    /** When one answered a press the TV hadn't told of yet: until it does, its next word is of that press. */
    private var untoldAt = NEVER

    /** Plasma's screen is in front, taking the remote's keys. */
    fun inFront(now: Long) {
        inFront = true
        cameAt = now
    }

    /** Something comes up over Plasma's screen. */
    fun left(now: Long) {
        inFront = false
        leftAt = now
    }

    /** The TV says Home was pressed. */
    fun pressed(now: Long) {
        told = true
        // One press told twice.
        if (now - pressedAt < TOLD_TWICE_MS) return
        // Or told only once an opening had answered it, with Plasma busy coming up.
        val late = now - untoldAt < LATE_MS
        untoldAt = NEVER
        if (!late) {
            // Plasma can hear that it leaves the front a moment before it hears why.
            val onPlasma = inFront || now - leftAt < JUST_LEFT_MS
            waiting = onPlasma || waitingAt(now) != null
        }
        pressedAt = now
    }

    /**
     * Plasma is opened as Home: whether the press it answers was on Plasma. [direct] is the TV's own
     * Home intent, with Plasma as its Home app, which comes with each press; otherwise the
     * override's opening, which the launcher coming up for any reason can bring.
     */
    fun answer(now: Long, direct: Boolean): Boolean {
        val pressed = waitingAt(now)
        when {
            pressed != null -> answer = pressed
            // A second opening for the press just answered.
            now - answeredAt < SAME_PRESS_MS -> Unit
            direct -> {
                answer = inFront || now - leftAt < JUST_LEFT_MS
                untoldAt = now
            }
            // On a TV that doesn't tell: Plasma had been up a while, and left as long ago as a
            // launcher takes to come up.
            else -> answer = !told && leftAt - cameAt >= SETTLED_MS && now - leftAt < LAUNCHER_MS
        }
        waiting = null
        answeredAt = now
        return answer
    }

    /** Whether the TV has told of a press since [time]. */
    fun pressedSince(time: Long): Boolean = pressedAt > time

    /**
     * Whether the last press has left something else in front, with Plasma last opened at
     * [openedAt]: Plasma hasn't been in front since, or it only came up for the press before and
     * was gone again at once. Once an opening has answered the press, what comes over Plasma was
     * opened from there.
     */
    fun leftBehind(openedAt: Long): Boolean =
        !inFront && (cameAt < pressedAt || (openedAt < pressedAt && leftAt - pressedAt < JUST_LEFT_MS))

    /** Whether the press that waits to be answered was on Plasma; null where none does, or it's long past. */
    private fun waitingAt(now: Long): Boolean? = waiting?.takeIf { now - pressedAt < WAIT_MS }

    internal companion object {
        /** Before anything the boot clock says, with room to subtract it. */
        private const val NEVER = Long.MIN_VALUE / 2

        /** Closer together than this, two words are of one press: nobody presses twice that fast. */
        const val TOLD_TWICE_MS = 100L

        /** Closer together than this, two openings are for one press. */
        const val SAME_PRESS_MS = 250L

        /** How long after its press was answered the TV's word can still come. */
        const val LATE_MS = 2_000L

        /** Plasma had left the front this lately as Home was pressed: it left for the press. */
        const val JUST_LEFT_MS = 1_000L

        /** How long a press waits for its opening: as long as the override waits for Plasma to come up. */
        const val WAIT_MS = 10_000L

        /** Where the TV doesn't tell of Home: how long a launcher takes to come up over Plasma, at most. */
        const val LAUNCHER_MS = 3_000L

        /** And how long Plasma has been up before that, for it not to be the last launcher's leavings. */
        const val SETTLED_MS = 1_000L
    }
}
