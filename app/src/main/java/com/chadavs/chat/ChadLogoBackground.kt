package com.chadavs.chat

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable

class ChadLogoBackground(private val isDark: Boolean = true) : Drawable() {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val hexFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val hexStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return
        val cx = w / 2f
        val cy = h / 2f

        val colors = if (isDark) {
            intArrayOf(
                Color.parseColor("#050C12"),
                Color.parseColor("#0A1A24"),
                Color.parseColor("#07131B")
            )
        } else {
            intArrayOf(
                Color.parseColor("#EDF4F6"),
                Color.parseColor("#DDECEF"),
                Color.parseColor("#E8F1F4")
            )
        }
        bgPaint.shader = LinearGradient(0f, 0f, w, h, colors, null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // إضاءة محيطية ناعمة بالزوايا
        val accentA = if (isDark) Color.argb(46, 0, 229, 180) else Color.argb(30, 15, 107, 91)
        val accentB = if (isDark) Color.argb(32, 30, 144, 255) else Color.argb(24, 30, 144, 200)
        glowPaint.shader = RadialGradient(cx, cy * 0.85f, maxOf(w, h) * 0.48f, accentA, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy * 0.85f, maxOf(w, h) * 0.48f, glowPaint)

        glowPaint.shader = RadialGradient(w * 0.85f, h * 0.15f, maxOf(w, h) * 0.35f, accentB, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.drawCircle(w * 0.85f, h * 0.15f, maxOf(w, h) * 0.35f, glowPaint)

        // دوائر هندسية راقية خفيفة
        ringPaint.strokeWidth = 1.4f
        ringPaint.color = if (isDark) Color.argb(20, 255, 255, 255) else Color.argb(18, 10, 40, 50)
        canvas.drawCircle(cx, cy, minOf(w, h) * 0.38f, ringPaint)
        canvas.drawCircle(cx, cy, minOf(w, h) * 0.46f, ringPaint)

        // درع CHAD A.V.S الأنيق بالمنتصف
        val r = minOf(w, h) * 0.22f
        val outer = buildHex(cx, cy - r * 0.08f, r)
        val inner = buildHex(cx, cy - r * 0.08f, r * 0.82f)

        hexFillPaint.color = if (isDark) Color.argb(24, 0, 229, 180) else Color.argb(16, 15, 107, 91)
        canvas.drawPath(outer, hexFillPaint)

        hexStrokePaint.strokeWidth = 3f
        hexStrokePaint.color = if (isDark) Color.argb(75, 0, 229, 180) else Color.argb(65, 15, 107, 91)
        canvas.drawPath(outer, hexStrokePaint)

        hexStrokePaint.strokeWidth = 1.2f
        hexStrokePaint.color = if (isDark) Color.argb(40, 255, 255, 255) else Color.argb(38, 10, 35, 45)
        canvas.drawPath(inner, hexStrokePaint)

        titlePaint.textSize = r * 0.44f
        titlePaint.letterSpacing = 0.12f
        titlePaint.color = if (isDark) Color.argb(115, 255, 255, 255) else Color.argb(105, 9, 28, 36)
        canvas.drawText("CHAD", cx, cy - r * 0.06f, titlePaint)

        subPaint.textSize = r * 0.24f
        subPaint.letterSpacing = 0.30f
        subPaint.color = if (isDark) Color.argb(135, 0, 229, 180) else Color.argb(120, 15, 107, 91)
        canvas.drawText("A . V . S", cx, cy + r * 0.28f, subPaint)
    }

    private fun buildHex(cx: Float, cy: Float, r: Float): Path {
        val path = Path()
        for (i in 0..5) {
            val angle = Math.toRadians((60 * i - 30).toDouble())
            val px = (cx + r * Math.cos(angle)).toFloat()
            val py = (cy + r * Math.sin(angle)).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        return path
    }

    override fun setAlpha(alpha: Int) { bgPaint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { bgPaint.colorFilter = colorFilter; invalidateSelf() }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
