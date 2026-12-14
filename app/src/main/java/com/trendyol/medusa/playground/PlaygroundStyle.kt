package com.trendyol.medusa.playground

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import com.trendyol.medusa.R

object PlaygroundStyle {

    fun dp(context: Context, value: Float): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    fun color(context: Context, @ColorRes resId: Int): Int =
        ContextCompat.getColor(context, resId)

    fun rounded(
        context: Context,
        @ColorRes fillRes: Int,
        radiusDp: Float,
        @ColorRes strokeRes: Int? = null,
        strokeDp: Float = 1f,
        dashed: Boolean = false,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(context, radiusDp).toFloat()
        setColor(color(context, fillRes))
        if (strokeRes != null) {
            val width = dp(context, strokeDp)
            if (dashed) {
                setStroke(width, color(context, strokeRes), dp(context, 5f).toFloat(), dp(context, 3f).toFloat())
            } else {
                setStroke(width, color(context, strokeRes))
            }
        }
    }

    fun roundedTop(
        context: Context,
        @ColorRes fillRes: Int,
        topRadiusDp: Float,
        bottomRadiusDp: Float = 0f,
        @ColorRes strokeRes: Int? = null,
        strokeDp: Float = 1f,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        val top = dp(context, topRadiusDp).toFloat()
        val bottom = dp(context, bottomRadiusDp).toFloat()
        cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
        setColor(color(context, fillRes))
        if (strokeRes != null) {
            setStroke(dp(context, strokeDp), color(context, strokeRes))
        }
    }

    fun stackCardBackground(
        context: Context,
        state: FragmentVisualState,
    ): Drawable = when (state) {
        FragmentVisualState.RESUMED -> rounded(
            context, R.color.pg_green_tint, 11f, R.color.pg_green_border, 1.5f,
        )
        FragmentVisualState.HIDDEN -> rounded(
            context, R.color.pg_purple_tint, 11f, R.color.pg_purple_border, 1.5f,
        )
        FragmentVisualState.DETACHED -> rounded(
            context, R.color.pg_surface, 11f, R.color.pg_blue_border, 1.5f, dashed = true,
        )
        FragmentVisualState.STARTED -> rounded(
            context, R.color.pg_amber_tint, 11f, R.color.pg_amber_border, 1.5f,
        )
        FragmentVisualState.PRELOADED -> rounded(
            context, R.color.pg_teal_tint, 11f, R.color.pg_teal, 1.5f, dashed = true,
        )
        FragmentVisualState.DESTROYED -> rounded(
            context, R.color.pg_red_tint, 11f, R.color.pg_red, 1f,
        )
    }

    fun roundedColor(
        context: Context,
        fillColor: Int,
        radiusDp: Float,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(context, radiusDp).toFloat()
        setColor(fillColor)
    }

    fun stateTextColor(context: Context, state: FragmentVisualState): Int = when (state) {
        FragmentVisualState.RESUMED -> color(context, R.color.pg_green)
        FragmentVisualState.HIDDEN -> color(context, R.color.pg_purple)
        FragmentVisualState.DETACHED -> color(context, R.color.pg_blue)
        FragmentVisualState.STARTED -> color(context, R.color.pg_amber)
        FragmentVisualState.PRELOADED -> color(context, R.color.pg_teal)
        FragmentVisualState.DESTROYED -> color(context, R.color.pg_red)
    }

    fun toneColors(context: Context, tone: LifecycleTone): Pair<Int, Int> = when (tone) {
        LifecycleTone.LIVE -> color(context, R.color.pg_green_tint) to color(context, R.color.pg_green)
        LifecycleTone.HIDDEN -> color(context, R.color.pg_purple_tint) to color(context, R.color.pg_purple)
        LifecycleTone.DETACHED -> color(context, R.color.pg_blue_tint) to color(context, R.color.pg_blue)
        LifecycleTone.RETAINED -> color(context, R.color.pg_amber_tint) to color(context, R.color.pg_amber)
        LifecycleTone.PRELOAD -> color(context, R.color.pg_teal_tint) to color(context, R.color.pg_teal)
        LifecycleTone.DEAD -> color(context, R.color.pg_red_tint) to color(context, R.color.pg_red)
    }

    fun overlayCardBackground(context: Context): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(context, 18f).toFloat()
        setColor(Color.argb(245, 255, 255, 255))
        setStroke(dp(context, 1f), color(context, R.color.pg_separator_strong))
    }
}
