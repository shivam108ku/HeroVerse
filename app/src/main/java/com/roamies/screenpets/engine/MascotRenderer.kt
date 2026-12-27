package com.roamies.screenpets.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import android.os.Build
import com.roamies.screenpets.data.PetSpecies
import com.roamies.screenpets.data.PetState
import com.roamies.screenpets.theme.PhoneEvent
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * High-performance crisp hero renderer featuring:
 *  - Articulated 2-leg stride walking AND rapid running knee-swing (for Thor, Thanos & Spider-Man!)
 *  - Movie-style 4-point alternating Spider-Crawl articulation (`CRAWL_ON_ICON` / `web_04` / `crawl`)
 *  - Real behind-the-app-icon masking (`clipOutRect`) so heroes genuinely HIDE & PEEK behind real icons!
 *  - Zero per-frame Shader allocations for buttery 60/30 FPS battery efficiency
 */
class MascotRenderer {

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fxPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val stickerStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val sensePath = Path()
    private val dstRect = RectF()

    fun draw(canvas: Canvas, actor: PetActor, drawX: Float, drawY: Float) {
        val s = actor.sizePx
        val t = actor.animTime
        val sp = actor.species

        if (actor.isChargingMode && (sp == PetSpecies.SPIDERMAN || sp == PetSpecies.STUDY_SPIDEY)) {
            drawChargingSpidey(canvas, actor, drawX, drawY)
            return
        }

        if (sp == PetSpecies.STUDY_SPIDEY) {
            drawStudySpidey(canvas, actor, drawX, drawY)
            return
        }

        val bmp = selectBitmap(actor)
        val isSpidey = sp == PetSpecies.SPIDERMAN
        val isWalking = actor.state == PetState.WALK_LEFT || actor.state == PetState.WALK_RIGHT
        val isSpideyRun = isSpidey && isWalking && actor.spideyCategory == "daily" && actor.spideyFrame == 4
        val isCrawling = actor.state == PetState.CRAWL_ON_ICON ||
            (actor.state == PetState.HIDE_BEHIND_ICON && actor.isEmergingCrawlFromIcon) ||
            (isSpidey && isWalking && actor.spideyCategory == "web" && actor.spideyFrame == 4) ||
            (isSpidey && isWalking && actor.spideyCategory == "icon" && actor.spideyFrame == 1)

        val walkSpeed = if (isSpideyRun) 17f else if (isCrawling) 10.5f else 12f
        val walkPhase = t * walkSpeed
        val stride = if (isWalking || isCrawling) sin(walkPhase) else 0f
        val liftBob = if (isCrawling) -abs(stride) * s * 0.022f else if (isWalking) -abs(stride) * s * 0.055f else 0f

        canvas.save()

        // REAL APP-ICON HIDE MASK: clips out ONLY the rounded visual icon square (never the text label!)
        val maskIcon = actor.hideClipIconRect
        if (actor.state == PetState.HIDE_BEHIND_ICON && maskIcon != null) {
            val localLeft = maskIcon.left - actor.x + drawX
            val localTop = maskIcon.top - actor.y + drawY
            val localRight = maskIcon.right - actor.x + drawX
            val localBottom = maskIcon.bottom - actor.y + drawY
            val rad = (maskIcon.width().coerceAtMost(maskIcon.height())) * 0.24f
            sensePath.reset()
            sensePath.addRoundRect(localLeft, localTop, localRight, localBottom, rad, rad, Path.Direction.CW)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                canvas.clipOutPath(sensePath)
            } else {
                @Suppress("DEPRECATION")
                canvas.clipPath(sensePath, Region.Op.DIFFERENCE)
            }
        }

        // Live white spider-web line while swinging or hanging!
        if (isSpidey && ((actor.state == PetState.FLYING && actor.spideyCategory == "web" && actor.spideyFrame in 1..2) ||
                (actor.state == PetState.CLIMB_CEILING && actor.spideyCategory == "web" && actor.spideyFrame == 3))
        ) {
            fxPaint.style = Paint.Style.STROKE
            fxPaint.strokeWidth = (s * 0.025f).coerceAtLeast(1.8f)
            fxPaint.color = Color.argb(230, 240, 246, 255)
            val anchorX = drawX + s * (0.5f + actor.facing * 0.14f)
            canvas.drawLine(anchorX, drawY + s * 0.2f, anchorX - actor.facing * s * 0.06f, drawY, fxPaint)
        }

        val cx = drawX + s * 0.5f
        val isSneakyLurk = actor.state == PetState.HIDE_BEHIND_ICON && !actor.isEmergingCrawlFromIcon
        // Lively procedural bounce/float on story frames so ZERO Spider-Man pose ever looks like a frozen sticker!
        val animExtraY = when {
            isSneakyLurk || actor.sleepingInWebLoop -> 0f
            isSpidey && ((actor.spideyCategory == "daily" && actor.spideyFrame == 3) ||
                (actor.spideyCategory == "hang" && actor.spideyFrame == 9)) -> -abs(sin(t * 7.5f)) * s * 0.14f
            isSpidey && actor.spideyCategory == "web" && actor.spideyFrame == 1 -> sin(t * 4.5f) * s * 0.05f
            isSpidey && actor.spideyCategory == "fight" && actor.spideyFrame in listOf(1, 2, 7, 8) -> -abs(sin(t * 9.0f)) * s * 0.04f
            else -> 0f
        }
        val animExtraX = if (isSpidey && actor.spideyCategory == "icon" && actor.spideyFrame == 11) {
            sin(t * 28f) * s * 0.025f
        } else 0f
        val cy = drawY + s * (if (actor.sleepingInWebLoop) 0.48f else 0.52f) +
            (if (isSneakyLurk) 0f else actor.bounceOffsetY() + liftBob + animExtraY)
        canvas.translate(cx + animExtraX, cy)

        // Subtle cozy breathing when curled up sleeping OR gentle alive breathing on every story pose!
        if (actor.sleepingInWebLoop) {
            val breath = 1.0f + sin(t * 1.9f) * 0.025f
            canvas.scale(breath, breath)
        } else if (isSpidey && !isSneakyLurk && actor.state != PetState.DRAGGING) {
            val alive = 1.0f + sin(t * 4.2f) * 0.026f
            canvas.scale(alive, 2f - alive)
        }

        // Ground shadow ONLY for upright standing/walking stances (never floating under icon poses!)
        if (actor.state in FLOOR_STATES && !(isSpidey && actor.spideyCategory == "icon")) {
            val shadowScale = if (isWalking || isCrawling) 1f - abs(stride) * 0.14f else 1f
            fxPaint.style = Paint.Style.FILL
            fxPaint.color = Color.argb(68, 0, 0, 0)
            val sy = s * 0.35f - liftBob
            dstRect.set(-s * 0.27f * shadowScale, sy, s * 0.27f * shadowScale, sy + s * 0.09f)
            canvas.drawOval(dstRect, fxPaint)
        }

        // Footstep dust puffs behind stepping boots while walking / running!
        if (isWalking && !isCrawling) {
            val puffPhase = (walkPhase / Math.PI).toFloat() % 1f
            val puffX = -actor.facing * s * (0.14f + puffPhase * 0.22f)
            val puffY = s * 0.36f - liftBob - puffPhase * s * 0.08f
            fxPaint.style = Paint.Style.FILL
            fxPaint.color = Color.argb(((1f - puffPhase) * (if (isSpideyRun) 150f else 110f)).toInt().coerceIn(0, 150), 215, 228, 245)
            canvas.drawCircle(puffX, puffY, s * (0.032f + puffPhase * 0.04f), fxPaint)
        }

        // Charged battle aura (no expensive per-frame Shader alloc)
        if (actor.isCharged || (actor.state == PetState.SPECIAL && !isSpidey)) {
            val pulse = 0.45f + sin(t * 13f) * 0.25f
            fxPaint.style = Paint.Style.FILL
            fxPaint.color = Color.argb((pulse * 85f).toInt(), Color.red(sp.primaryColor), Color.green(sp.primaryColor), Color.blue(sp.primaryColor))
            canvas.drawCircle(0f, 0f, s * 0.44f, fxPaint)
            fxPaint.style = Paint.Style.STROKE
            fxPaint.strokeWidth = 2.5f
            fxPaint.color = Color.argb((pulse * 190f).toInt(), Color.red(sp.primaryColor), Color.green(sp.primaryColor), Color.blue(sp.primaryColor))
            canvas.drawCircle(0f, 0f, s * 0.45f, fxPaint)
        }

        val spideyPreOriented = isSpidey && actor.state == PetState.CLIMB_CEILING &&
            (actor.spideyCategory == "hang" || (actor.spideyCategory == "web" && (actor.spideyFrame == 3 || actor.spideyFrame == 6)))

        when (actor.state) {
            PetState.DRAGGING -> canvas.rotate(actor.dragSway, 0f, -s * 0.34f)
            PetState.FLINGING -> canvas.rotate((actor.vx * 0.025f).coerceIn(-30f, 30f))
            PetState.FLYING -> {
                if (isSpidey && (actor.spideyFrame == 5 || actor.spideyFrame == 7)) {
                    canvas.rotate(actor.facing * t * 320f)
                } else {
                    canvas.rotate(actor.facing * 14f)
                }
            }
            PetState.WALK_LEFT, PetState.WALK_RIGHT -> {
                val lean = if (isSpideyRun) 11f else if (isCrawling) 2f else 4.5f
                canvas.rotate(actor.facing * (lean + stride * 3.0f))
            }
            PetState.CRAWL_ON_ICON -> canvas.rotate(actor.facing * (stride * 2.5f))
            PetState.CLIMB_CEILING -> if (!spideyPreOriented) canvas.scale(1f, -1f)
            PetState.TRIPPING -> if (!isSpidey) canvas.rotate(actor.facing * 20f, 0f, s * 0.26f)
            PetState.WINK, PetState.IDLE, PetState.SIT -> {
                if (isSpidey && !actor.sleepingInWebLoop) {
                    val cat = actor.spideyCategory
                    val fr = actor.spideyFrame
                    when {
                        // True 360° flips, rolls & spin-kicks!
                        (cat == "web" && fr in listOf(5, 7, 11)) || (cat == "fight" && fr == 8) ->
                            canvas.rotate(actor.facing * t * 390f)
                        // Pendulum sway on web-swing / jhula!
                        cat == "hang" && fr in listOf(2, 3, 4, 11) ->
                            canvas.rotate(sin(t * 3.4f) * 11f, 0f, -s * 0.40f)
                        // Subtle alive sway on every other cute/hero/emotion pose!
                        else -> canvas.rotate(sin(t * 3.2f) * 3.6f, 0f, s * 0.32f)
                    }
                }
            }
            else -> Unit
        }

        canvas.scale(actor.facing * actor.squashX, actor.squashY)

        if (bmp != null) {
            val half = s * 0.48f
            dstRect.set(-half, -half, half, half)
            when {
                isCrawling -> drawMovieSpiderCrawl(canvas, bmp, s, half, stride)
                isWalking -> drawArticulatedWalk(canvas, bmp, s, half, stride, fastRun = isSpideyRun)
                else -> canvas.drawBitmap(bmp, null, dstRect, bitmapPaint)
            }
        } else {
            fxPaint.style = Paint.Style.FILL
            fxPaint.color = sp.primaryColor
            canvas.drawCircle(0f, 0f, s * 0.32f, fxPaint)
        }

        canvas.restore()

        // Shield shimmer in front of hero while taking cover (`DEFEND_COVER`)
        if (actor.state == PetState.DEFEND_COVER) {
            val sx = drawX + s * (0.5f + actor.facing * 0.36f)
            val sy = drawY + s * 0.56f
            val shieldA = (110 + sin(t * 7f) * 45).toInt().coerceIn(55, 170)
            fxPaint.style = Paint.Style.STROKE
            fxPaint.strokeWidth = 3f
            fxPaint.color = Color.argb(shieldA, Color.red(sp.primaryColor), Color.green(sp.primaryColor), Color.blue(sp.primaryColor))
            dstRect.set(sx - s * 0.14f, sy - s * 0.28f, sx + s * 0.14f, sy + s * 0.28f)
            canvas.drawArc(dstRect, if (actor.facing > 0) -65f else 115f, 130f, false, fxPaint)
        }

        // Subtle spinning dizzy stars when shaken (`emo_06`)!
        if (isSpidey && actor.spideyCategory == "emo" && actor.spideyFrame == 6) {
            fxPaint.style = Paint.Style.FILL
            fxPaint.color = Color.argb(235, 251, 191, 36)
            for (i in 0..2) {
                val ang = t * 5.2f + i * (Math.PI.toFloat() * 2f / 3f)
                val sx = drawX + s * 0.5f + cos(ang) * s * 0.24f
                val sy = drawY + s * 0.14f + sin(ang) * s * 0.06f
                canvas.drawCircle(sx, sy, (s * 0.032f).coerceAtLeast(2.6f), fxPaint)
            }
        }

        if (actor.state == PetState.SLEEP && !isSpidey) {
            drawSleepZzz(canvas, drawX + s * 0.74f, drawY + s * 0.22f, s, t)
        }

        // Classic Spider-Sense YELLOW lightning + squiggles & expressive comic sticker badges!
        if (isSpidey) {
            val senseActive = (actor.notifDropActive && actor.notifDropElapsed < 1.15f) ||
                actor.activePhoneEvent == PhoneEvent.NOTIFICATION ||
                (actor.spideyCategory == "emo" && actor.spideyFrame == 5)
            if (senseActive) {
                drawSpiderSenseTingle(canvas, drawX + s * 0.5f, drawY + s * 0.22f, s, t)
            }
            drawSpideyStickerReaction(canvas, actor, drawX, drawY, s, t)
        }

        if (actor.popHeartTimer > 0f) {
            val p = 1f - (actor.popHeartTimer / 1.1f).coerceIn(0f, 1f)
            val a = ((1f - p) * 230f).toInt().coerceIn(0, 230)
            fxPaint.style = Paint.Style.STROKE
            fxPaint.strokeWidth = 3f + (1f - p) * 4f
            fxPaint.color = Color.argb(a, Color.red(sp.primaryColor), Color.green(sp.primaryColor), Color.blue(sp.primaryColor))
            canvas.drawCircle(drawX + s * 0.5f, drawY + s * 0.48f, s * (0.24f + p * 0.28f), fxPaint)
        }
    }

    /**
     * Ultra-clean, ZERO-circle Study Spidey renderer:
     *  - NO circle ring or round halo behind him!
     *  - Gently sways like a real web-jhula/hammock pendulum (`study_jhula_read`, `hang_11`, `hang_06`, `hang_05`, `hang_07`)
     *  - Subtle golden motes while reading textbook / thinking
     *  - Minimal glass Pomodoro pill tucked cleanly under him ONLY when timer is active/paused!
     */
    private fun drawStudySpidey(canvas: Canvas, actor: PetActor, drawX: Float, drawY: Float) {
        val s = actor.sizePx
        val t = actor.animTime
        val isThumb = actor.isStudyThumbnail
        val isBreak = actor.studyIsBreak
        val accent = if (isBreak) Color.rgb(56, 189, 248) else Color.rgb(16, 185, 129)
        val cx = drawX + s * 0.5f
        val showPill = !isThumb && (actor.studyTimerRunning || actor.studyRemainingSec < actor.studyTotalSec || actor.studyEncourageTimer > 0f)
        val poseNum = if (actor.studyEncourageTimer > 0f) 11 else actor.studyPoseIndex
        val swayDeg = if (isThumb) 0f else actor.activePendulumDeg()
        val cy = drawY + s * (if (showPill) 0.43f else 0.50f) + sin(t * 1.6f) * s * 0.012f

        // Crisp Study Spidey sprite (pivoted near top web anchor for natural pendulum sway!)
        val bmp = SpriteLibrary.getStudyFrame(poseNum)
        canvas.save()
        canvas.translate(cx, cy)
        if (abs(swayDeg) > 0.05f) {
            canvas.rotate(swayDeg, 0f, -s * 0.44f)
        }
        canvas.scale(actor.squashX, actor.squashY)
        if (bmp != null) {
            val half = s * (if (isThumb) 0.48f else 0.45f)
            dstRect.set(-half, -half, half, half)
            canvas.drawBitmap(bmp, null, dstRect, bitmapPaint)
        }
        canvas.restore()

        // Delicate floating gold dust motes while reading/thinking
        if (!isThumb && !isBreak && poseNum in listOf(1, 2, 7, 8)) {
            fxPaint.style = Paint.Style.FILL
            for (i in 0..2) {
                val ph = (t * 0.25f + i * 0.34f) % 1f
                val mx = cx + (i - 1) * s * 0.24f + sin(ph * Math.PI * 2 + i).toFloat() * s * 0.04f
                val my = cy + s * 0.14f - ph * s * 0.40f
                val ma = (sin(ph * Math.PI) * 185).toInt().coerceIn(0, 185)
                fxPaint.color = Color.argb(ma, 251, 191, 36)
                canvas.drawCircle(mx, my, (s * 0.018f).coerceAtLeast(1.5f), fxPaint)
            }
        }

        // Sleek compact glass Pomodoro pill tucked cleanly under him (zero outer circle!)
        if (showPill) {
            val label = when {
                actor.studyEncourageTimer > 0f && actor.studyStatusBanner.isNotEmpty() -> actor.studyStatusBanner
                isBreak -> "BRK ${actor.formatStudyTime()}"
                else -> actor.formatStudyTime()
            }
            val pillW = s * 0.72f
            val pillH = (s * 0.20f).coerceAtLeast(18f)
            val pillTop = (drawY + s - pillH - 2f).coerceAtLeast(drawY + s * 0.74f)
            dstRect.set(cx - pillW * 0.5f, pillTop, cx + pillW * 0.5f, pillTop + pillH)

            fxPaint.style = Paint.Style.FILL
            fxPaint.color = Color.argb(218, 10, 18, 30)
            canvas.drawRoundRect(dstRect, pillH * 0.5f, pillH * 0.5f, fxPaint)

            fxPaint.style = Paint.Style.STROKE
            fxPaint.strokeWidth = 1.6f
            fxPaint.color = Color.argb(210, Color.red(accent), Color.green(accent), Color.blue(accent))
            canvas.drawRoundRect(dstRect, pillH * 0.5f, pillH * 0.5f, fxPaint)

            textPaint.color = if (actor.studyTimerRunning) Color.WHITE else Color.rgb(203, 213, 225)
            textPaint.textSize = (pillH * 0.56f).coerceAtLeast(9f)
            val baseY = dstRect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(label, cx, baseY, textPaint)
        }
    }

    /**
     * Premium GIF-style animated Phone Charging Spidey:
     *  - NO ugly outer circle!
     *  - Smoothly loops web-swing pendulum (hang_02 -> hang_03 -> hang_04 -> hang_03),
     *    web hammock recharge (hang_06), and heart-eyes / cozy nap near 100%!
     *  - Rising emerald/cyan/gold energy bubbles + sleek live animated battery pill (`⚡ 74%` / `⚡ FULL`)
     */
    private fun drawChargingSpidey(canvas: Canvas, actor: PetActor, drawX: Float, drawY: Float) {
        val s = actor.sizePx
        val t = actor.animTime
        val pct = actor.batteryPercent.coerceIn(0, 100)
        val isFull = pct >= 98
        val accent = when {
            isFull -> Color.rgb(56, 189, 248)  // crisp electric sky-cyan at FULL!
            pct >= 75 -> Color.rgb(251, 191, 36) // warm golden surge
            else -> Color.rgb(52, 211, 153)      // vibrant emerald charge
        }

        val cx = drawX + s * 0.5f
        val cy = drawY + s * 0.43f + sin(t * 2.4f) * s * 0.018f
        val swayDeg = actor.activePendulumDeg()

        // Smooth multi-frame GIF-like cycle: hammock juice / web swing / thumbs-up & heart-eyes at 100%!
        val phase = (t * 0.42f).toInt() % 3
        val bmp = when {
            pct >= 95 -> if (phase == 0) SpriteLibrary.getChargeFrame(7) // heart-eyes
                         else if (phase == 1) SpriteLibrary.getSpideyFrame("daily", 11) // thumbs-up!
                         else SpriteLibrary.getChargeFrame(6) // hammock nap
            phase == 1 -> SpriteLibrary.getSpideyFrame("daily", 8) // drinking juice while charging!
            phase == 2 -> SpriteLibrary.getChargeFrame(5) // relaxing in web hammock
            else -> {
                val swingSeq = intArrayOf(2, 3, 4, 3)
                SpriteLibrary.getChargeFrame(swingSeq[(t * 2.4f).toInt() % 4])
            }
        }

        // Subtle rising energy orbs (no heavy circle!)
        fxPaint.style = Paint.Style.FILL
        for (i in 0..3) {
            val ph = (t * 0.65f + i * 0.25f) % 1f
            val bx = cx + sin(ph * Math.PI * 2 + i * 1.7).toFloat() * s * 0.30f
            val by = drawY + s * 0.72f - ph * s * 0.62f
            val ba = (sin(ph * Math.PI) * 210).toInt().coerceIn(0, 210)
            fxPaint.color = Color.argb(ba, Color.red(accent), Color.green(accent), Color.blue(accent))
            canvas.drawCircle(bx, by, (s * (0.022f + (i % 2) * 0.01f)).coerceAtLeast(1.8f), fxPaint)
        }

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(swayDeg, 0f, -s * 0.44f)
        canvas.scale(actor.squashX, actor.squashY)
        if (bmp != null) {
            val half = s * 0.45f
            dstRect.set(-half, -half, half, half)
            canvas.drawBitmap(bmp, null, dstRect, bitmapPaint)
        }
        canvas.restore()

        // Sleek compact animated Battery % pill tucked cleanly beneath Spidey!
        val pillW = s * 0.80f
        val pillH = (s * 0.21f).coerceAtLeast(20f)
        val pillTop = (drawY + s - pillH - 2f).coerceAtLeast(drawY + s * 0.74f)
        val pillLeft = cx - pillW * 0.5f
        dstRect.set(pillLeft, pillTop, pillLeft + pillW, pillTop + pillH)

        fxPaint.style = Paint.Style.FILL
        fxPaint.color = Color.argb(226, 8, 16, 28)
        canvas.drawRoundRect(dstRect, pillH * 0.5f, pillH * 0.5f, fxPaint)

        // Animated liquid charge bar inside the pill!
        val pad = 2.5f
        val maxFillW = (pillW - pad * 2f).coerceAtLeast(4f)
        val pulse = if (isFull) 1f else (0.94f + sin(t * 4f) * 0.06f)
        val fillW = maxFillW * ((pct / 100f) * pulse).coerceIn(0.08f, 1f)
        fxPaint.color = Color.argb(120, Color.red(accent), Color.green(accent), Color.blue(accent))
        canvas.drawRoundRect(pillLeft + pad, pillTop + pad, pillLeft + pad + fillW, pillTop + pillH - pad, pillH * 0.42f, pillH * 0.42f, fxPaint)

        fxPaint.style = Paint.Style.STROKE
        fxPaint.strokeWidth = 1.6f
        fxPaint.color = Color.argb(225, Color.red(accent), Color.green(accent), Color.blue(accent))
        canvas.drawRoundRect(dstRect, pillH * 0.5f, pillH * 0.5f, fxPaint)

        val label = if (isFull) "⚡ FULL" else "⚡ $pct%"
        textPaint.color = Color.WHITE
        textPaint.textSize = (pillH * 0.55f).coerceAtLeast(9f)
        val baseY = dstRect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
        canvas.drawText(label, cx, baseY, textPaint)
    }

    /**
     * Draws translucent white web silk anchor ropes from the TOP of the screen (`y = 0`)
     * straight down to Study Spidey's / Charging Spidey's hammock or hanging rope tips!
     * When charging, tiny glowing energy pulses slide straight DOWN the web silk into Spidey!
     */
    fun drawScreenWebRopes(canvas: Canvas, actor: PetActor, timeSec: Float) {
        val ropeMode = actor.activeWebRopeMode()
        if (ropeMode == 0) return
        val s = actor.sizePx
        if (ropeMode == 3) {
            // Diagonal corner web-zip thread shooting straight from wrist to lower-LEFT/RIGHT screen edge!
            val hx = actor.x + s * (0.5f + actor.webZipSide * 0.28f)
            val hy = actor.y + s * 0.36f
            val ax = if (actor.webZipSide < 0) 0f else canvas.width.toFloat()
            val ay = actor.webZipTargetY + s * 0.34f
            val shootP = (actor.webZipProgress() / 0.22f).coerceIn(0f, 1f)
            val tipX = hx + (ax - hx) * shootP
            val tipY = hy + (ay - hy) * shootP

            fxPaint.style = Paint.Style.STROKE
            fxPaint.strokeCap = Paint.Cap.ROUND
            fxPaint.strokeWidth = (s * 0.048f).coerceAtLeast(3.4f)
            fxPaint.color = Color.argb(68, 210, 232, 255)
            canvas.drawLine(hx, hy, tipX, tipY, fxPaint)
            fxPaint.strokeWidth = (s * 0.021f).coerceAtLeast(1.8f)
            fxPaint.color = Color.argb(242, 255, 255, 255)
            canvas.drawLine(hx, hy, tipX, tipY, fxPaint)

            // Tiny web-splat anchor dot once thread hits the left/right screen edge!
            if (shootP >= 0.96f) {
                fxPaint.style = Paint.Style.FILL
                fxPaint.color = Color.argb(210, 245, 250, 255)
                canvas.drawCircle(ax, ay, (s * 0.055f).coerceAtLeast(4.5f), fxPaint)
            }
            return
        }
        val cx = actor.x + s * 0.5f
        val topAnchorY = actor.y + s * 0.14f
        val swayPx = sin(actor.activePendulumDeg() * Math.PI / 180.0).toFloat() * s * 0.35f

        fxPaint.style = Paint.Style.STROKE
        fxPaint.strokeWidth = (s * 0.022f).coerceAtLeast(1.8f)
        fxPaint.color = Color.argb(175, 241, 245, 249)

        val anchors = if (ropeMode == 2) {
            listOf(cx - s * 0.31f + swayPx to cx - s * 0.36f, cx + s * 0.31f + swayPx to cx + s * 0.36f)
        } else {
            listOf(cx + swayPx to cx)
        }

        for ((bx, tx) in anchors) {
            canvas.drawLine(tx, 0f, bx, topAnchorY, fxPaint)
            // Live electric charging pulse sliding down the web silk into Spidey!
            if (actor.isChargingMode && topAnchorY > 24f) {
                val ph = (timeSec * 0.9f) % 1f
                val px = tx + (bx - tx) * ph
                val py = topAnchorY * ph
                val pulseColor = when {
                    actor.batteryPercent >= 98 -> Color.rgb(56, 189, 248)
                    actor.batteryPercent >= 75 -> Color.rgb(251, 191, 36)
                    else -> Color.rgb(52, 211, 153)
                }
                fxPaint.style = Paint.Style.FILL
                fxPaint.color = Color.argb(235, Color.red(pulseColor), Color.green(pulseColor), Color.blue(pulseColor))
                canvas.drawCircle(px, py, (s * 0.036f).coerceAtLeast(3.0f), fxPaint)
                fxPaint.style = Paint.Style.STROKE
                fxPaint.color = Color.argb(175, 241, 245, 249)
            }
        }
    }

    /**
     * Draws a sleek translucent glass notification card lowered beneath Spidey on a web thread!
     * Strictly privacy-safe (shows generic bell dot + "New notification", ZERO message text read!).
     */
    fun drawNotifDropBadge(canvas: Canvas, actor: PetActor, timeSec: Float) {
        if (!actor.notifDropActive || actor.notifCardAlpha <= 0.02f) return
        val s = actor.sizePx
        val cx = actor.x + s * 0.5f
        val swayPx = sin(timeSec * 3.0f) * s * 0.05f
        val cardCx = cx + swayPx
        val startY = actor.y + s * 0.72f
        val cardTop = actor.y + actor.notifCardOffsetY
        val cardW = (s * 2.15f).coerceAtLeast(180f)
        val cardH = (s * 0.58f).coerceAtLeast(52f)
        val alpha = (actor.notifCardAlpha * 255f).toInt().coerceIn(0, 255)

        // Crisp white web line from Spidey straight down to the floating notification card!
        fxPaint.style = Paint.Style.STROKE
        fxPaint.strokeWidth = (s * 0.022f).coerceAtLeast(2.0f)
        fxPaint.color = Color.argb((alpha * 0.85f).toInt(), 248, 250, 252)
        canvas.drawLine(cx, startY, cardCx, cardTop, fxPaint)

        // Razor-thin subtle outer glow border
        dstRect.set(cardCx - cardW * 0.5f - 1f, cardTop - 1f, cardCx + cardW * 0.5f + 1f, cardTop + cardH + 1f)
        fxPaint.style = Paint.Style.FILL
        fxPaint.color = Color.argb((alpha * 0.14f).toInt(), 230, 36, 41)
        canvas.drawRoundRect(dstRect, cardH * 0.42f, cardH * 0.42f, fxPaint)

        // Frosted navy-black notification pill interior
        dstRect.set(cardCx - cardW * 0.5f, cardTop, cardCx + cardW * 0.5f, cardTop + cardH)
        fxPaint.color = Color.argb((alpha * 0.92f).toInt(), 12, 16, 32)
        canvas.drawRoundRect(dstRect, cardH * 0.40f, cardH * 0.40f, fxPaint)

        // Slim hairline rim stroke
        fxPaint.style = Paint.Style.STROKE
        fxPaint.strokeWidth = 1.0f
        fxPaint.color = Color.argb((alpha * 0.58f).toInt(), 56, 189, 248)
        canvas.drawRoundRect(dstRect, cardH * 0.40f, cardH * 0.40f, fxPaint)

        // Iconic red webbed Spidey mask emblem + yellow Spider-Sense tingle!
        val dotR = (cardH * 0.22f).coerceAtLeast(10f)
        val dotX = dstRect.left + cardH * 0.44f
        val dotY = dstRect.centerY()
        val pulse = 0.90f + sin(timeSec * 12f) * 0.12f
        if (actor.notifDropElapsed < 1.6f) {
            drawSpiderSenseTingle(canvas, dotX, dotY - dotR * 0.7f, dotR * 3.4f, timeSec, alpha / 255f)
        }
        fxPaint.style = Paint.Style.FILL
        fxPaint.color = Color.argb(alpha, 224, 30, 38)
        canvas.drawCircle(dotX, dotY, dotR * pulse, fxPaint)
        fxPaint.style = Paint.Style.STROKE
        fxPaint.strokeWidth = 1.3f
        fxPaint.color = Color.argb(alpha, 12, 16, 26)
        canvas.drawCircle(dotX, dotY, dotR * pulse, fxPaint)
        fxPaint.style = Paint.Style.FILL
        fxPaint.color = Color.argb(alpha, 255, 255, 255)
        canvas.drawOval(dotX - dotR * 0.65f, dotY - dotR * 0.36f, dotX - dotR * 0.12f, dotY + dotR * 0.34f, fxPaint)
        canvas.drawOval(dotX + dotR * 0.12f, dotY - dotR * 0.36f, dotX + dotR * 0.65f, dotY + dotR * 0.34f, fxPaint)

        // Clean generic label (privacy-safe — no personal notification text read!)
        textPaint.color = Color.argb(alpha, 255, 255, 255)
        textPaint.textSize = (cardH * 0.29f).coerceAtLeast(12f)
        val baseY = dstRect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
        canvas.drawText("New notification", cardCx + dotR * 0.65f, baseY, textPaint)
    }

    /**
     * Clean crouch-prowl Spider-Man gait (`web_12` ↔ `fight_12` from pack-84):
     *   - Uses the crisp black-hoodie pack-84 crouch/prowl poses directly
     *   - Subtle reach bob (zero distortion or artificial slicing!)
     */
    private fun drawMovieSpiderCrawl(canvas: Canvas, bmp: Bitmap, s: Float, half: Float, stride: Float) {
        val reachY = -abs(stride) * s * 0.025f
        canvas.save()
        canvas.translate(0f, reachY)
        canvas.drawBitmap(bmp, null, dstRect, bitmapPaint)
        canvas.restore()
    }

    /**
     * Articulated 2-leg walk & fast-run cycle:
     *   - Left & right legs swing in crisp opposite hip arcs
     *   - Faster, wider knee-lift stride automatically applied on Spider-Man's `run-fast` (`daily_04`)!
     */
    private fun drawArticulatedWalk(canvas: Canvas, bmp: Bitmap, s: Float, half: Float, stride: Float, fastRun: Boolean) {
        val hipY = s * 0.17f
        val swingPx = stride * s * (if (fastRun) 0.115f else 0.088f)
        val rotDeg = if (fastRun) 17f else 11f
        val liftMul = if (fastRun) 0.095f else 0.072f
        val leftLift = -maxOf(0f, stride) * s * liftMul
        val rightLift = -maxOf(0f, -stride) * s * liftMul

        // Torso drawn first with tiny overlap so zero hairline gap appears at the hip!
        canvas.save()
        canvas.translate(0f, cos(stride * 1.4f) * s * (if (fastRun) 0.02f else 0.012f))
        canvas.clipRect(-half - 2f, -half - 2f, half + 2f, hipY + s * 0.04f)
        canvas.drawBitmap(bmp, null, dstRect, bitmapPaint)
        canvas.restore()

        canvas.save()
        canvas.translate(swingPx, leftLift)
        canvas.rotate(-stride * rotDeg, -s * 0.1f, hipY)
        canvas.clipRect(-half - s * 0.14f, hipY - 1f, s * 0.015f, half + s * 0.14f)
        canvas.drawBitmap(bmp, null, dstRect, bitmapPaint)
        canvas.restore()

        canvas.save()
        canvas.translate(-swingPx, rightLift)
        canvas.rotate(stride * rotDeg, s * 0.1f, hipY)
        canvas.clipRect(-s * 0.015f, hipY - 1f, half + s * 0.14f, half + s * 0.14f)
        canvas.drawBitmap(bmp, null, dstRect, bitmapPaint)
        canvas.restore()
    }

    private fun selectBitmap(actor: PetActor): Bitmap? {
        val t = actor.animTime
        if (actor.species == PetSpecies.SPIDERMAN) {
            // Horizontal icon crawl uses clean crouch-prowl (`web_12` ↔ `fight_12`),
            // vertical edge climb uses crisp `basic_07` ↔ `basic_08` from pack-84!
            val useAltCrawl = ((t * 4.8f).toInt() % 2) == 1
            val crawlBmp = if (useAltCrawl) (SpriteLibrary.spideyCrawlBitmapB ?: SpriteLibrary.spideyCrawlBitmap)
                           else SpriteLibrary.spideyCrawlBitmap
            if (actor.state == PetState.CRAWL_ON_ICON) {
                crawlBmp?.let { return it }
            }
            if (actor.state == PetState.HIDE_BEHIND_ICON) {
                val emerging = if (actor.isEmergingCrawlFromIcon) crawlBmp else SpriteLibrary.spideyPeekBitmap
                emerging?.let { return it }
            }
            val cat = actor.spideyCategory
            var frame = actor.spideyFrame
            if (actor.state == PetState.WALK_LEFT || actor.state == PetState.WALK_RIGHT) {
                if ((cat == "web" && frame == 4) || (cat == "icon" && frame == 1)) {
                    crawlBmp?.let { return it }
                }
                if (cat == "basic") frame = if ((t * 6.5f).toInt() % 2 == 0) 3 else 4
            } else if (actor.state == PetState.CLIMB_LEFT || actor.state == PetState.CLIMB_RIGHT) {
                return SpriteLibrary.getSpideyFrame("basic", if ((t * 5.6f).toInt() % 2 == 0) 7 else 8)
            } else if (actor.state == PetState.CLIMB_CEILING && cat == "hang" && frame in 2..4) {
                val seq = intArrayOf(2, 3, 4, 3)
                frame = seq[(t * 3.2f).toInt() % 4]
            }
            return SpriteLibrary.getSpideyFrame(cat, frame)
        }
        return SpriteLibrary.getHeroFrame(actor.species, selectHeroFrameNum(actor))
    }

    private fun selectHeroFrameNum(actor: PetActor): Int {
        val t = actor.animTime
        return when (actor.state) {
            PetState.IDLE -> if (sin(t * 2.2f) > 0.35f) 2 else 1
            PetState.WALK_LEFT, PetState.WALK_RIGHT -> {
                if (actor.species == PetSpecies.THOR) 1
                else if ((t * 6.5f).toInt() % 2 == 0) 3 else 4
            }
            PetState.CRAWL_ON_ICON -> 11
            PetState.HIDE_BEHIND_ICON -> 1
            PetState.SIT, PetState.SLEEP -> 5
            PetState.SIT_DANGLE -> 6
            PetState.CLIMB_LEFT, PetState.CLIMB_RIGHT, PetState.CLIMB_CEILING -> if ((t * 5.2f).toInt() % 2 == 0) 7 else 8
            PetState.FALLING, PetState.FLINGING -> 9
            PetState.DRAGGING -> 10
            PetState.BOUNCE, PetState.TRIPPING, PetState.DEFEND_COVER -> 11
            PetState.FLYING -> if (actor.species == PetSpecies.THOR) 4 else 9
            PetState.WINK, PetState.SPECIAL -> 12
        }
    }

    private fun drawSleepZzz(canvas: Canvas, x: Float, y: Float, s: Float, t: Float) {
        textPaint.color = Color.argb(235, 239, 68, 68)
        stickerStrokePaint.color = Color.argb(220, 10, 14, 24)
        for (i in 0..2) {
            val phase = (t * 0.7f + i * 0.33f) % 1f
            val sz = s * (0.12f + phase * 0.08f)
            val a = ((1f - phase) * 235).toInt().coerceIn(0, 235)
            val dx = sin(phase * Math.PI * 2).toFloat() * s * 0.04f + i * s * 0.04f
            val dy = -phase * s * 0.22f
            stickerStrokePaint.textSize = sz
            stickerStrokePaint.strokeWidth = sz * 0.22f
            stickerStrokePaint.alpha = a
            textPaint.textSize = sz
            textPaint.alpha = a
            canvas.drawText("Z", x + dx, y + dy, stickerStrokePaint)
            canvas.drawText("Z", x + dx, y + dy, textPaint)
        }
    }

    /** Classic comic YELLOW Spider-Sense zigzag lightning + flanking tingle waves! */
    private fun drawSpiderSenseTingle(
        canvas: Canvas,
        cx: Float,
        topY: Float,
        s: Float,
        t: Float,
        alphaMul: Float = 1f
    ) {
        val pulse = 0.85f + sin(t * 28f) * 0.18f
        val a = (245f * alphaMul).toInt().coerceIn(0, 255)
        val r = s * 0.24f * pulse
        fxPaint.style = Paint.Style.STROKE
        fxPaint.strokeCap = Paint.Cap.ROUND
        fxPaint.strokeJoin = Paint.Join.ROUND

        for (side in intArrayOf(-1, 1)) {
            val ox = cx + side * s * 0.20f
            val oy = topY + s * 0.06f
            sensePath.reset()
            sensePath.moveTo(ox, oy)
            sensePath.lineTo(ox + side * r * 0.42f, oy - r * 0.38f)
            sensePath.lineTo(ox + side * r * 0.18f, oy - r * 0.54f)
            sensePath.lineTo(ox + side * r * 0.72f, oy - r * 0.96f)

            fxPaint.strokeWidth = (s * 0.055f).coerceAtLeast(3.2f)
            fxPaint.color = Color.argb((a * 0.42f).toInt(), 250, 204, 21)
            canvas.drawPath(sensePath, fxPaint)

            fxPaint.strokeWidth = (s * 0.026f).coerceAtLeast(1.8f)
            fxPaint.color = Color.argb(a, 254, 240, 138)
            canvas.drawPath(sensePath, fxPaint)

            // Flanking curved squiggle wave arcs
            fxPaint.strokeWidth = (s * 0.02f).coerceAtLeast(1.4f)
            fxPaint.color = Color.argb((a * 0.9f).toInt(), 250, 204, 21)
            sensePath.reset()
            sensePath.moveTo(ox + side * r * 0.32f, oy - r * 0.04f)
            sensePath.quadTo(ox + side * r * 0.65f, oy - r * 0.2f, ox + side * r * 0.92f, oy - r * 0.52f)
            canvas.drawPath(sensePath, fxPaint)
        }
    }

    /** Expressive comic sticker badges inspired by user emoji packs (LOL, HI, GG, LURK, ZZZ, anger vein, 10/10 sparkles!). */
    private fun drawSpideyStickerReaction(canvas: Canvas, actor: PetActor, drawX: Float, drawY: Float, s: Float, t: Float) {
        val cat = actor.spideyCategory
        val fr = actor.spideyFrame
        val bob = sin(t * 7f) * s * 0.02f
        val topX = drawX + s * 0.74f
        val topY = drawY + s * 0.16f + bob

        when {
            actor.state == PetState.HIDE_BEHIND_ICON -> Unit // keep sneaky peek super clean over real app icon!
            actor.sleepingInWebLoop -> Unit // hang_07 already includes crisp built-in ZZZs inside the web circle!
            actor.isChargingMode && actor.batteryPercent >= 95 -> {
                drawSparkleStar(canvas, drawX + s * 0.18f, drawY + s * 0.20f + bob, s * 0.09f, Color.rgb(250, 204, 21))
                drawSparkleStar(canvas, drawX + s * 0.82f, drawY + s * 0.26f - bob, s * 0.08f, Color.rgb(254, 240, 138))
            }
            (cat == "daily" && fr == 5) || (cat == "emo" && fr == 8) -> {
                drawSleepZzz(canvas, topX, drawY + s * 0.20f, s, t)
            }
            cat == "emo" && fr == 1 -> {
                drawComicWordBadge(canvas, "LOL", drawX + s * 0.5f, drawY + s * 0.13f + bob, s * 0.15f, Color.rgb(254, 240, 138), Color.rgb(220, 38, 38))
            }
            cat == "emo" && fr == 3 -> {
                // Classic red comic anger vein pop + tiny flame sparkle!
                val vx = drawX + s * 0.76f
                val vy = drawY + s * 0.19f + bob
                val vr = s * 0.075f * (0.9f + sin(t * 14f) * 0.12f)
                fxPaint.style = Paint.Style.STROKE
                fxPaint.strokeWidth = (s * 0.025f).coerceAtLeast(2.0f)
                fxPaint.strokeCap = Paint.Cap.ROUND
                fxPaint.color = Color.rgb(239, 68, 68)
                canvas.drawArc(vx - vr * 1.4f, vy - vr * 1.4f, vx - vr * 0.1f, vy - vr * 0.1f, 0f, 90f, false, fxPaint)
                canvas.drawArc(vx + vr * 0.1f, vy - vr * 1.4f, vx + vr * 1.4f, vy - vr * 0.1f, 90f, 90f, false, fxPaint)
                canvas.drawArc(vx - vr * 1.4f, vy + vr * 0.1f, vx - vr * 0.1f, vy + vr * 1.4f, 270f, 90f, false, fxPaint)
                canvas.drawArc(vx + vr * 0.1f, vy + vr * 0.1f, vx + vr * 1.4f, vy + vr * 1.4f, 180f, 90f, false, fxPaint)
            }
            cat == "emo" && fr == 9 -> {
                drawSparkleStar(canvas, drawX + s * 0.22f, topY, s * 0.085f, Color.rgb(250, 204, 21))
                drawSparkleStar(canvas, topX, drawY + s * 0.24f - bob, s * 0.075f, Color.rgb(254, 240, 138))
            }
            cat == "emo" && fr == 11 -> {
                drawComicWordBadge(canvas, "?", topX, topY, s * 0.18f, Color.rgb(254, 240, 138), Color.rgb(15, 23, 42))
            }
            cat == "emo" && fr == 12 -> {
                drawSparkleStar(canvas, drawX + s * 0.5f, drawY + s * 0.10f + bob, s * 0.10f, Color.rgb(250, 204, 21))
            }
            cat == "daily" && fr == 1 -> {
                drawComicWordBadge(canvas, "HI", topX, topY, s * 0.15f, Color.rgb(250, 204, 21), Color.rgb(15, 23, 42))
            }
            cat == "daily" && fr == 11 -> {
                drawComicWordBadge(canvas, "GG", drawX + s * 0.5f, drawY + s * 0.13f + bob, s * 0.15f, Color.WHITE, Color.rgb(220, 38, 38))
            }
        }
    }

    private fun drawComicWordBadge(canvas: Canvas, text: String, x: Float, y: Float, size: Float, fillColor: Int, outlineColor: Int) {
        stickerStrokePaint.textSize = size
        stickerStrokePaint.strokeWidth = (size * 0.26f).coerceAtLeast(3.2f)
        stickerStrokePaint.color = outlineColor
        textPaint.textSize = size
        textPaint.color = fillColor
        canvas.drawText(text, x, y, stickerStrokePaint)
        canvas.drawText(text, x, y, textPaint)
    }

    private fun drawSparkleStar(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        sensePath.reset()
        sensePath.moveTo(cx, cy - r)
        sensePath.quadTo(cx, cy, cx + r, cy)
        sensePath.quadTo(cx, cy, cx, cy + r)
        sensePath.quadTo(cx, cy, cx - r, cy)
        sensePath.quadTo(cx, cy, cx, cy - r)
        sensePath.close()
        fxPaint.style = Paint.Style.FILL
        fxPaint.color = color
        canvas.drawPath(sensePath, fxPaint)
        fxPaint.style = Paint.Style.STROKE
        fxPaint.strokeWidth = (r * 0.18f).coerceAtLeast(1.2f)
        fxPaint.color = Color.rgb(15, 23, 42)
        canvas.drawPath(sensePath, fxPaint)
    }

    companion object {
        private val FLOOR_STATES = setOf(
            PetState.IDLE, PetState.WALK_LEFT, PetState.WALK_RIGHT,
            PetState.SIT, PetState.SLEEP, PetState.BOUNCE,
            PetState.WINK, PetState.SPECIAL, PetState.TRIPPING,
            PetState.DEFEND_COVER, PetState.CRAWL_ON_ICON
        )
    }
}
