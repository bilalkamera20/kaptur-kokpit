package com.kaptur.kokpit.ui.views

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.kaptur.kokpit.data.ThemePalette

object UiFactory {
    fun dp(ctx: Context, v: Float): Int =
        (v * ctx.resources.displayMetrics.density).toInt()

    fun glassCardBg(
        ctx: Context,
        fillColor: Int,
        strokeColor: Int,
        radiusDp: Float = 16f,
        strokeDp: Float = 1.2f
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(ctx, radiusDp).toFloat()
        setColor(fillColor)
        setStroke(dp(ctx, strokeDp).coerceAtLeast(1), strokeColor)
    }

    fun gradientCardBg(
        ctx: Context,
        topColor: Int,
        bottomColor: Int,
        strokeColor: Int,
        radiusDp: Float = 16f
    ): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(topColor, bottomColor)
    ).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(ctx, radiusDp).toFloat()
        setStroke(dp(ctx, 1.2f), strokeColor)
    }

    fun pillButton(
        ctx: Context,
        label: String,
        theme: ThemePalette,
        highlighted: Boolean = false,
        onClick: () -> Unit
    ): TextView = TextView(ctx).apply {
        text = label
        textSize = 12.5f
        gravity = Gravity.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        val buttonFill = if (highlighted) theme.accent else theme.cardBgAlt
        val preferredText = if (highlighted) contrastText(buttonFill) else theme.textPrimary
        setTextColor(if (contrastRatio(buttonFill, preferredText) >= 4.5) preferredText else contrastText(buttonFill))
        setPadding(dp(ctx, 12f), dp(ctx, 7f), dp(ctx, 12f), dp(ctx, 7f))
        background = glassCardBg(
            ctx,
            buttonFill,
            if (highlighted) theme.accent else theme.cardStroke,
            20f
        )
        setOnClickListener { onClick() }
    }


    private fun contrastText(background: Int): Int {
        val r = Color.red(background) / 255.0
        val g = Color.green(background) / 255.0
        val b = Color.blue(background) / 255.0
        val luminance = 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b)
        return if (luminance > 0.42) Color.BLACK else Color.WHITE
    }

    private fun contrastRatio(background: Int, foreground: Int): Double {
        fun lum(color: Int): Double {
            val r = linear(Color.red(color) / 255.0)
            val g = linear(Color.green(color) / 255.0)
            val b = linear(Color.blue(color) / 255.0)
            return 0.2126 * r + 0.7152 * g + 0.0722 * b
        }
        val a = lum(background)
        val b = lum(foreground)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }

    private fun linear(channel: Double): Double =
        if (channel <= 0.04045) channel / 12.92 else Math.pow((channel + 0.055) / 1.055, 2.4)

    fun roundIconBtn(
        ctx: Context,
        emoji: String,
        theme: ThemePalette,
        sizeDp: Float = 44f,
        highlighted: Boolean = false,
        onClick: () -> Unit
    ): TextView = TextView(ctx).apply {
        text = emoji
        textSize = 18f
        gravity = Gravity.CENTER
        setTextColor(theme.textPrimary)
        val px = dp(ctx, sizeDp)
        layoutParams = LinearLayout.LayoutParams(px, px)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (highlighted) theme.accentSoft else theme.cardBgAlt)
            setStroke(dp(ctx, 1.5f), if (highlighted) theme.accent else theme.cardStroke)
        }
        setOnClickListener { onClick() }
    }

    fun badge(ctx: Context, text: String, bg: Int, fg: Int): TextView = TextView(ctx).apply {
        this.text = text
        textSize = 10.5f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(fg)
        setPadding(dp(ctx, 8f), dp(ctx, 3f), dp(ctx, 8f), dp(ctx, 3f))
        background = GradientDrawable().apply {
            cornerRadius = dp(ctx, 12f).toFloat()
            setColor(bg)
        }
    }

    fun dividerH(ctx: Context, color: Int = Color.parseColor("#22FFFFFF")): View = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 1f))
        setBackgroundColor(color)
    }
}
