package com.trendyol.medusa.playground

import androidx.annotation.ColorRes
import com.trendyol.medusa.R
import com.trendyol.medusalib.navigator.transaction.NavigatorTransaction

enum class PlaygroundMode(val transaction: NavigatorTransaction) {
    ATTACH_DETACH(NavigatorTransaction.ATTACH_DETACH),
    SHOW_HIDE(NavigatorTransaction.SHOW_HIDE),
}

enum class PlaygroundScenario(
    val icon: String,
    val title: String,
    val description: String,
) {
    TAB_STACKS("🗂️", "Tab Stacks", "Each tab keeps its own independent stack & back order"),
    DETACH_VS_HIDE("🎭", "Detach vs Hide", "See how View memory behaves when leaving a screen"),
    PRELOAD("⚡", "Preload Backstage", "Prepare a hidden screen early, reveal it instantly"),
    OVERLAY("🪟", "Retained Overlay", "Keep the previous screen alive behind a sheet/overlay"),
    GROUPS("🏷️", "Fragment Groups", "Tag multi-step flows and clear whole groups at once"),
    RESET_RECREATE("🔄", "Reset & Recreate", "Survive Activity recreation or reset tab stacks cleanly"),
}

enum class FragmentGroup(
    val medusaKey: String,
    val badgeLabel: String,
    val pageTitle: String,
    val emoji: String,
    @ColorRes val stripeColorRes: Int,
    @ColorRes val tintColorRes: Int,
    @ColorRes val textColorRes: Int,
) {
    A(
        medusaKey = "A",
        badgeLabel = "A",
        pageTitle = "Checkout",
        emoji = "💳",
        stripeColorRes = R.color.pg_group_a,
        tintColorRes = R.color.pg_group_a_tint,
        textColorRes = R.color.pg_group_a_text,
    ),
    B(
        medusaKey = "B",
        badgeLabel = "B",
        pageTitle = "Coupon",
        emoji = "🎟️",
        stripeColorRes = R.color.pg_group_b,
        tintColorRes = R.color.pg_group_b_tint,
        textColorRes = R.color.pg_group_b_text,
    );

    companion object {
        fun fromKey(key: String?): FragmentGroup? = entries.firstOrNull { it.medusaKey == key }
    }
}

sealed interface FragmentLifecycleEvent {
    data object OnAttach : FragmentLifecycleEvent
    data object OnCreate : FragmentLifecycleEvent
    data object OnCreateView : FragmentLifecycleEvent
    data object OnStart : FragmentLifecycleEvent
    data object OnResume : FragmentLifecycleEvent
    data object OnPause : FragmentLifecycleEvent
    data object OnStop : FragmentLifecycleEvent
    data object OnDestroyView : FragmentLifecycleEvent
    data object OnDestroy : FragmentLifecycleEvent
    data class OnHiddenChanged(val hidden: Boolean) : FragmentLifecycleEvent
    data class OnRetainedAsBackground(val retained: Boolean) : FragmentLifecycleEvent
}

/**
 * Decouples [PlaygroundFragment] from any concrete Activity implementation.
 */
interface PlaygroundFragmentHost {
    fun onFragmentLifecycleEvent(fragment: PlaygroundFragment, event: FragmentLifecycleEvent)
    fun getViewCreateCount(instanceId: Int): Int
    fun onInspectCardRequested(instanceId: Int)
}

enum class OverlayStage {
    IDLE,
    OPEN,
    COVERED,
    RETURNING,
    CANCELLED,
    RESTORED;

    val isActive: Boolean get() = this != IDLE
}

enum class FragmentVisualState {
    RESUMED,
    STARTED,
    HIDDEN,
    DETACHED,
    PRELOADED,
    DESTROYED,
}

enum class LifecycleTone {
    LIVE,
    HIDDEN,
    DETACHED,
    RETAINED,
    PRELOAD,
    DEAD,
}

data class LifecycleEventPill(
    val tone: LifecycleTone,
    val shortLabel: String,
    val apiDetail: String,
)

data class TimelineStep(
    val stepNumber: Int,
    val action: String,
    val medusaCall: String,
    val events: List<LifecycleEventPill>,
)

data class PlaygroundTab(
    val index: Int,
    val name: String,
    val emoji: String,
    val pages: List<Pair<String, String>>,
)

data class TrackedCard(
    val instanceId: Int,
    val tag: String? = null,
    val tabIndex: Int,
    val title: String,
    val emoji: String,
    val isRoot: Boolean = false,
    val group: FragmentGroup? = null,
    val isOverlay: Boolean = false,
    val fromPreload: Boolean = false,
    val viewCreateCount: Int = 0,
    val visualState: FragmentVisualState = FragmentVisualState.RESUMED,
    val retainedAsBackground: Boolean = false,
)

object PlaygroundCatalog {
    val tabs: List<PlaygroundTab> = listOf(
        PlaygroundTab(
            index = 0,
            name = "Home",
            emoji = "🏠",
            pages = listOf(
                "Electronics" to "✨",
                "Headphones" to "🎧",
                "Reviews" to "⭐",
                "Seller" to "🏪",
                "Deals" to "🔥",
            ),
        ),
        PlaygroundTab(
            index = 1,
            name = "Explore",
            emoji = "🔍",
            pages = listOf(
                "Sneakers" to "👟",
                "Red Edition" to "🔥",
                "Size Guide" to "📏",
                "Similar" to "✨",
                "Brand" to "🏷️",
            ),
        ),
        PlaygroundTab(
            index = 2,
            name = "Cart",
            emoji = "🛍️",
            pages = listOf(
                "Address" to "📍",
                "Shipping" to "📦",
                "Payment" to "💳",
                "Confirm" to "✅",
                "Receipt" to "🧾",
            ),
        ),
    )

    const val PRELOAD_TAG_PREFIX = "playground.preloaded."
}
