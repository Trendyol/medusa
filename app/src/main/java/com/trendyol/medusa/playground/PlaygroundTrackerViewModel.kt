package com.trendyol.medusa.playground

import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel

/**
 * Encapsulated state holder that survives Activity.recreate() so View counts, card IDs,
 * stack columns, and the Lifecycle Timeline reflect authentic Android Activity + Fragment
 * lifecycle transitions.
 */
class PlaygroundTrackerViewModel : ViewModel() {

    var activityNumber: Int = 0
        private set

    var preloadedCardId: Int? = null
        private set

    private var preloadTagSequence: Int = 1
    private var nextInstanceId: Int = 1
    private var nextStepNumber: Int = 1

    private val _cardsById: MutableMap<Int, TrackedCard> = linkedMapOf()
    private val _tabStacks: Array<MutableList<Int>> = Array(PlaygroundCatalog.tabs.size) { mutableListOf() }
    private val _tabHistory: MutableList<Int> = mutableListOf(0)
    private val _timeline: MutableList<TimelineStep> = mutableListOf()
    private val pendingEvents: MutableList<LifecycleEventPill> = mutableListOf()

    val currentPreloadTag: String get() = "${PlaygroundCatalog.PRELOAD_TAG_PREFIX}$preloadTagSequence"
    val hasTrackedCards: Boolean get() = _cardsById.isNotEmpty()
    val tabHistory: List<Int> get() = _tabHistory.toList()
    val timeline: List<TimelineStep> get() = _timeline.toList()

    fun card(instanceId: Int): TrackedCard? = _cardsById[instanceId]

    fun stackForTab(tabIndex: Int): List<Int> =
        if (tabIndex in _tabStacks.indices) _tabStacks[tabIndex].toList() else emptyList()

    fun stackDepth(tabIndex: Int): Int =
        if (tabIndex in _tabStacks.indices) _tabStacks[tabIndex].size else 0

    fun onActivityCreated(): Int {
        activityNumber += 1
        return activityNumber
    }

    fun resetAll() {
        nextInstanceId = 1
        nextStepNumber = 1
        preloadTagSequence = 1
        _cardsById.clear()
        _tabStacks.forEach { it.clear() }
        _tabHistory.clear()
        _tabHistory.add(0)
        preloadedCardId = null
        _timeline.clear()
        pendingEvents.clear()
    }

    fun allocateCard(
        tabIndex: Int,
        title: String,
        emoji: String,
        isRoot: Boolean = false,
        group: FragmentGroup? = null,
        isOverlay: Boolean = false,
        fromPreload: Boolean = false,
        tag: String? = null,
    ): TrackedCard {
        val card = TrackedCard(
            instanceId = nextInstanceId++,
            tag = tag,
            tabIndex = tabIndex,
            title = title,
            emoji = emoji,
            isRoot = isRoot,
            group = group,
            isOverlay = isOverlay,
            fromPreload = fromPreload,
            visualState = if (fromPreload) FragmentVisualState.PRELOADED else FragmentVisualState.RESUMED,
        )
        _cardsById[card.instanceId] = card
        return card
    }

    fun stagePreloadCard(card: TrackedCard) {
        _cardsById[card.instanceId] = card.copy(
            tag = currentPreloadTag,
            visualState = FragmentVisualState.PRELOADED,
        )
        preloadedCardId = card.instanceId
    }

    fun promotePreloadedToTab(tabIndex: Int): Int? {
        val stagedId = preloadedCardId ?: return null
        preloadedCardId = null
        preloadTagSequence += 1
        updateCard(stagedId) { it.copy(tabIndex = tabIndex) }
        pushToTabStack(tabIndex, stagedId)
        return stagedId
    }

    fun registerFallbackInTab(tabIndex: Int, fallbackCard: TrackedCard, tagUsed: String) {
        preloadedCardId = null
        preloadTagSequence += 1
        updateCard(fallbackCard.instanceId) { it.copy(tag = tagUsed, tabIndex = tabIndex) }
        pushToTabStack(tabIndex, fallbackCard.instanceId)
    }

    fun discardCard(instanceId: Int) {
        _cardsById.remove(instanceId)
    }

    fun pushToTabStack(tabIndex: Int, instanceId: Int) {
        val stack = _tabStacks.getOrNull(tabIndex) ?: return
        if (!stack.contains(instanceId)) {
            stack.add(instanceId)
        }
    }

    fun moveTabToTop(tabIndex: Int) {
        _tabHistory.remove(tabIndex)
        _tabHistory.add(tabIndex)
    }

    fun popTopOfTab(tabIndex: Int): Int? {
        val stack = _tabStacks.getOrNull(tabIndex) ?: return null
        return if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) else null
    }

    fun popTabFromHistory() {
        if (_tabHistory.size > 1) {
            _tabHistory.removeAt(_tabHistory.lastIndex)
        }
    }

    fun recordLifecycleEvent(fragment: PlaygroundFragment, event: FragmentLifecycleEvent) {
        val card = ensureCardRegistered(fragment)
        when (event) {
            FragmentLifecycleEvent.OnAttach,
            FragmentLifecycleEvent.OnCreate,
            FragmentLifecycleEvent.OnStart,
            FragmentLifecycleEvent.OnPause,
            FragmentLifecycleEvent.OnStop,
            -> Unit

            FragmentLifecycleEvent.OnCreateView -> {
                updateCard(card.instanceId) { it.copy(viewCreateCount = it.viewCreateCount + 1) }
            }

            FragmentLifecycleEvent.OnResume -> {
                val updated = updateCard(card.instanceId) { current ->
                    val nextState = when {
                        fragment.isHidden && current.instanceId == preloadedCardId -> FragmentVisualState.PRELOADED
                        fragment.isHidden -> FragmentVisualState.HIDDEN
                        else -> FragmentVisualState.RESUMED
                    }
                    current.copy(visualState = nextState)
                } ?: return

                if (!fragment.isHidden) {
                    val label = if (updated.viewCreateCount > 1) {
                        "#${updated.instanceId} View #${updated.viewCreateCount}"
                    } else {
                        "#${updated.instanceId} On Screen"
                    }
                    val api = if (updated.viewCreateCount > 1) "onCreateView → onResume" else "onResume()"
                    addPendingEvent(LifecycleEventPill(LifecycleTone.LIVE, label, api))
                } else if (updated.instanceId == preloadedCardId) {
                    addPendingEvent(
                        LifecycleEventPill(LifecycleTone.PRELOAD, "#${updated.instanceId} Ready backstage", "add() + hide()"),
                    )
                }
            }

            is FragmentLifecycleEvent.OnHiddenChanged -> {
                if (event.hidden) {
                    if (card.instanceId == preloadedCardId) {
                        updateCard(card.instanceId) { it.copy(visualState = FragmentVisualState.PRELOADED) }
                    } else {
                        updateCard(card.instanceId) { it.copy(visualState = FragmentVisualState.HIDDEN) }
                        addPendingEvent(
                            LifecycleEventPill(LifecycleTone.HIDDEN, "#${card.instanceId} Hidden", "onHiddenChanged(true)"),
                        )
                    }
                } else {
                    val updated = updateCard(card.instanceId) { it.copy(visualState = FragmentVisualState.RESUMED) } ?: return
                    val label = if (updated.fromPreload) {
                        "#${updated.instanceId} Revealed instant"
                    } else {
                        "#${updated.instanceId} Resumed"
                    }
                    addPendingEvent(LifecycleEventPill(LifecycleTone.LIVE, label, "onHiddenChanged(false)"))
                }
            }

            FragmentLifecycleEvent.OnDestroyView -> {
                if (fragment.isRemoving) {
                    updateCard(card.instanceId) { it.copy(visualState = FragmentVisualState.DESTROYED) }
                } else {
                    updateCard(card.instanceId) { it.copy(visualState = FragmentVisualState.DETACHED) }
                    addPendingEvent(
                        LifecycleEventPill(LifecycleTone.DETACHED, "#${card.instanceId} View freed", "onDestroyView()"),
                    )
                }
            }

            FragmentLifecycleEvent.OnDestroy -> {
                updateCard(card.instanceId) { it.copy(visualState = FragmentVisualState.DESTROYED) }
                addPendingEvent(
                    LifecycleEventPill(LifecycleTone.DEAD, "#${card.instanceId} Destroyed", "onDestroyView → onDestroy"),
                )
            }

            is FragmentLifecycleEvent.OnRetainedAsBackground -> {
                if (event.retained) {
                    updateCard(card.instanceId) {
                        it.copy(retainedAsBackground = true, visualState = FragmentVisualState.STARTED)
                    }
                    addPendingEvent(
                        LifecycleEventPill(
                            LifecycleTone.RETAINED,
                            "#${card.instanceId} Kept behind",
                            "onRetainedAsBackground(true)",
                        ),
                    )
                } else {
                    updateCard(card.instanceId) { current ->
                        val nextState = if (!fragment.isHidden && !fragment.isDetached) {
                            FragmentVisualState.RESUMED
                        } else {
                            current.visualState
                        }
                        current.copy(retainedAsBackground = false, visualState = nextState)
                    }
                    addPendingEvent(
                        LifecycleEventPill(
                            LifecycleTone.LIVE,
                            "#${card.instanceId} Resumed",
                            "onRetainedAsBackground(false)",
                        ),
                    )
                }
            }
        }
    }

    fun clearPendingEvents() {
        pendingEvents.clear()
    }

    fun addManualEvent(pill: LifecycleEventPill) {
        addPendingEvent(pill)
    }

    fun commitTimelineStep(action: String, medusaCall: String) {
        val snapshot = pendingEvents.toList()
        pendingEvents.clear()
        val finalEvents = if (snapshot.isEmpty()) {
            listOf(LifecycleEventPill(LifecycleTone.LIVE, action, medusaCall))
        } else {
            snapshot
        }
        _timeline.add(
            0,
            TimelineStep(
                stepNumber = nextStepNumber++,
                action = action,
                medusaCall = medusaCall,
                events = finalEvents,
            ),
        )
        if (_timeline.size > MAX_TIMELINE_ENTRIES) {
            _timeline.removeAt(_timeline.lastIndex)
        }
    }

    fun exportStackTags(tabIndex: Int): ArrayList<String> = ArrayList(
        stackForTab(tabIndex).mapNotNull { id -> _cardsById[id]?.tag },
    )

    fun restoreFromSavedTags(
        fm: FragmentManager,
        tagsByTab: List<List<String>>,
        savedTabHistory: IntArray?,
    ) {
        if (savedTabHistory != null && savedTabHistory.isNotEmpty()) {
            _tabHistory.clear()
            savedTabHistory.forEach { _tabHistory.add(it) }
        }
        tagsByTab.forEachIndexed { tabIndex, tags ->
            tags.forEach { tag ->
                val live = fm.findFragmentByTag(tag) as? PlaygroundFragment ?: return@forEach
                val card = ensureCardRegistered(live)
                updateCard(card.instanceId) { it.copy(tabIndex = tabIndex) }
                pushToTabStack(tabIndex, card.instanceId)
            }
        }
    }

    /**
     * Reconciles each tracked card's visualState directly against Android's live FragmentManager
     * so the visual stack is always 100% truthful to actual Fragment state.
     */
    fun syncFromFragmentManager(fm: FragmentManager) {
        val activeFragments = fm.fragments.filterIsInstance<PlaygroundFragment>()
        val byId = activeFragments.associateBy { it.instanceId }

        activeFragments
            .sortedBy { it.instanceId }
            .forEach { live ->
                val card = ensureCardRegistered(live)
                val tag = live.tag.orEmpty()
                if (tag.startsWith(PlaygroundCatalog.PRELOAD_TAG_PREFIX) && live.isHidden && preloadedCardId == null) {
                    preloadedCardId = card.instanceId
                    tag.removePrefix(PlaygroundCatalog.PRELOAD_TAG_PREFIX).toIntOrNull()?.let { seq ->
                        if (seq >= preloadTagSequence) preloadTagSequence = seq
                    }
                }
                val isStagedPreload = card.instanceId == preloadedCardId && live.isHidden
                if (!isStagedPreload && card.tabIndex in _tabStacks.indices) {
                    val alreadyTracked = _tabStacks.any { it.contains(card.instanceId) }
                    if (!alreadyTracked) {
                        _tabStacks[card.tabIndex].add(card.instanceId)
                    }
                }
            }

        for (tabIndex in _tabStacks.indices) {
            _tabStacks[tabIndex].retainAll { id ->
                val card = _cardsById[id] ?: return@retainAll false
                val live = byId[id] ?: card.tag?.let { fm.findFragmentByTag(it) as? PlaygroundFragment }
                live != null
            }
        }

        _cardsById.keys.toList().forEach { id ->
            val card = _cardsById[id] ?: return@forEach
            val live = byId[id] ?: card.tag?.let { fm.findFragmentByTag(it) as? PlaygroundFragment }
            if (live == null) {
                _cardsById[id] = card.copy(visualState = FragmentVisualState.DESTROYED)
            } else {
                val resolvedState = when {
                    id == preloadedCardId && live.isHidden -> FragmentVisualState.PRELOADED
                    live.isDetached || live.view == null -> FragmentVisualState.DETACHED
                    live.isHidden -> FragmentVisualState.HIDDEN
                    card.retainedAsBackground || live.lifecycle.currentState == Lifecycle.State.STARTED ->
                        FragmentVisualState.STARTED
                    live.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ->
                        FragmentVisualState.RESUMED
                    else -> FragmentVisualState.STARTED
                }
                _cardsById[id] = card.copy(tag = live.tag, visualState = resolvedState)
            }
        }
    }

    private fun ensureCardRegistered(fragment: PlaygroundFragment): TrackedCard {
        val existing = _cardsById[fragment.instanceId]
        if (existing != null) {
            if (fragment.tag != null && existing.tag != fragment.tag) {
                val updated = existing.copy(tag = fragment.tag)
                _cardsById[fragment.instanceId] = updated
                return updated
            }
            return existing
        }
        if (fragment.instanceId >= nextInstanceId) {
            nextInstanceId = fragment.instanceId + 1
        }
        val created = TrackedCard(
            instanceId = fragment.instanceId,
            tag = fragment.tag,
            tabIndex = fragment.tabIndex,
            title = fragment.pageTitle,
            emoji = fragment.pageEmoji,
            isRoot = fragment.isRootPage,
            group = fragment.group,
            isOverlay = fragment.isOverlayPage,
            fromPreload = fragment.isFromPreload,
        )
        _cardsById[created.instanceId] = created
        return created
    }

    private inline fun updateCard(instanceId: Int, transform: (TrackedCard) -> TrackedCard): TrackedCard? {
        val current = _cardsById[instanceId] ?: return null
        val updated = transform(current)
        _cardsById[instanceId] = updated
        return updated
    }

    private fun addPendingEvent(pill: LifecycleEventPill) {
        if (pendingEvents.lastOrNull() != pill) {
            pendingEvents.add(pill)
        }
    }

    companion object {
        const val MAX_TIMELINE_ENTRIES = 60
    }
}
