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
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.2f
        style = Paint.Style.STROKE
    }
    private val hexStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val hexFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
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

        // تدرج الخلفية الأساسية
        val topColor = if (isDark) Color.parseColor("#0A131A") else Color.parseColor("#EAF1F4")
        val botColor = if (isDark) Color.parseColor("#0F202A") else Color.parseColor("#DDE8EC")
        bgPaint.shader = LinearGradient(0f, 0f, w, h, topColor, botColor, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // توهج دائري ناعم في المنتصف
        val glowCenter = if (isDark) Color.argb(48, 0, 229, 180) else Color.argb(38, 15, 107, 91)
        glowPaint.shader = RadialGradient(
            cx, cy, maxOf(w, h) * 0.45f,
            glowCenter, Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, maxOf(w, h) * 0.45f, glowPaint)

        // شبكة هندسية خفيفة بالخلفية
        gridPaint.color = if (isDark) Color.argb(14, 0, 229, 180) else Color.argb(16, 15, 107, 91)
        val step = (w / 10f).coerceAtLeast(48f)
        var x = -h
        while (x < w + h) {
            canvas.drawLine(x, 0f, x + h * 0.55f, h, gridPaint)
            x += step
        }

        // درع سداسي مزدوج في المنتصف
        val radius = minOf(w, h) * 0.25f
        val outerHex = buildHexPath(cx, cy - radius * 0.1f, radius)
        val innerHex = buildHexPath(cx, cy - radius * 0.1f, radius * 0.84f)

        hexFillPaint.color = if (isDark) Color.argb(26, 0, 229, 180) else Color.argb(18, 15, 107, 91)
        canvas.drawPath(outerHex, hexFillPaint)

        hexStrokePaint.strokeWidth = 4f
        hexStrokePaint.color = if (isDark) Color.argb(72, 0, 229, 180) else Color.argb(65, 15, 107, 91)
        canvas.drawPath(outerHex, hexStrokePaint)

        hexStrokePaint.strokeWidth = 1.8f
        hexStrokePaint.color = if (isDark) Color.argb(46, 255, 255, 255) else Color.argb(42, 15, 107, 91)
        canvas.drawPath(innerHex, hexStrokePaint)

        // شعار النص CHAD A.V.S
        titlePaint.textSize = radius * 0.44f
        titlePaint.letterSpacing = 0.08f
        titlePaint.color = if (isDark) Color.argb(120, 255, 255, 255) else Color.argb(115, 11, 27, 36)
        canvas.drawText("CHAD", cx, cy - radius * 0.12f, titlePaint)

        subPaint.textSize = radius * 0.26f
        subPaint.letterSpacing = 0.26f
        subPaint.color = if (isDark) Color.argb(130, 0, 229, 180) else Color.argb(125, 15, 107, 91)
        canvas.drawText("A . V . S", cx, cy + radius * 0.24f, subPaint)

        // توقيع سفلي خفيف
        subPaint.textSize = (w * 0.028f).coerceAtLeast(18f)
        subPaint.letterSpacing = 0.18f
        subPaint.color = if (isDark) Color.argb(55, 255, 255, 255) else Color.argb(65, 11, 27, 36)
        canvas.drawText("ENCRYPTED MESSENGER", cx, cy + radius * 1.18f, subPaint)
    }

    private fun buildHexPath(cx: Float, cy: Float, r: Float): Path {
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

    override fun setAlpha(alpha: Int) {
        bgPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        bgPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
