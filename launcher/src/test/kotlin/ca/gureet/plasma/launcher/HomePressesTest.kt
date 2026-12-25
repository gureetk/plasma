// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.launcher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whether Home was pressed on Plasma, by each way Home reaches it (brief 5.13): what comes, in the
 * order Android brings it. Times are in milliseconds.
 */
class HomePressesTest {
    private val presses = HomePresses()

    /** Plasma as the TV's Home app: Home's intent comes to its screen, which steps aside for it if it's in front. */
    private fun answered(at: Long) = presses.answer(at, direct = true)

    /** With the override: the launcher has come up, and the override opens Plasma over it. */
    private fun answeredByOverride(at: Long) = presses.answer(at, direct = false)

    /** Plasma has been in front since [since]. */
    private fun up(since: Long = 1_000) = presses.inFront(since)

    /** Another app has been in front since [since], opened from Plasma. */
    private fun away(since: Long) {
        up(since - 60_000)
        presses.left(since)
    }

    // ---- Plasma as the TV's Home app ----

    @Test fun homePressedOnPlasmaIsOnPlasma() {
        up()
        presses.pressed(90_000)
        presses.left(90_020)
        assertTrue(answered(90_025))
        presses.inFront(90_030)
        // And again, however soon after the first.
        presses.pressed(90_700)
        presses.left(90_710)
        assertTrue(answered(90_715))
    }

    @Test fun homePressedInAnotherAppIsNotAndTheNextPressIs() {
        away(since = 100_000)
        presses.pressed(160_000)
        assertFalse(answered(160_300))
        presses.inFront(160_350)
        presses.pressed(161_200)
        presses.left(161_210)
        assertTrue(answered(161_215))
    }

    @Test fun aSecondPressBeforePlasmaIsUpCounts() {
        // Two in a row from another app, faster than Plasma comes back: one opening answers both.
        away(since = 100_000)
        presses.pressed(160_000)
        presses.pressed(160_500)
        assertTrue(answered(160_900))
        // Or each has its own, one straight after the other.
        assertTrue(answered(160_901))
    }

    @Test fun aTvThatTellsLateOrNeverIsNoMatterThere() {
        // The intent itself comes with each press, whatever the TV tells.
        up()
        presses.left(90_010)
        assertTrue(answered(90_015))
        presses.inFront(90_020)
        // Told only now, it's the press just answered: it isn't one that waits.
        presses.pressed(90_100)
        presses.left(93_000)
        presses.pressed(96_000)
        assertFalse(answered(96_300))
        // Plasma was busy coming up, and hears of it once it's up: the same.
        presses.inFront(96_350)
        presses.left(110_000)
        assertFalse(answered(150_000))
        presses.inFront(150_050)
        presses.pressed(150_900)
        presses.left(153_000)
        presses.pressed(156_000)
        assertFalse(answered(156_300))
        // And the next press on Plasma is one of its own.
        presses.inFront(156_350)
        presses.pressed(157_000)
        presses.left(157_010)
        assertTrue(answered(157_015))
    }

    @Test fun theIntentComingWithPlasmaStillInFrontIsOnPlasma() {
        up()
        assertTrue(answered(90_000))
    }

    // ---- With the Home Button Override ----

    @Test fun homePressedOnPlasmaIsOnPlasmaHoweverLongTheLauncherTakes() {
        up()
        presses.pressed(90_000)
        presses.left(90_050)
        // The launcher wasn't running: it takes six seconds to come up, and Plasma opens over it.
        assertTrue(answeredByOverride(96_050))
    }

    @Test fun plasmaMayHearThatItLeavesBeforeItHearsWhy() {
        up()
        presses.left(90_000)
        presses.pressed(90_080)
        assertTrue(answeredByOverride(90_600))
    }

    @Test fun homePressedInAnAppJustOpenedFromPlasmaIsNot() {
        // The wrong app, left again two seconds later: Home comes back as it was left.
        away(since = 100_000)
        presses.pressed(102_000)
        assertFalse(answeredByOverride(102_400))
    }

    @Test fun twoPressesInAnotherAppCountWhileTheLauncherComesUp() {
        away(since = 100_000)
        presses.pressed(160_000)
        presses.pressed(160_700)
        assertTrue(answeredByOverride(161_500))
    }

    @Test fun onePressToldTwiceIsOnePress() {
        away(since = 100_000)
        presses.pressed(160_000)
        presses.pressed(160_040)
        assertFalse(answeredByOverride(160_600))
    }

    @Test fun theLauncherComingUpWithoutAPressIsNotOne() {
        // The TV tells of presses, as the first one shows.
        away(since = 100_000)
        presses.pressed(160_000)
        assertFalse(answeredByOverride(160_500))
        presses.inFront(160_800)
        // The launcher is slow to settle, and the override opens Plasma over it once more.
        presses.left(161_900)
        assertFalse(answeredByOverride(161_950))
    }

    @Test fun aPressThatPlasmaNeverAnsweredIsForgotten() {
        up()
        presses.pressed(90_000)
        presses.left(90_050)
        // Plasma didn't come up. Much later Home is pressed in another app.
        presses.pressed(400_000)
        assertFalse(answeredByOverride(400_500))
    }

    @Test fun onATvThatDoesNotTellPlasmaGoesByHowLongAgoItLeft() {
        up()
        presses.left(90_000)
        assertTrue(answeredByOverride(90_900))
        presses.inFront(91_200)
        // The launcher's own events after that aren't presses.
        presses.left(91_300)
        assertFalse(answeredByOverride(91_900))
        presses.inFront(92_000)
        // Another app was in front meanwhile.
        presses.left(100_000)
        assertFalse(answeredByOverride(104_000))
    }

    @Test fun startedByHomeItIsNot() {
        // Plasma's process has only just started for it: there was no Plasma to press Home on.
        assertFalse(answered(50_000))
        assertFalse(HomePresses().answer(50_000, direct = false))
    }

    // ---- The launcher back without a word ----

    @Test fun aLauncherOnlyJustCoveredComesBackWithoutAWord() {
        up()
        presses.pressed(90_000)
        presses.left(90_050)
        // The first press always says so.
        assertFalse(presses.launcherIsBack())
        presses.launcherUp(90_200)
        assertFalse(presses.launcherIsBack())
        presses.inFront(90_500)

        presses.pressed(91_000)
        assertFalse(presses.launcherIsBack())
        presses.left(91_050)
        assertTrue(presses.launcherIsBack())
        // Plasma was opened over it.
        presses.launcherUp(91_300)
        assertFalse(presses.launcherIsBack())
    }

    @Test fun theLauncherIsBackBeforePlasmaWasUpToo() {
        away(since = 100_000)
        presses.pressed(160_000)
        presses.launcherUp(160_200)
        presses.pressed(160_500)
        assertTrue(presses.launcherIsBack())
        // Opened for the first press, Plasma is up for a moment in between.
        presses.inFront(160_600)
        assertFalse(presses.launcherIsBack())
        presses.left(160_700)
        assertTrue(presses.launcherIsBack())
    }

    @Test fun anAppOpenedRightAfterHomeIsNotTheLauncher() {
        away(since = 100_000)
        presses.pressed(160_000)
        presses.launcherUp(160_200)
        presses.inFront(160_500)
        // OK at once, on the app that had focus.
        presses.left(160_900)
        assertFalse(presses.launcherIsBack())
    }

    @Test fun whatComesUpLongAfterTheLauncherIsNotIt() {
        up()
        presses.launcherUp(9_000)
        presses.pressed(90_000)
        presses.left(90_050)
        assertFalse(presses.launcherIsBack())
    }
}
