package com.roamies.screenpets.engine

import android.graphics.Color
import com.roamies.screenpets.data.PlaygroundBounds
import kotlin.math.sin
import kotlin.random.Random

/**
 * Upgraded dynamic 12-panel Thor vs Thanos fight choreography:
 *  - Smooth directional lunges, aerial arcs, drop slams, and clash trembling per beat!
 *  - Contact star-flares, anime speed lines, feathered volumetric storm clouds,
 *    branching lightning bolts, and crisp hitstop pacing!
 */
class FightDirector(
    private val storm: StormVfxEngine,
    private val onVibrate: (timings: LongArray, amplitudes: IntArray) -> Unit,
    private val onFightFinished: () -> Unit
) {
    enum class Phase { IDLE, GATHERING, FIGHTING, FINISHED }

    private data class Beat(
        val frame: Int,
        val duration: Float,
        val shakeFrac: Float,
        val startOffsetX: Float, // fraction of fightSize (snaps/lerps back to 0!)
        val startOffsetY: Float,
        val tiltDeg: Float,
        val action: (cx: Float, cy: Float, fs: Float, cloudY: Float) -> Unit
    )

    var phase: Phase = Phase.IDLE
        private set
    val isActive: Boolean get() = phase != Phase.IDLE

    var currentFrame: Int = 1
        private set
    var centerX: Float = 0f
    var centerY: Float = 0f
    var fightSize: Float = 160f
    var shakeX: Float = 0f
    var shakeY: Float = 0f
    var lungeX: Float = 0f
    var lungeY: Float = 0f
    var tiltDeg: Float = 0f
    var frameScale: Float = 1f
    var glowColor: Int = Color.rgb(56, 189, 248)

    private var phaseTimer = 0f
    private var beatIndex = 0
    private var beatTimer = 0f
    private var shakeMag = 0f
    private var cloudY = 80f

    private val blue = Color.rgb(56, 204, 255)
    private val iceWhite = Color.rgb(215, 248, 255)
    private val gold = Color.rgb(255, 198, 52)
    private val purple = Color.rgb(168, 85, 247)

    private val beats = listOf(
        // 01: Face Off — tense storm gathering
        Beat(1, 0.56f, 0.015f, 0f, -0.04f, 0f) { cx, cy, fs, cY ->
            glowColor = blue
            storm.cloudTargetAlpha = 1f
            storm.cloudGlow = 0.85f
            storm.triggerLightning(cx - fs * 0.24f, cY + 10f, cx - fs * 0.2f, cy + fs * 0.06f, blue, fs * 0.022f, 0.2f, 0.14f, 1)
            onVibrate(longArrayOf(0, 55, 65, 85), intArrayOf(0, 120, 0, 170))
        },
        // 02: Lightning Punch vs Sword Block!
        Beat(2, 0.44f, 0.048f, -0.14f, 0f, 4f) { cx, cy, fs, cY ->
            glowColor = iceWhite
            storm.triggerLightning(cx, cY + 10f, cx, cy, blue, fs * 0.032f, 0.22f, 0.24f, 2)
            storm.spawnShockRing(cx, cy, blue, fs * 0.65f, 0.3f)
            storm.spawnImpactFlare(cx, cy - fs * 0.04f, blue, fs * 0.32f, 0.18f)
            storm.triggerSpeedLines(cx, cy, fs * 0.85f)
            storm.spawnSparks(cx, cy, 14, blue, fs * 1.4f, fs * 1.6f)
            storm.spawnSparks(cx, cy, 10, gold, fs * 1.3f, fs * 1.6f)
            onVibrate(longArrayOf(0, 80), intArrayOf(0, 220))
        },
        // 03: Sword Swing & Dodge
        Beat(3, 0.38f, 0.03f, 0.12f, 0.04f, -3.5f) { cx, cy, fs, _ ->
            glowColor = gold
            storm.spawnSparks(cx + fs * 0.06f, cy - fs * 0.04f, 12, gold, fs * 1.45f, fs * 1.4f)
            storm.spawnImpactFlare(cx + fs * 0.04f, cy - fs * 0.08f, gold, fs * 0.22f, 0.12f)
            onVibrate(longArrayOf(0, 42), intArrayOf(0, 150))
        },
        // 04: Flying Jump Kick!
        Beat(4, 0.42f, 0.042f, -0.1f, -0.16f, 5f) { cx, cy, fs, _ ->
            glowColor = blue
            storm.spawnShockRing(cx + fs * 0.08f, cy - fs * 0.06f, gold, fs * 0.56f, 0.26f)
            storm.spawnImpactFlare(cx + fs * 0.06f, cy - fs * 0.06f, iceWhite, fs * 0.26f, 0.15f)
            storm.spawnSparks(cx + fs * 0.08f, cy - fs * 0.06f, 14, gold, fs * 1.4f, fs * 1.5f)
            onVibrate(longArrayOf(0, 70), intArrayOf(0, 200))
        },
        // 05: Thor Lightning Charge!
        Beat(5, 0.58f, 0.025f, 0f, -0.06f, 0f) { cx, cy, fs, cY ->
            glowColor = blue
            val tx = cx - fs * 0.22f
            storm.triggerLightning(tx, cY + 8f, tx, cy - fs * 0.04f, blue, fs * 0.038f, 0.34f, 0.32f, 2)
            storm.spawnSparks(tx, cy, 18, blue, fs * 1.15f, fs * 0.8f)
            onVibrate(longArrayOf(0, 110, 35, 100), intArrayOf(0, 160, 0, 210))
        },
        // 06: Thanos Sword Slam Leap!
        Beat(6, 0.46f, 0.058f, 0f, -0.22f, -2f) { cx, cy, fs, _ ->
            glowColor = gold
            storm.spawnShockRing(cx + fs * 0.08f, cy + fs * 0.24f, gold, fs * 0.76f, 0.34f)
            storm.spawnImpactFlare(cx + fs * 0.08f, cy + fs * 0.22f, gold, fs * 0.32f, 0.18f)
            storm.triggerSpeedLines(cx + fs * 0.08f, cy + fs * 0.15f, fs * 0.9f)
            storm.spawnSparks(cx + fs * 0.08f, cy + fs * 0.2f, 18, gold, fs * 1.6f, fs * 2.1f)
            onVibrate(longArrayOf(0, 105, 30, 60), intArrayOf(0, 255, 0, 160))
        },
        // 07: Electric Chest Punch!
        Beat(7, 0.44f, 0.052f, -0.15f, 0f, 5f) { cx, cy, fs, cY ->
            glowColor = blue
            storm.triggerLightning(cx + fs * 0.04f, cY + 8f, cx + fs * 0.04f, cy - fs * 0.04f, blue, fs * 0.032f, 0.24f, 0.28f, 2)
            storm.spawnShockRing(cx + fs * 0.04f, cy - fs * 0.04f, blue, fs * 0.68f, 0.3f)
            storm.spawnImpactFlare(cx + fs * 0.05f, cy - fs * 0.04f, iceWhite, fs * 0.34f, 0.18f)
            storm.triggerSpeedLines(cx + fs * 0.04f, cy - fs * 0.04f, fs * 0.88f)
            storm.spawnSparks(cx + fs * 0.04f, cy - fs * 0.04f, 16, iceWhite, fs * 1.5f, fs * 1.5f)
            onVibrate(longArrayOf(0, 95), intArrayOf(0, 240))
        },
        // 08: Thanos Throws Thor!
        Beat(8, 0.42f, 0.038f, 0.14f, -0.05f, -6f) { cx, cy, fs, _ ->
            glowColor = purple
            storm.spawnSparks(cx - fs * 0.04f, cy, 10, purple, fs * 1.15f, fs * 1.3f)
            onVibrate(longArrayOf(0, 48, 36, 55), intArrayOf(0, 170, 0, 190))
        },
        // 09: Thor Falling Hard!
        Beat(9, 0.38f, 0.024f, -0.08f, -0.14f, -8f) { cx, cy, fs, _ ->
            glowColor = blue
            storm.spawnSparks(cx - fs * 0.14f, cy, 10, blue, fs * 0.9f, fs * 1.1f)
            onVibrate(longArrayOf(0, 38), intArrayOf(0, 120))
        },
        // 10: Superhero Landing Charge!
        Beat(10, 0.48f, 0.046f, 0f, -0.14f, 0f) { cx, cy, fs, cY ->
            glowColor = blue
            storm.spawnShockRing(cx - fs * 0.14f, cy + fs * 0.22f, blue, fs * 0.72f, 0.32f)
            storm.triggerLightning(cx - fs * 0.18f, cY + 8f, cx - fs * 0.14f, cy + fs * 0.14f, blue, fs * 0.028f, 0.22f, 0.22f, 1)
            storm.spawnSparks(cx - fs * 0.14f, cy + fs * 0.18f, 14, blue, fs * 1.35f, fs * 1.4f)
            onVibrate(longArrayOf(0, 85, 35, 65), intArrayOf(0, 220, 0, 180))
        },
        // 11: FINAL CLASH CHARGE — intense rumble + triple bolts + star flare + speed lines!
        Beat(11, 0.96f, 0.068f, 0f, -0.05f, 0f) { cx, cy, fs, cY ->
            glowColor = iceWhite
            storm.triggerLightning(cx - fs * 0.28f, cY + 8f, cx - fs * 0.1f, cy, blue, fs * 0.042f, 0.44f, 0.42f, 2)
            storm.triggerLightning(cx, cY + 4f, cx, cy, iceWhite, fs * 0.048f, 0.48f, 0.5f, 3)
            storm.triggerLightning(cx + fs * 0.28f, cY + 8f, cx + fs * 0.1f, cy, gold, fs * 0.032f, 0.4f, 0.28f, 2)
            storm.spawnShockRing(cx, cy, blue, fs * 1.0f, 0.44f)
            storm.spawnShockRing(cx, cy, gold, fs * 0.82f, 0.38f)
            storm.spawnImpactFlare(cx, cy, iceWhite, fs * 0.44f, 0.24f)
            storm.triggerSpeedLines(cx, cy, fs * 1.12f)
            storm.spawnSparks(cx, cy, 24, blue, fs * 1.95f, fs * 1.5f)
            storm.spawnSparks(cx, cy, 20, gold, fs * 1.85f, fs * 1.5f)
            onVibrate(longArrayOf(0, 110, 30, 150, 30, 210), intArrayOf(0, 230, 0, 255, 0, 255))
        },
        // 12: THOR WINS — Victory thunderbolt!
        Beat(12, 1.32f, 0.052f, 0f, -0.1f, 0f) { cx, cy, fs, cY ->
            glowColor = blue
            val tx = cx - fs * 0.14f
            storm.triggerLightning(tx, cY + 4f, tx, cy - fs * 0.04f, iceWhite, fs * 0.052f, 0.58f, 0.52f, 3)
            storm.spawnShockRing(tx, cy, blue, fs * 1.1f, 0.54f)
            storm.spawnImpactFlare(tx, cy - fs * 0.16f, blue, fs * 0.38f, 0.25f)
            storm.triggerSpeedLines(tx, cy - fs * 0.05f, fs * 1.05f)
            storm.spawnSparks(tx, cy - fs * 0.08f, 24, blue, fs * 1.75f, fs * 1.2f)
            storm.spawnSparks(cx + fs * 0.24f, cy - fs * 0.12f, 14, gold, fs * 1.35f, fs * 1.8f)
            onVibrate(longArrayOf(0, 240, 60, 100, 50, 130), intArrayOf(0, 255, 0, 190, 0, 230))
        }
    )

    fun startFight(bounds: PlaygroundBounds, targetCenterX: Float, targetCenterY: Float, sizePx: Float) {
        if (isActive) return
        fightSize = sizePx.coerceIn(85f, bounds.width * 0.72f)
        centerX = targetCenterX.coerceIn(bounds.left + fightSize * 0.54f, bounds.right - fightSize * 0.54f)
        centerY = targetCenterY.coerceIn(bounds.top + fightSize * 0.85f, bounds.bottom - fightSize * 0.36f)

        cloudY = (centerY - fightSize * 1.18f).coerceAtLeast(bounds.top + 18f)
        storm.cloudCenterX = centerX
        storm.cloudY = cloudY
        storm.cloudSpanW = fightSize * 1.32f

        phase = Phase.GATHERING
        phaseTimer = 0.42f
        beatIndex = 0
        beatTimer = 0f
        currentFrame = 1
        frameScale = 1.0f
        lungeX = 0f
        lungeY = 0f
        tiltDeg = 0f
        shakeMag = 0f

        storm.cloudTargetAlpha = 1f
        storm.cloudGlow = 0.9f
        storm.triggerLightning(centerX, cloudY + 6f, centerX, centerY, blue, fightSize * 0.026f, 0.24f, 0.25f, 2)
        onVibrate(longArrayOf(0, 70, 40, 85), intArrayOf(0, 175, 0, 215))
    }

    fun update(dtRaw: Float) {
        val dt = dtRaw.coerceIn(0.001f, 0.05f)
        if (phase == Phase.IDLE) {
            shakeX = 0f; shakeY = 0f; lungeX = 0f; lungeY = 0f; tiltDeg = 0f
            return
        }

        // Smooth decay of impact shake, lunge offset, tilt, and punch scale
        if (shakeMag > 0.15f) {
            shakeX = (Random.nextFloat() * 2f - 1f) * shakeMag
            shakeY = (Random.nextFloat() * 2f - 1f) * shakeMag
            shakeMag = (shakeMag - dt * (fightSize * 0.18f)).coerceAtLeast(0f)
        } else {
            shakeX = 0f; shakeY = 0f
        }
        lungeX += (0f - lungeX) * (dt * 12f).coerceAtMost(1f)
        lungeY += (0f - lungeY) * (dt * 12f).coerceAtMost(1f)
        tiltDeg += (0f - tiltDeg) * (dt * 12f).coerceAtMost(1f)
        frameScale += (1f - frameScale) * (dt * 13f).coerceAtMost(1f)

        when (phase) {
            Phase.GATHERING -> {
                phaseTimer -= dt
                if (phaseTimer <= 0f) {
                    phase = Phase.FIGHTING
                    beatIndex = 0
                    triggerBeat(beats[0])
                }
            }

            Phase.FIGHTING -> {
                beatTimer -= dt
                if (currentFrame == 11 && Random.nextFloat() < dt * 5f) {
                    val rx = centerX + (Random.nextFloat() - 0.5f) * fightSize * 0.65f
                    storm.triggerLightning(rx, cloudY + 8f, rx + (Random.nextFloat() - 0.5f) * fightSize * 0.2f, centerY, blue, fightSize * 0.018f, 0.14f, 0.16f, 1)
                }
                if (beatTimer <= 0f) {
                    beatIndex++
                    if (beatIndex < beats.size) {
                        triggerBeat(beats[beatIndex])
                    } else {
                        phase = Phase.FINISHED
                        phaseTimer = 0.24f
                        storm.cloudTargetAlpha = 0f
                    }
                }
            }

            Phase.FINISHED -> {
                phaseTimer -= dt
                if (phaseTimer <= 0f) {
                    phase = Phase.IDLE
                    storm.cloudTargetAlpha = 0f
                    onFightFinished()
                }
            }

            Phase.IDLE -> Unit
        }
    }

    private fun triggerBeat(beat: Beat) {
        currentFrame = beat.frame
        beatTimer = beat.duration
        shakeMag = fightSize * beat.shakeFrac
        lungeX = fightSize * beat.startOffsetX
        lungeY = fightSize * beat.startOffsetY
        tiltDeg = beat.tiltDeg
        frameScale = if (beat.frame == 11 || beat.frame == 12) 1.07f else 1.045f
        beat.action(centerX, centerY, fightSize, cloudY)
    }

    fun cancel() {
        phase = Phase.IDLE
        shakeX = 0f; shakeY = 0f; lungeX = 0f; lungeY = 0f; tiltDeg = 0f
        storm.cloudTargetAlpha = 0f
    }

    fun idlePulseY(t: Float): Float = sin(t * 6.5f) * 1.8f
}
