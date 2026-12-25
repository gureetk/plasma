// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.launcher

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** Why Plasma opens as Home, and when the override opens it (brief 5.13). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class HomeButtonTest {
    @Before fun fresh() = HomeButton.reset()

    @After fun done() = HomeButton.reset()

    @Test fun openingsAsTheTvStartsArePowerOn() {
        assertEquals(HomeReason.PowerOn, HomeButton.reason(now = 40_000, firstShownAt = 0))
        // The launcher coming up over Plasma once more as the TV settles is still power-on.
        assertEquals(HomeReason.PowerOn, HomeButton.reason(now = 43_000, firstShownAt = 41_000))
        // Once Plasma has been up a while, or long after the TV started, it's Home.
        assertEquals(HomeReason.Home, HomeButton.reason(now = 41_000 + HomeButton.STARTING_MS, firstShownAt = 41_000))
        assertEquals(HomeReason.Home, HomeButton.reason(now = HomeButton.POWER_ON_MS, firstShownAt = 0))
    }

    @Test fun theOverrideSaysWhyAndTheSystemsHomeIntentIsHome() {
        HomeButton.shown(now = 1_000)
        val later = HomeButton.POWER_ON_MS + 60_000
        val fromOverride = Intent(Intent.ACTION_MAIN).putExtra(HomeButton.EXTRA_REASON, HomeReason.PowerOn.name)
        assertEquals(HomeReason.PowerOn, HomeButton.reasonOf(fromOverride, later))
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        assertEquals(HomeReason.Home, HomeButton.reasonOf(home, later))
        // The TV's first Home, as it starts with Plasma as its Home app, is power-on.
        HomeButton.reset()
        assertEquals(HomeReason.PowerOn, HomeButton.reasonOf(home, now = 25_000))
        // Opened from the TV's own app row: an ordinary start.
        assertNull(HomeButton.reasonOf(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)))
        assertNull(HomeButton.reasonOf(null))
    }

    @Test fun oneLauncherComingUpOpensPlasmaOnce() {
        assertTrue(HomeButton.mayOpen(now = 100_000))
        // Its next events come within a moment of the first.
        assertFalse(HomeButton.mayOpen(now = 100_400))
        HomeButton.shown(now = 100_600)
        // Home pressed again later opens it again.
        assertTrue(HomeButton.mayOpen(now = 104_000))
    }

    @Test fun theLauncherComingUpOverPlasmaOpensItAgainAtOnce() {
        // As the TV starts, the override can open Plasma before the launcher covers it.
        assertTrue(HomeButton.mayOpen(now = 30_000))
        HomeButton.shown(now = 30_300)
        assertTrue(HomeButton.mayOpen(now = 30_800))
    }

    @Test fun plasmaThatNeverCameUpIsntOpenedOverAndOver() {
        assertTrue(HomeButton.mayOpen(now = 100_000))
        // The launcher is back and Plasma never showed: left alone for a while.
        assertFalse(HomeButton.mayOpen(now = 103_000))
        assertFalse(HomeButton.mayOpen(now = 109_000))
        assertTrue(HomeButton.mayOpen(now = 111_000))
    }

    @Test fun homePressedAgainBeforePlasmaHadStoppedOpensItAgain() {
        HomeButton.shown(now = 100_000)
        HomeButton.inFront(now = 100_100)
        // Home on Plasma: the launcher is up for less time than Plasma's screen takes to stop, so
        // Plasma only comes back in front.
        HomeButton.left(now = 120_000)
        assertTrue(HomeButton.mayOpen(now = 120_300))
        HomeButton.inFront(now = 120_500)
        // Pressed again soon after, the launcher isn't left up.
        HomeButton.left(now = 123_000)
        assertTrue(HomeButton.mayOpen(now = 123_300))
    }

    @Test fun homePressedOnPlasmaIsToldFromHomePressedInAnotherApp() {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val fromOverride = Intent(Intent.ACTION_MAIN).putExtra(HomeButton.EXTRA_REASON, HomeReason.Home.name)
        HomeButton.shown(now = 100_000)
        HomeButton.inFront(now = 100_100)
        // Plasma is the TV's Home app: it leaves the front for as long as the opening takes.
        HomeButton.left(now = 120_000)
        assertTrue(HomeButton.pressedOnPlasma(home, now = 120_020))
        HomeButton.inFront(now = 120_040)
        // Another app for a while, and Home from there.
        HomeButton.left(now = 130_000)
        assertFalse(HomeButton.pressedOnPlasma(home, now = 190_000))
        HomeButton.inFront(now = 190_100)
        // With the override it's the TV's launcher that comes up first.
        HomeButton.left(now = 200_000)
        assertTrue(HomeButton.pressedOnPlasma(fromOverride, now = 200_900))
        HomeButton.inFront(now = 201_000)
        HomeButton.left(now = 210_000)
        assertFalse(HomeButton.pressedOnPlasma(fromOverride, now = 270_000))
    }

    /** With the launcher slower than any guess would allow for, the TV's own word of the press still tells. */
    @Test fun theTvsWordOfHomeIsHeardAsItIsPressed() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fromOverride = Intent(Intent.ACTION_MAIN).putExtra(HomeButton.EXTRA_REASON, HomeReason.Home.name)
        HomeButton.listen(context)
        HomeButton.inFront()
        pass(60_000)
        say(context, "homekey")
        HomeButton.left()
        pass(6_000)
        assertTrue(HomeButton.pressedOnPlasma(fromOverride))
        HomeButton.inFront()

        // Recent apps, and whatever else closes them, isn't Home: the launcher came up by itself.
        pass(60_000)
        say(context, "recentapps")
        HomeButton.left()
        pass(1_500)
        assertFalse(HomeButton.pressedOnPlasma(fromOverride))
    }

    /** A launcher that Plasma has only just covered comes back over it without a word. */
    @Test fun aLauncherLeftUpByASecondPressIsOpenedOver() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        HomeButton.listen(context)
        HomeButton.inFront()
        pass(60_000)
        say(context, "homekey")
        HomeButton.left()
        pass(200)
        assertTrue(HomeButton.mayOpen())
        // Just opened, it's on its way; and once it's up, it isn't missing.
        assertFalse(HomeButton.mustOpen())
        pass(200)
        HomeButton.inFront()
        assertFalse(HomeButton.mustOpen())

        pass(300)
        say(context, "homekey")
        HomeButton.left()
        pass(300)
        assertTrue(HomeButton.mustOpen())
        // Android didn't bring it up: once more a second later, and no sooner.
        pass(300)
        assertFalse(HomeButton.mustOpen())
        pass(700)
        assertTrue(HomeButton.mustOpen())
    }

    @Test fun homePressedAgainBeforePlasmaIsUpOpensItAtOnce() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        HomeButton.listen(context)
        pass(60_000)
        say(context, "homekey")
        pass(200)
        assertTrue(HomeButton.mayOpen())
        // The launcher's own next events don't, another press does.
        pass(100)
        assertFalse(HomeButton.mayOpen())
        say(context, "homekey")
        pass(100)
        assertTrue(HomeButton.mayOpen())
    }

    @Test fun anAppOpenedRightAfterHomeStaysInFront() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        HomeButton.listen(context)
        pass(60_000)
        say(context, "homekey")
        pass(200)
        assertTrue(HomeButton.mayOpen())
        pass(200)
        HomeButton.inFront()
        pass(500)
        HomeButton.left()
        pass(600)
        assertFalse(HomeButton.mustOpen())

        // The same with Plasma as the TV's Home app, and the override left on.
        pass(60_000)
        say(context, "homekey")
        pass(50)
        HomeButton.pressedOnPlasma(home)
        HomeButton.inFront()
        pass(500)
        HomeButton.left()
        pass(600)
        assertFalse(HomeButton.mustOpen())
    }

    /** The override itself: pressed, with the launcher saying nothing, Plasma opens a moment later. */
    @Test fun theOverrideLooksForPlasmaAfterEachPress() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val screen = ComponentName(context, "ca.gureet.plasma.MainActivity")
        shadowOf(context.packageManager).apply {
            addActivityIfNotPresent(screen)
            addIntentFilterForActivity(screen, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER) })
        }
        val service = Robolectric.buildService(HomeButtonService::class.java).create().get()
        HomeButton.listen(context)
        HomeButton.connected(service)
        HomeButton.inFront()
        pass(HomeButton.POWER_ON_MS)

        // In front it stays, and nothing opens it.
        say(context, "homekey")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        assertNull(shadowOf(context).nextStartedActivity)

        say(context, "homekey")
        HomeButton.left()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(HomeButtonService.LOOKS_MS.first()))
        val opened = shadowOf(context).nextStartedActivity
        assertEquals(screen, opened.component)
        assertEquals(HomeReason.Home, HomeButton.reasonOf(opened))
        HomeButton.inFront()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        assertNull(shadowOf(context).nextStartedActivity)
    }

    private fun pass(ms: Long) = ShadowSystemClock.advanceBy(Duration.ofMillis(ms))

    /** The TV tells its apps to close what they have over the screen, and for what. */
    private fun say(context: Context, reason: String) {
        @Suppress("DEPRECATION")
        context.sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS).putExtra("reason", reason))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun theSwitchesOnAreReadFromAndroidsList() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val own = ComponentName(context, HomeButtonService::class.java)
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "com.spocky.projengmenu/com.spocky.projengmenu.services.ProjectivyAccessibilityService:${own.flattenToString()}",
        )
        val readings = HomeReadings.of(context)
        assertEquals(own, readings.ownService)
        assertTrue(own in readings.enabledServices)
        val setup = readings.toSetup("Chromecast", "14")
        assertTrue(setup.overrideOn)
        assertEquals(listOf("com.spocky.projengmenu"), setup.conflicts)
    }
}
