package com.roamies.screenpets.theme

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Rich, luminous, zero-image ambient backdrop for each CharacterTheme.
 * Shaders are cached on resize/theme-change (zero per-frame allocations!) so the UI
 * looks lush and premium—deep royal sapphire/indigo/crimson gradients instead of flat black.
 */
class ThemeBackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var theme: CharacterTheme = ThemePackRegistry.SPIDERMAN
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaintA = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaintB = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    private var cachedW = 0f
    private var cachedH = 0f

    fun applyTheme(newTheme: CharacterTheme) {
        theme = newTheme
        rebuildShaders(width.toFloat(), height.toFloat())
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildShaders(w.toFloat(), h.toFloat())
    }

    private fun rebuildShaders(w: Float, h: Float) {
        cachedW = w; cachedH = h
        if (w <= 0f || h <= 0f) return
        val topCol = theme.bgColor
        val midCol = theme.elevatedColor
        val botCol = blendColor(theme.bgColor, theme.secondaryColor, 0.34f)
        bgPaint.shader = LinearGradient(
            0f, 0f, w * 0.7f, h,
            intArrayOf(topCol, midCol, botCol),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        val p = theme.primaryColor
        val s = theme.secondaryColor
        glowPaintA.shader = RadialGradient(
            w * 0.90f, h * 0.08f, w * 0.72f,
            intArrayOf(Color.argb(74, Color.red(p), Color.green(p), Color.blue(p)), Color.argb(0, Color.red(p), Color.green(p), Color.blue(p))),
            null, Shader.TileMode.CLAMP
        )
        glowPaintB.shader = RadialGradient(
            w * 0.10f, h * 0.86f, w * 0.78f,
            intArrayOf(Color.argb(72, Color.red(s), Color.green(s), Color.blue(s)), Color.argb(0, Color.red(s), Color.green(s), Color.blue(s))),
            null, Shader.TileMode.CLAMP
        )
    }

    private fun blendColor(a: Int, b: Int, ratio: Float): Int {
        val inv = 1f - ratio
        return Color.rgb(
            (Color.red(a) * inv + Color.red(b) * ratio).toInt().coerceIn(0, 255),
            (Color.green(a) * inv + Color.green(b) * ratio).toInt().coerceIn(0, 255),
            (Color.blue(a) * inv + Color.blue(b) * ratio).toInt().coerceIn(0, 255)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (w != cachedW || h != cachedH) rebuildShaders(w, h)

        canvas.drawRect(0f, 0f, w, h, bgPaint)
        canvas.drawRect(0f, 0f, w, h, glowPaintA)
        canvas.drawRect(0f, 0f, w, h, glowPaintB)

        if (theme.hasCornerWebs) {
            linePaint.color = theme.webLineColor
            linePaint.strokeWidth = (resources.displayMetrics.density * 1.15f).coerceAtLeast(1.5f)
            drawCornerWeb(canvas, w, 0f, w * 0.46f, startDeg = 90f, endDeg = 180f)
            drawCornerWeb(canvas, 0f, h, w * 0.36f, startDeg = -90f, endDeg = 0f)
        } else if (theme.hasLightningVeins) {
            linePaint.color = theme.webLineColor
            linePaint.strokeWidth = (resources.displayMetrics.density * 1.3f).coerceAtLeast(1.8f)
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
