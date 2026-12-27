package com.roamies.screenpets.engine

import android.graphics.RectF
import com.roamies.screenpets.data.PetSettings
import com.roamies.screenpets.data.PetSpecies
import com.roamies.screenpets.data.PetState
import com.roamies.screenpets.data.PlaygroundBounds
import com.roamies.screenpets.theme.MovementStyle
import com.roamies.screenpets.theme.PhoneEvent
import com.roamies.screenpets.theme.ThemePackRegistry
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Unified hero physics + FSM supporting:
 *  - Thor & Thanos (12-frame sets + 12-frame storm clash)
 *  - Spider-Man FULL 84-action pack (`basic`, `daily`, `web`, `emo`, `fight`, `hang`, `icon`)
 *    with strict Shuffle-Bag filtering by `settings.enabledSpideyPacks`!
 *  - App-icon row perches, arc flight/web-swinging, cover defense, tripping, and jhula swings!
 */
class PetActor(
    val id: Int,
    val species: PetSpecies,
    var sizePx: Float,
    startX: Float,
    startY: Float
) {
    var x: Float = startX
    var y: Float = startY
    var vx: Float = 0f
    var vy: Float = 0f

    var state: PetState = PetState.IDLE
        private set

    var facing: Int = if (species == PetSpecies.THANOS) -1 else 1
    var animTime: Float = Random.nextFloat() * 10f
    var stateTimer: Float = 1.4f
    var blinkTimer: Float = 1.8f + Random.nextFloat() * 2.8f
    var isBlinking: Boolean = false
    var dragSway: Float = 0f
    var squashX: Float = 1f
    var squashY: Float = 1f
    var popHeartTimer: Float = 0f
    var isCharged: Boolean = false
    var chargeTimer: Float = 0f

    // Study Spidey (Education Focus Mode) calm Pomodoro state
    var studyPoseIndex: Int = 1 // 1 = reading book
    var studyPoseTimer: Float = 26f
    var studyTimerRunning: Boolean = false
    var studyIsBreak: Boolean = false
    var studyFocusMinutes: Int = 25
    var studyBreakMinutes: Int = 5
    var studyTotalSec: Float = 25f * 60f
    var studyRemainingSec: Float = 25f * 60f
    var studyEncourageTimer: Float = 0f
    var studyStatusBanner: String = ""
    var studyPhaseChangedEvent: Boolean = false
    var isStudyThumbnail: Boolean = false

    // Live phone charging animation state (shared for Spidey & Study Spidey!)
    var isChargingMode: Boolean = false
    var batteryPercent: Int = 100

    // Spider-Man pendulum web-swing state (release shoots a web to the top & swings!)
    var isWebSwingHang: Boolean = false
    private var swingAmpDeg: Float = 0f
    private var eventLockTimer: Float = 0f
    var activePhoneEvent: PhoneEvent? = null
    private var lastEventPoseCat: String = ""
    private var lastEventPoseFrame: Int = 1

    // Notification Web-Drop delivery animation (Spidey brings new notification down on a web!)
    var notifDropActive: Boolean = false
    var notifDropElapsed: Float = 0f
    private val notifDropDuration: Float = 3.8f
    private var notifStartX: Float = 0f
    private var notifTargetY: Float = 0f
    var notifCardAlpha: Float = 0f
        private set
    var notifCardOffsetY: Float = 0f
        private set

    // Spider-Man 83-pose multi-frame animated story engine + legacy pack filter
    var spideyCategory: String = "basic"
    var spideyFrame: Int = 1
    var spideyComboActive: Boolean = false
    private var spideyComboIndex: Int = 0
    private var spideyComboTimer: Float = 0f
    private var lastPacksSignature: String = ""
    private val spideyBag = mutableListOf<Pair<String, Int>>()
    private val activeStoryQueue = mutableListOf<StoryStep>()
    private val storyDeck = mutableListOf<Int>()
    private var storyFrameTimer: Float = 0f
    private var storyStepActive: Boolean = false
    private var deckBuiltOnce: Boolean = false
    private var deckCompletedPendingSleep: Boolean = false
    private var currentSettings: PetSettings = PetSettings()

    fun hasActiveStory(): Boolean = storyStepActive || activeStoryQueue.isNotEmpty() || storyFrameTimer > 0f

    // App-icon row perch & REAL launcher icon interaction tracking
    var currentRowIndex: Int = -1
    var perchFloorY: Float = startY
    var activeIconRect: RectF? = null
    var hideClipIconRect: RectF? = null
    var isEmergingCrawlFromIcon: Boolean = false
    var goingToWebLoop: Boolean = false
    var sleepingInWebLoop: Boolean = false
    var webZipActive: Boolean = false
    var webZipTargetX: Float = 0f
    var webZipTargetY: Float = 0f
    var webZipSide: Int = 0 // -1 = left corner/wall, +1 = right corner/wall
    private var webZipStartX: Float = 0f
    private var webZipStartY: Float = 0f
    private var webZipElapsed: Float = 0f
    private var webZipDuration: Float = 0.72f
    private var webLoopCenterX: Float = 0f
    private var webLoopCenterY: Float = 0f
    private var hidePeekDir: Float = -1f
    private var hideElapsed: Float = 0f
    private var hideTotalDuration: Float = 4.6f
    private var crawlDir: Float = 1f
    var flyStartX: Float = startX
    var flyStartY: Float = startY
    var flyTargetX: Float = startX
    var flyTargetY: Float = startY
    var flyDuration: Float = 0.8f
    var flyElapsed: Float = 0f
    var flightTrailTimer: Float = 0f
    var emitTrailNow: Boolean = false

    private var prevDragX: Float = startX

    fun update(
        dtRaw: Float,
        bounds: PlaygroundBounds,
        settings: PetSettings,
        realIcons: List<RectF> = emptyList(),
        webLoopCenter: Pair<Float, Float>? = null
    ) {
        currentSettings = settings
        if (webLoopCenter != null) {
            webLoopCenterX = webLoopCenter.first
            webLoopCenterY = webLoopCenter.second
        } else {
            webLoopCenterX = 0f
            webLoopCenterY = 0f
        }
        val dt = dtRaw.coerceIn(0.001f, 0.06f)
        val speedMul = settings.speedPercent / 100f
        animTime += dt * (if (species == PetSpecies.STUDY_SPIDEY) 0.85f else if (state == PetState.SLEEP) 0.7f else speedMul.coerceIn(0.6f, 1.8f))
        emitTrailNow = false

        // Charging animation takes smooth center stage on Spider-Man / Study Spidey!
        if (isChargingMode && (species == PetSpecies.SPIDERMAN || species == PetSpecies.STUDY_SPIDEY)) {
            squashX += (1f - squashX) * (dt * 10f).coerceAtMost(1f)
            squashY += (1f - squashY) * (dt * 10f).coerceAtMost(1f)
            val maxX = (bounds.right - sizePx).coerceAtLeast(bounds.left)
            val maxY = (bounds.bottom - sizePx).coerceAtLeast(bounds.top)
            x = x.coerceIn(bounds.left, maxX)
            y = y.coerceIn(bounds.top, maxY)
            facing = 1
            state = PetState.SIT
            return
        }

        // Dedicated ultra-calm Education Focus mode for Study Spidey:
        // Zero wild roaming, zero tilt-gravity sliding, stays right where you park him!
        if (species == PetSpecies.STUDY_SPIDEY) {
            updateStudyMode(dt, bounds, settings)
            return
        }

        // Refill Spider-Man round-robin showcase deck & story deck whenever user toggles any pack chip!
        if (species == PetSpecies.SPIDERMAN) {
            val sig = settings.enabledSpideyPacks.sorted().joinToString(",")
            if (sig != lastPacksSignature) {
                lastPacksSignature = sig
                deckCompletedPendingSleep = false
                storyDeck.clear()
                activeStoryQueue.clear()
                storyFrameTimer = 0f
                storyStepActive = false
                refillSpideyBag(settings)
                if (spideyCategory !in settings.enabledSpideyPacks) {
                    pickFilteredSpideyShowcase(settings)
                }
            }
        }

        // Keep hide/peek dead-still & crisp — zero bobbing/dancing while lurking behind an app icon!
        if (state == PetState.HIDE_BEHIND_ICON && !isEmergingCrawlFromIcon) {
            squashX = 1f
            squashY = 1f
        } else {
            squashX += (1f - squashX) * (dt * 12f).coerceAtMost(1f)
            squashY += (1f - squashY) * (dt * 12f).coerceAtMost(1f)
        }
        if (popHeartTimer > 0f) popHeartTimer = (popHeartTimer - dt).coerceAtLeast(0f)

        if (chargeTimer > 0f) {
            chargeTimer = (chargeTimer - dt).coerceAtLeast(0f)
            isCharged = chargeTimer > 0f
        }

        // Notification Web-Drop Animation: Spidey lowers a glowing notification card from the top on a web!
        if (notifDropActive && species == PetSpecies.SPIDERMAN) {
            notifDropElapsed += dt
            val t = notifDropElapsed
            val maxX = (bounds.right - sizePx).coerceAtLeast(bounds.left)
            val topY = bounds.top
            x = notifStartX.coerceIn(bounds.left, maxX)
            facing = 1
            isWebSwingHang = true
            when {
                t < 0.45f -> {
                    // Phase 1: Spider-Sense flash at top edge!
                    spideyCategory = "emo"; spideyFrame = 5
                    y = topY
                    notifCardAlpha = (t / 0.45f).coerceIn(0f, 1f)
                    notifCardOffsetY = sizePx * 0.72f
                    swingAmpDeg = 5f
                }
                t < 1.65f -> {
                    // Phase 2: Rappel smoothly DOWN bringing the notification card on a web!
                    spideyCategory = "hang"; spideyFrame = 8
                    val p = ((t - 0.45f) / 1.20f).coerceIn(0f, 1f)
                    // Soft easeOutBack bounce!
                    val c1 = 1.70158f; val c3 = c1 + 1f
                    val u = p - 1f
                    val ease = 1f + c3 * u * u * u + c1 * u * u
                    y = topY + (notifTargetY - topY) * ease
                    notifCardAlpha = 1f
                    notifCardOffsetY = sizePx * 0.85f
                    swingAmpDeg = 7f
                }
                t < 3.05f -> {
                    // Phase 3: Gently sway & present the notification!
                    spideyCategory = "hang"; spideyFrame = 8
                    y = notifTargetY + sin((t - 1.65f) * 3.2f) * sizePx * 0.04f
                    notifCardAlpha = 1f
                    notifCardOffsetY = sizePx * 0.85f + sin((t - 1.65f) * 3.2f) * sizePx * 0.03f
                    swingAmpDeg = 6f
                }
                t < notifDropDuration -> {
                    // Phase 4: Fade card out & zip cleanly back up to top web hang!
                    val p = ((t - 3.05f) / (notifDropDuration - 3.05f)).coerceIn(0f, 1f)
                    val ease = p * p
                    spideyCategory = "hang"; spideyFrame = 1
                    y = notifTargetY + (topY - notifTargetY) * ease
                    notifCardAlpha = (1f - p * 1.4f).coerceIn(0f, 1f)
                    notifCardOffsetY = sizePx * 0.85f * (1f - p * 0.3f)
                    swingAmpDeg = 4f
                }
                else -> {
                    notifDropActive = false
                    notifCardAlpha = 0f
                    isWebSwingHang = true
                    swingAmpDeg = 5f
                    y = topY
                    state = PetState.CLIMB_CEILING
                    stateTimer = 3.0f
                }
            }
            return
        }

        // Temporary Phone Event Reaction lock (unlock wave, spider-sense, dizzy, selfie, call, music!)
        if (eventLockTimer > 0f) {
            eventLockTimer -= dt
            spideyCategory = lastEventPoseCat
            spideyFrame = lastEventPoseFrame
            if (eventLockTimer <= 0f) activePhoneEvent = null
            val maxX = (bounds.right - sizePx).coerceAtLeast(bounds.left)
            val maxY = (bounds.bottom - sizePx).coerceAtLeast(bounds.top)
            x = x.coerceIn(bounds.left, maxX)
            y = y.coerceIn(bounds.top, maxY)
            return
        }

        // Smooth damping pendulum web hang when Spider-Man is released!
            if (isWebSwingHang && species == PetSpecies.SPIDERMAN && state == PetState.CLIMB_CEILING) {
            swingAmpDeg *= (1f - dt * 0.42f).coerceAtLeast(0.85f)
            if (abs(swingAmpDeg) < 2.2f) {
                swingAmpDeg = 0f
                spideyCategory = "hang"
                spideyFrame = 1 // calm hang-straight
            } else {
                val s = sin(animTime * 2.6f)
                spideyCategory = "hang"
                spideyFrame = when {
                    s < -0.35f -> 2 // swing-left
                    s > 0.35f -> 4  // swing-right
                    else -> 3       // swing-center
                }
            }
            val maxX = (bounds.right - sizePx).coerceAtLeast(bounds.left)
            x = x.coerceIn(bounds.left, maxX)
            y = bounds.top
            stateTimer -= dt
            if (stateTimer <= 0f) {
                isWebSwingHang = false
                deckCompletedPendingSleep = true
                chooseAction(bounds, settings, bounds.getRowFloorYs(settings.iconRowCount, sizePx), realIcons)
            }
            return
        }

        // Advance Spider-Man's solo web/fight combo
        if (spideyComboActive) {
            spideyComboTimer -= dt
            if (spideyComboTimer <= 0f) {
                spideyComboIndex++
                if (spideyComboIndex < SPIDEY_COMBO.size) {
                    val step = SPIDEY_COMBO[spideyComboIndex]
                    if (step.first in settings.enabledSpideyPacks || settings.enabledSpideyPacks.isEmpty()) {
                        spideyCategory = step.first
                        spideyFrame = step.second
                    }
                    spideyComboTimer = 0.34f
                    squashX = 1.12f; squashY = 0.9f
                    emitTrailNow = true
                } else {
                    spideyComboActive = false
                    enterState(PetState.IDLE, 1.3f)
                }
            }
        }

        // Advance multi-frame animated Spider-Man mini-story (frames play smoothly back-to-back!)
        if (species == PetSpecies.SPIDERMAN && storyStepActive && !spideyComboActive &&
            !sleepingInWebLoop && !goingToWebLoop && !webZipActive &&
            state != PetState.DRAGGING && state != PetState.FLYING && state != PetState.HIDE_BEHIND_ICON
        ) {
            storyFrameTimer -= dt
            if (storyFrameTimer <= 0f) {
                val maxXNow = (bounds.right - sizePx).coerceAtLeast(bounds.left)
                val maxYNow = (bounds.bottom - sizePx).coerceAtLeast(bounds.top)
                if (activeStoryQueue.isNotEmpty()) {
                    popNextStoryStep(bounds, maxXNow, maxYNow)
                    return
                } else {
                    storyStepActive = false
                    deckCompletedPendingSleep = true
                    chooseAction(bounds, settings, bounds.getRowFloorYs(settings.iconRowCount, sizePx), realIcons)
                    return
                }
            }
        }

        blinkTimer -= dt
        if (isBlinking && blinkTimer <= 0f) {
            isBlinking = false
            blinkTimer = 2.1f + Random.nextFloat() * 3.4f
        } else if (!isBlinking && blinkTimer <= 0f) {
            isBlinking = state != PetState.FALLING && state != PetState.FLINGING && state != PetState.FLYING
            blinkTimer = 0.13f
        }

        val maxX = (bounds.right - sizePx).coerceAtLeast(bounds.left)
        val maxY = (bounds.bottom - sizePx).coerceAtLeast(bounds.top)
        val rows = bounds.getRowFloorYs(settings.iconRowCount, sizePx)

        // Keep active perch floor synced smoothly with real icon top (when perched on one!) or row shelf
        perchFloorY = when {
            activeIconRect != null && realIcons.isNotEmpty() -> (activeIconRect!!.top - sizePx * 0.88f).coerceIn(bounds.top, maxY)
            settings.perchOnAppRows && currentRowIndex in rows.indices -> rows[currentRowIndex]
            else -> maxY
        }
        if (realIcons.isEmpty() && state == PetState.HIDE_BEHIND_ICON) {
            activeIconRect = null
            hideClipIconRect = null
            enterState(PetState.IDLE, 1.0f)
        }
        if (realIcons.isEmpty() && state == PetState.CRAWL_ON_ICON) {
            activeIconRect = null
        }

        if (state == PetState.DRAGGING) {
            val dragDelta = (x - prevDragX) / dt
            val targetSway = (-dragDelta * 0.018f).coerceIn(-28f, 28f)
            dragSway += (targetSway - dragSway) * (dt * 10f).coerceAtMost(1f)
            prevDragX = x
            x = x.coerceIn(bounds.left - sizePx * 0.15f, maxX + sizePx * 0.15f)
            y = y.coerceIn(bounds.top - sizePx * 0.1f, maxY + sizePx * 0.1f)
            return
        } else {
            dragSway += (0f - dragSway) * (dt * 9f).coerceAtMost(1f)
        }

        val isFastRun = species == PetSpecies.SPIDERMAN && spideyCategory == "daily" && spideyFrame == 4
        val baseWalk = sizePx * 1.05f * speedMul * (if (isFastRun) 1.55f else 1f)
        val baseClimb = sizePx * 0.85f * speedMul
        val gravity = sizePx * 13.5f

        // React promptly when the user lands on Home Screen and real app icons appear!
        // NEVER interrupt center web-circle sleep or active flight to web loop!
        val hadNoRealIcons = activeIconRect == null && state != PetState.HIDE_BEHIND_ICON &&
            state != PetState.CRAWL_ON_ICON && !sleepingInWebLoop && !goingToWebLoop
        if (hadNoRealIcons && realIcons.isNotEmpty() && !spideyComboActive &&
            state != PetState.DRAGGING && state != PetState.FLYING && state != PetState.FALLING &&
            state != PetState.FLINGING && Random.nextFloat() < 0.14f
        ) {
            chooseAction(bounds, settings, rows, realIcons)
        }

        when (state) {
            PetState.DRAGGING -> Unit

            PetState.FLYING -> {
                if (webZipActive && species == PetSpecies.SPIDERMAN) {
                    webZipElapsed += dt
                    val t = (webZipElapsed / webZipDuration).coerceIn(0f, 1f)
                    if (t < 0.22f) {
                        // Phase 0: shoot diagonal silk thread out straight to left/right lower corner!
                        val coil = (t / 0.22f)
                        x = webZipStartX - webZipSide * sizePx * 0.05f * coil
                        y = webZipStartY
                        facing = webZipSide
                        spideyCategory = "web"
                        spideyFrame = 2
                    } else {
                        // Phase 1: zip swiftly along the web with a natural downward pendulum sag!
                        val p = ((t - 0.22f) / 0.78f).coerceIn(0f, 1f)
                        val ease = p * p * (3f - 2f * p)
                        val sag = sin(p * Math.PI).toFloat() * (sizePx * 0.52f)
                        val nx = webZipStartX + (webZipTargetX - webZipStartX) * ease
                        val ny = (webZipStartY + (webZipTargetY - webZipStartY) * ease + sag).coerceIn(bounds.top, maxY)
                        vx = (nx - x) / dt
                        vy = (ny - y) / dt
                        x = nx.coerceIn(bounds.left, maxX)
                        y = ny
                        facing = webZipSide
                        spideyCategory = "web"
                        spideyFrame = 1
                        flightTrailTimer -= dt
                        if (flightTrailTimer <= 0f) {
                            flightTrailTimer = 0.045f
                            emitTrailNow = true
                        }
                    }
                    if (t >= 1f) {
                        webZipActive = false
                        x = if (webZipSide < 0) bounds.left else maxX
                        y = webZipTargetY.coerceIn(bounds.top, maxY)
                        vx = 0f; vy = 0f
                        squashX = 0.84f; squashY = 1.16f
                        val wallState = if (webZipSide < 0) PetState.CLIMB_LEFT else PetState.CLIMB_RIGHT
                        state = wallState
                        stateTimer = if (storyStepActive) 1.35f else (2.8f + Random.nextFloat() * 1.6f)
                        if (storyStepActive) storyFrameTimer = stateTimer
                    }
                    return
                }
                flyElapsed += dt
                val t = (flyElapsed / flyDuration).coerceIn(0f, 1f)
                val ease = t * t * (3f - 2f * t)
                val arcLift = sin(t * Math.PI).toFloat() * (sizePx * 1.05f)
                val nx = flyStartX + (flyTargetX - flyStartX) * ease
                val ny = flyStartY + (flyTargetY - flyStartY) * ease - arcLift
                vx = (nx - x) / dt
                vy = (ny - y) / dt
                x = nx.coerceIn(bounds.left, maxX)
                y = ny.coerceIn(bounds.top, maxY)
                if (abs(vx) > 10f) facing = if (vx > 0f) 1 else -1

                flightTrailTimer -= dt
                if (flightTrailTimer <= 0f) {
                    flightTrailTimer = 0.05f
                    emitTrailNow = true
                }

                if (t >= 1f) {
                    x = flyTargetX.coerceIn(bounds.left, maxX)
                    y = flyTargetY.coerceIn(bounds.top, maxY)
                    vx = 0f; vy = 0f
                    if (goingToWebLoop && species == PetSpecies.SPIDERMAN) {
                        goingToWebLoop = false
                        sleepingInWebLoop = true
                        activeIconRect = null
                        hideClipIconRect = null
                        isWebSwingHang = false
                        facing = 1
                        spideyCategory = "hang"
                        spideyFrame = 7 // cozy hammock sleep right inside the wallpaper web circle!
                        squashX = 1.0f; squashY = 1.0f
                        state = PetState.SLEEP
                        stateTimer = 10.0f // exact 10s center rest after every sprite action!
                    } else {
                        squashX = 1.24f; squashY = 0.78f
                        enterState(PetState.BOUNCE, 0.34f)
                    }
                }
            }

            PetState.FALLING -> {
                vy += gravity * dt
                vy = vy.coerceAtMost(sizePx * 14f)
                x += vx * dt; y += vy * dt
                vx *= (1f - 1.5f * dt).coerceAtLeast(0f)
                squashX = 0.9f; squashY = 1.12f

                if (x < bounds.left) { x = bounds.left; vx = abs(vx) * 0.45f }
                else if (x > maxX) { x = maxX; vx = -abs(vx) * 0.45f }

                if (y >= perchFloorY) {
                    y = perchFloorY; vy = 0f; vx = 0f
                    enterState(PetState.BOUNCE, 0.28f)
                    squashX = 1.26f; squashY = 0.76f
                }
            }

            PetState.FLINGING -> {
                vy += gravity * 0.9f * dt
                x += vx * dt; y += vy * dt
                squashX = 0.86f; squashY = 1.16f

                if (x <= bounds.left) { x = bounds.left; vx = abs(vx) * 0.62f; facing = 1 }
                else if (x >= maxX) { x = maxX; vx = -abs(vx) * 0.62f; facing = -1 }

                if (y <= bounds.top) {
                    y = bounds.top; vy = abs(vy) * 0.45f
                    if (settings.allowClimbing && Random.nextFloat() < 0.45f) {
                        vy = 0f
                        enterState(PetState.CLIMB_CEILING, 2.5f + Random.nextFloat() * 3.0f)
                        return
                    }
                }
                if (y >= maxY) {
                    y = maxY
                    if (abs(vy) > sizePx * 4.5f) { vy = -abs(vy) * 0.38f; vx *= 0.6f }
                    else { vy = 0f; vx = 0f; currentRowIndex = rows.lastIndex; perchFloorY = maxY; enterState(PetState.BOUNCE, 0.3f) }
                }
            }

            PetState.CRAWL_ON_ICON -> {
                val ic = activeIconRect
                val crawlSpeed = sizePx * 0.68f * speedMul
                if (ic != null && realIcons.isNotEmpty()) {
                    val leftEdge = (ic.left - sizePx * 0.14f).coerceIn(bounds.left, maxX)
                    val rightEdge = (ic.right - sizePx * 0.86f).coerceIn(leftEdge, maxX)
                    y = (ic.top - sizePx * 0.90f).coerceIn(bounds.top, maxY)
                    x += crawlDir * crawlSpeed * dt
                    facing = if (crawlDir > 0f) 1 else -1
                    if (x <= leftEdge) { x = leftEdge; crawlDir = 1f }
                    else if (x >= rightEdge) { x = rightEdge; crawlDir = -1f }
                } else {
                    // Fallback: movie-style 4-point spider crawl smoothly across the app-icon row!
                    y = perchFloorY
                    x += crawlDir * crawlSpeed * dt
                    facing = if (crawlDir > 0f) 1 else -1
                    if (x <= bounds.left) { x = bounds.left; crawlDir = 1f }
                    else if (x >= maxX) { x = maxX; crawlDir = -1f }
                }
                stateTimer -= dt
                if (stateTimer <= 0f && !storyStepActive) {
                    if (species == PetSpecies.SPIDERMAN) deckCompletedPendingSleep = true
                    chooseAction(bounds, settings, rows, realIcons)
                }
            }

            PetState.HIDE_BEHIND_ICON -> {
                val ic = activeIconRect
                if (ic == null || realIcons.isEmpty()) {
                    hideClipIconRect = null
                    isEmergingCrawlFromIcon = false
                    enterState(PetState.IDLE, 1.0f)
                } else {
                    val vis = visualIconRect(ic)
                    hideClipIconRect = vis
                    hideElapsed += dt
                    val p = (hideElapsed / hideTotalDuration.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val centerHiddenX = vis.centerX() - sizePx * 0.5f
                    val centerHiddenY = vis.centerY() - sizePx * 0.5f
                    // web_09 grips LEFT edge and peeks RIGHT when facing = +1;
                    // flip facing = -1 when peeking out to the LEFT side of the icon!
                    facing = if (hidePeekDir > 0f) 1 else -1
                    val peekTargetX = if (hidePeekDir < 0f) {
                        (vis.left - sizePx * 0.56f).coerceIn(bounds.left, maxX)
                    } else {
                        (vis.right - sizePx * 0.44f).coerceIn(bounds.left, maxX)
                    }
                    val peekTargetY = (vis.top - sizePx * 0.28f).coerceIn(bounds.top, maxY)
                    when {
                        p < 0.16f -> {
                            // Phase 0: quickly tuck right BEHIND the rounded icon square!
                            isEmergingCrawlFromIcon = false
                            val t = (p / 0.16f).coerceIn(0f, 1f)
                            x += (centerHiddenX - x) * (t * 0.5f + 0.28f).coerceAtMost(1f)
                            y += (centerHiddenY - y) * (t * 0.5f + 0.28f).coerceAtMost(1f)
                        }
                        p < 0.72f -> {
                            // Phase 1: sneaky sideways peek right behind the app icon edge (`web_09.webp`)!
                            isEmergingCrawlFromIcon = false
                            val t = ((p - 0.16f) / 0.20f).coerceIn(0f, 1f)
                            val ease = 1f - (1f - t) * (1f - t) * (1f - t)
                            x = (centerHiddenX + (peekTargetX - centerHiddenX) * ease).coerceIn(bounds.left, maxX)
                            y = (centerHiddenY + (peekTargetY - centerHiddenY) * ease).coerceIn(bounds.top, maxY)
                        }
                        else -> {
                            // Phase 2: crouch-prowl cleanly OUT from behind the real icon (`web_12 ↔ fight_12`)!
                            isEmergingCrawlFromIcon = true
                            facing = if (hidePeekDir < 0f) -1 else 1
                            val t = ((p - 0.72f) / 0.28f).coerceIn(0f, 1f)
                            val crawlOutX = if (hidePeekDir < 0f) vis.left - sizePx * 1.05f else vis.right + sizePx * 0.08f
                            x = (peekTargetX + (crawlOutX - peekTargetX) * t).coerceIn(bounds.left, maxX)
                            y = (vis.top - sizePx * 0.88f).coerceIn(bounds.top, maxY)
                        }
                    }
                    stateTimer -= dt
                    if (stateTimer <= 0f) {
                        hideClipIconRect = null
                        isEmergingCrawlFromIcon = false
                        if (species == PetSpecies.SPIDERMAN) deckCompletedPendingSleep = true
                        chooseAction(bounds, settings, rows, realIcons)
                    }
                }
            }

            PetState.BOUNCE -> {
                y = perchFloorY
                stateTimer -= dt
                if (stateTimer <= 0f) chooseAction(bounds, settings, rows, realIcons)
            }

            PetState.IDLE, PetState.SIT, PetState.SIT_DANGLE, PetState.SLEEP,
            PetState.WINK, PetState.SPECIAL, PetState.TRIPPING, PetState.DEFEND_COVER -> {
                y = when {
                    sleepingInWebLoop -> y // stay dead-center inside wallpaper circular web loop!
                    state == PetState.SIT_DANGLE -> bounds.top
                    else -> perchFloorY
                }
                stateTimer -= dt
                if (stateTimer <= 0f && !spideyComboActive) {
                    val wokeFromCenter = sleepingInWebLoop
                    sleepingInWebLoop = false
                    if (wokeFromCenter && species == PetSpecies.SPIDERMAN) {
                        advanceNextSpriteFromCenter(settings, bounds)
                    } else if (state == PetState.SIT_DANGLE) {
                        if (species == PetSpecies.SPIDERMAN) {
                            deckCompletedPendingSleep = true
                            chooseAction(bounds, settings, rows, realIcons)
                        } else if (settings.perchOnAppRows || realIcons.isNotEmpty()) {
                            flyToRandomTarget(bounds, rows, realIcons)
                        } else enterState(PetState.FALLING, 0f)
                    } else {
                        if (species == PetSpecies.SPIDERMAN) deckCompletedPendingSleep = true
                        chooseAction(bounds, settings, rows, realIcons)
                    }
                }
            }

            PetState.WALK_LEFT -> {
                facing = -1; y = perchFloorY; x -= baseWalk * dt; stateTimer -= dt
                if (x <= bounds.left) {
                    x = bounds.left
                    if (storyStepActive) {
                        facing = 1; state = PetState.WALK_RIGHT
                    } else if (settings.allowClimbing && Random.nextFloat() < 0.5f) enterState(PetState.CLIMB_LEFT, 1.8f + Random.nextFloat() * 3.0f)
                    else enterState(PetState.WALK_RIGHT, 1.8f + Random.nextFloat() * 2.8f)
                } else if (stateTimer <= 0f && !storyStepActive) {
                    if (species == PetSpecies.SPIDERMAN) deckCompletedPendingSleep = true
                    chooseAction(bounds, settings, rows, realIcons)
                }
            }

            PetState.WALK_RIGHT -> {
                facing = 1; y = perchFloorY; x += baseWalk * dt; stateTimer -= dt
                if (x >= maxX) {
                    x = maxX
                    if (storyStepActive) {
                        facing = -1; state = PetState.WALK_LEFT
                    } else if (settings.allowClimbing && Random.nextFloat() < 0.5f) enterState(PetState.CLIMB_RIGHT, 1.8f + Random.nextFloat() * 3.0f)
                    else enterState(PetState.WALK_LEFT, 1.8f + Random.nextFloat() * 2.8f)
                } else if (stateTimer <= 0f && !storyStepActive) {
                    if (species == PetSpecies.SPIDERMAN) deckCompletedPendingSleep = true
                    chooseAction(bounds, settings, rows, realIcons)
                }
            }

            PetState.CLIMB_LEFT -> {
                facing = -1; x = bounds.left; y -= baseClimb * dt; stateTimer -= dt
                if (y <= bounds.top) {
                    y = bounds.top; facing = 1
                    if (storyStepActive) { state = PetState.CLIMB_CEILING }
                    else enterState(PetState.CLIMB_CEILING, 2.8f + Random.nextFloat() * 3.2f)
                } else if (stateTimer <= 0f && !storyStepActive) {
                    if (species == PetSpecies.SPIDERMAN) {
                        deckCompletedPendingSleep = true
                        chooseAction(bounds, settings, rows, realIcons)
                    } else if (settings.perchOnAppRows) flyToRandomRow(bounds, rows)
                    else { vx = sizePx * 1.4f; vy = -sizePx * 1.6f; facing = 1; currentRowIndex = rows.lastIndex; enterState(PetState.FALLING, 0f) }
                }
            }

            PetState.CLIMB_RIGHT -> {
                facing = 1; x = maxX; y -= baseClimb * dt; stateTimer -= dt
                if (y <= bounds.top) {
                    y = bounds.top; facing = -1
                    if (storyStepActive) { state = PetState.CLIMB_CEILING }
                    else enterState(PetState.CLIMB_CEILING, 2.8f + Random.nextFloat() * 3.2f)
                } else if (stateTimer <= 0f && !storyStepActive) {
                    if (species == PetSpecies.SPIDERMAN) {
                        deckCompletedPendingSleep = true
                        chooseAction(bounds, settings, rows, realIcons)
                    } else if (settings.perchOnAppRows) flyToRandomRow(bounds, rows)
                    else { vx = -sizePx * 1.4f; vy = -sizePx * 1.6f; facing = -1; currentRowIndex = rows.lastIndex; enterState(PetState.FALLING, 0f) }
                }
            }

            PetState.CLIMB_CEILING -> {
                y = bounds.top
                val isHangingStill = species == PetSpecies.SPIDERMAN && (
                    (spideyCategory == "hang") || (spideyCategory == "web" && spideyFrame == 3)
                )
                val crawlSpeed = if (isHangingStill) 0f else baseClimb * 0.9f
                x += facing * crawlSpeed * dt
                stateTimer -= dt
                if (x <= bounds.left) { x = bounds.left; facing = 1 }
                else if (x >= maxX) { x = maxX; facing = -1 }
                if (stateTimer <= 0f && !storyStepActive) {
                    if (species == PetSpecies.SPIDERMAN) {
                        deckCompletedPendingSleep = true
                        chooseAction(bounds, settings, rows, realIcons)
                    } else if (Random.nextFloat() < 0.35f) enterState(PetState.SIT_DANGLE, 1.8f + Random.nextFloat() * 2.2f)
                    else if (settings.perchOnAppRows) flyToRandomRow(bounds, rows)
                    else { currentRowIndex = rows.lastIndex; enterState(PetState.FALLING, 0f) }
                }
            }
        }
    }

    private fun chooseAction(bounds: PlaygroundBounds, settings: PetSettings, rows: List<Float>, realIcons: List<RectF> = emptyList()) {
        hideClipIconRect = null
        sleepingInWebLoop = false
        goingToWebLoop = false

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val isNight = hour >= settings.sleepStartHour || hour < 6

        // After every single sprite/action completes -> rest 10s inside center web circle!
        if (species == PetSpecies.SPIDERMAN && deckCompletedPendingSleep && !isChargingMode) {
            val maxX = (bounds.right - sizePx).coerceAtLeast(bounds.left)
            val maxY = (bounds.bottom - sizePx).coerceAtLeast(bounds.top)
            val cx = if (webLoopCenterX > 0f) webLoopCenterX else bounds.left + bounds.width * 0.50f
            val cy = if (webLoopCenterY > 0f) webLoopCenterY else bounds.top + bounds.height * 0.366f
            val tx = (cx - sizePx * 0.50f).coerceIn(bounds.left, maxX)
            val ty = (cy - sizePx * 0.53f).coerceIn(bounds.top, maxY)
            activeIconRect = null
            perchFloorY = ty
            deckCompletedPendingSleep = false
            goingToWebLoop = true
            isWebSwingHang = false
            flyTo(tx, ty)
            return
        }

        // When REAL launcher app icons are detected on the user's home screen:
        // balance sneaky peeking, icon crawling, AND sequential showcase of ALL selected sprite packs!
        if (realIcons.isNotEmpty()) {
            val roll = Random.nextFloat()
            if (roll < 0.44f) {
                val pick = realIcons.random()
                val vis = visualIconRect(pick)
                activeIconRect = pick
                when {
                    roll < 0.20f -> {
                        hidePeekDir = if (vis.left > sizePx * 0.72f) -1f else 1f
                        hideElapsed = 0f
                        isEmergingCrawlFromIcon = false
                        hideTotalDuration = 4.6f
                        enterState(PetState.HIDE_BEHIND_ICON, hideTotalDuration)
                    }
                    roll < 0.34f -> {
                        x = (vis.left - sizePx * 0.1f).coerceIn(bounds.left, (bounds.right - sizePx).coerceAtLeast(bounds.left))
                        y = (vis.top - sizePx * 0.88f).coerceIn(bounds.top, (bounds.bottom - sizePx).coerceAtLeast(bounds.top))
                        crawlDir = if (Random.nextBoolean()) 1f else -1f
                        enterState(PetState.CRAWL_ON_ICON, 3.0f + Random.nextFloat() * 1.4f)
                    }
                    else -> flyToIcon(pick, bounds)
                }
                return
            }
        }

        // If Spider-Man has custom packs selected, step cleanly through ALL selected sprites one-by-one!
        if (species == PetSpecies.SPIDERMAN && settings.enabledSpideyPacks.isNotEmpty()) {
            val isMorning = hour in 6..10
            val roll = Random.nextFloat()
            isWebSwingHang = false

            // Night time (after sleepStartHour): cozy sleep!
            if (isNight && roll < 0.55f) {
                val pose = ThemePackRegistry.SPIDERMAN.pickPose(PhoneEvent.IDLE_NIGHT)
                if (pose != null && pose.category in settings.enabledSpideyPacks) {
                    spideyCategory = pose.category
                    spideyFrame = pose.frame
                    if (pose.category == "hang") {
                        currentRowIndex = 0
                        y = bounds.top
                        state = PetState.CLIMB_CEILING
                    } else {
                        state = PetState.SLEEP
                    }
                    stateTimer = 4.2f
                    return
                }
            }
            if (isMorning && roll < 0.25f) {
                val pose = ThemePackRegistry.SPIDERMAN.pickPose(PhoneEvent.IDLE_MORNING)
                if (pose != null && pose.category in settings.enabledSpideyPacks) {
                    spideyCategory = pose.category
                    spideyFrame = pose.frame
                    state = PetState.WINK
                    stateTimer = 2.4f
                    return
                }
            }

            when {
                // 60% of actions play a lively multi-frame animated mini-story from pack-84!
                roll < 0.60f -> {
                    startNextSpideyStory(settings, bounds)
                }
                // Shoot diagonal web to lower-LEFT or lower-RIGHT corner -> stick to wall -> crawl up!
                settings.allowClimbing && settings.swingOnRelease && roll < 0.76f -> {
                    val side = if (x + sizePx * 0.5f < bounds.left + bounds.width * 0.5f) 1 else -1
                    startCornerWebZip(bounds, side)
                }
                settings.perchOnAppRows && rows.size > 1 && roll < 0.85f -> flyToRandomTarget(bounds, rows, realIcons)
                roll < 0.93f -> {
                    activeIconRect = realIcons.randomOrNull()
                    crawlDir = if (Random.nextBoolean()) 1f else -1f
                    enterState(PetState.CRAWL_ON_ICON, 2.4f)
                }
                else -> enterState(if (Random.nextBoolean()) PetState.WALK_LEFT else PetState.WALK_RIGHT, 1.8f)
            }
            return
        }

        val roll = Random.nextFloat()
        when {
            settings.perchOnAppRows && rows.size > 1 && roll < 0.30f -> flyToRandomTarget(bounds, rows, realIcons)
            roll < 0.46f -> enterState(PetState.WALK_LEFT, 1.6f + Random.nextFloat() * 2.4f)
            roll < 0.62f -> enterState(PetState.WALK_RIGHT, 1.6f + Random.nextFloat() * 2.4f)
            settings.perchOnAppRows && roll < 0.72f -> enterState(PetState.DEFEND_COVER, 1.6f + Random.nextFloat() * 2.0f)
            roll < 0.80f -> enterState(PetState.IDLE, 1.2f + Random.nextFloat() * 1.6f)
            roll < 0.87f -> enterState(PetState.SIT, 2.0f + Random.nextFloat() * 2.6f)
            settings.allowSleepAndSpecial && roll < 0.92f -> enterState(PetState.TRIPPING, 1.2f)
            settings.allowSleepAndSpecial && roll < 0.96f -> enterState(PetState.SPECIAL, 1.6f)
            settings.allowSleepAndSpecial -> enterState(PetState.SLEEP, 3.0f + Random.nextFloat() * 3.0f)
            else -> enterState(PetState.IDLE, 1.3f)
        }
    }

    private fun flyToIcon(icon: RectF, bounds: PlaygroundBounds) {
        val maxX = (bounds.right - sizePx).coerceAtLeast(bounds.left)
        val maxY = (bounds.bottom - sizePx).coerceAtLeast(bounds.top)
        val tx = (icon.centerX() - sizePx * 0.5f).coerceIn(bounds.left, maxX)
        val ty = (icon.top - sizePx * 0.88f).coerceIn(bounds.top, maxY)
        activeIconRect = icon
        hideClipIconRect = null
        perchFloorY = ty
        flyTo(tx, ty)
    }

    private fun flyToRandomTarget(bounds: PlaygroundBounds, rows: List<Float>, realIcons: List<RectF>) {
        if (realIcons.isNotEmpty()) {
            flyToIcon(realIcons.random(), bounds)
        } else {
            activeIconRect = null
            hideClipIconRect = null
            flyToRandomRow(bounds, rows)
        }
    }

    private fun refillSpideyBag(settings: PetSettings) {
        val enabled = settings.enabledSpideyPacks.ifEmpty { setOf("basic") }.toList()
        spideyBag.clear()
        val remaining = mutableListOf<Pair<String, Int>>()
        for (f in 1..12) {
            for (cat in enabled) {
                if (cat == "daily" && f == 2) continue // dance removed permanently
                remaining.add(cat to f)
            }
        }
        remaining.shuffle()
        spideyBag.addAll(remaining)
        deckBuiltOnce = true
    }

    /**
     * Interleaved round-robin deck across EVERY selected Spider-Man pack (fallback single frame).
     */
    private fun pickFilteredSpideyShowcase(settings: PetSettings): Boolean {
        if (!deckBuiltOnce || spideyBag.isEmpty()) refillSpideyBag(settings)
        if (spideyBag.isEmpty()) return false
        val next = spideyBag.removeAt(spideyBag.lastIndex)
        spideyCategory = next.first
        spideyFrame = next.second
        return true
    }

    /** Picks & plays the next shuffled multi-frame animated mini-story from pack-84 (ZERO dance!). */
    private fun startNextSpideyStory(settings: PetSettings, bounds: PlaygroundBounds) {
        val enabled = settings.enabledSpideyPacks.ifEmpty { setOf("basic") }
        val usableIndices = SPIDEY_STORIES.indices.filter { idx ->
            SPIDEY_STORIES[idx].any { it.cat in enabled }
        }
        if (usableIndices.isEmpty()) {
            activeStoryQueue.clear()
            storyStepActive = false
            storyFrameTimer = 0f
            pickFilteredSpideyShowcase(settings)
            state = PetState.WINK
            stateTimer = 2.0f
            return
        }
        if (storyDeck.isEmpty()) {
            storyDeck.addAll(usableIndices.shuffled())
        }
        val storyIdx = storyDeck.removeAt(storyDeck.lastIndex)
        val filtered = SPIDEY_STORIES[storyIdx].filter { it.cat in enabled && !(it.cat == "daily" && it.frame == 2) }
        activeStoryQueue.clear()
        activeStoryQueue.addAll(filtered)
        isWebSwingHang = false
        webZipActive = false
        goingToWebLoop = false
        sleepingInWebLoop = false
        eventLockTimer = 0f
        activePhoneEvent = null
        activeIconRect = null
        hideClipIconRect = null
        val maxX = (bounds.right - sizePx).coerceAtLeast(bounds.left)
        val maxY = (bounds.bottom - sizePx).coerceAtLeast(bounds.top)
        snapToNearestRow(bounds, settings)
        x = x.coerceIn(bounds.left, maxX)
        y = perchFloorY.coerceIn(bounds.top, maxY)
        storyStepActive = true
        popNextStoryStep(bounds, maxX, maxY)
    }

    private fun popNextStoryStep(bounds: PlaygroundBounds, maxX: Float, maxY: Float) {
        if (activeStoryQueue.isEmpty()) {
            storyStepActive = false
            storyFrameTimer = 0f
            return
        }
        val step = activeStoryQueue.removeAt(0)
        spideyCategory = step.cat
        spideyFrame = step.frame
        storyFrameTimer = step.duration
        squashX = 1.13f
        squashY = 0.89f
        emitTrailNow = true

        when (step.motion) {
            MOTION_ZIP_CORNER -> {
                val side = if (x + sizePx * 0.5f < bounds.left + bounds.width * 0.5f) 1 else -1
                startCornerWebZip(bounds, side, clearStory = false)
            }
            MOTION_WALK -> {
                val dirLeft = if (x <= bounds.left + sizePx * 0.25f) false
                              else if (x >= maxX - sizePx * 0.25f) true
                              else Random.nextBoolean()
                facing = if (dirLeft) -1 else 1
                state = if (dirLeft) PetState.WALK_LEFT else PetState.WALK_RIGHT
                stateTimer = step.duration + 0.15f
            }
            MOTION_CRAWL -> {
                crawlDir = if (x <= bounds.left + sizePx * 0.25f) 1f
                           else if (x >= maxX - sizePx * 0.25f) -1f
                           else if (Random.nextBoolean()) 1f else -1f
                facing = if (crawlDir > 0f) 1 else -1
                state = PetState.CRAWL_ON_ICON
                stateTimer = step.duration + 0.15f
            }
            MOTION_CLIMB -> {
                val onLeft = x + sizePx * 0.5f < bounds.left + bounds.width * 0.5f
                x = if (onLeft) bounds.left else maxX
                facing = if (onLeft) -1 else 1
                state = if (onLeft) PetState.CLIMB_LEFT else PetState.CLIMB_RIGHT
                stateTimer = step.duration + 0.15f
            }
            MOTION_HANG -> {
                currentRowIndex = 0
                y = bounds.top
                perchFloorY = bounds.top
                state = PetState.CLIMB_CEILING
                stateTimer = step.duration + 0.20f
            }
            MOTION_SLEEP -> {
                y = perchFloorY.coerceIn(bounds.top, maxY)
                state = PetState.SLEEP
                stateTimer = step.duration + 0.15f
            }
            MOTION_TRIP -> {
                y = perchFloorY.coerceIn(bounds.top, maxY)
                state = PetState.TRIPPING
                stateTimer = step.duration + 0.15f
            }
            MOTION_DEFEND -> {
                y = perchFloorY.coerceIn(bounds.top, maxY)
                state = PetState.DEFEND_COVER
                stateTimer = step.duration + 0.15f
            }
            else -> {
                if (state == PetState.CLIMB_CEILING) {
                    y = perchFloorY.coerceIn(bounds.top, maxY)
                }
                state = PetState.WINK
                stateTimer = step.duration + 0.20f
            }
        }
    }

    /** Advances to the NEXT animated multi-frame story (after 10s rest OR when user touches Spidey mid-rest!). */
    private fun advanceNextSpriteFromCenter(settings: PetSettings, bounds: PlaygroundBounds) {
        startNextSpideyStory(settings, bounds)
    }

    /** Wakes Spidey immediately if user touches/drags him during his 10s center rest & plays the NEXT animated story! */
    fun wakeFromCenterSleepAndRestart(settings: PetSettings, bounds: PlaygroundBounds) {
        deckCompletedPendingSleep = false
        advanceNextSpriteFromCenter(settings, bounds)
    }

    /** Extracts the visual rounded-square icon area (excluding the app label text underneath!). */
    private fun visualIconRect(raw: RectF): RectF {
        val rawW = raw.width()
        val rawH = raw.height()
        val sq = if (rawH > rawW * 1.10f) rawW.coerceAtMost(rawH * 0.72f) else rawH.coerceAtMost(rawW)
        val side = sq * 0.88f
        val cx = raw.centerX()
        val topPad = ((rawH - sq) * 0.08f).coerceAtLeast(0f)
        return RectF(cx - side * 0.5f, raw.top + topPad, cx + side * 0.5f, raw.top + topPad + side)
    }

    private fun assignSpideyPoseForState(next: PetState) {
        if (species != PetSpecies.SPIDERMAN || spideyComboActive) return
        val enabled = currentSettings.enabledSpideyPacks.ifEmpty { setOf("basic") }

        fun pickFrom(candidates: List<Pair<String, Int>>): Pair<String, Int> {
            val filtered = candidates.filter { it.first in enabled && !(it.first == "daily" && it.second == 2) }
            if (filtered.isNotEmpty()) return filtered.random()
            val fallbackCat = enabled.random()
            val f = (1..12).filter { !(fallbackCat == "daily" && it == 2) }.random()
            return fallbackCat to f
        }

        val chosen = when (next) {
            PetState.IDLE -> pickFrom(listOf("basic" to 1, "basic" to 2, "emo" to 9, "daily" to 11, "icon" to 12))
            PetState.WALK_LEFT, PetState.WALK_RIGHT -> pickFrom(
                listOf("basic" to 3, "daily" to 4, "web" to 4)
            )
            PetState.SIT -> pickFrom(
                listOf("basic" to 5, "daily" to 7, "daily" to 8, "daily" to 9, "web" to 8, "icon" to 2, "icon" to 5)
            )
            PetState.SIT_DANGLE -> pickFrom(listOf("basic" to 6, "icon" to 9, "hang" to 11))
            PetState.SLEEP -> pickFrom(listOf("daily" to 5, "emo" to 8, "hang" to 7, "icon" to 6))
            PetState.CLIMB_LEFT -> pickFrom(listOf("basic" to 7, "icon" to 7, "icon" to 10))
            PetState.CLIMB_RIGHT -> pickFrom(listOf("basic" to 7, "icon" to 8, "icon" to 10))
            PetState.CLIMB_CEILING -> pickFrom(
                listOf("web" to 6, "web" to 3, "hang" to 1, "hang" to 2, "hang" to 5, "hang" to 6, "hang" to 7, "hang" to 9, "hang" to 10, "hang" to 11, "hang" to 12)
            )
            PetState.FALLING, PetState.FLINGING -> pickFrom(listOf("basic" to 9, "hang" to 8, "fight" to 11))
            PetState.DRAGGING -> pickFrom(listOf("basic" to 10, "hang" to 1))
            PetState.BOUNCE -> pickFrom(listOf("basic" to 11, "web" to 12, "fight" to 12, "icon" to 12))
            PetState.FLYING -> pickFrom(listOf("web" to 1, "web" to 2, "web" to 5, "web" to 7, "hang" to 4))
            PetState.DEFEND_COVER -> pickFrom(listOf("fight" to 4, "fight" to 3, "web" to 9, "web" to 10, "icon" to 3, "icon" to 4))
            PetState.CRAWL_ON_ICON -> "web" to 4
            PetState.HIDE_BEHIND_ICON -> {
            isEmergingCrawlFromIcon = false
            "icon" to 3
        }
            PetState.TRIPPING -> pickFrom(listOf("emo" to 6, "web" to 11, "fight" to 11, "icon" to 11))
            PetState.WINK -> {
                pickFilteredSpideyShowcase(currentSettings)
                return
            }
            PetState.SPECIAL -> pickFrom(
                listOf("basic" to 12, "fight" to 1, "fight" to 2, "fight" to 5, "fight" to 6, "fight" to 7, "fight" to 8, "fight" to 9, "fight" to 10, "icon" to 11)
            )
        }
        spideyCategory = chosen.first
        spideyFrame = chosen.second
    }

    fun startSpideyWebCombo() {
        if (species != PetSpecies.SPIDERMAN) return
        val enabled = currentSettings.enabledSpideyPacks.ifEmpty { setOf("basic") }
        val usable = SPIDEY_COMBO.filter { it.first in enabled }.ifEmpty {
            listOf(enabled.random() to (1..12).random())
        }
        spideyComboActive = true
        spideyComboIndex = 0
        spideyComboTimer = 0.34f
        spideyCategory = usable[0].first
        spideyFrame = usable[0].second
        popHeartTimer = 1.1f
        squashX = 1.16f; squashY = 0.86f
        state = PetState.SPECIAL
        stateTimer = 4f
    }

    fun flyToRandomRow(bounds: PlaygroundBounds, rows: List<Float>) {
        if (rows.isEmpty()) return
        val candidates = rows.indices.filter { it != currentRowIndex }
        val targetRow = if (candidates.isNotEmpty()) candidates.random() else 0
        val maxX = (bounds.right - sizePx).coerceAtLeast(bounds.left)
        val tx = bounds.left + Random.nextFloat() * (maxX - bounds.left)
        val ty = rows[targetRow]
        currentRowIndex = targetRow
        perchFloorY = ty
        flyTo(tx, ty)
    }

    fun flyTo(targetX: Float, targetY: Float) {
        flyStartX = x; flyStartY = y
        flyTargetX = targetX; flyTargetY = targetY
        val dist = hypot(targetX - x, targetY - y)
        flyDuration = (dist / (sizePx * 4.5f)).coerceIn(0.45f, 1.15f)
        flyElapsed = 0f; flightTrailTimer = 0f
        if (abs(targetX - x) > 8f) facing = if (targetX > x) 1 else -1
        enterState(PetState.FLYING, flyDuration)
    }

    fun snapToNearestRow(bounds: PlaygroundBounds, settings: PetSettings) {
        val rows = bounds.getRowFloorYs(settings.iconRowCount, sizePx)
        if (!settings.perchOnAppRows || rows.isEmpty()) {
            currentRowIndex = rows.lastIndex
            perchFloorY = (bounds.bottom - sizePx).coerceAtLeast(bounds.top)
            return
        }
        val bestIdx = rows.indices.minByOrNull { abs(rows[it] - y) } ?: rows.lastIndex
        currentRowIndex = bestIdx
        perchFloorY = rows[bestIdx]
    }

    private fun enterState(next: PetState, duration: Float) {
        state = next
        stateTimer = duration
        assignSpideyPoseForState(next)
    }

    fun setIdlePose() {
        state = PetState.IDLE
        stateTimer = 999f
        facing = if (species == PetSpecies.THANOS) -1 else 1
        spideyCategory = "basic"; spideyFrame = 1
        studyPoseIndex = 1
    }

    private fun updateStudyMode(dt: Float, bounds: PlaygroundBounds, settings: PetSettings) {
        syncStudyDurations(settings.studyFocusMinutes, settings.studyBreakMinutes)
        studyPhaseChangedEvent = false
        squashX += (1f - squashX) * (dt * 10f).coerceAtMost(1f)
        squashY += (1f - squashY) * (dt * 10f).coerceAtMost(1f)
        if (popHeartTimer > 0f) popHeartTimer = (popHeartTimer - dt).coerceAtLeast(0f)
        if (studyEncourageTimer > 0f) {
            studyEncourageTimer = (studyEncourageTimer - dt).coerceAtLeast(0f)
        }

        val maxX = (bounds.right - sizePx).coerceAtLeast(bounds.left)
        val maxY = (bounds.bottom - sizePx).coerceAtLeast(bounds.top)
        x = x.coerceIn(bounds.left, maxX)
        y = y.coerceIn(bounds.top, maxY)
        facing = 1
        dragSway += (0f - dragSway) * (dt * 10f).coerceAtMost(1f)

        if (state == PetState.DRAGGING) return

        // Built-in minimal Pomodoro timer
        if (studyTimerRunning) {
            studyRemainingSec -= dt
            if (studyRemainingSec <= 0f) {
                studyIsBreak = !studyIsBreak
                studyTotalSec = (if (studyIsBreak) studyBreakMinutes else studyFocusMinutes) * 60f
                studyRemainingSec = studyTotalSec
                studyEncourageTimer = 3.0f
                studyStatusBanner = if (studyIsBreak) "BREAK!" else "FOCUS!"
                studyPoseIndex = if (studyIsBreak) 10 else 1 // Stretch or return to web-hammock book!
                studyPoseTimer = if (studyIsBreak) 16f else 28f
                studyPhaseChangedEvent = true
            }
        }

        // Very calm, distraction-free slow pose transitions (mixes Web Jhula reading & calm study poses!)
        if (studyEncourageTimer <= 0f) {
            studyPoseTimer -= dt
            if (studyPoseTimer <= 0f) {
                if (studyIsBreak) {
                    val breakPoses = intArrayOf(4, 9, 10, 12, 3, 5) // hammock, juice, stretch, nap, jhula swing, upside-down
                    studyPoseIndex = breakPoses.random()
                    studyPoseTimer = 16f + Random.nextFloat() * 12f
                } else {
                    // Weighted heavily toward Web-Jhula Book Reading, Textbook & Web Jhula Swing!
                    val roll = Random.nextFloat()
                    studyPoseIndex = when {
                        roll < 0.34f -> 1  // web hammock reading textbook!
                        roll < 0.56f -> 2  // cross-legged reading textbook
                        roll < 0.69f -> 3  // web jhula swing!
                        roll < 0.78f -> 4  // relaxing in web hammock
                        roll < 0.85f -> 7  // thinking (?)
                        roll < 0.91f -> 8  // lightbulb idea
                        roll < 0.96f -> 5  // calm upside-down peek
                        else -> 6          // peek over edge with web rope
                    }
                    studyPoseTimer = 20f + Random.nextFloat() * 14f
                }
            }
        }
        state = PetState.SIT
    }

    /** Immediately ducks & hides behind the nearest real home-screen app icon, peeks sideways like icon_03, then crawls out! */
    fun hideBehindNearestIcon(realIcons: List<RectF>, bounds: PlaygroundBounds): Boolean {
        if (realIcons.isEmpty()) return false
        val cx = x + sizePx * 0.5f
        val cy = y + sizePx * 0.5f
        val nearest = realIcons.minByOrNull { hypot(it.centerX() - cx, it.centerY() - cy) } ?: return false
        val vis = visualIconRect(nearest)
        activeIconRect = nearest
        hideClipIconRect = vis
        // Prefer peeking on the LEFT edge (flips web_09 cleanly), or RIGHT edge if near screen edge!
        hidePeekDir = if (vis.left > sizePx * 0.72f) -1f else 1f
        hideElapsed = 0f
        isEmergingCrawlFromIcon = false
        goingToWebLoop = false
        sleepingInWebLoop = false
        isWebSwingHang = false
        spideyComboActive = false
        activeStoryQueue.clear()
        storyStepActive = false
        storyFrameTimer = 0f
        eventLockTimer = 0f
        hideTotalDuration = 4.6f
        enterState(PetState.HIDE_BEHIND_ICON, hideTotalDuration)
        return true
    }

    /** Triggers the signature Notification Web-Drop delivery animation from top of screen! */
    fun startNotifWebDrop(bounds: PlaygroundBounds) {
        if (species != PetSpecies.SPIDERMAN || isChargingMode) return
        notifDropActive = true
        notifDropElapsed = 0f
        eventLockTimer = 0f
        spideyComboActive = false
        activeIconRect = null
        hideClipIconRect = null
        isWebSwingHang = true
        swingAmpDeg = 6f
        val maxX = (bounds.right - sizePx).coerceAtLeast(bounds.left)
        notifStartX = (bounds.left + (bounds.width - sizePx) * 0.5f).coerceIn(bounds.left, maxX)
        notifTargetY = (bounds.top + bounds.height * 0.16f).coerceIn(bounds.top + 30f, (bounds.bottom - sizePx * 1.6f).coerceAtLeast(bounds.top + 30f))
        x = notifStartX
        y = bounds.top
        notifCardAlpha = 0.2f
        state = PetState.CLIMB_CEILING
    }

    /** Triggers a CharacterTheme reaction pose for any phone event (unlock, notification, call, shake, screenshot!) */
    fun triggerThemeEvent(event: PhoneEvent, duration: Float = 2.6f) {
        if (event == PhoneEvent.MUSIC_PLAYING) return // dance/music override completely disabled
        if (state == PetState.HIDE_BEHIND_ICON || sleepingInWebLoop || goingToWebLoop) return
        val theme = ThemePackRegistry.forSpecies(species)
        val pose = theme.pickPose(event) ?: return
        activePhoneEvent = event
        eventLockTimer = duration
        lastEventPoseCat = pose.category
        lastEventPoseFrame = pose.frame
        if (pose.category == "study") {
            studyPoseIndex = pose.frame
            studyEncourageTimer = duration
        } else {
            spideyCategory = pose.category
            spideyFrame = pose.frame
        }
        squashX = 1.12f
        squashY = 0.90f
        if (event == PhoneEvent.SCREEN_UNLOCK || event == PhoneEvent.NOTIFICATION) {
            isWebSwingHang = true
            swingAmpDeg = 10f
        }
    }

    fun webZipProgress(): Float = (webZipElapsed / webZipDuration.coerceAtLeast(0.1f)).coerceIn(0f, 1f)

    /** Shoots a diagonal web to the lower-LEFT (-1) or lower-RIGHT (+1) wall/corner, zips across, sticks & crawls up! */
    fun startCornerWebZip(bounds: PlaygroundBounds, side: Int, clearStory: Boolean = true) {
        if (species != PetSpecies.SPIDERMAN) return
        if (clearStory) {
            activeStoryQueue.clear()
            storyStepActive = false
            storyFrameTimer = 0f
        }
        val maxX = (bounds.right - sizePx).coerceAtLeast(bounds.left)
        val maxY = (bounds.bottom - sizePx).coerceAtLeast(bounds.top)
        webZipSide = if (side < 0) -1 else 1
        webZipStartX = x.coerceIn(bounds.left, maxX)
        webZipStartY = y.coerceIn(bounds.top, maxY)
        webZipTargetX = if (webZipSide < 0) bounds.left else maxX
        // Aim naturally toward lower-to-mid corner so he swings down-and-across and crawls back UP!
        val lowerMin = (bounds.top + bounds.height * 0.48f).coerceAtMost(maxY)
        val lowerMax = (bounds.bottom - sizePx * 1.15f).coerceIn(lowerMin, maxY)
        webZipTargetY = lowerMin + Random.nextFloat() * (lowerMax - lowerMin).coerceAtLeast(1f)
        webZipElapsed = 0f
        webZipDuration = 0.70f
        webZipActive = true
        isWebSwingHang = false
        goingToWebLoop = false
        sleepingInWebLoop = false
        activeIconRect = null
        hideClipIconRect = null
        spideyComboActive = false
        eventLockTimer = 0f
        facing = webZipSide
        spideyCategory = "web"
        spideyFrame = 2
        flightTrailTimer = 0f
        emitTrailNow = true
        state = PetState.FLYING
        stateTimer = webZipDuration + 0.1f
    }

    /** 0 = ground/no rope, 1 = single center web rope, 2 = double hammock/jhula ropes, 3 = diagonal side-corner web zip! */
    fun activeWebRopeMode(): Int {
        if (webZipActive && species == PetSpecies.SPIDERMAN) return 3
        if (isChargingMode && (species == PetSpecies.SPIDERMAN || species == PetSpecies.STUDY_SPIDEY)) {
            val cyc = (animTime * 0.45f).toInt() % 3
            return when {
                batteryPercent >= 95 -> if (cyc == 0) 1 else 2
                cyc == 1 -> 2
                else -> 1
            }
        }
        if (species == PetSpecies.SPIDERMAN && !sleepingInWebLoop && (notifDropActive || isWebSwingHang || (spideyCategory == "hang" && spideyFrame in listOf(1, 2, 3, 4, 5, 8, 9, 12)))) {
            return 1
        }
        if (species == PetSpecies.SPIDERMAN && !sleepingInWebLoop && spideyCategory == "hang" && spideyFrame in listOf(6, 7, 11)) {
            return 2
        }
        if (species == PetSpecies.STUDY_SPIDEY) {
            val pose = if (studyEncourageTimer > 0f) 11 else studyPoseIndex
            return when (pose) {
                1, 3, 4, 12 -> 2
                5 -> 1
                else -> 0
            }
        }
        return 0
    }

    /** Smooth gentle pendulum angle (degrees) for web jhula reading & charging swing */
    fun activePendulumDeg(): Float {
        if (isChargingMode && (species == PetSpecies.SPIDERMAN || species == PetSpecies.STUDY_SPIDEY)) {
            return sin(animTime * 2.1f) * 8.0f
        }
        if (isWebSwingHang && species == PetSpecies.SPIDERMAN) {
            return sin(animTime * 2.6f) * swingAmpDeg.coerceAtLeast(3.5f)
        }
        if (species == PetSpecies.STUDY_SPIDEY) {
            val pose = if (studyEncourageTimer > 0f) 11 else studyPoseIndex
            return when (pose) {
                1, 4, 12 -> sin(animTime * 1.15f) * 4.8f // soft cozy hammock sway
                3 -> sin(animTime * 1.45f) * 6.5f        // web jhula swing!
                5 -> sin(animTime * 1.3f) * 5.0f         // upside-down gentle sway
                else -> 0f
            }
        }
        return 0f
    }

    fun syncStudyDurations(focusMin: Int, breakMin: Int) {
        if (studyFocusMinutes == focusMin && studyBreakMinutes == breakMin) return
        studyFocusMinutes = focusMin
        studyBreakMinutes = breakMin
        if (!studyTimerRunning) {
            studyIsBreak = false
            studyTotalSec = focusMin * 60f
            studyRemainingSec = studyTotalSec
        }
    }

    fun toggleStudyTimer(): Boolean {
        if (species != PetSpecies.STUDY_SPIDEY) return false
        studyTimerRunning = !studyTimerRunning
        studyEncourageTimer = 2.0f
        squashX = 1.09f; squashY = 0.92f
        studyStatusBanner = when {
            studyTimerRunning && studyIsBreak -> "BREAK"
            studyTimerRunning -> "FOCUS"
            else -> "PAUSED"
        }
        return studyTimerRunning
    }

    fun resetStudyTimer() {
        studyTimerRunning = false
        studyIsBreak = false
        studyTotalSec = studyFocusMinutes * 60f
        studyRemainingSec = studyTotalSec
        studyPoseIndex = 1
        studyPoseTimer = 26f
        studyEncourageTimer = 1.6f
        studyStatusBanner = "RESET"
    }

    fun studyProgress(): Float {
        if (studyTotalSec <= 0f) return 0f
        return ((studyTotalSec - studyRemainingSec) / studyTotalSec).coerceIn(0f, 1f)
    }

    fun formatStudyTime(): String {
        val total = studyRemainingSec.coerceAtLeast(0f).toInt()
        val m = total / 60
        val sec = total % 60
        return "%02d:%02d".format(m, sec)
    }

    fun startDrag() {
        prevDragX = x; vx = 0f; vy = 0f
        squashX = 0.9f; squashY = 1.12f
        spideyComboActive = false
        activeStoryQueue.clear()
        storyStepActive = false
        storyFrameTimer = 0f
        webZipActive = false
        val wasSleeping = sleepingInWebLoop
        goingToWebLoop = false
        sleepingInWebLoop = false
        if (wasSleeping && species == PetSpecies.SPIDERMAN) {
            deckCompletedPendingSleep = false
        }
        enterState(PetState.DRAGGING, 0f)
    }

    fun moveDragTo(nx: Float, ny: Float) { x = nx; y = ny }

    fun releaseDrag(velocityX: Float, velocityY: Float, bounds: PlaygroundBounds, settings: PetSettings) {
        if (species == PetSpecies.STUDY_SPIDEY) {
            // Stay calmly parked right where the student places him!
            val maxX = (bounds.right - sizePx).coerceAtLeast(bounds.left)
            val maxY = (bounds.bottom - sizePx).coerceAtLeast(bounds.top)
            x = x.coerceIn(bounds.left, maxX)
            y = y.coerceIn(bounds.top, maxY)
            vx = 0f; vy = 0f
            perchFloorY = y
            state = PetState.SIT
            return
        }
        if (species == PetSpecies.SPIDERMAN && settings.swingOnRelease &&
            ThemePackRegistry.forSpecies(species).movementStyle == MovementStyle.WEB_AND_CRAWL
        ) {
            // Released/flicked sideways or near lower-left / lower-right edge -> shoot corner web, zip, stick & crawl!
            val nearLeft = x < bounds.left + bounds.width * 0.24f && y > bounds.top + bounds.height * 0.24f
            val nearRight = x > bounds.right - sizePx - bounds.width * 0.24f && y > bounds.top + bounds.height * 0.24f
            if (settings.allowClimbing && (velocityX < -280f || (nearLeft && velocityX <= 120f))) {
                startCornerWebZip(bounds, -1)
                return
            }
            if (settings.allowClimbing && (velocityX > 280f || (nearRight && velocityX >= -120f))) {
                startCornerWebZip(bounds, 1)
                return
            }
            // Otherwise shoot a web to the top of the screen & swing like a pendulum!
            val speed = abs(velocityX)
            swingAmpDeg = (8f + (speed / 240f)).coerceIn(8f, 24f)
            isWebSwingHang = true
            activeIconRect = null
            hideClipIconRect = null
            currentRowIndex = 0
            y = bounds.top
            vx = 0f; vy = 0f
            spideyCategory = "hang"
            spideyFrame = if (velocityX < -80f) 2 else if (velocityX > 80f) 4 else 1
            state = PetState.CLIMB_CEILING
            stateTimer = 5.2f
            return
        }
        val speed = abs(velocityX) + abs(velocityY)
        if (settings.allowGravityFling && speed > 780f) {
            vx = velocityX.coerceIn(-sizePx * 18f, sizePx * 18f)
            vy = velocityY.coerceIn(-sizePx * 18f, sizePx * 18f)
            if (abs(vx) > 80f) facing = if (vx > 0) 1 else -1
            enterState(PetState.FLINGING, 0f)
        } else if (settings.perchOnAppRows) {
            snapToNearestRow(bounds, settings)
            if (y > perchFloorY) y = perchFloorY
            vx = velocityX * 0.15f; vy = 0f
            enterState(PetState.FALLING, 0f)
        } else if (settings.allowGravityFling) {
            vx = velocityX * 0.25f; vy = 0f
            enterState(PetState.FALLING, 0f)
        } else enterState(PetState.IDLE, 1.4f)
    }

    fun chargeForBattle(duration: Float = 6.5f) {
        isCharged = true; chargeTimer = duration
        popHeartTimer = 1.1f; squashX = 1.18f; squashY = 0.84f
        enterState(PetState.SPECIAL, 2.2f)
    }

    fun clearCharge() { isCharged = false; chargeTimer = 0f }
    fun forceState(next: PetState, duration: Float) { enterState(next, duration) }

    fun bounceOffsetY(): Float = when (state) {
        PetState.WALK_LEFT, PetState.WALK_RIGHT -> -abs(sin(animTime * 9.5f)) * sizePx * 0.05f
        PetState.SPECIAL -> -abs(sin(animTime * 8f)) * sizePx * 0.08f
        PetState.DEFEND_COVER -> sizePx * 0.045f + sin(animTime * 3.5f) * sizePx * 0.01f
        PetState.IDLE, PetState.SIT, PetState.WINK -> sin(animTime * 3.2f) * sizePx * 0.015f
        else -> 0f
    }

    companion object {
        private data class StoryStep(
            val cat: String,
            val frame: Int,
            val duration: Float,
            val motion: Int = MOTION_STAY
        )

        private const val MOTION_STAY = 0
        private const val MOTION_WALK = 1
        private const val MOTION_CRAWL = 2
        private const val MOTION_CLIMB = 3
        private const val MOTION_HANG = 4
        private const val MOTION_SLEEP = 5
        private const val MOTION_TRIP = 6
        private const val MOTION_DEFEND = 7
        private const val MOTION_ZIP_CORNER = 8

        /**
         * 11 lively multi-frame mini-stories built from `spiderman-big-action-pack-84`
         * matching README-STORY-ACTIONS.md (ZERO `daily_02` dance!). Covers ALL 83 sprites!
         */
        private val SPIDEY_STORIES: List<List<StoryStep>> = listOf(
            // 1. Morning Wake & Stretch
            listOf(
                StoryStep("daily", 5, 0.70f, MOTION_SLEEP),
                StoryStep("daily", 6, 0.62f),
                StoryStep("daily", 1, 0.58f),
                StoryStep("basic", 2, 0.48f),
                StoryStep("basic", 3, 0.68f, MOTION_WALK),
                StoryStep("basic", 4, 0.68f, MOTION_WALK),
                StoryStep("daily", 3, 0.58f),
                StoryStep("daily", 11, 0.64f)
            ),
            // 2. Rooftop Walk & Climb
            listOf(
                StoryStep("basic", 1, 0.45f),
                StoryStep("basic", 3, 0.72f, MOTION_WALK),
                StoryStep("basic", 4, 0.72f, MOTION_WALK),
                StoryStep("basic", 7, 0.56f, MOTION_CLIMB),
                StoryStep("basic", 8, 0.56f, MOTION_CLIMB),
                StoryStep("basic", 6, 0.62f),
                StoryStep("web", 9, 0.64f),
                StoryStep("web", 1, 0.60f),
                StoryStep("web", 12, 0.64f)
            ),
            // 3. Acrobat Flip & Roll
            listOf(
                StoryStep("web", 2, 0.46f),
                StoryStep("web", 4, 0.76f, MOTION_CRAWL),
                StoryStep("web", 5, 0.56f),
                StoryStep("web", 7, 0.56f),
                StoryStep("web", 11, 0.56f),
                StoryStep("web", 10, 0.54f),
                StoryStep("web", 12, 0.62f),
                StoryStep("emo", 1, 0.66f),
                StoryStep("emo", 9, 0.60f)
            ),
            // 4. Snack Time & Joy
            listOf(
                StoryStep("emo", 12, 0.55f),
                StoryStep("daily", 4, 0.74f, MOTION_WALK),
                StoryStep("daily", 7, 0.72f),
                StoryStep("daily", 8, 0.70f),
                StoryStep("emo", 1, 0.56f),
                StoryStep("daily", 11, 0.60f),
                StoryStep("daily", 12, 0.68f)
            ),
            // 5. Hero Fight Combo
            listOf(
                StoryStep("basic", 12, 0.46f),
                StoryStep("fight", 6, 0.52f),
                StoryStep("fight", 1, 0.42f),
                StoryStep("fight", 2, 0.42f),
                StoryStep("fight", 3, 0.42f),
                StoryStep("fight", 4, 0.46f, MOTION_DEFEND),
                StoryStep("fight", 7, 0.44f),
                StoryStep("fight", 8, 0.52f),
                StoryStep("fight", 5, 0.48f),
                StoryStep("fight", 9, 0.48f),
                StoryStep("fight", 10, 0.72f)
            ),
            // 6. Fall & Brave Comeback
            listOf(
                StoryStep("basic", 9, 0.48f),
                StoryStep("basic", 11, 0.44f),
                StoryStep("fight", 11, 0.62f, MOTION_TRIP),
                StoryStep("emo", 2, 0.52f),
                StoryStep("emo", 3, 0.54f),
                StoryStep("fight", 12, 0.64f),
                StoryStep("fight", 6, 0.50f),
                StoryStep("fight", 10, 0.68f)
            ),
            // 7. Web Jhula Swing (Top Hang Pack)
            listOf(
                StoryStep("hang", 10, 0.56f, MOTION_HANG),
                StoryStep("hang", 8, 0.56f, MOTION_HANG),
                StoryStep("hang", 1, 0.44f, MOTION_HANG),
                StoryStep("hang", 2, 0.42f, MOTION_HANG),
                StoryStep("hang", 3, 0.36f, MOTION_HANG),
                StoryStep("hang", 4, 0.42f, MOTION_HANG),
                StoryStep("hang", 3, 0.36f, MOTION_HANG),
                StoryStep("hang", 2, 0.42f, MOTION_HANG),
                StoryStep("hang", 5, 0.68f, MOTION_HANG),
                StoryStep("hang", 9, 0.60f, MOTION_HANG),
                StoryStep("hang", 12, 0.64f, MOTION_HANG)
            ),
            // 8. Mini App-Icon Playground
            listOf(
                StoryStep("icon", 1, 0.72f),
                StoryStep("icon", 2, 0.56f),
                StoryStep("icon", 3, 0.58f),
                StoryStep("icon", 4, 0.56f),
                StoryStep("icon", 5, 0.60f),
                StoryStep("icon", 11, 0.66f),
                StoryStep("icon", 12, 0.60f),
                StoryStep("icon", 6, 0.64f, MOTION_SLEEP)
            ),
            // 9. Emotion Express
            listOf(
                StoryStep("emo", 5, 0.52f),
                StoryStep("emo", 4, 0.52f),
                StoryStep("emo", 11, 0.62f),
                StoryStep("emo", 10, 0.64f),
                StoryStep("emo", 6, 0.62f, MOTION_TRIP),
                StoryStep("emo", 7, 0.54f),
                StoryStep("emo", 12, 0.56f),
                StoryStep("daily", 10, 0.60f),
                StoryStep("daily", 12, 0.66f)
            ),
            // 10. Corner Web-Zip & Edge Stick
            listOf(
                StoryStep("web", 2, 0.44f),
                StoryStep("web", 1, 0.72f, MOTION_ZIP_CORNER),
                StoryStep("icon", 7, 0.54f),
                StoryStep("icon", 8, 0.54f),
                StoryStep("icon", 10, 0.56f),
                StoryStep("icon", 9, 0.60f),
                StoryStep("web", 8, 0.56f),
                StoryStep("web", 3, 0.64f, MOTION_HANG),
                StoryStep("web", 6, 0.60f, MOTION_HANG)
            ),
            // 11. Quiet Reading & Hammock
            listOf(
                StoryStep("basic", 5, 0.54f),
                StoryStep("daily", 9, 0.78f),
                StoryStep("emo", 12, 0.54f),
                StoryStep("daily", 8, 0.64f),
                StoryStep("hang", 11, 0.64f, MOTION_HANG),
                StoryStep("hang", 6, 0.64f, MOTION_HANG),
                StoryStep("emo", 8, 0.60f, MOTION_SLEEP),
                StoryStep("hang", 7, 0.70f, MOTION_SLEEP)
            )
        )

        private val SPIDEY_COMBO = listOf(
            "basic" to 12,
            "fight" to 1,
            "fight" to 2,
            "fight" to 7,
            "fight" to 8,
            "fight" to 5,
            "fight" to 9,
            "fight" to 10
        )
    }
}
