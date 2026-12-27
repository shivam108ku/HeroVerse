package com.roamies.screenpets.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import com.roamies.screenpets.engine.SpriteLibrary
import com.roamies.screenpets.theme.SoundCue
import com.roamies.screenpets.theme.SoundEffects
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Sleek "Spider-Sense Tingle + Hanging Web Drop" notification overlay:
 *  - Stage 1 (0–650ms): Classic Spider-Sense tingle! Red webbed Spidey mask emblem inside
 *    the top pill bar widens slightly and crackles with sharp YELLOW zigzag lightning +
 *    curved yellow sense waves shooting outward (inspired by the Spider-Sense reference!).
 *  - Stage 2 (480–1450ms): Glowing silky white web shoots straight down from beneath the
 *    pill bar and tiny upside-down Spidey (`hang_05` / `notif_05`) slowly rappels down!
 *  - Stage 3 (1450–6400ms): Gentle pendulum sway while displaying compact title + preview.
 *  - Zero bulky phone app icon; tap opens real app; swipe up/sideways or timeout reels back up!
 */
@SuppressLint("ViewConstructor")
class NotifDeliveryView(
    context: Context,
    private val item: NotifDeliveryItem,
    private val hideText: Boolean,
    private val onFinished: () -> Unit
) : View(context), Choreographer.FrameCallback {

    private val d = resources.displayMetrics.density
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        isFakeBoldText = true
    }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(190, 204, 228)
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    private val pillRect = RectF()
    private val spideyRect = RectF()
    private val sensePath = Path()

    private var elapsedMs = 0f
    private var lastNanos = 0L
    private var running = false
    private var dismissing = false
    private var dismissElapsedMs = 0f
    private var tingPlayed = false
    private var thwipPlayed = false
    private var dragOffsetX = 0f
    private var dragOffsetY = 0f
    private var downX = 0f
    private var downY = 0f
    private var draggingCard = false

    private var pillLeft = 0f
    private var pillTop = 0f
    private var pillW = 0f
    private var pillH = 0f

    init {
        SpriteLibrary.ensureNotifLoaded(context)
        textPaint.textSize = 12f * d
        subTextPaint.textSize = 11f * d
        badgeTextPaint.textSize = 9.5f * d
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        running = true
        lastNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
        super.onDetachedFromWindow()
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        val dtMs = if (lastNanos == 0L) 16.6f else ((frameTimeNanos - lastNanos) / 1_000_000f).coerceIn(1f, 50f)
        lastNanos = frameTimeNanos

        if (dismissing) {
            dismissElapsedMs += dtMs
            if (dismissElapsedMs >= 340f) {
                running = false
                onFinished()
                return
            }
        } else {
            elapsedMs += dtMs
            if (item.quietCornerOnly) {
                if (elapsedMs >= 2600f) {
                    running = false
                    onFinished()
                    return
                }
            } else {
                if (!tingPlayed && elapsedMs >= 10f) {
                    tingPlayed = true
                    SoundEffects.play(SoundCue.SPIDER_SENSE)
                }
                if (!thwipPlayed && elapsedMs >= 480f) {
                    thwipPlayed = true
                    SoundEffects.play(SoundCue.WEB_THWIP)
                }
                // Auto reel back up after ~5 seconds hanging
                if (elapsedMs >= 6400f) startDismiss()
            }
        }
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun startDismiss() {
        if (!dismissing) {
            dismissing = true
            dismissElapsedMs = 0f
            SoundEffects.play(SoundCue.WEB_THWIP)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Compact pill bar anchored neatly at top center (zero bulky phone app icon!)
        pillH = 40f * d
        pillW = (w - 24f * d).coerceIn(210f * d, 304f * d)
        pillLeft = (w - pillW) * 0.5f + dragOffsetX

        val dismissP = if (dismissing) (dismissElapsedMs / 340f).coerceIn(0f, 1f) else 0f
        val enterP = (elapsedMs / 250f).coerceIn(0f, 1f)
        val enterEase = 1f - (1f - enterP) * (1f - enterP) * (1f - enterP)
        val tingleJitter = if (!dismissing && !item.quietCornerOnly && elapsedMs in 60f..620f) {
            sin(elapsedMs * 0.085f) * 2.1f * d * (1f - elapsedMs / 700f)
        } else 0f
        val targetPillTop = 10f * d + dragOffsetY
        pillTop = if (dismissing) {
            targetPillTop - (pillH + 22f * d) * (dismissP * dismissP)
        } else {
            (-pillH - 8f * d) + (targetPillTop + pillH + 8f * d) * enterEase
        }
        val pillAlpha = if (dismissing) (1f - dismissP).coerceIn(0f, 1f) else enterEase

        // Draw quiet corner minimal pill only when in Call / DND
        if (item.quietCornerOnly) {
            drawTopPillBar(canvas, pillAlpha, compactOnly = true, senseIntensity = 0f, jitterX = 0f)
            return
        }

        // Spider-Sense Tingle intensity: strong burst 0..700ms, gentle pulse reminder during hang
        val senseIntensity = when {
            dismissing -> 0f
            elapsedMs < 700f -> {
                val p = (elapsedMs / 700f).coerceIn(0f, 1f)
                (0.75f + 0.25f * sin(elapsedMs * 0.045f)) * (1f - p * 0.25f)
            }
            elapsedMs < 2100f -> ((2100f - elapsedMs) / 1400f).coerceIn(0f, 0.55f)
            else -> 0.16f + 0.12f * sin(elapsedMs * 0.008f)
        }

        // Slow graceful descent of tiny upside-down Spider-Man after the Spider-Sense flash!
        val spSz = 50f * d
        val maxRopeLen = (h - (pillTop + pillH) - spSz * 0.85f).coerceIn(26f * d, 58f * d)
        val ropeLen = when {
            dismissing -> maxRopeLen * (1f - dismissP)
            elapsedMs < 460f -> 0f
            elapsedMs < 1450f -> {
                val p = ((elapsedMs - 460f) / 990f).coerceIn(0f, 1f)
                val ease = 1f - (1f - p) * (1f - p) * (1f - p)
                maxRopeLen * ease
            }
            else -> maxRopeLen + sin((elapsedMs - 1450f) * 0.0028f) * 3.5f * d
        }

        val cx = pillLeft + pillW * 0.5f
        val ropeTopY = pillTop + pillH - 2f * d
        val swayDeg = if (elapsedMs > 460f && !dismissing) sin(elapsedMs * 0.0026f) * 5.2f else 0f
        val swayX = sin(swayDeg * PI / 180.0).toFloat() * ropeLen * 0.55f
        val spCenterX = cx + swayX
        val spTopY = ropeTopY + ropeLen - spSz * 0.16f

        // 1. Glowing straight silky white web line straight down from bottom-center of top pill!
        if (ropeLen > 3f) {
            strokePaint.strokeWidth = 4.6f * d
            strokePaint.color = Color.argb((pillAlpha * 68).toInt(), 210, 232, 255)
            canvas.drawLine(cx, ropeTopY, spCenterX, spTopY + spSz * 0.24f, strokePaint)

            strokePaint.strokeWidth = 1.9f * d
            strokePaint.color = Color.argb((pillAlpha * 245).toInt(), 255, 255, 255)
            canvas.drawLine(cx, ropeTopY, spCenterX, spTopY + spSz * 0.24f, strokePaint)
        }

        // 2. Cute tiny upside-down Spidey (`hang_05`, fallback `notif_05`!) + tiny sense spark near head!
        if (ropeLen > 2f) {
            val bmp = SpriteLibrary.notifHangBitmap ?: SpriteLibrary.getNotifFrame(5)
            if (bmp != null) {
                canvas.save()
                canvas.rotate(swayDeg, spCenterX, spTopY + spSz * 0.14f)
                spideyRect.set(spCenterX - spSz * 0.5f, spTopY, spCenterX + spSz * 0.5f, spTopY + spSz)
                bmpPaint.alpha = (pillAlpha * 255).toInt().coerceIn(0, 255)
                canvas.drawBitmap(bmp, null, spideyRect, bmpPaint)
                bmpPaint.alpha = 255
                // Tiny yellow Spider-Sense zigzag beside upside-down Spidey's mask while descending
                if (senseIntensity > 0.22f && elapsedMs < 1850f) {
                    drawSpiderSenseRays(
                        canvas,
                        spCenterX - spSz * 0.36f,
                        spTopY + spSz * 0.68f,
                        spSz * 0.24f,
                        (pillAlpha * senseIntensity).coerceIn(0f, 1f),
                        leftSide = true,
                        flipY = false
                    )
                    drawSpiderSenseRays(
                        canvas,
                        spCenterX + spSz * 0.36f,
                        spTopY + spSz * 0.68f,
                        spSz * 0.24f,
                        (pillAlpha * senseIntensity).coerceIn(0f, 1f),
                        leftSide = false,
                        flipY = false
                    )
                }
                canvas.restore()
            }
        }

        // 3. Sleek top pill bar with webbed Spidey mask + crackling yellow Spider-Sense tingle!
        drawTopPillBar(canvas, pillAlpha, compactOnly = false, senseIntensity = senseIntensity, jitterX = tingleJitter)
    }

    private fun drawTopPillBar(
        canvas: Canvas,
        alphaF: Float,
        compactOnly: Boolean,
        senseIntensity: Float,
        jitterX: Float
    ) {
        val a = (alphaF * 255f).toInt().coerceIn(0, 255)
        val r = pillH * 0.5f
        val left = pillLeft + jitterX
        pillRect.set(left, pillTop, left + pillW, pillTop + pillH)

        // Subtle golden Spider-Sense flash halo during initial tingle, cooling to electric blue glow!
        if (senseIntensity > 0.35f) {
            fillPaint.color = Color.argb((a * 0.30f * senseIntensity).toInt(), 250, 204, 21)
            canvas.drawRoundRect(left - 3f * d, pillTop - 3f * d, left + pillW + 3f * d, pillTop + pillH + 3f * d, r + 3f, r + 3f, fillPaint)
        } else {
            fillPaint.color = Color.argb((a * 0.30f).toInt(), 43, 108, 255)
            canvas.drawRoundRect(left - 2f * d, pillTop - 2f * d, left + pillW + 2f * d, pillTop + pillH + 2f * d, r + 2f, r + 2f, fillPaint)
        }

        // Dark glossy glass bar interior
        fillPaint.color = Color.argb((a * 0.94f).toInt(), 11, 17, 32)
        canvas.drawRoundRect(pillRect, r, r, fillPaint)

        // Crisp electric blue border (flashes warm gold edge on initial Spider-Sense tingle!)
        strokePaint.strokeWidth = 1.7f * d
        strokePaint.color = if (senseIntensity > 0.55f) {
            Color.argb((a * 0.95f).toInt(), 250, 204, 21)
        } else {
            Color.argb((a * 0.90f).toInt(), 56, 189, 248)
        }
        canvas.drawRoundRect(pillRect, r, r, strokePaint)

        // Iconic Red Webbed Spider-Man Mask Emblem (replaces phone app icon!)
        val maskCx = left + 22f * d
        val maskCy = pillTop + pillH * 0.5f
        val maskPulse = if (senseIntensity > 0.35f) 1f + sin(elapsedMs * 0.04f) * 0.08f else 1f
        val maskR = 12.2f * d * maskPulse

        // Yellow radiating Spider-Sense lightning + curved squiggles (matches reference image #3!)
        if (!compactOnly && senseIntensity > 0.08f) {
            drawSpiderSenseRays(
                canvas,
                maskCx - maskR * 0.45f,
                maskCy - maskR * 0.52f,
                maskR * 1.15f,
                (alphaF * senseIntensity).coerceIn(0f, 1f),
                leftSide = true,
                flipY = true
            )
        }

        // Mask base red + soft highlight + dark rim
        fillPaint.color = Color.argb(a, 224, 30, 38)
        canvas.drawCircle(maskCx, maskCy, maskR, fillPaint)
        fillPaint.color = Color.argb((a * 0.25f).toInt(), 255, 160, 140)
        canvas.drawCircle(maskCx - maskR * 0.24f, maskCy - maskR * 0.26f, maskR * 0.46f, fillPaint)

        // Thin black spider-web grid lines across mask (classic image #3 detail!)
        strokePaint.strokeWidth = 0.85f * d
        strokePaint.color = Color.argb((a * 0.72f).toInt(), 18, 18, 26)
        canvas.drawLine(maskCx, maskCy - maskR, maskCx, maskCy + maskR, strokePaint)
        canvas.drawLine(maskCx - maskR * 0.92f, maskCy - maskR * 0.25f, maskCx + maskR * 0.92f, maskCy - maskR * 0.25f, strokePaint)
        canvas.drawLine(maskCx - maskR * 0.72f, maskCy - maskR * 0.7f, maskCx + maskR * 0.72f, maskCy + maskR * 0.7f, strokePaint)
        canvas.drawLine(maskCx + maskR * 0.72f, maskCy - maskR * 0.7f, maskCx - maskR * 0.72f, maskCy + maskR * 0.7f, strokePaint)
        canvas.drawCircle(maskCx, maskCy, maskR * 0.58f, strokePaint)

        strokePaint.strokeWidth = 1.3f * d
        strokePaint.color = Color.argb(a, 12, 16, 26)
        canvas.drawCircle(maskCx, maskCy, maskR, strokePaint)

        // Widened expressive white Spider-Sense eyes with bold dark rims!
        val eyeStretch = if (senseIntensity > 0.35f) 1.16f else 1.0f
        fillPaint.color = Color.argb(a, 10, 14, 24)
        canvas.drawOval(maskCx - 8.8f * d, maskCy - 4.8f * d * eyeStretch, maskCx - 1.2f * d, maskCy + 4.4f * d * eyeStretch, fillPaint)
        canvas.drawOval(maskCx + 1.2f * d, maskCy - 4.8f * d * eyeStretch, maskCx + 8.8f * d, maskCy + 4.4f * d * eyeStretch, fillPaint)
        fillPaint.color = Color.argb(a, 255, 255, 255)
        canvas.drawOval(maskCx - 7.1f * d, maskCy - 3.3f * d * eyeStretch, maskCx - 2.3f * d, maskCy + 3.0f * d * eyeStretch, fillPaint)
        canvas.drawOval(maskCx + 2.3f * d, maskCy - 3.3f * d * eyeStretch, maskCx + 7.1f * d, maskCy + 3.0f * d * eyeStretch, fillPaint)

        // Clean single-line Title + subtle message preview
        val tx = maskCx + 12.2f * d + 10f * d
        val maxTextW = (left + pillW - tx - 18f * d).coerceAtLeast(40f)
        textPaint.alpha = a
        subTextPaint.alpha = (a * 0.85f).toInt()
        val displayTitle = if (compactOnly) "${item.appName} notification" else item.title
        val showSub = !compactOnly && !hideText && item.text.isNotEmpty()
        val baseY = pillRect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
        if (!showSub) {
            canvas.drawText(trimText(displayTitle, textPaint, maxTextW), tx, baseY, textPaint)
        } else {
            val tShort = trimText(displayTitle, textPaint, maxTextW * 0.44f)
            canvas.drawText(tShort, tx, baseY, textPaint)
            val subX = tx + textPaint.measureText(tShort) + 6f * d
            val remW = (left + pillW - subX - 16f * d).coerceAtLeast(20f)
            if (remW > 30f * d) {
                canvas.drawText("· " + trimText(item.text, subTextPaint, remW), subX, baseY, subTextPaint)
            }
        }

        // Stacked Queue Count Badge (`+N`) on right edge if more notifications are queued!
        val queued = NotifQueueRepository.pendingCount()
        if (queued > 0) {
            val bx = left + pillW - 10f * d
            val by = pillTop + 6f * d
            fillPaint.color = Color.argb(a, 230, 36, 41)
            canvas.drawCircle(bx, by, 8.5f * d, fillPaint)
            strokePaint.strokeWidth = 1.2f * d
            strokePaint.color = Color.argb(a, 255, 255, 255)
            canvas.drawCircle(bx, by, 8.5f * d, strokePaint)
            badgeTextPaint.alpha = a
            canvas.drawText("+$queued", bx, by - (badgeTextPaint.descent() + badgeTextPaint.ascent()) * 0.5f, badgeTextPaint)
        }
    }

    /** Draws classic comic YELLOW Spider-Sense lightning bolt + radiating squiggle arcs! */
    private fun drawSpiderSenseRays(
        canvas: Canvas,
        ox: Float,
        oy: Float,
        scale: Float,
        alphaF: Float,
        leftSide: Boolean,
        flipY: Boolean
    ) {
        val dirX = if (leftSide) -1f else 1f
        val dirY = if (flipY) -1f else -0.55f
        val a = (alphaF * 255f).toInt().coerceIn(0, 255)

        // Sharp yellow lightning bolt crackling outward from head
        sensePath.reset()
        sensePath.moveTo(ox, oy)
        sensePath.lineTo(ox + dirX * scale * 0.38f, oy + dirY * scale * 0.36f)
        sensePath.lineTo(ox + dirX * scale * 0.16f, oy + dirY * scale * 0.52f)
        sensePath.lineTo(ox + dirX * scale * 0.68f, oy + dirY * scale * 0.92f)

        strokePaint.strokeWidth = 3.2f * d
        strokePaint.color = Color.argb((a * 0.45f).toInt(), 250, 204, 21)
        canvas.drawPath(sensePath, strokePaint)
        strokePaint.strokeWidth = 1.6f * d
        strokePaint.color = Color.argb(a, 254, 240, 138)
        canvas.drawPath(sensePath, strokePaint)

        // 2 flanking curved yellow tingle squiggles!
        strokePaint.strokeWidth = 1.35f * d
        strokePaint.color = Color.argb((a * 0.92f).toInt(), 250, 204, 21)
        sensePath.reset()
        sensePath.moveTo(ox + dirX * scale * 0.25f, oy - scale * 0.08f)
        sensePath.quadTo(ox + dirX * scale * 0.55f, oy - scale * 0.22f, ox + dirX * scale * 0.85f, oy + dirY * scale * 0.22f)
        canvas.drawPath(sensePath, strokePaint)

        sensePath.reset()
        sensePath.moveTo(ox + dirX * scale * 0.05f, oy + dirY * scale * 0.32f)
        sensePath.quadTo(ox + dirX * scale * 0.06f, oy + dirY * scale * 0.66f, ox + dirX * scale * 0.34f, oy + dirY * scale * 0.96f)
        canvas.drawPath(sensePath, strokePaint)
    }

    private fun trimText(raw: String, p: Paint, maxW: Float): String {
        if (p.measureText(raw) <= maxW) return raw
        var s = raw
        while (s.length > 3 && p.measureText("$s…") > maxW) s = s.dropLast(1)
        return "$s…"
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (dismissing) return false
        val insidePill = event.x >= pillLeft - 8f * d && event.x <= pillLeft + pillW + 8f * d &&
            event.y >= 0f && event.y <= pillTop + pillH + 56f * d
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!insidePill) return false
                downX = event.x; downY = event.y
                draggingCard = true
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!draggingCard) return false
                dragOffsetX = event.x - downX
                dragOffsetY = (event.y - downY).coerceAtMost(14f * d)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!draggingCard) return false
                draggingCard = false
                if (abs(dragOffsetX) + abs(dragOffsetY) < 18f * d && event.actionMasked == MotionEvent.ACTION_UP) {
                    try { item.contentIntent?.send() } catch (_: Exception) {}
                    startDismiss()
                } else if (abs(dragOffsetX) > 60f * d || dragOffsetY < -28f * d) {
                    startDismiss()
                } else {
                    dragOffsetX = 0f; dragOffsetY = 0f
                }
                return true
            }
        }
        return false
    }
}
