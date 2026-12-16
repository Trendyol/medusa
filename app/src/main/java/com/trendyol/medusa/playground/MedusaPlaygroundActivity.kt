package com.trendyol.medusa.playground

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import com.trendyol.medusa.MainActivity
import com.trendyol.medusa.R
import com.trendyol.medusalib.navigator.MultipleStackNavigator
import com.trendyol.medusalib.navigator.Navigator
import com.trendyol.medusalib.navigator.NavigatorConfiguration
import com.trendyol.medusalib.navigator.controller.PreloadedFragmentResult

/**
 * Visual playground coordinator powered directly by Medusa's [MultipleStackNavigator]
 * and real Android Fragment lifecycle callbacks.
 *
 * View construction and rendering are delegated to [PlaygroundViewRenderer], while
 * persistent lifecycle/stack state lives in [PlaygroundTrackerViewModel].
 */
class MedusaPlaygroundActivity :
    AppCompatActivity(),
    Navigator.NavigatorListener,
    PlaygroundFragmentHost,
    PlaygroundViewRenderer.Callbacks {

    internal val tracker: PlaygroundTrackerViewModel by lazy {
        ViewModelProvider(
            this,
            ViewModelProvider.NewInstanceFactory(),
        ).get(PlaygroundTrackerViewModel::class.java)
    }

    internal lateinit var navigator: MultipleStackNavigator
        private set

    private val sheets by lazy { PlaygroundSheets(this) }
    private lateinit var renderer: PlaygroundViewRenderer

    private var mode: PlaygroundMode = PlaygroundMode.ATTACH_DETACH
    private var scenario: PlaygroundScenario = PlaygroundScenario.TAB_STACKS
    private var currentTabIndex: Int = 0
    private var overlayStage: OverlayStage = OverlayStage.IDLE
    private var overlaySourceId: Int? = null
    private var replaceRootOnReset: Boolean = false
    private var recreating: Boolean = false
    private var isRestoredLaunch: Boolean = false
    private var initialRenderDone: Boolean = false

    private val canAct: Boolean
        get() = !recreating && !supportFragmentManager.isStateSaved

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLightStatusBar()

        isRestoredLaunch = savedInstanceState != null
        mode = readEnum(KEY_MODE, savedInstanceState, PlaygroundMode.entries) ?: PlaygroundMode.ATTACH_DETACH
        scenario = readEnum(KEY_SCENARIO, savedInstanceState, PlaygroundScenario.entries) ?: PlaygroundScenario.TAB_STACKS
        overlayStage = readEnum(KEY_OVERLAY_STAGE, savedInstanceState, OverlayStage.entries) ?: OverlayStage.IDLE
        overlaySourceId = savedInstanceState?.getInt(KEY_OVERLAY_SOURCE, -1)?.takeIf { it > 0 }
        replaceRootOnReset = savedInstanceState?.getBoolean(KEY_REPLACE_ROOT, false) == true

        if (!isRestoredLaunch) {
            tracker.resetAll()
        } else if (savedInstanceState != null && !tracker.hasTrackedCards) {
            val savedTags = PlaygroundCatalog.tabs.indices.map { idx ->
                savedInstanceState.getStringArrayList("$KEY_STACK_TAGS_PREFIX$idx").orEmpty()
            }
            tracker.restoreFromSavedTags(
                fm = supportFragmentManager,
                tagsByTab = savedTags,
                savedTabHistory = savedInstanceState.getIntArray(KEY_TAB_HISTORY),
            )
        }
        tracker.onActivityCreated()

        setContentView(R.layout.activity_medusa_playground)
        renderer = PlaygroundViewRenderer(this, this)

        navigator = MultipleStackNavigator(
            fragmentManager = supportFragmentManager,
            containerId = R.id.pg_fragment_container,
            rootFragmentProvider = PlaygroundCatalog.tabs.map { tab ->
                { createRootFragment(tab.index) }
            },
            navigatorListener = this,
            navigatorConfiguration = NavigatorConfiguration(
                initialTabIndex = 0,
                alwaysExitFromInitial = false,
                defaultNavigatorTransaction = mode.transaction,
            ),
        )
        navigator.initialize(savedInstanceState)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBack(finishAtRoot = true)
            }
        })
    }

    override fun onPostResume() {
        super.onPostResume()
        if (!initialRenderDone) {
            supportFragmentManager.executePendingTransactions()
            if (isRestoredLaunch) {
                val cur = currentFragment()
                if (cur?.isOverlayPage == true) {
                    overlayStage = OverlayStage.RESTORED
                    scenario = PlaygroundScenario.OVERLAY
                }
                tracker.clearPendingEvents()
                val prevAct = (tracker.activityNumber - 1).coerceAtLeast(1)
                tracker.addManualEvent(
                    LifecycleEventPill(LifecycleTone.DEAD, "Act #$prevAct → #${tracker.activityNumber}", "Activity.recreate()"),
                )
                cur?.let {
                    val vc = tracker.card(it.instanceId)?.viewCreateCount ?: 1
                    tracker.addManualEvent(
                        LifecycleEventPill(LifecycleTone.LIVE, "#${it.instanceId} Restored · View #$vc", "onSaveInstanceState → initialize"),
                    )
                }
                tracker.commitTimelineStep(
                    action = "Activity #${tracker.activityNumber} restored",
                    medusaCall = "initialize(savedState)",
                )
            } else {
                tracker.commitTimelineStep(
                    action = "App launched",
                    medusaCall = "initialize()",
                )
            }
            initialRenderDone = true
        }
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(KEY_MODE, mode.name)
        outState.putString(KEY_SCENARIO, scenario.name)
        outState.putString(KEY_OVERLAY_STAGE, overlayStage.name)
        overlaySourceId?.let { outState.putInt(KEY_OVERLAY_SOURCE, it) }
        outState.putBoolean(KEY_REPLACE_ROOT, replaceRootOnReset)
        for (idx in PlaygroundCatalog.tabs.indices) {
            outState.putStringArrayList("$KEY_STACK_TAGS_PREFIX$idx", tracker.exportStackTags(idx))
        }
        outState.putIntArray(KEY_TAB_HISTORY, tracker.tabHistory.toIntArray())
        navigator.onSaveInstanceState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        sheets.dismissActive()
        super.onDestroy()
    }

    // ==================== Navigator.NavigatorListener ====================

    override fun onTabChanged(tabIndex: Int) {
        currentTabIndex = tabIndex
        tracker.moveTabToTop(tabIndex)
    }

    // ==================== PlaygroundFragmentHost ====================

    override fun onFragmentLifecycleEvent(fragment: PlaygroundFragment, event: FragmentLifecycleEvent) {
        tracker.recordLifecycleEvent(fragment, event)
    }

    override fun getViewCreateCount(instanceId: Int): Int =
        tracker.card(instanceId)?.viewCreateCount ?: 1

    override fun onInspectCardRequested(instanceId: Int) {
        if (!canAct) return
        tracker.syncFromFragmentManager(supportFragmentManager)
        val card = tracker.card(instanceId) ?: return
        sheets.showCardInspector(card, supportFragmentManager)
    }

    // ==================== PlaygroundViewRenderer.Callbacks ====================

    override fun onScenarioMenuClicked() {
        if (!canAct) return
        sheets.showScenarioPicker(
            current = scenario,
            onSelect = ::selectScenario,
            onOpenClassicSample = { startActivity(Intent(this, MainActivity::class.java)) },
        )
    }

    override fun onModeSelected(mode: PlaygroundMode) {
        if (!canAct || mode == this.mode) return
        recreating = true
        val label = getString(if (mode == PlaygroundMode.ATTACH_DETACH) R.string.pg_mode_detach else R.string.pg_mode_hide)
        showToast(getString(R.string.pg_toast_mode_switched, label))
        startActivity(
            Intent(this, MedusaPlaygroundActivity::class.java)
                .putExtra(KEY_MODE, mode.name)
                .putExtra(KEY_SCENARIO, scenario.name),
        )
        finish()
    }

    override fun onBackClicked() = handleBack(finishAtRoot = false)

    override fun onTimelineClicked() {
        if (canAct) sheets.showTimeline(tracker.timeline)
    }

    override fun onReplaceRootChanged(replace: Boolean) {
        if (replaceRootOnReset == replace) return
        replaceRootOnReset = replace
        if (initialRenderDone) render()
    }

    override fun onTabClicked(tabIndex: Int) {
        if (!canAct || tabIndex == currentTabIndex) return
        if (overlayStage.isActive) {
            showToast(R.string.pg_toast_dismiss_overlay_first)
            return
        }
        val tabName = PlaygroundCatalog.tabs[tabIndex].name
        executeStep("Switched to $tabName", "switchTab($tabIndex)") {
            navigator.switchTab(tabIndex)
        }
    }

    override fun onCardClicked(instanceId: Int) = onInspectCardRequested(instanceId)

    override fun onPushNextPage(group: FragmentGroup?) {
        if (!canAct || overlayStage.isActive) return
        val label = if (group != null) "Opened Group ${group.badgeLabel}" else "Opened next page"
        val call = if (group != null) "start(frag, \"${group.medusaKey}\")" else "start(frag)"
        executeStep(label, call) { startNewPage(group) }
    }

    override fun onStagePreload() {
        if (!canAct) return
        if (findStagedPreloadedFragment() != null) {
            showToast(R.string.pg_toast_backstage_already_ready)
            return
        }
        val tag = tracker.currentPreloadTag
        executeStep("Preloaded off-stage", "preloadFragment(\"$tag\")") {
            val card = tracker.allocateCard(
                tabIndex = currentTabIndex,
                title = "Flash Deal",
                emoji = "⚡",
                fromPreload = true,
                tag = tag,
            )
            tracker.stagePreloadCard(card)
            navigator.preloadFragment(
                fragment = PlaygroundFragment.newInstance(card),
                fragmentTag = tag,
            )
        }
        showToast(R.string.pg_toast_backstage_ready)
    }

    override fun onRevealPreload(withFallback: Boolean) {
        if (!canAct) return
        val stagedIdBefore = tracker.preloadedCardId
        val tag = tracker.currentPreloadTag
        var fallbackCard: TrackedCard? = null
        var result: PreloadedFragmentResult = PreloadedFragmentResult.NotFound

        val label = if (withFallback) "Opened without preload" else "Revealed preloaded"
        executeStep(label, "startPreloadedFragment()") {
            val fallbackFragment = if (withFallback) {
                val fb = tracker.allocateCard(
                    tabIndex = currentTabIndex,
                    title = "Fallback",
                    emoji = "🛟",
                )
                fallbackCard = fb
                PlaygroundFragment.newInstance(fb)
            } else {
                null
            }
            result = navigator.startPreloadedFragment(
                fallbackFragment = fallbackFragment,
                fragmentTag = tag,
            )
            when (result) {
                PreloadedFragmentResult.Success -> {
                    tracker.promotePreloadedToTab(currentTabIndex)
                    fallbackCard?.let { tracker.discardCard(it.instanceId) }
                }
                PreloadedFragmentResult.FallbackSuccess -> {
                    fallbackCard?.let { tracker.registerFallbackInTab(currentTabIndex, it, tag) }
                }
                PreloadedFragmentResult.NotFound -> {
                    fallbackCard?.let { tracker.discardCard(it.instanceId) }
                    tracker.addManualEvent(
                        LifecycleEventPill(LifecycleTone.RETAINED, "Nothing backstage", "Result.NotFound"),
                    )
                }
            }
        }

        when (result) {
            PreloadedFragmentResult.Success -> showToast(getString(R.string.pg_toast_preload_revealed, stagedIdBefore ?: 0))
            PreloadedFragmentResult.FallbackSuccess -> showToast(R.string.pg_toast_preload_fallback)
            PreloadedFragmentResult.NotFound -> showToast(R.string.pg_toast_preload_not_found)
        }
    }

    override fun onOpenOverlay() {
        if (!canAct || overlayStage.isActive) return
        val source = currentFragment() ?: return
        executeStep("Opened overlay", "KeepPreviousFragmentVisible") {
            overlaySourceId = source.instanceId
            overlayStage = OverlayStage.OPEN
            val card = tracker.allocateCard(
                tabIndex = currentTabIndex,
                title = "Quick View",
                emoji = "🪟",
                isOverlay = true,
            )
            tracker.pushToTabStack(currentTabIndex, card.instanceId)
            navigator.start(PlaygroundFragment.newInstance(card))
        }
    }

    override fun onCoverOverlay() {
        if (!canAct) return
        executeStep("Overlay covered screen", "onRetainedSourceCovered()") {
            overlayStage = OverlayStage.COVERED
            currentFragment()?.applyOverlayStageVisual(OverlayStage.COVERED)
            navigator.onRetainedSourceCovered()
            if (mode == PlaygroundMode.ATTACH_DETACH) {
                tracker.addManualEvent(
                    LifecycleEventPill(LifecycleTone.RETAINED, "#${overlaySourceId ?: "?"} Stays paused", "attached for return morph"),
                )
            }
        }
    }

    override fun onBeginOverlayReturn() {
        if (!canAct) return
        executeStep("Started swipe-back", "onRetainedSourceReturnStarted()") {
            overlayStage = OverlayStage.RETURNING
            navigator.onRetainedSourceReturnStarted()
            currentFragment()?.applyOverlayStageVisual(OverlayStage.RETURNING)
            val detail = if (mode == PlaygroundMode.SHOW_HIDE) {
                "view.visibility = VISIBLE (hidden=true)"
            } else {
                "stays attached & STARTED"
            }
            tracker.addManualEvent(
                LifecycleEventPill(LifecycleTone.RETAINED, "#${overlaySourceId ?: "?"} Peeking beneath", detail),
            )
        }
    }

    override fun onFinishOverlayReturn() = dismissOverlay("Finished return")

    override fun onCancelOverlayReturn() {
        if (!canAct) return
        executeStep("Cancelled swipe-back", "onRetainedSourceCovered()") {
            overlayStage = OverlayStage.CANCELLED
            currentFragment()?.applyOverlayStageVisual(OverlayStage.CANCELLED)
            navigator.onRetainedSourceCovered()
            val detail = if (mode == PlaygroundMode.SHOW_HIDE) {
                "view.visibility = GONE"
            } else {
                "return cancelled (stays STARTED)"
            }
            tracker.addManualEvent(
                LifecycleEventPill(LifecycleTone.RETAINED, "#${overlaySourceId ?: "?"} Covered again", detail),
            )
        }
    }

    override fun onClearGroups(vararg groups: FragmentGroup) {
        if (!canAct || groups.isEmpty()) return
        val keys = groups.map { it.medusaKey }
        val label = if (groups.size > 1) "Cleared ${groups.joinToString(" + ") { it.badgeLabel }}" else "Cleared Group ${groups.first().badgeLabel}"
        val call = if (groups.size > 1) "clearGroups(${keys.joinToString(",")})" else "clearGroup(\"${keys.first()}\")"

        val beforeCount = tracker.stackDepth(currentTabIndex)
        executeStep(label, call) {
            if (keys.size == 1) navigator.clearGroup(keys.first())
            else navigator.clearGroups(*keys.toTypedArray())
        }
        val removed = beforeCount - tracker.stackDepth(currentTabIndex)
        if (removed == 0) {
            showToast(R.string.pg_toast_no_group_cards)
        } else {
            showToast(resources.getQuantityString(R.plurals.pg_toast_cleared_cards, removed, removed))
        }
    }

    override fun onRecreateActivity() {
        if (!canAct) return
        recreating = true
        recreate()
    }

    override fun onResetCurrentTab() {
        if (!canAct) return
        val replace = replaceRootOnReset
        val action = if (replace) "Reset tab (new root)" else "Reset tab (kept root)"
        executeStep(action, "resetCurrentTab($replace)") {
            navigator.resetCurrentTab(resetRootFragment = replace)
        }
    }

    // ==================== INTERNAL HELPERS ====================

    private fun selectScenario(target: PlaygroundScenario) {
        if (!canAct) return
        if (overlayStage.isActive && target != PlaygroundScenario.OVERLAY) {
            dismissOverlay("Dismiss overlay")
        }
        scenario = target
        render()
    }

    private fun startNewPage(group: FragmentGroup?) {
        val tab = PlaygroundCatalog.tabs[currentTabIndex]
        val depth = tracker.stackDepth(currentTabIndex)
        val (title, emoji) = if (group != null) {
            group.pageTitle to group.emoji
        } else {
            tab.pages[(depth - 1).coerceAtLeast(0) % tab.pages.size]
        }
        val card = tracker.allocateCard(
            tabIndex = currentTabIndex,
            title = title,
            emoji = emoji,
            group = group,
        )
        tracker.pushToTabStack(currentTabIndex, card.instanceId)
        val fragment = PlaygroundFragment.newInstance(card)
        if (group != null) {
            navigator.start(fragment, group.medusaKey)
        } else {
            navigator.start(fragment)
        }
    }

    private fun handleBack(finishAtRoot: Boolean) {
        if (!canAct) return
        when {
            overlayStage == OverlayStage.RETURNING -> onCancelOverlayReturn()
            overlayStage.isActive -> dismissOverlay("Dismissed overlay")
            navigator.canGoBack() -> {
                val depthBefore = tracker.stackDepth(currentTabIndex)
                val poppedId = tracker.stackForTab(currentTabIndex).lastOrNull()
                executeStep(
                    action = if (depthBefore > 1) "Back from #$poppedId" else "Back to previous tab",
                    medusaCall = "goBack()",
                ) {
                    if (depthBefore > 1) tracker.popTopOfTab(currentTabIndex)
                    else tracker.popTabFromHistory()
                    navigator.goBack()
                }
            }
            finishAtRoot -> finish()
        }
    }

    private fun dismissOverlay(label: String) {
        if (!canAct) return
        executeStep(label, "goBack()") {
            overlayStage = OverlayStage.IDLE
            overlaySourceId = null
            tracker.popTopOfTab(currentTabIndex)
            navigator.goBack()
        }
    }

    private fun createRootFragment(tabIndex: Int): PlaygroundFragment {
        val tab = PlaygroundCatalog.tabs[tabIndex]
        val card = tracker.allocateCard(
            tabIndex = tabIndex,
            title = tab.name,
            emoji = tab.emoji,
            isRoot = true,
        )
        tracker.pushToTabStack(tabIndex, card.instanceId)
        return PlaygroundFragment.newInstance(card)
    }

    private fun executeStep(action: String, medusaCall: String, block: () -> Unit) {
        block()
        supportFragmentManager.executePendingTransactions()
        tracker.syncFromFragmentManager(supportFragmentManager)
        tracker.commitTimelineStep(action, medusaCall)
        render()
    }

    private fun render() {
        tracker.syncFromFragmentManager(supportFragmentManager)
        val preloadedFrag = findStagedPreloadedFragment()
        val stagedCard = tracker.preloadedCardId?.let { tracker.card(it) }?.takeIf { preloadedFrag != null }
        val stacksByTab = PlaygroundCatalog.tabs.indices.map { idx ->
            tracker.stackForTab(idx).mapNotNull { id -> tracker.card(id) }
        }
        renderer.render(
            PlaygroundViewRenderer.RenderState(
                mode = mode,
                scenario = scenario,
                currentTabIndex = currentTabIndex,
                activityNumber = tracker.activityNumber,
                canAct = canAct,
                backEnabled = canAct && (overlayStage.isActive || navigator.canGoBack()),
                overlayStage = overlayStage,
                replaceRootOnReset = replaceRootOnReset,
                stagedPreloadCard = stagedCard,
                latestTimelineStep = tracker.timeline.firstOrNull(),
                tabHistory = tracker.tabHistory,
                stacksByTab = stacksByTab,
            ),
        )
    }

    @Suppress("DEPRECATION")
    private fun configureLightStatusBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
    }

    private fun currentFragment(): PlaygroundFragment? =
        navigator.getCurrentFragment() as? PlaygroundFragment

    private fun findStagedPreloadedFragment(): PlaygroundFragment? =
        supportFragmentManager.findFragmentByTag(tracker.currentPreloadTag) as? PlaygroundFragment

    private fun showToast(@StringRes messageRes: Int) = showToast(getString(messageRes))

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun <T : Enum<T>> readEnum(key: String, saved: Bundle?, values: List<T>): T? {
        val raw = saved?.getString(key) ?: intent.getStringExtra(key) ?: return null
        return values.firstOrNull { it.name == raw }
    }

    companion object {
        const val KEY_MODE = "pg.mode"
        const val KEY_SCENARIO = "pg.scenario"
        private const val KEY_OVERLAY_STAGE = "pg.overlay.stage"
        private const val KEY_OVERLAY_SOURCE = "pg.overlay.source"
        private const val KEY_REPLACE_ROOT = "pg.replace.root"
        private const val KEY_STACK_TAGS_PREFIX = "pg.stack.tags."
        private const val KEY_TAB_HISTORY = "pg.tab.history"
    }
}
