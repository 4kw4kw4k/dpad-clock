package fr.brice.horlogedpad

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Palette sombre assortie à Midori / Mail D-pad. */
object Ui {
    val BG: Int = Color.parseColor("#101418")
    val PANEL: Int = Color.parseColor("#1E262C")
    val PANEL_SEL: Int = Color.parseColor("#23401A")
    val ACCENT: Int = Color.parseColor("#7AC74F")
    val TEXT: Int = Color.parseColor("#F2F5F0")
    val SECONDARY: Int = Color.parseColor("#9AA7B1")

    fun dp(ctx: Context, value: Int): Int =
        (value * ctx.resources.displayMetrics.density).toInt()

    fun panelBg(ctx: Context, selected: Boolean = false): GradientDrawable =
        GradientDrawable().apply {
            setColor(if (selected) PANEL_SEL else PANEL)
            cornerRadius = dp(ctx, 12).toFloat()
            if (selected) setStroke(dp(ctx, 3), ACCENT)
        }

    /** Fond de ligne focusable : cadre vert épais quand sélectionnée au D-pad. */
    fun focusBg(ctx: Context): StateListDrawable {
        val focused = GradientDrawable().apply {
            setColor(PANEL_SEL)
            cornerRadius = dp(ctx, 12).toFloat()
            setStroke(dp(ctx, 3), ACCENT)
        }
        val normal = GradientDrawable().apply {
            setColor(PANEL)
            cornerRadius = dp(ctx, 12).toFloat()
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(), normal)
        }
    }

    fun text(
        ctx: Context,
        value: String,
        size: Float,
        color: Int = TEXT,
        bold: Boolean = false
    ): TextView = TextView(ctx).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        includeFontPadding = true
    }

    fun row(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        isFocusableInTouchMode = false
        background = focusBg(ctx)
        minimumHeight = dp(ctx, 56)
        setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(ctx, 8) }
    }

    fun bottomButton(ctx: Context, label: String, active: Boolean): TextView =
        TextView(ctx).apply {
            text = label
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(if (active) Color.BLACK else TEXT)
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = true
            isFocusable = true
            isFocusableInTouchMode = false
            minimumHeight = dp(ctx, 52)
            background = if (active) {
                GradientDrawable().apply {
                    setColor(ACCENT)
                    cornerRadius = dp(ctx, 10).toFloat()
                }
            } else {
                focusBg(ctx)
            }
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ).apply {
                leftMargin = dp(ctx, 4)
                rightMargin = dp(ctx, 4)
            }
        }

    fun spacer(ctx: Context, heightDp: Int): View = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(ctx, heightDp))
    }
}
