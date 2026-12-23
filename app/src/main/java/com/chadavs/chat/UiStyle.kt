package com.chadavs.chat

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

object UiStyle {

    private const val PREFS = "chadavs_prefs"

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun getFontSize(context: Context): Float =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat("font_size_sp", 16f)

    fun setFontSize(context: Context, sizeSp: Float) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putFloat("font_size_sp", sizeSp).apply()
    }

    fun getBgTheme(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("bg_theme_idx", 0)

    fun setBgTheme(context: Context, idx: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("bg_theme_idx", idx).apply()
    }

    fun backgroundDrawable(context: Context, isDark: Boolean): Drawable {
        return when (getBgTheme(context)) {
            1 -> GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#041714"), Color.parseColor("#0A3229"), Color.parseColor("#061E19"))
            )
            2 -> GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#11091F"), Color.parseColor("#21123B"), Color.parseColor("#0E081A"))
            )
            3 -> GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#000000"), Color.parseColor("#0F1419"), Color.parseColor("#040608"))
            )
            else -> ChadLogoBackground(isDark)
        }
    }

    fun applySystemBars(activity: Activity, isDark: Boolean) {
        val barColor = Color.parseColor(if (isDark) "#050C12" else "#0A4A3E")
        activity.window.statusBarColor = barColor
        activity.window.navigationBarColor = Color.parseColor(if (isDark) "#050C12" else "#E6EEF0")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val view = activity.window.decorView
            var flags = view.systemUiVisibility
            flags = if (!isDark) flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            else flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
            view.systemUiVisibility = flags
        }
    }

    fun animateIncoming(view: View) {
        view.alpha = 0f
        view.translationY = 26f
        view.animate().alpha(1f).translationY(0f).setDuration(220L).start()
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
        if (strokeHex != null) setStroke(dp(context, 1), Color.parseColor(strokeHex))
    }

    fun headerGradient(isDark: Boolean): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        if (isDark) intArrayOf(Color.parseColor("#E6061119"), Color.parseColor("#E60B212C"))
        else intArrayOf(Color.parseColor("#F008453A"), Color.parseColor("#F00C6152"))
    )

    // خلفية الرسالة شفافة بالكامل — الكتابة فقط ظاهرة فوق الخلفية
    fun chatBubble(context: Context, isMine: Boolean, isDark: Boolean): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.TRANSPARENT)
        }

    fun iconPill(
        context: Context,
        label: String,
        isDark: Boolean,
        sizeDp: Int = 38,
        bgHex: String? = null,
        onClick: () -> Unit
    ): TextView = TextView(context).apply {
        text = label
        textSize = 17f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        gravity = Gravity.CENTER
        includeFontPadding = false
        setTextColor(Color.parseColor(if (isDark) "#E6FBF6" else "#FFFFFF"))
        background = glassCard(
            context,
            bgHex ?: if (isDark) "#2200E5B4" else "#26FFFFFF",
            if (isDark) "#5500E5B4" else "#66FFFFFF",
            sizeDp / 2f
        )
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp))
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
        setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
        setTextColor(
            if (active) Color.parseColor("#041C16")
            else if (isDark) Color.parseColor("#D5E7EE")
            else Color.parseColor("#0E322B")
        )
        background = if (active) gradientPill(context, "#00F5C4", "#00C2A8", 20f)
        else glassCard(
            context,
            if (isDark) "#660E202B" else "#CCFFFFFF",
            if (isDark) "#3A00E5B4" else "#260F6B5B",
            20f
        )
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(context, 6) }
    }
}
