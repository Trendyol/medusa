package com.trendyol.medusa

import android.content.Intent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.core.app.launchActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.trendyol.medusa.playground.FragmentGroup
import com.trendyol.medusa.playground.FragmentVisualState
import com.trendyol.medusa.playground.MedusaPlaygroundActivity
import com.trendyol.medusa.playground.PlaygroundFragment
import com.trendyol.medusa.playground.PlaygroundMode
import com.trendyol.medusa.playground.PlaygroundScenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MedusaPlaygroundTest {

    @Rule
    @JvmField
    val instantExecutorRule = InstantTaskExecutorRule()

    private fun launchIntent(
        mode: PlaygroundMode = PlaygroundMode.ATTACH_DETACH,
        scenario: PlaygroundScenario = PlaygroundScenario.TAB_STACKS,
    ): Intent = Intent(ApplicationProvider.getApplicationContext(), MedusaPlaygroundActivity::class.java)
        .putExtra(MedusaPlaygroundActivity.KEY_MODE, mode.name)
        .putExtra(MedusaPlaygroundActivity.KEY_SCENARIO, scenario.name)

    private fun MedusaPlaygroundActivity.actionButtons(): List<View> {
        val container = findViewById<LinearLayout>(R.id.pg_actions_row)
        val result = mutableListOf<View>()
        for (i in 0 until container.childCount) {
            val row = container.getChildAt(i) as LinearLayout
            for (j in 0 until row.childCount) {
                result.add(row.getChildAt(j))
            }
        }
        return result
    }

    private fun MedusaPlaygroundActivity.clickAction(index: Int) {
        actionButtons()[index].performClick()
    }

    @Test
    fun `initial launch shows Home root #1 as RESUMED with View #1 and Back disabled`() {
        launchActivity<MedusaPlaygroundActivity>(launchIntent()).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                val current = activity.navigator.getCurrentFragment() as? PlaygroundFragment
                assertNotNull(current)
                assertEquals(1, current!!.instanceId)
                assertEquals(0, current.tabIndex)
                assertEquals(FragmentVisualState.RESUMED, activity.tracker.card(1)?.visualState)
                assertEquals(1, activity.tracker.card(1)?.viewCreateCount)
                assertFalse(activity.findViewById<View>(R.id.pg_back_button).isEnabled)
                assertEquals(View.INVISIBLE, activity.findViewById<View>(R.id.pg_activity_pill).visibility)
            }
        }
    }

    @Test
    fun `multi-tab stacks preserve depth and unwind back history across tabs`() {
        launchActivity<MedusaPlaygroundActivity>(launchIntent()).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                activity.clickAction(0)
                assertEquals(listOf(1, 2), activity.tracker.stackForTab(0))

                activity.findViewById<View>(R.id.pg_tab_1).performClick()
                activity.clickAction(0)
                assertEquals(listOf(3, 4), activity.tracker.stackForTab(1))

                activity.findViewById<View>(R.id.pg_back_button).performClick()
                assertEquals(3, (activity.navigator.getCurrentFragment() as PlaygroundFragment).instanceId)

                activity.findViewById<View>(R.id.pg_back_button).performClick()
                assertEquals(2, (activity.navigator.getCurrentFragment() as PlaygroundFragment).instanceId)
            }
        }
    }

    @Test
    fun `ATTACH_DETACH destroys inactive view and increments view count on return`() {
        launchActivity<MedusaPlaygroundActivity>(
            launchIntent(mode = PlaygroundMode.ATTACH_DETACH, scenario = PlaygroundScenario.DETACH_VS_HIDE),
        ).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                assertEquals(1, activity.tracker.card(1)?.viewCreateCount)

                activity.findViewById<View>(R.id.pg_tab_1).performClick()
                assertEquals(FragmentVisualState.DETACHED, activity.tracker.card(1)?.visualState)

                activity.findViewById<View>(R.id.pg_tab_0).performClick()
                assertEquals(FragmentVisualState.RESUMED, activity.tracker.card(1)?.visualState)
                assertEquals(2, activity.tracker.card(1)?.viewCreateCount)
            }
        }
    }

    @Test
    fun `SHOW_HIDE hides inactive view and preserves View #1 on return`() {
        launchActivity<MedusaPlaygroundActivity>(
            launchIntent(mode = PlaygroundMode.SHOW_HIDE, scenario = PlaygroundScenario.DETACH_VS_HIDE),
        ).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                assertEquals(1, activity.tracker.card(1)?.viewCreateCount)

                activity.findViewById<View>(R.id.pg_tab_1).performClick()
                assertEquals(FragmentVisualState.HIDDEN, activity.tracker.card(1)?.visualState)

                activity.findViewById<View>(R.id.pg_tab_0).performClick()
                assertEquals(FragmentVisualState.RESUMED, activity.tracker.card(1)?.visualState)
                assertEquals(1, activity.tracker.card(1)?.viewCreateCount)
            }
        }
    }

    @Test
    fun `preload stages off-stage fragment, reveals exact instance, and supports repeatable cycles`() {
        launchActivity<MedusaPlaygroundActivity>(
            launchIntent(scenario = PlaygroundScenario.PRELOAD),
        ).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                // Empty backstage: 2 actions (Preload, Without Preload)
                assertEquals(2, activity.actionButtons().size)
                activity.clickAction(0) // Preload
                val stagedId = activity.tracker.preloadedCardId
                assertNotNull(stagedId)
                assertEquals(FragmentVisualState.PRELOADED, activity.tracker.card(stagedId!!)?.visualState)

                // Ready backstage: single prominent Reveal button
                assertEquals(1, activity.actionButtons().size)
                activity.clickAction(0) // Reveal
                val current = activity.navigator.getCurrentFragment() as PlaygroundFragment
                assertEquals(stagedId, current.instanceId)
                assertNull(activity.tracker.preloadedCardId)
                assertEquals(1, activity.tracker.card(stagedId)?.viewCreateCount)

                // Immediately supports another cycle (e.g. Without Preload fallback)
                assertEquals(2, activity.actionButtons().size)
                activity.clickAction(1) // Without Preload -> Fallback
                assertNotEquals(stagedId, (activity.navigator.getCurrentFragment() as PlaygroundFragment).instanceId)
            }
        }
    }

    @Test
    fun `retained overlay keeps source in STARTED and resumes it on finish`() {
        launchActivity<MedusaPlaygroundActivity>(
            launchIntent(mode = PlaygroundMode.ATTACH_DETACH, scenario = PlaygroundScenario.OVERLAY),
        ).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                activity.clickAction(0) // Open Overlay
                assertEquals(FragmentVisualState.STARTED, activity.tracker.card(1)?.visualState)
                assertEquals(2, (activity.navigator.getCurrentFragment() as PlaygroundFragment).instanceId)

                activity.clickAction(0) // Cover
                activity.clickAction(0) // Begin Return
                activity.clickAction(1) // Cancel
                assertEquals(2, (activity.navigator.getCurrentFragment() as PlaygroundFragment).instanceId)

                activity.clickAction(0) // Begin Return
                activity.clickAction(0) // Finish
                assertEquals(1, (activity.navigator.getCurrentFragment() as PlaygroundFragment).instanceId)
                assertEquals(FragmentVisualState.RESUMED, activity.tracker.card(1)?.visualState)
            }
        }
    }

    @Test
    fun `group actions tag typed FragmentGroup, gate clear buttons, and clear matching groups`() {
        launchActivity<MedusaPlaygroundActivity>(
            launchIntent(scenario = PlaygroundScenario.GROUPS),
        ).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                // Clear buttons disabled when no grouped cards exist
                assertFalse(activity.actionButtons()[2].isEnabled)
                assertFalse(activity.actionButtons()[3].isEnabled)

                activity.clickAction(0) // Push A (#2)
                activity.clickAction(1) // Push B (#3)
                activity.clickAction(0) // Push A (#4)
                assertEquals(listOf(1, 2, 3, 4), activity.tracker.stackForTab(0))
                assertEquals(FragmentGroup.A, activity.tracker.card(2)?.group)
                assertEquals(FragmentGroup.B, activity.tracker.card(3)?.group)
                assertTrue(activity.actionButtons()[2].isEnabled)
                assertTrue(activity.actionButtons()[3].isEnabled)

                activity.clickAction(2) // Clear A
                assertEquals(listOf(1, 3), activity.tracker.stackForTab(0))
                assertEquals(3, (activity.navigator.getCurrentFragment() as PlaygroundFragment).instanceId)
                assertFalse(activity.actionButtons()[2].isEnabled)
                assertTrue(activity.actionButtons()[3].isEnabled)

                activity.clickAction(3) // Clear All (A + B)
                assertEquals(listOf(1), activity.tracker.stackForTab(0))
                assertEquals(1, (activity.navigator.getCurrentFragment() as PlaygroundFragment).instanceId)
                assertFalse(activity.actionButtons()[3].isEnabled)
            }
        }
    }

    @Test
    fun `activity recreate restores exact tab and destination with incremented activity number`() {
        launchActivity<MedusaPlaygroundActivity>(
            launchIntent(scenario = PlaygroundScenario.RESET_RECREATE),
        ).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            var expectedId = -1
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.pg_tab_1).performClick()
                activity.clickAction(0) // ＋ Open Next Page
                expectedId = (activity.navigator.getCurrentFragment() as PlaygroundFragment).instanceId
                activity.clickAction(1) // 🔄 Recreate Activity
            }

            scenario.onActivity { activity ->
                val current = activity.navigator.getCurrentFragment() as PlaygroundFragment
                assertEquals(expectedId, current.instanceId)
                assertEquals(2, activity.tracker.activityNumber)
                assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.pg_activity_pill).visibility)
                assertEquals("Activity #2", activity.findViewById<TextView>(R.id.pg_activity_pill).text.toString())
            }
        }
    }

    @Test
    fun `reset current tab honors replace root switch and disables at root when off`() {
        launchActivity<MedusaPlaygroundActivity>(
            launchIntent(scenario = PlaygroundScenario.RESET_RECREATE),
        ).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                // Actions: 0 = Open Next Page, 1 = Recreate Activity, 2 = Reset Tab
                assertFalse(activity.actionButtons()[2].isEnabled)

                activity.clickAction(0) // ＋ Open Next Page
                assertTrue(activity.actionButtons()[2].isEnabled)

                activity.clickAction(2) // Reset Tab (keep root)
                assertEquals(1, (activity.navigator.getCurrentFragment() as PlaygroundFragment).instanceId)
                assertFalse(activity.actionButtons()[2].isEnabled)

                activity.findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.pg_replace_root_switch).isChecked = true
                assertTrue(activity.actionButtons()[2].isEnabled)
                activity.clickAction(2) // Reset Tab (replace root)
                assertNotEquals(1, (activity.navigator.getCurrentFragment() as PlaygroundFragment).instanceId)
            }
        }
    }

    @Test
    fun `preload revealed on another tab updates card tabIndex and stack column`() {
        launchActivity<MedusaPlaygroundActivity>(
            launchIntent(scenario = PlaygroundScenario.PRELOAD),
        ).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                activity.clickAction(0) // Preload while on Home (tab 0)
                val stagedId = activity.tracker.preloadedCardId!!
                activity.findViewById<View>(R.id.pg_tab_1).performClick() // Switch to Explore (tab 1)
                activity.clickAction(0) // Reveal on Explore (single button when backstage is ready)

                assertEquals(1, activity.tracker.card(stagedId)?.tabIndex)
                assertTrue(activity.tracker.stackForTab(1).contains(stagedId))
                assertFalse(activity.tracker.stackForTab(0).contains(stagedId))
            }
        }
    }

    @Test
    fun `restoreFromSavedTags recovers detached and active stacks when ViewModel starts fresh`() {
        launchActivity<MedusaPlaygroundActivity>(launchIntent()).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                activity.clickAction(0) // Push #2 on Home
                activity.findViewById<View>(R.id.pg_tab_1).performClick() // Explore #3

                val savedTags = (0..2).map { activity.tracker.exportStackTags(it) }
                val savedHistory = activity.tracker.tabHistory.toIntArray()

                activity.tracker.resetAll()
                activity.tracker.restoreFromSavedTags(activity.supportFragmentManager, savedTags, savedHistory)
                activity.tracker.syncFromFragmentManager(activity.supportFragmentManager)

                assertEquals(listOf(1, 2), activity.tracker.stackForTab(0))
                assertEquals(listOf(3), activity.tracker.stackForTab(1))
                assertEquals(listOf(0, 1), activity.tracker.tabHistory)
            }
        }
    }

    @Test
    fun `retained overlay in SHOW_HIDE keeps source RESUMED, hides on cover, peeks view on return`() {
        launchActivity<MedusaPlaygroundActivity>(
            launchIntent(mode = PlaygroundMode.SHOW_HIDE, scenario = PlaygroundScenario.OVERLAY),
        ).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                val source = activity.navigator.getCurrentFragment() as PlaygroundFragment
                activity.clickAction(0) // Open Overlay -> SHOW_HIDE source stays RESUMED!
                assertEquals(Lifecycle.State.RESUMED, source.lifecycle.currentState)
                assertFalse(source.isHidden)

                activity.clickAction(0) // Cover -> SHOW_HIDE hides source
                assertTrue(source.isHidden)

                activity.clickAction(0) // Begin Return -> view visible while still isHidden=true!
                assertTrue(source.isHidden)
                assertEquals(View.VISIBLE, source.view?.visibility)

                activity.clickAction(1) // Cancel -> view GONE again
                assertEquals(View.GONE, source.view?.visibility)

                activity.clickAction(0) // Begin Return
                activity.clickAction(0) // Finish -> real show() + RESUMED
                assertFalse(source.isHidden)
                assertEquals(Lifecycle.State.RESUMED, source.lifecycle.currentState)
            }
        }
    }

    @Test
    fun `timeline step numbers remain monotonically increasing beyond capacity`() {
        launchActivity<MedusaPlaygroundActivity>(launchIntent()).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                repeat(70) { idx ->
                    activity.tracker.commitTimelineStep("Step $idx", "op()")
                }
                assertEquals(60, activity.tracker.timeline.size)
                assertEquals(71, activity.tracker.timeline.first().stepNumber)
                assertEquals(12, activity.tracker.timeline.last().stepNumber)
            }
        }
    }
}
