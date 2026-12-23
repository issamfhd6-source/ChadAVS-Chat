package com.chadavs.chat

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.TextView

object UiStyle {

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun applySystemBars(activity: Activity, isDark: Boolean) {
        val barColor = Color.parseColor(if (isDark) "#071017" else "#0C4E42")
        activity.window.statusBarColor = barColor
        activity.window.navigationBarColor = Color.parseColor(if (isDark) "#071017" else "#E6EEF0")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val view = activity.window.decorView
            var flags = view.systemUiVisibility
            flags = if (!isDark) {
                flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            } else {
                flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
            }
            view.systemUiVisibility = flags
        }
    }

    fun glassCard(
        context: Context,
        fillHex: String,
        strokeHex: String,
        radiusDp: Float = 20f,
        strokeDp: Int = 1
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusDp * context.resources.displayMetrics.density
        setColor(Color.parseColor(fillHex))
        setStroke(dp(context, strokeDp), Color.parseColor(strokeHex))
    }

    fun gradientPill(
        context: Context,
        startHex: String,
        endHex: String,
        radiusDp: Float = 24f,
        strokeHex: String? = null
    ): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.parseColor(startHex), Color.parseColor(endHex))
    ).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusDp * context.resources.displayMetrics.density
        if (strokeHex != null) {
            setStroke(dp(context, 1), Color.parseColor(strokeHex))
        }
    }

    fun headerGradient(isDark: Boolean): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        if (isDark) {
            intArrayOf(Color.parseColor("#E607141D"), Color.parseColor("#E60E2733"))
        } else {
            intArrayOf(Color.parseColor("#F00A4D41"), Color.parseColor("#F00E6B5B"))
        }
    )

    fun chatBubble(
        context: Context,
        isMine: Boolean,
        isDark: Boolean
    ): GradientDrawable {
        val d = context.resources.displayMetrics.density
        val r = 18f * d
        val tail = 4f * d
        val colors = if (isMine) {
            if (isDark) intArrayOf(Color.parseColor("#0B5A4C"), Color.parseColor("#0D7A66"))
            else intArrayOf(Color.parseColor("#C8F7DC"), Color.parseColor("#DCFDE8"))
        } else {
            if (isDark) intArrayOf(Color.parseColor("#162834"), Color.parseColor("#1B3342"))
            else intArrayOf(Color.parseColor("#FFFFFF"), Color.parseColor("#F4F8FA"))
        }
        val stroke = if (isMine) {
            if (isDark) "#3D00E5B4" else "#330F6B5B"
        } else {
            if (isDark) "#2AFFFFFF" else "#1F000000"
        }
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = if (isMine) {
                floatArrayOf(r, r, tail, tail, r, r, r, r)
            } else {
                floatArrayOf(tail, tail, r, r, r, r, r, r)
            }
            setStroke(1, Color.parseColor(stroke))
        }
    }

    fun iconPill(
        context: Context,
        label: String,
        isDark: Boolean,
        sizeDp: Int = 40,
        bgHex: String? = null,
        onClick: () -> Unit
    ): TextView = TextView(context).apply {
        text = label
        textSize = 15f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = glassCard(
            context,
            bgHex ?: if (isDark) "#33284A5E" else "#33FFFFFF",
            if (isDark) "#3800E5B4" else "#55FFFFFF",
            14f
        )
        setOnClickListener { onClick() }
        layoutParams = android.widget.LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp))
            .apply { marginStart = dp(context, 6) }
    }

    fun chipText(
        context: Context,
        label: String,
        active: Boolean,
        isDark: Boolean,
        onClick: () -> Unit
    ): TextView = TextView(context).apply {
        text = label
        textSize = 12f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        gravity = Gravity.CENTER
        setPadding(dp(context, 13), dp(context, 8), dp(context, 13), dp(context, 8))
        setTextColor(
            if (active) Color.parseColor("#041C16")
            else if (isDark) Color.parseColor("#D5E7EE")
            else Color.parseColor("#0E322B")
        )
        background = if (active) {
            gradientPill(context, "#00F5C4", "#00C9A7", 18f)
        } else {
            glassCard(
                context,
                if (isDark) "#88132631" else "#CCFFFFFF",
                if (isDark) "#2E00E5B4" else "#260F6B5B",
                18f
            )
        }
        setOnClickListener { onClick() }
        layoutParams = android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(context, 6) }
    }
}
