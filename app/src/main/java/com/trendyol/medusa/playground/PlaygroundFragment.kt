package com.trendyol.medusa.playground

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.trendyol.medusa.R
import com.trendyol.medusalib.navigator.Navigator

/**
 * Real Fragment managed by Medusa's MultipleStackNavigator.
 * Communicates with its host exclusively via [PlaygroundFragmentHost] using typed
 * [FragmentLifecycleEvent]s.
 */
class PlaygroundFragment :
    Fragment(),
    Navigator.KeepPreviousFragmentVisible,
    Navigator.OnRetainedAsBackgroundListener {

    val instanceId: Int get() = requireArguments().getInt(ARG_ID)
    val tabIndex: Int get() = requireArguments().getInt(ARG_TAB)
    val pageTitle: String get() = requireArguments().getString(ARG_TITLE).orEmpty()
    val pageEmoji: String get() = requireArguments().getString(ARG_EMOJI).orEmpty()
    val isRootPage: Boolean get() = requireArguments().getBoolean(ARG_IS_ROOT)
    val group: FragmentGroup? get() = FragmentGroup.fromKey(requireArguments().getString(ARG_GROUP))
    val isOverlayPage: Boolean get() = requireArguments().getBoolean(ARG_IS_OVERLAY)
    val isFromPreload: Boolean get() = requireArguments().getBoolean(ARG_FROM_PRELOAD)

    private var retainedBehind = false
    private var host: PlaygroundFragmentHost? = null

    override fun keepPreviousFragmentVisible(): Boolean = isOverlayPage

    override fun onRetainedAsBackground(retained: Boolean) {
        if (retainedBehind == retained) return
        retainedBehind = retained
        host?.onFragmentLifecycleEvent(this, FragmentLifecycleEvent.OnRetainedAsBackground(retained))
        refreshCardVisuals()
    }

    override fun onAttach(context: Context) {
        super.onAttach(context)
        host = context as? PlaygroundFragmentHost
        host?.onFragmentLifecycleEvent(this, FragmentLifecycleEvent.OnAttach)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        host?.onFragmentLifecycleEvent(this, FragmentLifecycleEvent.OnCreate)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        host?.onFragmentLifecycleEvent(this, FragmentLifecycleEvent.OnCreateView)
        return inflater.inflate(R.layout.fragment_playground_page, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = requireContext()
        val card = view.findViewById<LinearLayout>(R.id.pg_frag_card)
        val emojiView = view.findViewById<TextView>(R.id.pg_frag_emoji)
        val titleView = view.findViewById<TextView>(R.id.pg_frag_title)
        val idView = view.findViewById<TextView>(R.id.pg_frag_id)
        val subtitleView = view.findViewById<TextView>(R.id.pg_frag_subtitle)
        val groupView = view.findViewById<TextView>(R.id.pg_frag_group)

        emojiView.text = if (isFromPreload) "⚡" else pageEmoji
        emojiView.background = PlaygroundStyle.rounded(ctx, R.color.pg_surface, 14f, R.color.pg_separator, 1f)

        titleView.text = pageTitle
        idView.text = getString(R.string.pg_id_format, instanceId)
        idView.background = PlaygroundStyle.rounded(ctx, R.color.pg_segmented_bg, 6f)

        subtitleView.text = when {
            isOverlayPage -> getString(R.string.pg_overlay_layer)
            isRootPage -> getString(R.string.pg_root_screen)
            else -> getString(R.string.pg_pushed_page)
        }

        val activeGroup = group
        if (activeGroup != null) {
            groupView.visibility = View.VISIBLE
            groupView.text = getString(R.string.pg_group_badge, activeGroup.badgeLabel)
            groupView.setTextColor(PlaygroundStyle.color(ctx, activeGroup.textColorRes))
            groupView.background = PlaygroundStyle.rounded(ctx, activeGroup.tintColorRes, 6f)
        } else {
            groupView.visibility = View.GONE
        }

        if (isOverlayPage) {
            card.translationX = PlaygroundStyle.dp(ctx, 16f).toFloat()
            card.translationY = PlaygroundStyle.dp(ctx, 24f).toFloat()
            card.elevation = PlaygroundStyle.dp(ctx, 10f).toFloat()
            card.background = PlaygroundStyle.overlayCardBackground(ctx)
        } else {
            card.background = PlaygroundStyle.rounded(ctx, R.color.pg_surface_secondary, 18f, R.color.pg_separator, 1f)
        }

        card.setOnClickListener {
            host?.onInspectCardRequested(instanceId)
        }

        refreshCardVisuals()
    }

    override fun onStart() {
        super.onStart()
        host?.onFragmentLifecycleEvent(this, FragmentLifecycleEvent.OnStart)
        refreshCardVisuals()
    }

    override fun onResume() {
        super.onResume()
        host?.onFragmentLifecycleEvent(this, FragmentLifecycleEvent.OnResume)
        refreshCardVisuals()
    }

    override fun onPause() {
        super.onPause()
        host?.onFragmentLifecycleEvent(this, FragmentLifecycleEvent.OnPause)
        refreshCardVisuals()
    }

    override fun onStop() {
        super.onStop()
        host?.onFragmentLifecycleEvent(this, FragmentLifecycleEvent.OnStop)
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        host?.onFragmentLifecycleEvent(this, FragmentLifecycleEvent.OnHiddenChanged(hidden))
        refreshCardVisuals()
    }

    override fun onDestroyView() {
        host?.onFragmentLifecycleEvent(this, FragmentLifecycleEvent.OnDestroyView)
        super.onDestroyView()
    }

    override fun onDestroy() {
        host?.onFragmentLifecycleEvent(this, FragmentLifecycleEvent.OnDestroy)
        super.onDestroy()
    }

    override fun onDetach() {
        host = null
        super.onDetach()
    }

    fun applyOverlayStageVisual(stage: OverlayStage) {
        val ctx = context ?: return
        val card = view?.findViewById<View>(R.id.pg_frag_card) ?: return
        if (!isOverlayPage) return
        val (tx, ty, scale, alpha) = when (stage) {
            OverlayStage.COVERED,
            OverlayStage.CANCELLED,
            -> Quad(0f, 0f, 1f, 1f)
            OverlayStage.RETURNING -> Quad(
                PlaygroundStyle.dp(ctx, 18f).toFloat(),
                PlaygroundStyle.dp(ctx, 28f).toFloat(),
                0.95f,
                0.90f,
            )
            else -> Quad(
                PlaygroundStyle.dp(ctx, 16f).toFloat(),
                PlaygroundStyle.dp(ctx, 24f).toFloat(),
                1f,
                1f,
            )
        }
        card.animate()
            .translationX(tx)
            .translationY(ty)
            .scaleX(scale)
            .scaleY(scale)
            .alpha(alpha)
            .setDuration(220L)
            .start()
    }

    private data class Quad(val tx: Float, val ty: Float, val scale: Float, val alpha: Float)

    fun refreshCardVisuals() {
        val root = view ?: return
        val ctx = context ?: return
        val card = root.findViewById<LinearLayout>(R.id.pg_frag_card)
        val statePill = root.findViewById<TextView>(R.id.pg_frag_state_pill)
        val viewChip = root.findViewById<TextView>(R.id.pg_frag_view_chip)

        val viewCount = (host?.getViewCreateCount(instanceId) ?: 1).coerceAtLeast(1)

        viewChip.text = getString(R.string.pg_view_count, viewCount)
        if (viewCount > 1) {
            viewChip.setTextColor(PlaygroundStyle.color(ctx, R.color.pg_blue))
            viewChip.background = PlaygroundStyle.rounded(ctx, R.color.pg_blue_tint, 99f, R.color.pg_blue_border, 1f)
        } else {
            viewChip.setTextColor(PlaygroundStyle.color(ctx, R.color.pg_label_secondary))
            viewChip.background = PlaygroundStyle.rounded(ctx, R.color.pg_surface, 99f, R.color.pg_separator, 1f)
        }

        if (!isOverlayPage) {
            if (retainedBehind) {
                val isStarted = lifecycle.currentState == androidx.lifecycle.Lifecycle.State.STARTED
                card.background = PlaygroundStyle.rounded(ctx, R.color.pg_amber_tint, 18f, R.color.pg_amber_border, 1.5f)
                statePill.text = getString(if (isStarted) R.string.pg_state_started else R.string.pg_state_retained_resumed)
                statePill.setTextColor(PlaygroundStyle.color(ctx, R.color.pg_amber))
                statePill.background = PlaygroundStyle.rounded(ctx, R.color.pg_amber_tint, 99f)
                return
            } else {
                card.background = PlaygroundStyle.rounded(ctx, R.color.pg_surface_secondary, 18f, R.color.pg_separator, 1f)
            }
        }

        statePill.text = getString(R.string.pg_state_resumed)
        statePill.setTextColor(PlaygroundStyle.color(ctx, R.color.pg_green))
        statePill.background = PlaygroundStyle.rounded(ctx, R.color.pg_green_tint, 99f)
    }

    companion object {
        private const val ARG_ID = "pg.id"
        private const val ARG_TAB = "pg.tab"
        private const val ARG_TITLE = "pg.title"
        private const val ARG_EMOJI = "pg.emoji"
        private const val ARG_IS_ROOT = "pg.root"
        private const val ARG_GROUP = "pg.group"
        private const val ARG_IS_OVERLAY = "pg.overlay"
        private const val ARG_FROM_PRELOAD = "pg.preload"

        fun newInstance(card: TrackedCard): PlaygroundFragment = PlaygroundFragment().apply {
            arguments = Bundle().apply {
                putInt(ARG_ID, card.instanceId)
                putInt(ARG_TAB, card.tabIndex)
                putString(ARG_TITLE, card.title)
                putString(ARG_EMOJI, card.emoji)
                putBoolean(ARG_IS_ROOT, card.isRoot)
                putString(ARG_GROUP, card.group?.medusaKey)
                putBoolean(ARG_IS_OVERLAY, card.isOverlay)
                putBoolean(ARG_FROM_PRELOAD, card.fromPreload)
            }
        }
    }
}
