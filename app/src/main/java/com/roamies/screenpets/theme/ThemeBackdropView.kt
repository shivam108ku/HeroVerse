package com.roamies.screenpets.theme

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lightweight, zero-allocation ambient backdrop for each CharacterTheme.
 * Draws night-city subtle corner red/blue glow + crisp corner cobwebs (Spider-Man / Study Spidey)
 * or subtle storm veins (Thor) with zero image assets!
 */
class ThemeBackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var theme: CharacterTheme = ThemePackRegistry.SPIDERMAN
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()

    fun applyTheme(newTheme: CharacterTheme) {
        theme = newTheme
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Base deep theme background
        canvas.drawColor(theme.bgColor)

        // Subtle atmospheric corner glows (matte & calm, never loud neon!)
        val p = theme.primaryColor
        val s = theme.secondaryColor
        glowPaint.color = Color.argb(28, Color.red(p), Color.green(p), Color.blue(p))
        canvas.drawCircle(w * 0.92f, h * 0.06f, w * 0.56f, glowPaint)
        glowPaint.color = Color.argb(26, Color.red(s), Color.green(s), Color.blue(s))
        canvas.drawCircle(w * 0.06f, h * 0.88f, w * 0.60f, glowPaint)

        if (theme.hasCornerWebs) {
            linePaint.color = theme.webLineColor
            linePaint.strokeWidth = (resources.displayMetrics.density * 1.1f).coerceAtLeast(1.5f)
            drawCornerWeb(canvas, w, 0f, w * 0.44f, startDeg = 90f, endDeg = 180f)
            drawCornerWeb(canvas, 0f, h, w * 0.34f, startDeg = -90f, endDeg = 0f)
        } else if (theme.hasLightningVeins) {
            linePaint.color = theme.webLineColor
            linePaint.strokeWidth = (resources.displayMetrics.density * 1.2f).coerceAtLeast(1.6f)
            path.reset()
            path.moveTo(w * 0.78f, 0f)
            path.lineTo(w * 0.70f, h * 0.09f)
            path.lineTo(w * 0.76f, h * 0.14f)
            path.lineTo(w * 0.64f, h * 0.25f)
            canvas.drawPath(path, linePaint)
        }
    }

    private fun drawCornerWeb(canvas: Canvas, cx: Float, cy: Float, maxR: Float, startDeg: Float, endDeg: Float) {
        val spokes = 5
        val rings = 4
        for (i in 0..spokes) {
            val deg = startDeg + (endDeg - startDeg) * (i.toFloat() / spokes)
            val rad = deg * PI / 180.0
            canvas.drawLine(cx, cy, cx + (cos(rad) * maxR).toFloat(), cy + (sin(rad) * maxR).toFloat(), linePaint)
        }
        for (r in 1..rings) {
            val radius = maxR * (r.toFloat() / rings)
            path.reset()
            for (i in 0 until spokes) {
                val a1 = (startDeg + (endDeg - startDeg) * (i.toFloat() / spokes)) * PI / 180.0
                val a2 = (startDeg + (endDeg - startDeg) * ((i + 1).toFloat() / spokes)) * PI / 180.0
                val midA = (a1 + a2) * 0.5
                val x1 = cx + (cos(a1) * radius).toFloat()
                val y1 = cy + (sin(a1) * radius).toFloat()
                val x2 = cx + (cos(a2) * radius).toFloat()
                val y2 = cy + (sin(a2) * radius).toFloat()
                val mx = cx + (cos(midA) * radius * 0.86f).toFloat()
                val my = cy + (sin(midA) * radius * 0.86f).toFloat()
                if (i == 0) path.moveTo(x1, y1)
                path.quadTo(mx, my, x2, y2)
            }
            canvas.drawPath(path, linePaint)
        }
    }
}
