package com.kaptur.kokpit.ui.views

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.kaptur.kokpit.data.ThemePalette
import kotlin.math.roundToInt

object UiFactory {
    fun dp(ctx: Context, v: Float): Int =
        (v * ctx.resources.displayMetrics.density).roundToInt()

    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    fun blend(c1: Int, c2: Int, ratio: Float): Int {
        val r = ratio.coerceIn(0f, 1f)
        val inv = 1f - r
        return Color.argb(
            (Color.alpha(c1) * inv + Color.alpha(c2) * r).roundToInt(),
            (Color.red(c1) * inv + Color.red(c2) * r).roundToInt(),
            (Color.green(c1) * inv + Color.green(c2) * r).roundToInt(),
            (Color.blue(c1) * inv + Color.blue(c2) * r).roundToInt()
        )
    }

    /**
     * Luminous beveled metallic cockpit panel (matching Bakır mockup border sheen & inner glow)
     * Works dynamically across all 7 themes!
     */
    fun beveledPanelBg(
        ctx: Context,
        theme: ThemePalette,
        radiusDp: Float = 16f,
        strokeDp: Float = 1.6f,
        highlighted: Boolean = false,
        fillOverride: Int? = null
    ): Drawable {
        val rad = dp(ctx, radiusDp).toFloat()
        val strokePx = dp(ctx, strokeDp).coerceAtLeast(2)

        // Outer metallic rim gradient (bright highlight -> theme accent -> deep rim -> highlight)
        val outerBorder = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                if (highlighted) theme.accentBright else withAlpha(theme.accentBright, 220),
                withAlpha(theme.accent, if (highlighted) 255 else 210),
                withAlpha(blend(theme.accent, Color.BLACK, 0.52f), 200),
                withAlpha(theme.accent, 235)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = rad
        }

        // Inner obsidian smoked glass fill
        val baseFill = fillOverride ?: theme.cardBg
        val innerFill = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                blend(baseFill, theme.accent, if (highlighted) 0.16f else 0.06f),
                blend(baseFill, Color.BLACK, 0.25f)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = (rad - strokePx).coerceAtLeast(2f)
            setStroke(dp(ctx, 0.8f).coerceAtLeast(1), withAlpha(theme.accentBright, if (highlighted) 95 else 38))
        }

        return LayerDrawable(arrayOf(outerBorder, innerFill)).apply {
            setLayerInset(1, strokePx, strokePx, strokePx, strokePx)
        }
    }

    /**
     * Vertical sidebar pill frame with warm copper/accent inner glow
     */
    fun sidebarBg(ctx: Context, theme: ThemePalette, radiusDp: Float = 20f): Drawable =
        beveledPanelBg(
            ctx,
            theme,
            radiusDp = radiusDp,
            strokeDp = 1.6f,
            highlighted = false,
            fillOverride = withAlpha(blend(theme.bgTop, Color.BLACK, 0.35f), 240)
        )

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
        setStroke(dp(ctx, 1.3f).coerceAtLeast(1), strokeColor)
    }

    fun pillButton(
        ctx: Context,
        label: String,
        theme: ThemePalette,
        highlighted: Boolean = false,
        onClick: () -> Unit
    ): TextView = TextView(ctx).apply {
        text = label
        textSize = 12f
        gravity = Gravity.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setTextColor(if (highlighted) Color.BLACK else theme.textPrimary)
        setPadding(dp(ctx, 11f), dp(ctx, 6.5f), dp(ctx, 11f), dp(ctx, 6.5f))
        background = if (highlighted) {
            GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(theme.accentBright, theme.accent)
            ).apply {
                cornerRadius = dp(ctx, 20f).toFloat()
                setStroke(dp(ctx, 1.2f).coerceAtLeast(1), theme.accentBright)
            }
        } else {
            beveledPanelBg(ctx, theme, radiusDp = 20f, strokeDp = 1.2f, fillOverride = theme.cardBgAlt)
        }
        setOnClickListener { onClick() }
    }

    fun mediaPillButton(
        ctx: Context,
        iconRes: Int,
        label: String,
        theme: ThemePalette,
        highlighted: Boolean = false,
        onClick: () -> Unit
    ): TextView = pillButton(ctx, label, theme, highlighted, onClick).apply {
        val icon = ctx.getDrawable(iconRes)?.mutate()?.apply {
            setTint(if (highlighted) Color.BLACK else theme.accentBright)
        }
        compoundDrawablePadding = dp(ctx, 4f)
        setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null)
        contentDescription = label
    }

    fun roundIconBtn(
        ctx: Context,
        emoji: String,
        theme: ThemePalette,
        sizeDp: Float = 44f,
        highlighted: Boolean = false,
        onClick: () -> Unit
    ): TextView = TextView(ctx).apply {
        text = emoji
        textSize = 16f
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

    fun mediaIconButton(
        ctx: Context,
        iconRes: Int,
        theme: ThemePalette,
        contentDescription: String,
        sizeDp: Float = 42f,
        onClick: () -> Unit
    ): ImageButton = ImageButton(ctx).apply {
        val px = dp(ctx, sizeDp)
        layoutParams = LinearLayout.LayoutParams(px, px)
        scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
        setPadding(dp(ctx, 10f), dp(ctx, 10f), dp(ctx, 10f), dp(ctx, 10f))
        setImageResource(iconRes)
        imageTintList = ColorStateList.valueOf(theme.accentBright)
        background = RippleDrawable(
            ColorStateList.valueOf(withAlpha(theme.accentBright, 110)),
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(withAlpha(theme.cardBgAlt, 238))
                setStroke(dp(ctx, 1f), withAlpha(theme.accentBright, 130))
            },
            null
        )
        this.contentDescription = contentDescription
        isClickable = true
        isFocusable = true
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

    fun glowDividerH(ctx: Context, theme: ThemePalette): View = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 2.5f)).apply {
            val m = dp(ctx, 4f)
            setMargins(m, dp(ctx, 2f), m, dp(ctx, 2f))
        }
        background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.TRANSPARENT,
                withAlpha(theme.accent, 190),
                theme.accentBright,
                withAlpha(theme.accent, 190),
                Color.TRANSPARENT
            )
        ).apply {
            cornerRadius = dp(ctx, 2f).toFloat()
        }
    }
}
