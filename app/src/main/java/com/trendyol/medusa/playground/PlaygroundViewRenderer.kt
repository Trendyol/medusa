package com.trendyol.medusa.playground

import android.app.Activity
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.ViewCompat
import com.trendyol.medusa.R
import java.util.Locale

/**
 * Dedicated view renderer for [MedusaPlaygroundActivity], separating UI construction and
 * styling from Activity lifecycle and Medusa navigation orchestration.
 */
internal class PlaygroundViewRenderer(
    private val activity: Activity,
    private val callbacks: Callbacks,
) {

    interface Callbacks {
        fun onScenarioMenuClicked()
        fun onModeSelected(mode: PlaygroundMode)
        fun onBackClicked()
        fun onTimelineClicked()
        fun onReplaceRootChanged(replace: Boolean)
        fun onTabClicked(tabIndex: Int)
        fun onCardClicked(instanceId: Int)
        fun onPushNextPage(group: FragmentGroup?)
        fun onStagePreload()
        fun onRevealPreload(withFallback: Boolean)
        fun onOpenOverlay()
        fun onCoverOverlay()
        fun onBeginOverlayReturn()
        fun onFinishOverlayReturn()
        fun onCancelOverlayReturn()
        fun onClearGroups(vararg groups: FragmentGroup)
        fun onRecreateActivity()
        fun onResetCurrentTab()
    }

    data class RenderState(
        val mode: PlaygroundMode,
        val scenario: PlaygroundScenario,
        val currentTabIndex: Int,
        val activityNumber: Int,
        val canAct: Boolean,
        val backEnabled: Boolean,
        val overlayStage: OverlayStage,
        val replaceRootOnReset: Boolean,
        val stagedPreloadCard: TrackedCard?,
        val latestTimelineStep: TimelineStep?,
        val tabHistory: List<Int>,
        val stacksByTab: List<List<TrackedCard>>,
    )

    private val rootView: View = activity.findViewById(R.id.pg_root)
    private val topBar: View = activity.findViewById(R.id.pg_top_bar)
    private val tabBar: View = activity.findViewById(R.id.pg_tab_bar)

    private val scenarioTrigger: View = activity.findViewById(R.id.pg_scenario_trigger)
    private val scenarioIcon: TextView = activity.findViewById(R.id.pg_scenario_icon)
    private val scenarioLabel: TextView = activity.findViewById(R.id.pg_scenario_label)
    private val modeSegmented: View = activity.findViewById(R.id.pg_mode_segmented)
    private val modeDetachBtn: TextView = activity.findViewById(R.id.pg_mode_detach)
    private val modeHideBtn: TextView = activity.findViewById(R.id.pg_mode_hide)

    private val screenCard: View = activity.findViewById(R.id.pg_screen_card)
    private val backBtn: TextView = activity.findViewById(R.id.pg_back_button)
    private val crumbView: TextView = activity.findViewById(R.id.pg_crumb)
    private val activityPill: TextView = activity.findViewById(R.id.pg_activity_pill)

    private val backstageCard: LinearLayout = activity.findViewById(R.id.pg_backstage_card)
    private val backstageLabel: TextView = activity.findViewById(R.id.pg_backstage_label)
    private val backstageEmoji: TextView = activity.findViewById(R.id.pg_backstage_emoji)
    private val backstageName: TextView = activity.findViewById(R.id.pg_backstage_name)
    private val backstagePill: TextView = activity.findViewById(R.id.pg_backstage_pill)

    private val modeBanner: TextView = activity.findViewById(R.id.pg_mode_banner)
    private val replaceRootRow: View = activity.findViewById(R.id.pg_replace_root_row)
    private val replaceRootSwitch: SwitchCompat = activity.findViewById(R.id.pg_replace_root_switch)
    private val actionsContainer: LinearLayout = activity.findViewById(R.id.pg_actions_row)

    private val lifecycleTicker: View = activity.findViewById(R.id.pg_lifecycle_ticker)
    private val tickerPills: LinearLayout = activity.findViewById(R.id.pg_ticker_pills)
    private val backOrderView: TextView = activity.findViewById(R.id.pg_back_order)
    private val stackCols: List<LinearLayout> = listOf(
        activity.findViewById(R.id.pg_stack_col_0),
        activity.findViewById(R.id.pg_stack_col_1),
        activity.findViewById(R.id.pg_stack_col_2),
    )

    private val tabContainers: List<View> = listOf(
        activity.findViewById(R.id.pg_tab_0),
        activity.findViewById(R.id.pg_tab_1),
        activity.findViewById(R.id.pg_tab_2),
    )
    private val tabLabels: List<TextView> = listOf(
        activity.findViewById(R.id.pg_tab_0_label),
        activity.findViewById(R.id.pg_tab_1_label),
        activity.findViewById(R.id.pg_tab_2_label),
    )
    private val tabBadges: List<TextView> = listOf(
        activity.findViewById(R.id.pg_tab_0_badge),
        activity.findViewById(R.id.pg_tab_1_badge),
        activity.findViewById(R.id.pg_tab_2_badge),
    )

    init {
        applyStaticStyling()
        applyEdgeToEdgeInsets()
        bindListeners()
    }

    fun render(state: RenderState) {
        renderTopBar(state)
        renderScreenCardChrome(state)
        renderScenarioActions(state)
        renderTicker(state.latestTimelineStep)
        renderStacks(state)
        renderBottomTabs(state)
    }

    private fun renderTopBar(state: RenderState) {
        scenarioIcon.text = state.scenario.icon
        scenarioLabel.text = state.scenario.title

        val isDetach = state.mode == PlaygroundMode.ATTACH_DETACH
        modeDetachBtn.background = if (isDetach) PlaygroundStyle.rounded(activity, R.color.pg_surface, 7f) else null
        modeDetachBtn.setTextColor(
            PlaygroundStyle.color(activity, if (isDetach) R.color.pg_label else R.color.pg_label_secondary),
        )
        modeHideBtn.background = if (!isDetach) PlaygroundStyle.rounded(activity, R.color.pg_surface, 7f) else null
        modeHideBtn.setTextColor(
            PlaygroundStyle.color(activity, if (!isDetach) R.color.pg_label else R.color.pg_label_secondary),
        )
    }

    private fun renderScreenCardChrome(state: RenderState) {
        val tab = PlaygroundCatalog.tabs[state.currentTabIndex]
        val depth = state.stacksByTab[state.currentTabIndex].size.coerceAtLeast(1)

        backBtn.isEnabled = state.backEnabled
        backBtn.alpha = if (state.backEnabled) 1f else 0.28f
        crumbView.text = activity.getString(R.string.pg_crumb, tab.name, depth)

        // Show Activity #N only when relevant (Reset & Recreate or after a real recreation)
        val showActivityBadge = state.scenario == PlaygroundScenario.RESET_RECREATE || state.activityNumber > 1
        activityPill.visibility = if (showActivityBadge) View.VISIBLE else View.INVISIBLE
        activityPill.text = activity.getString(R.string.pg_activity_badge, state.activityNumber)

        // Mode insight banner (Detach vs Hide scenario)
        if (state.scenario == PlaygroundScenario.DETACH_VS_HIDE) {
            modeBanner.visibility = View.VISIBLE
            val isDetach = state.mode == PlaygroundMode.ATTACH_DETACH
            modeBanner.text = activity.getString(
                if (isDetach) R.string.pg_mode_banner_detach else R.string.pg_mode_banner_hide,
            )
            modeBanner.setTextColor(PlaygroundStyle.color(activity, if (isDetach) R.color.pg_blue else R.color.pg_purple))
            modeBanner.background = PlaygroundStyle.rounded(
                activity,
                if (isDetach) R.color.pg_blue_tint else R.color.pg_purple_tint,
                12f,
            )
        } else {
            modeBanner.visibility = View.GONE
        }

        // Backstage slot (Preload scenario)
        if (state.scenario == PlaygroundScenario.PRELOAD) {
            backstageCard.visibility = View.VISIBLE
            val preloadedCard = state.stagedPreloadCard
            if (preloadedCard != null) {
                backstageCard.background = PlaygroundStyle.rounded(
                    activity, R.color.pg_teal_tint, 18f, R.color.pg_teal, 1.5f, dashed = true,
                )
                backstageLabel.setTextColor(PlaygroundStyle.color(activity, R.color.pg_teal))
                backstageEmoji.text = preloadedCard.emoji
                backstageEmoji.alpha = 1f
                backstageName.text = activity.getString(R.string.pg_title_with_id, preloadedCard.title, preloadedCard.instanceId)
                backstageName.setTextColor(PlaygroundStyle.color(activity, R.color.pg_label))
                backstagePill.visibility = View.VISIBLE
                backstagePill.background = PlaygroundStyle.rounded(activity, R.color.pg_surface, 99f)
            } else {
                backstageCard.background = PlaygroundStyle.rounded(
                    activity, R.color.pg_surface_secondary, 18f, R.color.pg_separator_strong, 1.5f, dashed = true,
                )
                backstageLabel.setTextColor(PlaygroundStyle.color(activity, R.color.pg_label_tertiary))
                backstageEmoji.text = "🎭"
                backstageEmoji.alpha = 0.35f
                backstageName.text = activity.getString(R.string.pg_backstage_empty)
                backstageName.setTextColor(PlaygroundStyle.color(activity, R.color.pg_label_tertiary))
                backstagePill.visibility = View.GONE
            }
        } else {
            backstageCard.visibility = View.GONE
        }

        replaceRootRow.visibility = if (state.scenario == PlaygroundScenario.RESET_RECREATE) View.VISIBLE else View.GONE
        if (replaceRootSwitch.isChecked != state.replaceRootOnReset) {
            replaceRootSwitch.isChecked = state.replaceRootOnReset
        }
    }

    private fun renderScenarioActions(state: RenderState) {
        actionsContainer.removeAllViews()
        when (state.scenario) {
            PlaygroundScenario.TAB_STACKS,
            PlaygroundScenario.DETACH_VS_HIDE,
            -> {
                addActionRow(
                    ActionSpec(activity.getString(R.string.pg_action_open_next), R.color.pg_accent, R.color.pg_surface, state.canAct) {
                        callbacks.onPushNextPage(null)
                    },
                )
            }

            PlaygroundScenario.PRELOAD -> {
                val staged = state.stagedPreloadCard
                if (staged != null) {
                    addActionRow(
                        ActionSpec(
                            activity.getString(R.string.pg_action_reveal_id, staged.instanceId),
                            R.color.pg_accent,
                            R.color.pg_surface,
                            state.canAct,
                        ) { callbacks.onRevealPreload(withFallback = false) },
                    )
                } else {
                    addActionRow(
                        ActionSpec(activity.getString(R.string.pg_action_preload), R.color.pg_accent, R.color.pg_surface, state.canAct) {
                            callbacks.onStagePreload()
                        },
                        ActionSpec(
                            activity.getString(R.string.pg_action_open_without_preload),
                            R.color.pg_canvas,
                            R.color.pg_label,
                            state.canAct,
                        ) { callbacks.onRevealPreload(withFallback = true) },
                    )
                }
            }

            PlaygroundScenario.OVERLAY -> {
                when (state.overlayStage) {
                    OverlayStage.IDLE -> addActionRow(
                        ActionSpec(activity.getString(R.string.pg_action_open_overlay), R.color.pg_accent, R.color.pg_surface, state.canAct) {
                            callbacks.onOpenOverlay()
                        },
                    )
                    OverlayStage.OPEN -> addActionRow(
                        ActionSpec(activity.getString(R.string.pg_action_cover_screen), R.color.pg_accent, R.color.pg_surface, state.canAct) {
                            callbacks.onCoverOverlay()
                        },
                    )
                    OverlayStage.COVERED,
                    OverlayStage.CANCELLED,
                    -> addActionRow(
                        ActionSpec(activity.getString(R.string.pg_action_begin_return), R.color.pg_accent, R.color.pg_surface, state.canAct) {
                            callbacks.onBeginOverlayReturn()
                        },
                    )
                    OverlayStage.RETURNING -> addActionRow(
                        ActionSpec(activity.getString(R.string.pg_action_finish_return), R.color.pg_accent, R.color.pg_surface, state.canAct) {
                            callbacks.onFinishOverlayReturn()
                        },
                        ActionSpec(activity.getString(R.string.pg_action_cancel_return), R.color.pg_red_tint, R.color.pg_red, state.canAct) {
                            callbacks.onCancelOverlayReturn()
                        },
                    )
                    OverlayStage.RESTORED -> addActionRow(
                        ActionSpec(activity.getString(R.string.pg_action_finish_return), R.color.pg_accent, R.color.pg_surface, state.canAct) {
                            callbacks.onFinishOverlayReturn()
                        },
                    )
                }
            }

            PlaygroundScenario.GROUPS -> {
                val activeCards = state.stacksByTab[state.currentTabIndex]
                val countA = activeCards.count { it.group == FragmentGroup.A }
                val countAll = activeCards.count { it.group != null }

                addActionRow(
                    ActionSpec(
                        activity.getString(R.string.pg_action_push_a),
                        FragmentGroup.A.tintColorRes,
                        FragmentGroup.A.textColorRes,
                        state.canAct,
                    ) { callbacks.onPushNextPage(FragmentGroup.A) },
                    ActionSpec(
                        activity.getString(R.string.pg_action_push_b),
                        FragmentGroup.B.tintColorRes,
                        FragmentGroup.B.textColorRes,
                        state.canAct,
                    ) { callbacks.onPushNextPage(FragmentGroup.B) },
                )
                addActionRow(
                    ActionSpec(
                        activity.getString(R.string.pg_action_clear_a, countA),
                        R.color.pg_red_tint,
                        R.color.pg_red,
                        state.canAct && countA > 0,
                    ) { callbacks.onClearGroups(FragmentGroup.A) },
                    ActionSpec(
                        activity.getString(R.string.pg_action_clear_all, countAll),
                        R.color.pg_canvas,
                        R.color.pg_label,
                        state.canAct && countAll > 0,
                    ) { callbacks.onClearGroups(FragmentGroup.A, FragmentGroup.B) },
                )
            }

            PlaygroundScenario.RESET_RECREATE -> {
                val canReset = state.canAct && (state.stacksByTab[state.currentTabIndex].size > 1 || state.replaceRootOnReset)
                addActionRow(
                    ActionSpec(activity.getString(R.string.pg_action_open_next), R.color.pg_accent, R.color.pg_surface, state.canAct) {
                        callbacks.onPushNextPage(null)
                    },
                )
                addActionRow(
                    ActionSpec(activity.getString(R.string.pg_action_recreate), R.color.pg_canvas, R.color.pg_label, state.canAct) {
                        callbacks.onRecreateActivity()
                    },
                    ActionSpec(activity.getString(R.string.pg_action_reset_tab), R.color.pg_red_tint, R.color.pg_red, canReset) {
                        callbacks.onResetCurrentTab()
                    },
                )
            }
        }
    }

    private data class ActionSpec(
        val text: String,
        @ColorRes val bgRes: Int,
        @ColorRes val fgRes: Int,
        val enabled: Boolean,
        val onClick: () -> Unit,
    )

    private fun addActionRow(vararg specs: ActionSpec) {
        val dp = { v: Float -> PlaygroundStyle.dp(activity, v) }
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
        }
        specs.forEachIndexed { idx, spec ->
            val btn = TextView(activity).apply {
                text = spec.text
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(PlaygroundStyle.color(activity, spec.fgRes))
                background = PlaygroundStyle.rounded(activity, spec.bgRes, 13f)
                isEnabled = spec.enabled
                alpha = if (spec.enabled) 1f else 0.36f
                setPadding(dp(8f), 0, dp(8f), 0)
                setOnClickListener { if (isEnabled) spec.onClick() }
            }
            val lp = LinearLayout.LayoutParams(0, dp(42f), 1f)
            if (idx > 0) lp.marginStart = dp(8f)
            row.addView(btn, lp)
        }
        val rowLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        if (actionsContainer.childCount > 0) rowLp.topMargin = dp(8f)
        actionsContainer.addView(row, rowLp)
    }

    private fun renderTicker(latest: TimelineStep?) {
        tickerPills.removeAllViews()
        if (latest == null) return
        val dp = { v: Float -> PlaygroundStyle.dp(activity, v) }

        latest.events.take(2).forEachIndexed { idx, ev ->
            if (idx > 0) {
                val arrow = TextView(activity).apply {
                    text = "→"
                    textSize = 11f
                    setTextColor(PlaygroundStyle.color(activity, R.color.pg_label_tertiary))
                }
                tickerPills.addView(
                    arrow,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginStart = dp(6f)
                        marginEnd = dp(6f)
                    },
                )
            }
            val (bg, fg) = PlaygroundStyle.toneColors(activity, ev.tone)
            val pill = TextView(activity).apply {
                text = ev.shortLabel
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTypeface(null, Typeface.BOLD)
                setTextColor(fg)
                background = PlaygroundStyle.roundedColor(activity, bg, 8f)
                setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
            }
            tickerPills.addView(
                pill,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
        }
    }

    private fun renderStacks(state: RenderState) {
        val dp = { v: Float -> PlaygroundStyle.dp(activity, v) }
        val backPath = state.tabHistory.joinToString(" › ") { PlaygroundCatalog.tabs[it].emoji }
        backOrderView.text = activity.getString(R.string.pg_back_order, backPath)

        stackCols.forEachIndexed { tabIndex, col ->
            col.removeAllViews()
            val isActive = tabIndex == state.currentTabIndex
            col.background = if (isActive) {
                PlaygroundStyle.roundedTop(activity, R.color.pg_surface, 18f, 10f, R.color.pg_accent_border, 1f)
            } else {
                PlaygroundStyle.roundedTop(activity, R.color.pg_surface_secondary, 18f, 10f)
            }

            val cards = state.stacksByTab[tabIndex]
            if (cards.isEmpty()) {
                val empty = TextView(activity).apply {
                    text = activity.getString(R.string.pg_empty_col)
                    textSize = 11.5f
                    gravity = Gravity.CENTER
                    setTextColor(PlaygroundStyle.color(activity, R.color.pg_label_tertiary))
                    setPadding(0, dp(20f), 0, dp(20f))
                }
                col.addView(empty, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            } else {
                cards.asReversed().forEachIndexed { idx, card ->
                    val row = buildMiniStackCard(card)
                    col.addView(
                        row,
                        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                            if (idx > 0) topMargin = dp(6f)
                        },
                    )
                }
            }
        }
    }

    private fun buildMiniStackCard(card: TrackedCard): LinearLayout {
        val dp = { v: Float -> PlaygroundStyle.dp(activity, v) }
        val textColor = PlaygroundStyle.stateTextColor(activity, card.visualState)

        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            background = PlaygroundStyle.stackCardBackground(activity, card.visualState)
            setPadding(dp(7f), dp(7f), dp(8f), dp(7f))

            card.group?.let { group ->
                val stripe = View(context).apply {
                    background = PlaygroundStyle.rounded(activity, group.stripeColorRes, 99f)
                }
                addView(
                    stripe,
                    LinearLayout.LayoutParams(dp(4f), dp(14f)).apply {
                        marginEnd = dp(6f)
                    },
                )
            }

            val nameView = TextView(context).apply {
                text = activity.getString(R.string.pg_emoji_title, card.emoji, card.title)
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTypeface(null, Typeface.BOLD)
                setTextColor(textColor)
            }
            val idView = TextView(context).apply {
                text = activity.getString(R.string.pg_id_format, card.instanceId)
                textSize = 10.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(textColor)
                alpha = 0.8f
            }

            addView(nameView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(
                idView,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = dp(4f)
                },
            )
            setOnClickListener { callbacks.onCardClicked(card.instanceId) }
        }
    }

    private fun renderBottomTabs(state: RenderState) {
        for (i in PlaygroundCatalog.tabs.indices) {
            val isActive = i == state.currentTabIndex
            tabLabels[i].setTextColor(
                PlaygroundStyle.color(activity, if (isActive) R.color.pg_accent else R.color.pg_label_tertiary),
            )
            val count = state.stacksByTab[i].size
            if (count > 1) {
                tabBadges[i].visibility = View.VISIBLE
                tabBadges[i].text = String.format(Locale.getDefault(), "%d", count)
                tabBadges[i].background = PlaygroundStyle.rounded(
                    activity,
                    if (isActive) R.color.pg_accent else R.color.pg_label_secondary,
                    99f,
                )
            } else {
                tabBadges[i].visibility = View.GONE
            }
        }
    }

    private fun bindListeners() {
        scenarioTrigger.setOnClickListener { callbacks.onScenarioMenuClicked() }
        modeDetachBtn.setOnClickListener { callbacks.onModeSelected(PlaygroundMode.ATTACH_DETACH) }
        modeHideBtn.setOnClickListener { callbacks.onModeSelected(PlaygroundMode.SHOW_HIDE) }
        backBtn.setOnClickListener { callbacks.onBackClicked() }
        lifecycleTicker.setOnClickListener { callbacks.onTimelineClicked() }
        replaceRootSwitch.setOnCheckedChangeListener { _, isChecked -> callbacks.onReplaceRootChanged(isChecked) }
        tabContainers.forEachIndexed { idx, tabView ->
            tabView.setOnClickListener { callbacks.onTabClicked(idx) }
        }
    }

    private fun applyStaticStyling() {
        scenarioTrigger.background = PlaygroundStyle.rounded(activity, R.color.pg_canvas, 99f)
        modeSegmented.background = PlaygroundStyle.rounded(activity, R.color.pg_segmented_bg, 10f)
        screenCard.background = PlaygroundStyle.rounded(activity, R.color.pg_surface, 24f)
        screenCard.elevation = PlaygroundStyle.dp(activity, 2f).toFloat()
        activityPill.background = PlaygroundStyle.rounded(activity, R.color.pg_canvas, 99f)
        lifecycleTicker.background = PlaygroundStyle.rounded(activity, R.color.pg_surface, 16f)
        lifecycleTicker.elevation = PlaygroundStyle.dp(activity, 1.5f).toFloat()
    }

    @Suppress("DEPRECATION")
    private fun applyEdgeToEdgeInsets() {
        val baseTopHeight = PlaygroundStyle.dp(activity, 56f)
        val baseTabHeight = PlaygroundStyle.dp(activity, 68f)
        val baseTabBottomPad = tabBar.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, insets ->
            val topInset = insets.systemWindowInsetTop
            val bottomInset = insets.systemWindowInsetBottom

            topBar.layoutParams = topBar.layoutParams.apply { height = baseTopHeight + topInset }
            topBar.setPadding(topBar.paddingLeft, topInset, topBar.paddingRight, topBar.paddingBottom)

            tabBar.layoutParams = tabBar.layoutParams.apply { height = baseTabHeight + bottomInset }
            tabBar.setPadding(tabBar.paddingLeft, tabBar.paddingTop, tabBar.paddingRight, baseTabBottomPad + bottomInset)
            insets
        }
    }
}
