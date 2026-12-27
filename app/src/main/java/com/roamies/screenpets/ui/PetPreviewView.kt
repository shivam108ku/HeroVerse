package com.roamies.screenpets.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import com.roamies.screenpets.data.PetSettings
import com.roamies.screenpets.data.PetSpecies
import com.roamies.screenpets.data.PetState
import com.roamies.screenpets.data.PlaygroundBounds
import com.roamies.screenpets.engine.FightDirector
import com.roamies.screenpets.engine.MascotRenderer
import com.roamies.screenpets.engine.PetActor
import com.roamies.screenpets.engine.SpriteLibrary
import com.roamies.screenpets.engine.StormVfxEngine
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Interactive in-app battle stage: users can tap BOTH Thor & Thanos, drag them together,
 * or press the Trigger Fight button to preview the full storm cloud, branching lightning,
 * 12-frame fight sequence, and haptic vibration right inside the app!
 */
class PetPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val renderer = MascotRenderer()
    private val storm = StormVfxEngine()
    private val fightDirector = FightDirector(
        storm = storm,
        onVibrate = { timings, amplitudes -> vibrateWaveform(timings, amplitudes) },
        onFightFinished = { onFightDone() }
    )
    private val actors = mutableListOf<PetActor>()
    private var settings = PetSettings()
    private var lastFrameMs = 0L
    private var isPreviewActive = true

    private var draggedActor: PetActor? = null
    private var dragOffsetX = 0f
    private var dragOffsetY = 0f
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var velocityTracker: VelocityTracker? = null

    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(40, 125, 211, 252)
        strokeWidth = 2f
    }
    private val dstRect = RectF()

    init {
        SpriteLibrary.ensureLoaded(context)
    }

    fun setPreviewActive(active: Boolean) {
        if (isPreviewActive == active) return
        isPreviewActive = active
        if (active) {
            lastFrameMs = 0L
            invalidate()
        }
    }

    fun applySettings(newSettings: PetSettings) {
        settings = newSettings
        SpriteLibrary.preloadForSpeciesAsync(context, settings.activeSpecies, settings.enabledSpideyPacks)
        fightDirector.cancel()
        storm.clearAll()
        rebuildActors()
    }

    fun triggerFightNow() {
        if (width <= 0 || height <= 0 || fightDirector.isActive) return
        val floorY = height - 10f
        val bounds = PlaygroundBounds(0f, 0f, width.toFloat(), floorY)
        val sizePx = computePreviewSizePx()
        // Exact 1:1 height match with preview roaming heroes!
        val fightSize = sizePx * 1.28f
        fightDirector.startFight(bounds, width * 0.5f, floorY - sizePx * 0.48f, fightSize)
        actors.forEach { a ->
            a.clearCharge()
            when (a.species) {
                PetSpecies.THOR -> {
                    a.flyTo(fightDirector.centerX - a.sizePx * 0.78f, fightDirector.centerY - a.sizePx * 0.48f)
                    a.flyDuration = 0.4f
                }
                PetSpecies.THANOS -> {
                    a.flyTo(fightDirector.centerX - a.sizePx * 0.18f, fightDirector.centerY - a.sizePx * 0.48f)
                    a.flyDuration = 0.4f
                }
                PetSpecies.SPIDERMAN -> a.startSpideyWebCombo()
                PetSpecies.STUDY_SPIDEY -> Unit
            }
        }
        invalidate()
    }

    fun toggleStudyTimerPreview() {
        actors.filter { it.species == PetSpecies.STUDY_SPIDEY }.forEach {
            it.toggleStudyTimer()
        }
        vibrateWaveform(longArrayOf(0, 30), intArrayOf(0, 110))
        invalidate()
    }

    fun toggleChargePreview(): Boolean {
        var nowOn = false
        actors.filter { it.species == PetSpecies.SPIDERMAN || it.species == PetSpecies.STUDY_SPIDEY }.forEach {
            it.isChargingMode = !it.isChargingMode
            it.batteryPercent = 76
            nowOn = it.isChargingMode
        }
        vibrateWaveform(longArrayOf(0, 35, 50, 35), intArrayOf(0, 120, 0, 150))
        invalidate()
        return nowOn
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildActors()
    }

    private fun rebuildActors() {
        actors.clear()
        if (width <= 0 || height <= 0) return
        val sizePx = computePreviewSizePx()
        val floorY = height - 10f
        val bounds = PlaygroundBounds(0f, 0f, width.toFloat(), floorY)
        val previewRows = bounds.getRowFloorYs(3, sizePx)
        val studyOnly = settings.activeSpecies.isNotEmpty() && settings.activeSpecies.all { it == PetSpecies.STUDY_SPIDEY }
        settings.activeSpecies.forEachIndexed { idx, species ->
            val sx = if (studyOnly) {
                (width - sizePx) * 0.5f
            } else {
                ((width - sizePx) * ((idx + 0.5f) / settings.activeSpecies.size.coerceAtLeast(1)))
                    .coerceIn(0f, (width - sizePx).coerceAtLeast(0f))
            }
            val rowIdx = if (settings.perchOnAppRows && previewRows.size >= 3) {
                when (species) {
                    PetSpecies.SPIDERMAN -> 0
                    PetSpecies.THOR -> 1
                    PetSpecies.THANOS -> 2
                    PetSpecies.STUDY_SPIDEY -> 2
                }
            } else previewRows.lastIndex
            val sy = if (studyOnly) {
                ((height - sizePx) * 0.54f).coerceAtLeast(0f)
            } else {
                previewRows.getOrElse(rowIdx) { (floorY - sizePx).coerceAtLeast(0f) }
            }
            val actor = PetActor(idx, species, sizePx, sx, sy).apply {
                currentRowIndex = rowIdx
                perchFloorY = sy
                syncStudyDurations(settings.studyFocusMinutes, settings.studyBreakMinutes)
                setIdlePose()
                facing = if (species == PetSpecies.THOR || species == PetSpecies.STUDY_SPIDEY) 1 else -1
            }
            actors.add(actor)
        }
        invalidate()
    }

    private fun onFightDone() {
        if (width <= 0 || height <= 0) return
        actors.forEach { a ->
            a.clearCharge()
            a.y = (height - a.sizePx - 12f).coerceAtLeast(0f)
            a.x = if (a.species == PetSpecies.THOR) {
                (width * 0.25f - a.sizePx * 0.5f).coerceIn(0f, (width - a.sizePx).coerceAtLeast(0f))
            } else {
                (width * 0.75f - a.sizePx * 0.5f).coerceIn(0f, (width - a.sizePx).coerceAtLeast(0f))
            }
            a.facing = if (a.species == PetSpecies.THOR) 1 else -1
            a.forceState(if (a.species == PetSpecies.THOR) PetState.SPECIAL else PetState.BOUNCE, 1.8f)
        }
    }

    private fun computePreviewSizePx(): Float {
        val density = resources.displayMetrics.density
        val studyOnly = settings.activeSpecies.isNotEmpty() && settings.activeSpecies.all { it == PetSpecies.STUDY_SPIDEY }
        if (studyOnly) return (118f * density * (settings.sizePercent / 100f)).coerceIn(82f * density, 148f * density)
        return (56f * density * (settings.sizePercent / 100f)).coerceIn(32f * density, 78f * density)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = System.currentTimeMillis()
        val dt = if (lastFrameMs == 0L) 1f / 60f else ((now - lastFrameMs) / 1000f).coerceIn(0.001f, 0.05f)
        lastFrameMs = now

        val floorY = height - 10f
        val studyOnly = settings.activeSpecies.isNotEmpty() && settings.activeSpecies.all { it == PetSpecies.STUDY_SPIDEY }
        val previewSettings = settings.copy(iconRowCount = 3)
        // Subtle mock app-icon grid inside preview (hidden in clean Study Focus Mode!)
        if (!studyOnly && settings.perchOnAppRows && width > 80) {
            val sizePx = computePreviewSizePx()
            val pBounds = PlaygroundBounds(0f, 0f, width.toFloat(), floorY)
            val pRows = pBounds.getRowFloorYs(3, sizePx)
            val cols = 4
            val iconW = sizePx * 0.56f
            val iconGap = (width - cols * iconW) / (cols + 1)
            linePaint.style = Paint.Style.FILL
            linePaint.color = Color.argb(26, 148, 178, 224)
            for (ry in pRows) {
                val top = ry + sizePx * 0.92f - iconW * 0.16f
                if (top < floorY - 4f) {
                    for (c in 0 until cols) {
                        val ix = iconGap + c * (iconW + iconGap)
                        canvas.drawRoundRect(ix, top, ix + iconW, (top + iconW * 0.36f).coerceAtMost(floorY), 8f, 8f, linePaint)
                    }
                }
            }
            linePaint.style = Paint.Style.STROKE
            linePaint.color = Color.argb(38, 125, 211, 252)
            for (ry in pRows) {
                val lineY = (ry + sizePx * 0.92f).coerceAtMost(floorY)
                canvas.drawLine(24f, lineY, width - 24f, lineY, linePaint)
            }
        } else {
            canvas.drawLine(24f, floorY, width - 24f, floorY, linePaint)
        }

        storm.update(dt)
        fightDirector.update(dt)

        val bounds = PlaygroundBounds(0f, 0f, width.toFloat(), floorY)
        if (fightDirector.isActive && fightDirector.phase != FightDirector.Phase.GATHERING) {
            storm.draw(canvas, width.toFloat(), height.toFloat())
            val bmp = SpriteLibrary.getFightFrame(fightDirector.currentFrame)
            if (bmp != null) {
                val half = fightDirector.fightSize * 0.5f * fightDirector.frameScale
                val cx = fightDirector.centerX + fightDirector.shakeX + fightDirector.lungeX
                val cy = fightDirector.centerY + fightDirector.shakeY + fightDirector.lungeY + fightDirector.idlePulseY(storm.time)
                val c = fightDirector.glowColor
                glowPaint.color = Color.argb(46, Color.red(c), Color.green(c), Color.blue(c))
                canvas.drawCircle(cx, cy, half * 1.08f, glowPaint)
                glowPaint.color = Color.argb(72, Color.red(c), Color.green(c), Color.blue(c))
                canvas.drawCircle(cx, cy, half * 0.76f, glowPaint)
                canvas.save()
                canvas.translate(cx, cy)
                if (abs(fightDirector.tiltDeg) > 0.1f) canvas.rotate(fightDirector.tiltDeg)
                dstRect.set(-half, -half, half, half)
                canvas.drawBitmap(bmp, null, dstRect, bmpPaint)
                canvas.restore()
            }
        } else {
            for (actor in actors) {
                actor.update(dt, bounds, previewSettings)
                if (actor.species == PetSpecies.THOR &&
                    (actor.state == PetState.FLYING || actor.isCharged || actor.state == PetState.SPECIAL)
                ) {
                    storm.drawFloatingThorCloud(
                        canvas,
                        actor.x + actor.sizePx * 0.5f,
                        actor.y,
                        actor.sizePx,
                        energized = actor.isCharged || actor.state == PetState.SPECIAL
                    )
                }
                if (actor.emitTrailNow) {
                    val col = when (actor.species) {
                        PetSpecies.THOR -> Color.rgb(56, 204, 255)
                        PetSpecies.THANOS -> Color.rgb(245, 183, 49)
                        PetSpecies.SPIDERMAN -> Color.rgb(244, 248, 255)
                        PetSpecies.STUDY_SPIDEY -> Color.rgb(16, 185, 129)
                    }
                    storm.spawnSparks(actor.x + actor.sizePx * 0.5f, actor.y + actor.sizePx * 0.6f, 3, col, actor.sizePx * 1.2f, 80f)
                }
                if (actor.activeWebRopeMode() > 0) {
                    renderer.drawScreenWebRopes(canvas, actor, storm.time)
                }
                renderer.draw(canvas, actor, actor.x, actor.y)
            }
            storm.draw(canvas, width.toFloat(), height.toFloat())
        }

        if (isPreviewActive && isAttachedToWindow && visibility == VISIBLE) {
            val fast = fightDirector.isActive || draggedActor != null || storm.isActive()
            if (fast) postInvalidateOnAnimation()
            else postInvalidateDelayed(33L)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (fightDirector.isActive) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hit = actors.asReversed().firstOrNull {
                    event.x >= it.x && event.x <= it.x + it.sizePx &&
                        event.y >= it.y && event.y <= it.y + it.sizePx
                } ?: return false

                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                draggedActor = hit
                downX = event.x
                downY = event.y
                dragOffsetX = event.x - hit.x
                dragOffsetY = event.y - hit.y
                moved = false
                hit.startDrag()
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val a = draggedActor ?: return false
                velocityTracker?.addMovement(event)
                if (abs(event.x - downX) > 10f || abs(event.y - downY) > 10f) moved = true
                a.moveDragTo(event.x - dragOffsetX, event.y - dragOffsetY)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val a = draggedActor ?: return false
                velocityTracker?.addMovement(event)
                velocityTracker?.computeCurrentVelocity(1000)
                val vx = velocityTracker?.xVelocity ?: 0f
                val vy = velocityTracker?.yVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null

                val previewBounds = PlaygroundBounds(0f, 0f, width.toFloat(), height - 10f)
                val previewSettings = settings.copy(iconRowCount = 3)
                if (!moved && event.actionMasked == MotionEvent.ACTION_UP) {
                    a.releaseDrag(0f, 0f, previewBounds, previewSettings)
                    handlePreviewTap(a)
                } else {
                    a.releaseDrag(vx, vy, previewBounds, previewSettings)
                    val rival = actors.firstOrNull { it.species != a.species && it.species != PetSpecies.STUDY_SPIDEY }
                    if (a.species != PetSpecies.STUDY_SPIDEY && rival != null && settings.allowProximityFight && hypot(a.x - rival.x, a.y - rival.y) < a.sizePx * 0.85f) {
                        triggerFightNow()
                    }
                }
                draggedActor = null
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handlePreviewTap(tapped: PetActor) {
        if (tapped.species == PetSpecies.STUDY_SPIDEY) {
            tapped.toggleStudyTimer()
            vibrateWaveform(longArrayOf(0, 30), intArrayOf(0, 110))
            return
        }
        val cx = tapped.x + tapped.sizePx * 0.5f
        val cy = tapped.y + tapped.sizePx * 0.5f
        if (tapped.species == PetSpecies.SPIDERMAN) {
            tapped.startSpideyWebCombo()
            storm.spawnShockRing(cx, cy, Color.rgb(244, 248, 255), tapped.sizePx * 0.9f, 0.28f)
            storm.spawnSparks(cx, cy, 10, Color.rgb(244, 248, 255), 280f, 160f)
            storm.spawnSparks(cx, cy, 8, Color.rgb(239, 68, 68), 250f, 200f)
            vibrateWaveform(longArrayOf(0, 35, 35, 50), intArrayOf(0, 160, 0, 195))
            return
        }
        tapped.chargeForBattle(6.5f)
        if (tapped.species == PetSpecies.THOR) {
            storm.triggerLightning(cx, 0f, cx, cy, Color.rgb(56, 204, 255), 6f, 0.25f, 0.26f, 1)
            storm.spawnSparks(cx, cy, 12, Color.rgb(125, 211, 252), 300f)
            vibrateWaveform(longArrayOf(0, 65), intArrayOf(0, 190))
        } else {
            storm.spawnShockRing(cx, cy, Color.rgb(245, 183, 49), 110f, 0.28f)
            storm.spawnSparks(cx, cy, 10, Color.rgb(253, 224, 71), 300f)
            vibrateWaveform(longArrayOf(0, 50), intArrayOf(0, 165))
        }
        val thorCharged = actors.any { it.species == PetSpecies.THOR && it.isCharged }
        val thanosCharged = actors.any { it.species == PetSpecies.THANOS && it.isCharged }
        if (thorCharged && thanosCharged) {
            triggerFightNow()
        }
    }

    private fun vibrateWaveform(timings: LongArray, amplitudes: IntArray) {
        if (!settings.hapticFeedback) return
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (vibrator.hasAmplitudeControl()) {
                    vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
                } else {
                    vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
                }
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(timings, -1)
            }
        } catch (_: Exception) {
        }
    }
}
