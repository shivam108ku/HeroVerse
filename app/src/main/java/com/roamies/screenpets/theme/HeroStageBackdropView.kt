package com.roamies.screenpets.theme

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural night-city skyline + red/blue ambient glow + top-right corner cobweb
 * rendered inside the Home hero glass card — matches the Spidey Pet concept with 0 KB asset bloat!
 */
class HeroStageBackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var theme: CharacterTheme = ThemePackRegistry.SPIDERMAN
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val clipPath = Path()
    private var bgShader: LinearGradient? = null
    private var lastW = 0
    private var lastH = 0

    fun applyTheme(newTheme: CharacterTheme) {
        theme = newTheme
        bgShader = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cornerR = resources.displayMetrics.density * 24f
        clipPath.reset()
        clipPath.addRoundRect(2f, 2f, w - 2f, h - 2f, cornerR, cornerR, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)

        // Deep night-navy gradient sky
        if (bgShader == null || lastW != width || lastH != height) {
            lastW = width; lastH = height
            bgShader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(theme.bgColor, Color.rgb(18, 22, 48), Color.rgb(10, 12, 24)),
                floatArrayOf(0f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        paint.style = Paint.Style.FILL
        paint.shader = bgShader
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        // Signature red-left & royal-blue-right neon stage glow
        val p = theme.primaryColor
        val s = theme.secondaryColor
        paint.color = Color.argb(66, Color.red(p), Color.green(p), Color.blue(p))
        canvas.drawCircle(w * 0.14f, h * 0.42f, w * 0.46f, paint)
        paint.color = Color.argb(72, Color.red(s), Color.green(s), Color.blue(s))
        canvas.drawCircle(w * 0.88f, h * 0.48f, w * 0.48f, paint)

        // Crisp stylized night-city skyline + tiny warm/blue glowing windows!
        val rnd = Random(108)
        var bx = -6f
        val cityBaseY = h
        while (bx < w + 8f) {
            val bw = w * (0.055f + rnd.nextFloat() * 0.065f)
            val bh = h * (0.20f + rnd.nextFloat() * 0.34f)
            paint.color = Color.argb(200, 9, 12, 26)
            canvas.drawRect(bx, cityBaseY - bh, bx + bw - 2f, cityBaseY, paint)
            val rows = (bh / 14f).toInt().coerceAtMost(9)
            for (r in 1..rows) {
                if (rnd.nextFloat() < 0.62f) {
                    val wy = cityBaseY - bh + r * 12f
                    val col = when {
                        rnd.nextFloat() < 0.25f -> Color.argb(150, 230, 36, 41)
                        rnd.nextFloat() < 0.55f -> Color.argb(135, 96, 165, 250)
                        else -> Color.argb(115, 253, 224, 71)
                    }
                    paint.color = col
                    canvas.drawRect(bx + 5f, wy, bx + bw * 0.40f, wy + 5f, paint)
                    if (bw > 24f && rnd.nextFloat() < 0.55f) {
                        canvas.drawRect(bx + bw * 0.56f, wy, bx + bw * 0.82f, wy + 5f, paint)
                    }
                }
            }
            bx += bw
        }

        // Bottom fade vignette so hero name & subtitle pop razor-cleanly!
        paint.shader = LinearGradient(
            0f, h * 0.58f, 0f, h,
            Color.TRANSPARENT, Color.argb(215, 10, 14, 26),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.58f, w, h, paint)
        paint.shader = null

        // Delicate translucent corner cobweb (top-right)
        if (theme.hasCornerWebs) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (resources.displayMetrics.density * 1.1f).coerceAtLeast(1.4f)
            paint.color = Color.argb(95, 255, 255, 255)
            val maxR = w * 0.36f
            val spokes = 6
            val rings = 4
            for (i in 0..spokes) {
                val rad = (90f + 90f * i / spokes) * PI / 180.0
                canvas.drawLine(w, 0f, w + (cos(rad) * maxR).toFloat(), (sin(rad) * maxR).toFloat(), paint)
            }
            for (r in 1..rings) {
                val radius = maxR * (r.toFloat() / rings)
                path.reset()
                for (i in 0 until spokes) {
                    val a1 = (90f + 90f * i / spokes) * PI / 180.0
                    val a2 = (90f + 90f * (i + 1) / spokes) * PI / 180.0
                    val midA = (a1 + a2) * 0.5
                    val x1 = w + (cos(a1) * radius).toFloat()
                    val y1 = (sin(a1) * radius).toFloat()
                    val x2 = w + (cos(a2) * radius).toFloat()
                    val y2 = (sin(a2) * radius).toFloat()
                    if (i == 0) path.moveTo(x1, y1)
                    path.quadTo(w + (cos(midA) * radius * 0.85f).toFloat(), (sin(midA) * radius * 0.85f).toFloat(), x2, y2)
                }
                canvas.drawPath(path, paint)
            }
        }

        canvas.restore()
    }
}
