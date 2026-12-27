package com.roamies.screenpets.engine

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Battery-optimized Storm VFX Engine:
 *  - Uses the custom cel-shaded Nano Banana `thor_cloud.png` sprite (ZERO per-frame RadialGradient cloud cost!)
 *  - Branching jagged lightning bolts, contact star-flares, speed lines, shockwaves & sparks
 *  - Reuses Paint / Path / RectF objects to eliminate GC stutter
 */
class StormVfxEngine {

    private val bolts = mutableListOf<LightningBolt>()
    private val sparks = mutableListOf<EnergySpark>()
    private val rings = mutableListOf<ShockRing>()
    private val flares = mutableListOf<ImpactFlare>()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val path = Path()
    private val dstRect = RectF()

    var time: Float = 0f
        private set

    var cloudAlpha: Float = 0f
    var cloudTargetAlpha: Float = 0f
    var cloudGlow: Float = 0f
    var cloudCenterX: Float = -1f
    var cloudY: Float = -1f
    var cloudSpanW: Float = 220f
    var skyFlashAlpha: Float = 0f
    var skyFlashColor: Int = Color.rgb(125, 211, 252)
    var speedLinesAlpha: Float = 0f
    var speedLinesX: Float = 0f
    var speedLinesY: Float = 0f
    var speedLinesRadius: Float = 150f

    fun update(dtRaw: Float) {
        val dt = dtRaw.coerceIn(0.001f, 0.05f)
        time += dt

        val rate = if (cloudTargetAlpha > cloudAlpha) 3.2f else 1.6f
        cloudAlpha += (cloudTargetAlpha - cloudAlpha) * (dt * rate).coerceAtMost(1f)
        cloudGlow = (cloudGlow - dt * 2.5f).coerceAtLeast(0f)
        skyFlashAlpha = (skyFlashAlpha - dt * 3.5f).coerceAtLeast(0f)
        speedLinesAlpha = (speedLinesAlpha - dt * 3.2f).coerceAtLeast(0f)

        for (i in bolts.indices.reversed()) {
            bolts[i].life -= dt
            if (bolts[i].life <= 0f) bolts.removeAt(i)
        }
        for (i in rings.indices.reversed()) {
            rings[i].radius += rings[i].speed * dt
            rings[i].life -= dt
            if (rings[i].life <= 0f) rings.removeAt(i)
        }
        for (i in sparks.indices.reversed()) {
            val s = sparks[i]
            s.x += s.vx * dt
            s.y += s.vy * dt
            s.vy += s.gravity * dt
            s.life -= dt
            if (s.life <= 0f) sparks.removeAt(i)
        }
        for (i in flares.indices.reversed()) {
            flares[i].life -= dt
            if (flares[i].life <= 0f) flares.removeAt(i)
        }
    }

    fun isActive(): Boolean =
        cloudAlpha > 0.02f || cloudTargetAlpha > 0.02f || bolts.isNotEmpty() ||
            sparks.isNotEmpty() || rings.isNotEmpty() || flares.isNotEmpty() ||
            skyFlashAlpha > 0.01f || speedLinesAlpha > 0.02f

    fun triggerLightning(
        startX: Float, startY: Float, endX: Float, endY: Float,
        color: Int = Color.rgb(56, 204, 255),
        thickness: Float = 7f, duration: Float = 0.25f, flash: Float = 0.28f, branches: Int = 2
    ) {
        val mainPts = buildJaggedLine(startX, startY, endX, endY, 7, 24f)
        bolts.add(LightningBolt(mainPts, color, thickness, duration, duration))
        repeat(branches) {
            if (mainPts.size > 4) {
                val anchor = mainPts[1 + Random.nextInt(mainPts.size - 3)]
                val bx = anchor.x + (if (Random.nextBoolean()) 1f else -1f) * (22f + Random.nextFloat() * 48f)
                val by = anchor.y + 34f + Random.nextFloat() * 68f
                bolts.add(LightningBolt(buildJaggedLine(anchor.x, anchor.y, bx, by, 4, 15f), color, thickness * 0.52f, duration * 0.78f, duration * 0.78f))
            }
        }
        cloudGlow = 1f
        if (flash > 0f) {
            skyFlashAlpha = skyFlashAlpha.coerceAtLeast(flash)
            skyFlashColor = color
        }
    }

    fun spawnSparks(x: Float, y: Float, count: Int, color: Int, speed: Float = 360f, gravity: Float = 420f) {
        // Hard cap active sparks for smooth 60 FPS battery efficiency
        if (sparks.size > 90) return
        repeat(count) {
            val ang = Random.nextFloat() * (Math.PI * 2f).toFloat()
            val spd = speed * (0.35f + Random.nextFloat() * 0.85f)
            sparks.add(
                EnergySpark(
                    x = x, y = y,
                    vx = cos(ang) * spd, vy = sin(ang) * spd - 40f,
                    size = 2.4f + Random.nextFloat() * 4.2f,
                    color = color, life = 0.28f + Random.nextFloat() * 0.32f, maxLife = 0.6f, gravity = gravity
                )
            )
        }
    }

    fun spawnShockRing(x: Float, y: Float, color: Int, maxRadius: Float = 140f, duration: Float = 0.34f) {
        rings.add(ShockRing(x, y, 12f, (maxRadius - 12f) / duration, color, duration, duration))
    }

    fun spawnImpactFlare(x: Float, y: Float, color: Int, size: Float = 50f, duration: Float = 0.16f) {
        flares.add(ImpactFlare(x, y, color, size, duration, duration))
    }

    fun triggerSpeedLines(x: Float, y: Float, radius: Float) {
        speedLinesX = x; speedLinesY = y; speedLinesRadius = radius; speedLinesAlpha = 0.85f
    }

    fun clearAll() {
        bolts.clear(); sparks.clear(); rings.clear(); flares.clear()
        cloudAlpha = 0f; cloudTargetAlpha = 0f; cloudGlow = 0f
        skyFlashAlpha = 0f; speedLinesAlpha = 0f
    }

    fun draw(canvas: Canvas, width: Float, height: Float) {
        // 1. Subtle localized radial glow flash around the storm
        if (skyFlashAlpha > 0.01f) {
            val a = (skyFlashAlpha * 105f).toInt().coerceIn(0, 110)
            val fx = if (cloudCenterX > 0f) cloudCenterX else width * 0.5f
            val fy = if (cloudY > 0f) cloudY + cloudSpanW * 0.45f else height * 0.5f
            val fr = (cloudSpanW * 1.35f).coerceAtLeast(160f)
            paint.style = Paint.Style.FILL
            paint.shader = RadialGradient(
                fx, fy, fr,
                Color.argb(a, Color.red(skyFlashColor), Color.green(skyFlashColor), Color.blue(skyFlashColor)),
                Color.argb(0, Color.red(skyFlashColor), Color.green(skyFlashColor), Color.blue(skyFlashColor)),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(fx, fy, fr, paint)
            paint.shader = null
        }

        // 2. Crisp radial anime speed lines
        if (speedLinesAlpha > 0.02f) {
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            val count = 12
            for (i in 0 until count) {
                val ang = (i * (Math.PI * 2.0 / count) + time * 1.2).toFloat()
                val r0 = speedLinesRadius * (0.5f + (i % 3) * 0.1f)
                val r1 = speedLinesRadius * (0.98f + (i % 2) * 0.15f)
                paint.strokeWidth = if (i % 2 == 0) 2.6f else 1.4f
                paint.color = Color.argb((speedLinesAlpha * 145f).toInt(), 215, 245, 255)
                canvas.drawLine(
                    speedLinesX + cos(ang) * r0, speedLinesY + sin(ang) * r0,
                    speedLinesX + cos(ang) * r1, speedLinesY + sin(ang) * r1, paint
                )
            }
        }

        // 3. Battle storm cloud sprite (fast bitmap draw!)
        if (cloudAlpha > 0.02f) {
            val ccx = if (cloudCenterX > 0f) cloudCenterX else width * 0.5f
            val ccy = if (cloudY > 0f) cloudY else (height * 0.14f).coerceIn(60f, 140f)
            drawCloudSprite(canvas, ccx, ccy, cloudSpanW.coerceIn(130f, width * 0.9f), cloudAlpha, cloudGlow)
        }

        // 4. Expanding shockwave rings
        for (r in rings) {
            val p = (r.life / r.maxLife).coerceIn(0f, 1f)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 6.5f * p + 1.5f
            paint.color = Color.argb((p * 230f).toInt(), Color.red(r.color), Color.green(r.color), Color.blue(r.color))
            canvas.drawCircle(r.x, r.y, r.radius, paint)
        }

        // 5. Branching jagged lightning bolts
        for (b in bolts) drawBolt(canvas, b)

        // 6. Bright star-flare contact bursts
        for (f in flares) {
            val p = (f.life / f.maxLife).coerceIn(0f, 1f)
            val rad = f.size * (0.65f + (1f - p) * 0.5f)
            paint.style = Paint.Style.FILL
            paint.shader = RadialGradient(
                f.x, f.y, rad,
                Color.argb((p * 240f).toInt(), 255, 255, 255),
                Color.argb(0, Color.red(f.color), Color.green(f.color), Color.blue(f.color)),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(f.x, f.y, rad, paint)
            paint.shader = null

            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = 3f * p + 0.8f
            paint.color = Color.argb((p * 240f).toInt(), 245, 252, 255)
            canvas.drawLine(f.x - rad, f.y, f.x + rad, f.y, paint)
            canvas.drawLine(f.x, f.y - rad, f.x, f.y + rad, paint)
        }

        // 7. Flying glowing spark streaks
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        for (s in sparks) {
            val p = (s.life / s.maxLife).coerceIn(0f, 1f)
            paint.strokeWidth = s.size * (0.55f + p * 0.5f)
            paint.color = Color.argb((p * 255f).toInt(), Color.red(s.color), Color.green(s.color), Color.blue(s.color))
            canvas.drawLine(s.x, s.y, s.x - s.vx * 0.03f, s.y - s.vy * 0.03f, paint)
        }
    }

    /** Draws our crisp Nano Banana cel-shaded thundercloud sprite — UNCLIPPED anywhere on screen! */
    fun drawCloudSprite(canvas: Canvas, cx: Float, cy: Float, spanW: Float, alpha: Float, glow: Float) {
        val drift = sin(time * 1.4f) * (spanW * 0.03f)
        val bob = sin(time * 2.1f) * 2.8f
        val h = spanW * 0.58f
        val a = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        val bmp = SpriteLibrary.thorCloudBitmap

        if (glow > 0.15f) {
            paint.style = Paint.Style.FILL
            paint.color = Color.argb((alpha * glow * 62f).toInt().coerceIn(0, 80), 80, 210, 255)
            canvas.drawCircle(cx + drift, cy + h * 0.2f + bob, spanW * 0.42f, paint)
        }

        if (bmp != null) {
            bmpPaint.alpha = a
            dstRect.set(
                cx + drift - spanW * 0.5f,
                cy + bob - h * 0.5f,
                cx + drift + spanW * 0.5f,
                cy + bob + h * 0.5f
            )
            canvas.drawBitmap(bmp, null, dstRect, bmpPaint)
            bmpPaint.alpha = 255
        } else {
            paint.style = Paint.Style.FILL
            paint.color = Color.argb((alpha * 225f).toInt(), 20, 28, 52)
            canvas.drawOval(cx - spanW * 0.4f, cy - h * 0.3f, cx + spanW * 0.4f, cy + h * 0.3f, paint)
        }
    }

    /** Draws Thor's unclipped hovering thundercloud directly onto StormOverlayView (never clipped by hero box!). */
    fun drawFloatingThorCloud(canvas: Canvas, thorCenterX: Float, thorTopY: Float, heroSizePx: Float, energized: Boolean) {
        val spanW = heroSizePx * 1.28f
        val cy = (thorTopY - heroSizePx * 0.16f).coerceAtLeast(spanW * 0.28f)
        drawCloudSprite(canvas, thorCenterX, cy, spanW, if (energized) 0.98f else 0.85f, if (energized) 0.72f else 0.28f)

        // Small live crackling bolt jumping from cloud bottom toward Thor's head!
        if (energized && sin(time * 24f) > 0.18f) {
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = 2.4f
            paint.color = Color.rgb(175, 244, 255)
            path.reset()
            path.moveTo(thorCenterX - 3f, cy + spanW * 0.14f)
            path.lineTo(thorCenterX + 5f, cy + spanW * 0.28f)
            path.lineTo(thorCenterX - 2f, cy + spanW * 0.34f)
            path.lineTo(thorCenterX + 4f, thorTopY + heroSizePx * 0.18f)
            canvas.drawPath(path, paint)
        }
    }

    private fun drawBolt(canvas: Canvas, b: LightningBolt) {
        if (b.points.size < 2) return
        val p = (b.life / b.maxLife).coerceIn(0f, 1f)
        val flicker = if (Random.nextFloat() < 0.2f) 0.6f else 1f
        path.reset()
        path.moveTo(b.points[0].x, b.points[0].y)
        for (i in 1 until b.points.size) path.lineTo(b.points[i].x, b.points[i].y)

        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND

        paint.color = Color.argb((p * 105f * flicker).toInt(), Color.red(b.color), Color.green(b.color), Color.blue(b.color))
        paint.strokeWidth = b.thickness * 3.0f
        canvas.drawPath(path, paint)

        paint.color = Color.argb((p * 205f * flicker).toInt(), Color.red(b.color), Color.green(b.color), Color.blue(b.color))
        paint.strokeWidth = b.thickness * 1.4f
        canvas.drawPath(path, paint)

        paint.color = Color.argb((p * 255f * flicker).toInt(), 245, 253, 255)
        paint.strokeWidth = b.thickness * 0.52f
        canvas.drawPath(path, paint)
    }

    private fun buildJaggedLine(x1: Float, y1: Float, x2: Float, y2: Float, segments: Int, jitter: Float): List<PointF> {
        val pts = mutableListOf(PointF(x1, y1))
        for (i in 1 until segments) {
            val t = i.toFloat() / segments
            val j = sin(t * Math.PI).toFloat()
            pts.add(PointF(x1 + (x2 - x1) * t + (Random.nextFloat() * 2f - 1f) * jitter * j, y1 + (y2 - y1) * t + (Random.nextFloat() * 2f - 1f) * jitter * 0.3f * j))
        }
        pts.add(PointF(x2, y2))
        return pts
    }

    private data class LightningBolt(val points: List<PointF>, val color: Int, val thickness: Float, var life: Float, val maxLife: Float)
    private data class EnergySpark(var x: Float, var y: Float, var vx: Float, var vy: Float, val size: Float, val color: Int, var life: Float, val maxLife: Float, val gravity: Float)
    private data class ShockRing(val x: Float, val y: Float, var radius: Float, val speed: Float, val color: Int, var life: Float, val maxLife: Float)
    private data class ImpactFlare(val x: Float, val y: Float, val color: Int, val size: Float, var life: Float, val maxLife: Float)
}
