package com.trendyol.medusa.playground

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.FragmentManager
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.trendyol.medusa.R

class PlaygroundSheets(private val context: Context) {

    private var activeDialog: BottomSheetDialog? = null

    fun dismissActive() {
        activeDialog?.dismiss()
        activeDialog = null
    }

    fun showScenarioPicker(
        current: PlaygroundScenario,
        onSelect: (PlaygroundScenario) -> Unit,
        onOpenClassicSample: () -> Unit,
    ) {
        val (dialog, container) = createSheet(context.getString(R.string.pg_sheet_scenarios))
        val dp = { v: Float -> PlaygroundStyle.dp(context, v) }

        PlaygroundScenario.entries.forEach { scenario ->
            val row = buildOptionRow(
                icon = scenario.icon,
                title = scenario.title,
                subtitle = scenario.description,
                selected = scenario == current,
            ) {
                dialog.dismiss()
                onSelect(scenario)
            }
            container.addView(row, marginBottomParams(dp(8f)))
        }

        val divider = View(context).apply {
            setBackgroundColor(PlaygroundStyle.color(context, R.color.pg_separator))
        }
        container.addView(
            divider,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1f)).apply {
                topMargin = dp(4f)
                bottomMargin = dp(12f)
            },
        )

        val classicRow = buildOptionRow(
            icon = "🧪",
            title = context.getString(R.string.pg_sheet_classic_title),
            subtitle = context.getString(R.string.pg_sheet_classic_desc),
            selected = false,
        ) {
            dialog.dismiss()
            onOpenClassicSample()
        }
        container.addView(classicRow)

        dialog.show()
    }

    fun showCardInspector(
        card: TrackedCard,
        fragmentManager: FragmentManager,
    ) {
        val (dialog, container) = createSheet("${card.emoji} ${card.title} #${card.instanceId}")
        val dp = { v: Float -> PlaygroundStyle.dp(context, v) }

        val live = fragmentManager.fragments
            .filterIsInstance<PlaygroundFragment>()
            .firstOrNull { it.instanceId == card.instanceId }
            ?: card.tag?.let { fragmentManager.findFragmentByTag(it) as? PlaygroundFragment }

        val cardBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = PlaygroundStyle.rounded(context, R.color.pg_surface, 18f)
            setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
        }

        val explanationRes = when (card.visualState) {
            FragmentVisualState.RESUMED -> R.string.pg_explain_resumed
            FragmentVisualState.HIDDEN -> R.string.pg_explain_hidden
            FragmentVisualState.DETACHED -> R.string.pg_explain_detached
            FragmentVisualState.STARTED -> R.string.pg_explain_started
            FragmentVisualState.PRELOADED -> R.string.pg_explain_preloaded
            FragmentVisualState.DESTROYED -> R.string.pg_explain_destroyed
        }

        val descView = TextView(context).apply {
            text = context.getString(explanationRes)
            setTextColor(PlaygroundStyle.color(context, R.color.pg_label_secondary))
            textSize = 13f
            setLineSpacing(dp(2f).toFloat(), 1f)
        }
        cardBox.addView(descView, marginBottomParams(dp(10f)))

        val factsScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
        }
        val factsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val viewCount = card.viewCreateCount.coerceAtLeast(1)
        val liveState = live?.lifecycle?.currentState?.name ?: "DESTROYED"
        val viewVis = when (live?.view?.visibility) {
            View.VISIBLE -> "VISIBLE"
            View.GONE -> "GONE"
            View.INVISIBLE -> "INVISIBLE"
            else -> "none"
        }
        val facts = listOf(
            "state=$liveState",
            "View #$viewCount",
            "view=$viewVis",
            "hidden=${live?.isHidden ?: false}",
            "detached=${live?.isDetached ?: false}",
        )
        facts.forEachIndexed { idx, fact ->
            val chip = TextView(context).apply {
                text = fact
                textSize = 10.5f
                typeface = Typeface.MONOSPACE
                setTextColor(PlaygroundStyle.color(context, R.color.pg_label_secondary))
                background = PlaygroundStyle.rounded(context, R.color.pg_canvas, 7f)
                setPadding(dp(7f), dp(3f), dp(7f), dp(3f))
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            if (idx > 0) lp.marginStart = dp(5f)
            factsRow.addView(chip, lp)
        }
        factsScroll.addView(factsRow)
        cardBox.addView(factsScroll, marginBottomParams(dp(12f)))

        val steps = listOf(
            context.getString(R.string.pg_ladder_attach) to "onAttach()",
            context.getString(R.string.pg_ladder_create) to "onCreate()",
            context.getString(R.string.pg_ladder_view, viewCount) to "onCreateView()",
            context.getString(R.string.pg_ladder_start) to "onStart() · STARTED",
            context.getString(R.string.pg_ladder_resume) to "onResume() · RESUMED",
        )

        val activeIndex = when {
            live == null -> -1
            live.isDetached || live.view == null -> 1
            live.lifecycle.currentState == androidx.lifecycle.Lifecycle.State.STARTED -> 3
            live.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) -> 4
            else -> 1
        }

        steps.forEachIndexed { index, (plain, api) ->
            val isCurrent = index == activeIndex
            val isReached = index < activeIndex
            val suffix = when {
                index == 4 && card.visualState == FragmentVisualState.HIDDEN ->
                    context.getString(R.string.pg_ladder_suffix_hidden)
                index == 4 && card.visualState == FragmentVisualState.PRELOADED ->
                    context.getString(R.string.pg_ladder_suffix_backstage)
                index == 1 && card.visualState == FragmentVisualState.DETACHED ->
                    context.getString(R.string.pg_ladder_suffix_freed)
                else -> ""
            }

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(11f), dp(9f), dp(11f), dp(9f))
                background = when {
                    isCurrent -> PlaygroundStyle.stackCardBackground(context, card.visualState)
                    isReached -> PlaygroundStyle.rounded(context, R.color.pg_surface, 11f, R.color.pg_separator, 1f)
                    else -> PlaygroundStyle.rounded(context, R.color.pg_surface_secondary, 11f)
                }
            }

            val textColor = when {
                isCurrent -> PlaygroundStyle.stateTextColor(context, card.visualState)
                isReached -> PlaygroundStyle.color(context, R.color.pg_label)
                else -> PlaygroundStyle.color(context, R.color.pg_label_tertiary)
            }

            val left = TextView(context).apply {
                text = context.getString(R.string.pg_ladder_row, if (index <= activeIndex) "●" else "○", plain, suffix)
                textSize = 12.5f
                setTextColor(textColor)
                if (isCurrent) setTypeface(null, Typeface.BOLD)
            }
            val right = TextView(context).apply {
                text = api
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setTextColor(textColor)
                alpha = 0.85f
            }

            row.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(right)
            cardBox.addView(row, marginBottomParams(if (index < steps.lastIndex) dp(6f) else 0))
        }

        container.addView(cardBox)
        dialog.show()
    }

    fun showTimeline(steps: List<TimelineStep>) {
        val (dialog, container) = createSheet(context.getString(R.string.pg_sheet_timeline))
        val dp = { v: Float -> PlaygroundStyle.dp(context, v) }

        steps.forEach { step ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = PlaygroundStyle.rounded(context, R.color.pg_surface, 15f)
                setPadding(dp(13f), dp(11f), dp(13f), dp(11f))
            }

            val topRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val actionView = TextView(context).apply {
                text = step.action
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(PlaygroundStyle.color(context, R.color.pg_label))
            }
            val metaView = TextView(context).apply {
                text = context.getString(R.string.pg_timeline_meta, step.stepNumber, step.medusaCall)
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setTextColor(PlaygroundStyle.color(context, R.color.pg_label_tertiary))
            }
            topRow.addView(actionView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            topRow.addView(metaView)
            card.addView(topRow, marginBottomParams(dp(7f)))

            step.events.forEachIndexed { idx, ev ->
                val (bg, fg) = PlaygroundStyle.toneColors(context, ev.tone)
                val pill = TextView(context).apply {
                    text = context.getString(R.string.pg_timeline_pill, ev.shortLabel, ev.apiDetail)
                    textSize = 11.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(fg)
                    background = PlaygroundStyle.roundedColor(context, bg, 8f)
                    setPadding(dp(9f), dp(4f), dp(9f), dp(4f))
                }
                card.addView(
                    pill,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        if (idx > 0) topMargin = dp(5f)
                    },
                )
            }

            container.addView(card, marginBottomParams(dp(8f)))
        }

        dialog.show()
    }

    private fun createSheet(title: String): Pair<BottomSheetDialog, LinearLayout> {
        dismissActive()
        val dialog = BottomSheetDialog(context)
        val view = LayoutInflater.from(context).inflate(R.layout.sheet_playground, FrameLayout(context), false)
        val root = view.findViewById<LinearLayout>(R.id.pg_sheet_root)
        val grabber = view.findViewById<View>(R.id.pg_sheet_grabber)
        val titleView = view.findViewById<TextView>(R.id.pg_sheet_title)
        val closeBtn = view.findViewById<TextView>(R.id.pg_sheet_close)
        val container = view.findViewById<LinearLayout>(R.id.pg_sheet_container)

        root.background = PlaygroundStyle.roundedTop(context, R.color.pg_canvas, 24f)
        grabber.background = PlaygroundStyle.rounded(context, R.color.pg_separator_strong, 99f)
        closeBtn.background = PlaygroundStyle.rounded(context, R.color.pg_segmented_bg, 99f)
        titleView.text = title
        closeBtn.setOnClickListener { dialog.dismiss() }

        dialog.setOnDismissListener {
            if (activeDialog === dialog) activeDialog = null
        }
        dialog.setContentView(view)
        activeDialog = dialog
        return dialog to container
    }

    private fun buildOptionRow(
        icon: String,
        title: String,
        subtitle: String,
        selected: Boolean,
        onClick: () -> Unit,
    ): LinearLayout {
        val dp = { v: Float -> PlaygroundStyle.dp(context, v) }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(dp(12f), dp(12f), dp(14f), dp(12f))
            background = if (selected) {
                PlaygroundStyle.rounded(context, R.color.pg_surface, 16f, R.color.pg_accent, 1.5f)
            } else {
                PlaygroundStyle.rounded(context, R.color.pg_surface, 16f)
            }

            val iconBox = TextView(context).apply {
                text = icon
                textSize = 20f
                gravity = Gravity.CENTER
                background = PlaygroundStyle.rounded(context, R.color.pg_canvas, 11f)
            }
            addView(iconBox, LinearLayout.LayoutParams(dp(40f), dp(40f)))

            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }
            val titleView = TextView(context).apply {
                text = title
                textSize = 14.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(PlaygroundStyle.color(context, R.color.pg_label))
            }
            val subView = TextView(context).apply {
                text = subtitle
                textSize = 12f
                setTextColor(PlaygroundStyle.color(context, R.color.pg_label_secondary))
            }
            textCol.addView(titleView)
            textCol.addView(subView)
            addView(
                textCol,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(12f)
                },
            )
            setOnClickListener { onClick() }
        }
    }

    private fun marginBottomParams(bottomPx: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = bottomPx
        }
}
