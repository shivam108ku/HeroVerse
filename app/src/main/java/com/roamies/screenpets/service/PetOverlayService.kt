package com.roamies.screenpets.service

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.os.SystemClock
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.MediaStore
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.roamies.screenpets.R
import com.roamies.screenpets.data.PetPreferences
import com.roamies.screenpets.data.PetSettings
import com.roamies.screenpets.data.PetSpecies
import com.roamies.screenpets.data.PetState
import com.roamies.screenpets.data.PlaygroundBounds
import com.roamies.screenpets.engine.FightDirector
import com.roamies.screenpets.engine.MascotRenderer
import com.roamies.screenpets.engine.PetActor
import com.roamies.screenpets.engine.ShakeDetector
import com.roamies.screenpets.engine.SpriteLibrary
import com.roamies.screenpets.engine.StormVfxEngine
import com.roamies.screenpets.theme.PhoneEvent
import com.roamies.screenpets.theme.SoundCue
import com.roamies.screenpets.theme.SoundEffects
import com.roamies.screenpets.theme.ThemePackRegistry
import com.roamies.screenpets.theme.ThemeWallpaperHelper
import com.roamies.screenpets.ui.MainActivity
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Native Android WindowManager Foreground Service powering Thunder Clash:
 *  - Tightly sized touchable overlay windows for Thor & Thanos (zero touch blocking elsewhere!)
 *  - Full-screen non-touchable StormVfxOverlay for rolling storm clouds, lightning bolts,
 *    shockwave rings, sparks, and the 12-frame Thor vs Thanos battle sequence!
 *  - Tap both characters (or drag them together, or tap ⚡ Fight in notification/app) to battle!
 */
class PetOverlayService : Service(), Choreographer.FrameCallback {

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: PetPreferences
    private lateinit var renderer: MascotRenderer
    private lateinit var storm: StormVfxEngine
    private lateinit var fightDirector: FightDirector
    private lateinit var shakeDetector: ShakeDetector
    private lateinit var audioManager: AudioManager
    private var settings: PetSettings = PetSettings()
    private var lastHandledNotifMs = 0L
    private var lastHandledAppMs = 0L
    private var lastEnvPollMs = 0L
    private var screenshotObserver: ContentObserver? = null

    private val entries = mutableListOf<PetWindowEntry>()
    private var stormView: StormOverlayView? = null
    private var activeNotifView: NotifDeliveryView? = null
    private var isPaused = false
    private var isScreenOn = true
    private var lastFrameNanos = 0L
    private var lastFrameWallMs = 0L
    private var choreographerRunning = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val keepAliveWatchdog = object : Runnable {
        override fun run() {
            if (!isScreenOn || isPaused || stoppedByUser) return
            val stale = System.currentTimeMillis() - lastFrameWallMs > 1800L
            if (stale || !choreographerRunning) {
                choreographerRunning = false
                entries.forEach { if (it.view.visibility != View.VISIBLE) it.view.visibility = View.VISIBLE }
                startLoop()
            }
            mainHandler.postDelayed(this, 2500L)
        }
    }
    private var postFightCooldown = 0f
    private var frameTick = 0
    private var accumDt = 0f
    private var lastStudyNotifSec = -1
    private var stoppedByUser = false
    private var lastIconHintMs = 0L
    private var isDeviceCharging = false
    private var isChargeDemoActive = false
    private var currentBatteryPct = 100

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                    if (level >= 0) currentBatteryPct = ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
                    val wasCharging = isDeviceCharging
                    isDeviceCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || plugged != 0
                    if (isDeviceCharging != wasCharging) {
                        syncChargingState(pulse = isDeviceCharging)
                    } else {
                        entries.forEach { it.actor.batteryPercent = currentBatteryPct }
                    }
                }
                Intent.ACTION_BATTERY_LOW -> {
                    entries.forEach { a ->
                        if (a.actor.species == PetSpecies.SPIDERMAN || a.actor.species == PetSpecies.STUDY_SPIDEY) {
                            a.actor.triggerThemeEvent(PhoneEvent.BATTERY_LOW, 5.0f)
                        }
                    }
                }
                Intent.ACTION_POWER_CONNECTED -> {
                    isDeviceCharging = true
                    syncChargingState(pulse = true)
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    isDeviceCharging = false
                    syncChargingState(pulse = false)
                }
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    stopLoop()
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenOn = true
                    if (!isPaused) {
                        if (settings.shakeReactionEnabled && !isStudyOnly()) shakeDetector.start()
                        startLoop()
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    if (!isPaused && !isStudyOnly()) {
                        firePhoneEventOnHeroes(PhoneEvent.SCREEN_UNLOCK, 2.8f, SoundCue.WEB_THWIP)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        SpriteLibrary.ensureLoaded(this)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = PetPreferences(this)
        renderer = MascotRenderer()
        storm = StormVfxEngine()
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        shakeDetector = ShakeDetector(this) {
            if (!isPaused && settings.shakeReactionEnabled && !isStudyOnly()) {
                firePhoneEventOnHeroes(PhoneEvent.SHAKE_PHONE, 2.4f, SoundCue.POP)
            }
        }
        fightDirector = FightDirector(
            storm = storm,
            onVibrate = { timings, amplitudes -> vibrateWaveform(timings, amplitudes) },
            onFightFinished = { onFightComplete() }
        )
        settings = prefs.loadSettings()
        SoundEffects.init(this)
        SoundEffects.enabled = settings.soundEnabled
        SpriteLibrary.preloadForSpeciesAsync(this, settings.activeSpecies, settings.enabledSpideyPacks)

        ensureNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenReceiver, filter)
        }

        val batFilter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_LOW)
        }
        val stickyBat = registerReceiver(batteryReceiver, batFilter)
        if (stickyBat != null) {
            val lvl = stickyBat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val sc = stickyBat.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val plug = stickyBat.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            if (lvl >= 0) currentBatteryPct = ((lvl * 100f) / sc).roundToInt().coerceIn(0, 100)
            isDeviceCharging = plug != 0
        }

        // Screenshot selfie reaction (checks DISPLAY_NAME only — never reads photo bytes!)
        try {
            val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
                    super.onChange(selfChange, uri)
                    if (uri == null || isPaused || isStudyOnly()) return
                    try {
                        contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) {
                                val name = c.getString(0)?.lowercase() ?: ""
                                if (name.contains("screenshot")) {
                                    firePhoneEventOnHeroes(PhoneEvent.SCREENSHOT, 2.6f, SoundCue.POP)
                                }
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }
            contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, obs)
            screenshotObserver = obs
        } catch (_: Exception) {
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stoppedByUser = true
                prefs.isServiceEnabled = false
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_PAUSE -> {
                isPaused = !isPaused
                if (isPaused) {
                    fightDirector.cancel()
                    storm.clearAll()
                    stormView?.visibility = View.GONE
                }
                entries.forEach { it.view.visibility = if (isPaused) View.GONE else View.VISIBLE }
                updateNotification()
                if (isPaused) stopLoop() else startLoop()
                return START_STICKY
            }
            ACTION_TRIGGER_FIGHT -> {
                if (!isPaused && entries.isNotEmpty()) {
                    if (isStudyOnly()) {
                        toggleStudyOverlayTimer()
                    } else {
                        launchBattleAtCenter()
                    }
                }
                return START_STICKY
            }
            ACTION_STUDY_TOGGLE -> {
                if (!isPaused) toggleStudyOverlayTimer()
                return START_STICKY
            }
            ACTION_STUDY_RESET -> {
                entries.filter { it.actor.species == PetSpecies.STUDY_SPIDEY }.forEach {
                    it.actor.resetStudyTimer()
                    it.view.invalidate()
                }
                updateNotification()
                return START_STICKY
            }
            ACTION_CHARGE_DEMO -> {
                isChargeDemoActive = !isChargeDemoActive
                syncChargingState(pulse = isChargeDemoActive)
                return START_STICKY
            }
            ACTION_NOTIF_DELIVERY -> {
                if (!isPaused && settings.spideyDeliversNotifs) {
                    showNextQueuedNotification()
                }
                return START_STICKY
            }
            ACTION_RELOAD -> {
                settings = prefs.loadSettings()
                SoundEffects.enabled = settings.soundEnabled
                SpriteLibrary.preloadForSpeciesAsync(this, settings.activeSpecies, settings.enabledSpideyPacks)
                if (!canDrawOverlays()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                fightDirector.cancel()
                storm.clearAll()
                if (settings.shakeReactionEnabled && !isPaused) shakeDetector.start() else shakeDetector.stop()
                rebuildOverlays()
                updateNotification()
                return START_STICKY
            }
        }

        if (!canDrawOverlays()) {
            prefs.isServiceEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }

        settings = prefs.loadSettings()
        SoundEffects.init(this)
        SoundEffects.enabled = settings.soundEnabled
        stoppedByUser = false
        prefs.isServiceEnabled = true
        isPaused = false
        if (settings.shakeReactionEnabled) shakeDetector.start() else shakeDetector.stop()
        rebuildOverlays()
        startLoop()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val bounds = computeBounds()
        for (entry in entries) {
            entry.actor.x = entry.actor.x.coerceIn(bounds.left, (bounds.right - entry.actor.sizePx).coerceAtLeast(bounds.left))
            entry.actor.y = entry.actor.y.coerceIn(bounds.top, (bounds.bottom - entry.actor.sizePx).coerceAtLeast(bounds.top))
            updateWindowPosition(entry)
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Prevent swipe-away from freezing Choreographer OR silently pausing the overlay!
        if (!stoppedByUser && prefs.isServiceEnabled && canDrawOverlays()) {
            isPaused = false
            mainHandler.postDelayed({
                if (!stoppedByUser && isScreenOn && !isPaused) {
                    choreographerRunning = false
                    entries.forEach {
                        it.view.visibility = View.VISIBLE
                        it.view.invalidate()
                    }
                    startLoop()
                    updateNotification()
                }
            }, 300L)
            scheduleSelfRestartIfNeeded(600L)
        }
    }

    private fun scheduleSelfRestartIfNeeded(delayMs: Long) {
        if (stoppedByUser || !prefs.isServiceEnabled || !canDrawOverlays()) return
        try {
            val restartIntent = Intent(applicationContext, PetOverlayService::class.java).setAction(ACTION_START)
            val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(
                    applicationContext, 9901, restartIntent,
                    PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                PendingIntent.getService(
                    applicationContext, 9901, restartIntent,
                    PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            val am = getSystemService(ALARM_SERVICE) as AlarmManager
            val triggerAt = SystemClock.elapsedRealtime() + delayMs
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            } else {
                am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            }
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        stopLoop()
        mainHandler.removeCallbacksAndMessages(null)
        shakeDetector.stop()
        fightDirector.cancel()
        screenshotObserver?.let {
            try { contentResolver.unregisterContentObserver(it) } catch (_: Exception) {}
        }
        removeAllOverlays()
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: IllegalArgumentException) {
        }
        try {
            unregisterReceiver(batteryReceiver)
        } catch (_: IllegalArgumentException) {
        }
        isRunning = false
        scheduleSelfRestartIfNeeded(700L)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun canDrawOverlays(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)

    private fun computeSizePx(): Float {
        val density = resources.displayMetrics.density
        // Compact pocket-sized default (58dp at 100%, down to ~32dp at 55%!)
        val baseDp = 58f
        return baseDp * density * (settings.sizePercent / 100f)
    }

    private fun computeBounds(): PlaygroundBounds {
        val width: Float
        val height: Float
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wmBounds = windowManager.currentWindowMetrics.bounds
            width = wmBounds.width().toFloat()
            height = wmBounds.height().toFloat()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getMetrics(metrics)
            width = metrics.widthPixels.toFloat()
            height = metrics.heightPixels.toFloat()
        }
        val statusPad = getSystemBarDimen("status_bar_height", 24)
        val navPad = getSystemBarDimen("navigation_bar_height", 44)
        val extraLift = settings.bottomMarginDp * resources.displayMetrics.density
        return PlaygroundBounds(
            left = 0f,
            top = statusPad,
            right = width,
            bottom = (height - navPad - extraLift).coerceAtLeast(statusPad + 220f)
        )
    }

    private fun getSystemBarDimen(name: String, fallbackDp: Int): Float {
        val id = resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id).toFloat()
        else fallbackDp * resources.displayMetrics.density
    }

    private fun overlayType(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
    }

    private fun rebuildOverlays() {
        removeAllOverlays()
        val bounds = computeBounds()
        val sizePx = computeSizePx()
        val windowSize = sizePx.roundToInt().coerceAtLeast(64)

        // 1. Add full-screen NON-TOUCHABLE storm/fight VFX overlay first (under heroes when idle)
        val sv = StormOverlayView(this)
        val stormParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        try {
            windowManager.addView(sv, stormParams)
            sv.visibility = View.GONE
            stormView = sv
        } catch (_: Exception) {
        }

        // 2. Add tightly-sized touchable windows per hero on SEPARATE app-icon rows (never stuck at bottom!)
        val rows = bounds.getRowFloorYs(settings.iconRowCount, sizePx)
        settings.activeSpecies.forEachIndexed { idx, species ->
            val isStudy = species == PetSpecies.STUDY_SPIDEY
            val heroSizePx = if (isStudy) sizePx * 1.32f else sizePx
            val heroWindowSize = heroSizePx.roundToInt().coerceAtLeast(64)
            val spreadX = bounds.left + (bounds.width - heroSizePx) * ((idx + 0.5f) / settings.activeSpecies.size.coerceAtLeast(1))
            val startX = if (isStudy && settings.activeSpecies.size == 1) {
                (bounds.right - heroSizePx - 14f * resources.displayMetrics.density).coerceAtLeast(bounds.left)
            } else {
                (spreadX + (Random.nextFloat() - 0.5f) * 28f)
                    .coerceIn(bounds.left, (bounds.right - heroSizePx).coerceAtLeast(bounds.left))
            }
            val rowIdx = if (settings.perchOnAppRows && rows.size >= 3) {
                when (species) {
                    PetSpecies.SPIDERMAN -> 0
                    PetSpecies.THOR -> 1
                    PetSpecies.THANOS -> (rows.size - 2).coerceAtLeast(1)
                    PetSpecies.STUDY_SPIDEY -> (rows.size - 1).coerceAtLeast(0)
                }
            } else {
                rows.lastIndex
            }
            val startY = if (isStudy && settings.activeSpecies.size == 1) {
                (bounds.bottom - heroSizePx - 18f * resources.displayMetrics.density).coerceAtLeast(bounds.top)
            } else {
                rows.getOrElse(rowIdx) { (bounds.bottom - heroSizePx).coerceAtLeast(bounds.top) }
            }

            val actor = PetActor(idx, species, heroSizePx, startX, startY).apply {
                currentRowIndex = rowIdx
                perchFloorY = startY
                isChargingMode = (isDeviceCharging || isChargeDemoActive) &&
                    (species == PetSpecies.SPIDERMAN || species == PetSpecies.STUDY_SPIDEY)
                batteryPercent = currentBatteryPct
                syncStudyDurations(settings.studyFocusMinutes, settings.studyBreakMinutes)
                if (species == PetSpecies.SPIDERMAN && !isChargingMode) {
                    wakeFromCenterSleepAndRestart(settings, bounds)
                } else {
                    forceState(
                        when (species) {
                            PetSpecies.SPIDERMAN -> PetState.CLIMB_CEILING
                            PetSpecies.THOR -> PetState.WALK_RIGHT
                            PetSpecies.THANOS -> PetState.WALK_LEFT
                            PetSpecies.STUDY_SPIDEY -> PetState.SIT
                        },
                        2.0f
                    )
                }
            }
            val params = WindowManager.LayoutParams(
                heroWindowSize,
                heroWindowSize,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = actor.x.roundToInt()
                y = actor.y.roundToInt()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }

            val view = OverlayHeroView(this, actor)
            try {
                windowManager.addView(view, params)
                entries.add(PetWindowEntry(actor, view, params))
            } catch (_: Exception) {
            }
        }
        isRunning = entries.isNotEmpty()
    }

    private fun removeAllOverlays() {
        for (entry in entries) {
            try {
                windowManager.removeViewImmediate(entry.view)
            } catch (_: Exception) {
            }
        }
        entries.clear()
        stormView?.let {
            try {
                windowManager.removeViewImmediate(it)
            } catch (_: Exception) {
            }
        }
        stormView = null
        activeNotifView?.let {
            try {
                windowManager.removeViewImmediate(it)
            } catch (_: Exception) {
            }
        }
        activeNotifView = null
    }

    private fun showNextQueuedNotification() {
        if (activeNotifView != null || !canDrawOverlays()) return
        val next = NotifQueueRepository.pollNext() ?: run {
            NotifQueueRepository.clearOverflowAfterDrain()
            return
        }
        val dm = resources.displayMetrics
        val stripH = (160f * dm.density).roundToInt()
        val stripW = (dm.widthPixels * 0.86f).roundToInt()
        val statusBarH = getSystemBarDimen("status_bar_height", 36)
        val params = WindowManager.LayoutParams(
            stripW,
            stripH,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (statusBarH + 20f * dm.density).roundToInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val nv = NotifDeliveryView(this, next, settings.hideNotifText) {
            activeNotifView?.let { old ->
                try { windowManager.removeViewImmediate(old) } catch (_: Exception) {}
            }
            activeNotifView = null
            showNextQueuedNotification()
        }
        try {
            windowManager.addView(nv, params)
            activeNotifView = nv
        } catch (_: Exception) {
            activeNotifView = null
        }
    }

    private fun startLoop() {
        if (!choreographerRunning && isScreenOn && !isPaused) {
            choreographerRunning = true
            lastFrameNanos = 0L
            lastFrameWallMs = System.currentTimeMillis()
            Choreographer.getInstance().removeFrameCallback(this)
            Choreographer.getInstance().postFrameCallback(this)
            mainHandler.removeCallbacks(keepAliveWatchdog)
            mainHandler.postDelayed(keepAliveWatchdog, 2500L)
        }
    }

    private fun stopLoop() {
        mainHandler.removeCallbacks(keepAliveWatchdog)
        if (choreographerRunning) {
            choreographerRunning = false
            Choreographer.getInstance().removeFrameCallback(this)
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!choreographerRunning) return
        lastFrameWallMs = System.currentTimeMillis()
        val rawDt = if (lastFrameNanos == 0L) 1f / 60f else ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastFrameNanos = frameTimeNanos
        accumDt += rawDt
        frameTick++

        // Adaptive smart FPS for buttery smoothness + low battery drain:
        //  - 60 FPS during fight, lightning storm, drag, flight, or Spider-Man web combo
        //  - 30 FPS during normal roaming / walking / swinging
        //  - 15 FPS when all heroes are sleeping / resting calmly
        val hasActiveThorCloud = entries.any {
            it.actor.species == PetSpecies.THOR &&
                (it.actor.state == PetState.FLYING || it.actor.isCharged || it.actor.state == PetState.SPECIAL)
        }
        val hasWebRopes = entries.any { it.actor.activeWebRopeMode() > 0 }
        val hasChargingVisual = entries.any { it.actor.isChargingMode }
        val hasNotifDrop = entries.any { it.actor.notifDropActive }
        val highMotion = fightDirector.isActive || storm.isActive() || hasActiveThorCloud || hasChargingVisual || hasNotifDrop ||
            entries.any {
                val st = it.actor.state
                st == PetState.DRAGGING || st == PetState.FLYING || st == PetState.FLINGING ||
                    st == PetState.FALLING || st == PetState.CRAWL_ON_ICON ||
                    st == PetState.HIDE_BEHIND_ICON || it.actor.spideyComboActive
            }
        val allResting = !highMotion && !hasWebRopes && entries.all {
            it.actor.species == PetSpecies.STUDY_SPIDEY ||
                it.actor.state == PetState.SLEEP || it.actor.state == PetState.SIT || it.actor.state == PetState.IDLE
        }

        if (settings.batterySaverFps && !highMotion) {
            if (allResting && frameTick % 4 != 0) {
                Choreographer.getInstance().postFrameCallback(this)
                return
            } else if (!allResting && frameTick % 2 != 0) {
                Choreographer.getInstance().postFrameCallback(this)
                return
            }
        }

        val dt = accumDt.coerceIn(0.001f, 0.06f)
        accumDt = 0f

        if (postFightCooldown > 0f) {
            postFightCooldown = (postFightCooldown - dt).coerceAtLeast(0f)
        }

        val bounds = computeBounds()
        storm.update(dt)
        fightDirector.update(dt)

        val realIcons = if (IconBoundsRepository.isOnHomeScreen) IconBoundsRepository.icons else emptyList()
        val webLoopCenter = if (settings.characterThemeEnabled && IconBoundsRepository.isOnHomeScreen &&
            ThemeWallpaperHelper.hasAppliedWallpaper(this)
        ) {
            val fullW: Float
            val fullH: Float
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val wmBounds = windowManager.currentWindowMetrics.bounds
                fullW = wmBounds.width().toFloat()
                fullH = wmBounds.height().toFloat()
            } else {
                val realDm = DisplayMetrics()
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay.getRealMetrics(realDm)
                fullW = realDm.widthPixels.toFloat()
                fullH = realDm.heightPixels.toFloat()
            }
            (fullW * 0.50f) to (fullH * 0.366f)
        } else {
            null
        }

        // Privacy-safe lightweight event poll (Spider-Sense notif, app open, incoming call ring, music!)
        val nowMs = System.currentTimeMillis()
        if (!fightDirector.isActive && !isStudyOnly() && nowMs - lastEnvPollMs > 2200L) {
            lastEnvPollMs = nowMs
            if (IconBoundsRepository.lastNotificationAtMs > lastHandledNotifMs) {
                lastHandledNotifMs = IconBoundsRepository.lastNotificationAtMs
                // Skip fallback when full 6-stage NotificationListenerService delivery is active!
                if (!NotifQueueRepository.isListenerConnected && settings.spideyDeliversNotifs) {
                    val spidey = entries.firstOrNull { it.actor.species == PetSpecies.SPIDERMAN && !it.actor.isChargingMode }?.actor
                    if (spidey != null) {
                        spidey.startNotifWebDrop(bounds)
                        SoundEffects.play(SoundCue.SPIDER_SENSE, isNotification = true)
                        vibrateWaveform(longArrayOf(0, 38), intArrayOf(0, 145))
                        stormView?.visibility = View.VISIBLE
                    } else {
                        firePhoneEventOnHeroes(PhoneEvent.NOTIFICATION, 2.2f, SoundCue.SPIDER_SENSE)
                    }
                }
            } else if (IconBoundsRepository.lastAppOpenedAtMs > lastHandledAppMs) {
                lastHandledAppMs = IconBoundsRepository.lastAppOpenedAtMs
                firePhoneEventOnHeroes(PhoneEvent.APP_OPENED, 2.0f, SoundCue.POP)
            } else if (audioManager.mode == AudioManager.MODE_RINGTONE) {
                firePhoneEventOnHeroes(PhoneEvent.INCOMING_CALL, 2.8f, null)
            }
        }

        if (!fightDirector.isActive) {
            for (entry in entries) {
                val a = entry.actor
                a.update(dt, bounds, settings, realIcons, webLoopCenter)
                if (a.species == PetSpecies.STUDY_SPIDEY) {
                    if (a.studyPhaseChangedEvent) {
                        vibrateWaveform(longArrayOf(0, 45, 90, 45), intArrayOf(0, 125, 0, 125))
                        updateNotification()
                    } else if (a.studyTimerRunning) {
                        val sec = a.studyRemainingSec.toInt()
                        if (sec != lastStudyNotifSec && sec % 5 == 0) {
                            lastStudyNotifSec = sec
                            updateNotification()
                        }
                    }
                }
                if (a.emitTrailNow) {
                    val col = trailColorFor(a.species)
                    storm.spawnSparks(a.x + a.sizePx * 0.5f, a.y + a.sizePx * 0.6f, 3, col, a.sizePx * 1.4f, 120f)
                }
                updateWindowPosition(entry)
                entry.view.invalidate()
            }
        } else if (fightDirector.phase == FightDirector.Phase.GATHERING) {
            for (entry in entries) {
                val a = entry.actor
                a.update(dt, bounds, settings)
                if (a.emitTrailNow) {
                    val col = trailColorFor(a.species)
                    storm.spawnSparks(a.x + a.sizePx * 0.5f, a.y + a.sizePx * 0.6f, 4, col, a.sizePx * 1.5f, 80f)
                }
                updateWindowPosition(entry)
                entry.view.invalidate()
            }
        } else if (fightDirector.phase == FightDirector.Phase.FIGHTING) {
            for (entry in entries) {
                if (entry.actor.species == PetSpecies.SPIDERMAN || entry.actor.species == PetSpecies.STUDY_SPIDEY) {
                    entry.actor.update(dt, bounds, settings, realIcons)
                    updateWindowPosition(entry)
                    entry.view.invalidate()
                } else if (entry.view.visibility != View.GONE) {
                    entry.view.visibility = View.GONE
                }
            }
        }

        // Toggle full-screen unclipped storm / web-rope / notification-drop layer cleanly!
        val showStorm = storm.isActive() || fightDirector.isActive || hasActiveThorCloud || hasWebRopes || hasChargingVisual || hasNotifDrop
        stormView?.let { sv ->
            if (showStorm) {
                if (sv.visibility != View.VISIBLE) sv.visibility = View.VISIBLE
                sv.invalidate()
            } else if (sv.visibility != View.GONE) {
                sv.visibility = View.GONE
            }
        }

        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun isStudyOnly(): Boolean =
        entries.isNotEmpty() && entries.all { it.actor.species == PetSpecies.STUDY_SPIDEY }

    private fun syncChargingState(pulse: Boolean) {
        val active = isDeviceCharging || isChargeDemoActive
        var changedAny = false
        for (entry in entries) {
            val a = entry.actor
            if (a.species == PetSpecies.SPIDERMAN || a.species == PetSpecies.STUDY_SPIDEY) {
                a.isChargingMode = active
                a.batteryPercent = currentBatteryPct
                changedAny = true
                entry.view.invalidate()
            }
        }
        if (pulse && changedAny) {
            vibrateWaveform(longArrayOf(0, 40, 65, 45), intArrayOf(0, 130, 0, 165))
        }
        if (changedAny) {
            if (active) stormView?.visibility = View.VISIBLE
            updateNotification()
        }
    }

    private fun toggleStudyOverlayTimer() {
        val studyActors = entries.filter { it.actor.species == PetSpecies.STUDY_SPIDEY }
        if (studyActors.isEmpty()) return
        studyActors.forEach {
            it.actor.toggleStudyTimer()
            it.view.invalidate()
        }
        vibrateWaveform(longArrayOf(0, 32), intArrayOf(0, 115))
        updateNotification()
    }

    private fun trailColorFor(species: PetSpecies): Int = when (species) {
        PetSpecies.THOR -> Color.rgb(56, 204, 255)
        PetSpecies.THANOS -> Color.rgb(245, 183, 49)
        PetSpecies.SPIDERMAN -> Color.rgb(244, 248, 255)
        PetSpecies.STUDY_SPIDEY -> Color.rgb(16, 185, 129)
    }

    private fun firePhoneEventOnHeroes(event: PhoneEvent, duration: Float, sound: SoundCue?) {
        var fired = false
        for (entry in entries) {
            val a = entry.actor
            if (a.species == PetSpecies.SPIDERMAN || (a.species == PetSpecies.STUDY_SPIDEY && event == PhoneEvent.SCREEN_UNLOCK)) {
                if (!a.isChargingMode) {
                    a.triggerThemeEvent(event, duration)
                    entry.view.invalidate()
                    fired = true
                }
            }
        }
        if (fired && sound != null) SoundEffects.play(sound)
    }

    private fun handleHeroTap(tapped: PetActor, wasSleepingOnDown: Boolean = false) {
        if (tapped.species == PetSpecies.STUDY_SPIDEY) {
            tapped.toggleStudyTimer()
            SoundEffects.play(ThemePackRegistry.STUDY_SPIDEY.tapSound)
            vibrateWaveform(longArrayOf(0, 32), intArrayOf(0, 115))
            updateNotification()
            return
        }
        if (fightDirector.isActive) return
        val bounds = computeBounds()
        val hasThor = entries.any { it.actor.species == PetSpecies.THOR }
        val hasThanos = entries.any { it.actor.species == PetSpecies.THANOS }

        val cx = tapped.x + tapped.sizePx * 0.5f
        val cy = tapped.y + tapped.sizePx * 0.5f

        // Tapping Spider-Man on Home Screen immediately hides him BEHIND the nearest real app icon,
        // OR if he was resting in the center web circle -> wakes him straight to the NEXT sprite!
        if (tapped.species == PetSpecies.SPIDERMAN) {
            SoundEffects.play(ThemePackRegistry.SPIDERMAN.tapSound)
            if (wasSleepingOnDown || tapped.sleepingInWebLoop) {
                tapped.wakeFromCenterSleepAndRestart(settings, bounds)
                storm.spawnSparks(cx, cy, 8, Color.rgb(244, 248, 255), tapped.sizePx * 2.0f, 150f)
                stormView?.visibility = View.VISIBLE
                vibrateWaveform(longArrayOf(0, 28), intArrayOf(0, 125))
                return
            }
            // Refresh live launcher icon bounds on-demand so tapping Spidey while awake ALWAYS finds the nearest icon!
            if (!IconBoundsRepository.isOnHomeScreen || IconBoundsRepository.icons.isEmpty()) {
                IconBoundsRepository.refreshNow()
            }
            val realIcons = IconBoundsRepository.icons
            if (realIcons.isNotEmpty() && tapped.hideBehindNearestIcon(realIcons, bounds)) {
                storm.spawnSparks(cx, cy, 8, Color.rgb(244, 248, 255), tapped.sizePx * 2.2f, 150f)
                stormView?.visibility = View.VISIBLE
                vibrateWaveform(longArrayOf(0, 28), intArrayOf(0, 130))
                return
            }
            if (!IconBoundsRepository.isServiceConnected && IconBoundsRepository.isOnHomeScreen) {
                val now = System.currentTimeMillis()
                if (now - lastIconHintMs > 8000L) {
                    lastIconHintMs = now
                    android.widget.Toast.makeText(
                        this,
                        "Enable 'Hero Verse Icon Helper' in Accessibility to hide behind app icons!",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
            // Advance cleanly to the NEXT sprite from all selected packs (no ceiling teleport on tap!)
            tapped.wakeFromCenterSleepAndRestart(settings, bounds)
            storm.spawnShockRing(cx, cy, Color.rgb(244, 248, 255), tapped.sizePx * 0.90f, 0.25f)
            storm.spawnSparks(cx, cy, 8, Color.rgb(244, 248, 255), tapped.sizePx * 2.2f, 160f)
            stormView?.visibility = View.VISIBLE
            vibrateWaveform(longArrayOf(0, 30), intArrayOf(0, 140))
            return
        }

        // Charge tapped Thor/Thanos with signature aura & vibration!
        tapped.chargeForBattle(6.5f)

        val tappedCenterY = (tapped.y - tapped.sizePx * 0.9f).coerceAtLeast(bounds.top + 20f)
        if (tapped.species == PetSpecies.THOR) {
            storm.cloudCenterX = cx
            storm.cloudY = tappedCenterY
            storm.cloudSpanW = tapped.sizePx * 1.6f
            storm.triggerLightning(cx, tappedCenterY + 6f, cx, cy, Color.rgb(56, 204, 255), tapped.sizePx * 0.055f, 0.25f, 0.2f, 1)
            storm.spawnSparks(cx, cy, 12, Color.rgb(125, 211, 252), tapped.sizePx * 3.0f)
            stormView?.visibility = View.VISIBLE
            vibrateWaveform(longArrayOf(0, 75), intArrayOf(0, 210))
        } else {
            storm.spawnShockRing(cx, cy, Color.rgb(245, 183, 49), tapped.sizePx * 0.95f, 0.28f)
            storm.spawnSparks(cx, cy, 10, Color.rgb(253, 224, 71), tapped.sizePx * 2.8f)
            stormView?.visibility = View.VISIBLE
            vibrateWaveform(longArrayOf(0, 55), intArrayOf(0, 180))
        }

        // If BOTH Thor and Thanos are charged -> UNLEASH THE BATTLE!
        if (hasThor && hasThanos) {
            val thorCharged = entries.any { it.actor.species == PetSpecies.THOR && it.actor.isCharged }
            val thanosCharged = entries.any { it.actor.species == PetSpecies.THANOS && it.actor.isCharged }
            if (thorCharged && thanosCharged) {
                val thor = entries.first { it.actor.species == PetSpecies.THOR }.actor
                val thanos = entries.first { it.actor.species == PetSpecies.THANOS }.actor
                val midX = (thor.x + thanos.x + thor.sizePx) * 0.5f
                val midY = maxOf(thor.y, thanos.y) + thor.sizePx * 0.42f
                startBattle(bounds, midX, midY)
            }
        }
    }

    private fun checkProximityFight(dragged: PetActor) {
        if (dragged.species == PetSpecies.STUDY_SPIDEY) return
        if (!settings.allowProximityFight || fightDirector.isActive || postFightCooldown > 0f) return
        val rival = entries.firstOrNull { it.actor.species != dragged.species && it.actor.species != PetSpecies.STUDY_SPIDEY }?.actor ?: return
        val d = hypot(dragged.x - rival.x, dragged.y - rival.y)
        if (d < dragged.sizePx * 0.85f) {
            val bounds = computeBounds()
            val midX = (dragged.x + rival.x + dragged.sizePx) * 0.5f
            val midY = maxOf(dragged.y, rival.y) + dragged.sizePx * 0.42f
            if (dragged.species == PetSpecies.SPIDERMAN || rival.species == PetSpecies.SPIDERMAN) {
                val sp = if (dragged.species == PetSpecies.SPIDERMAN) dragged else rival
                sp.startSpideyWebCombo()
                storm.spawnShockRing(midX, midY, Color.rgb(244, 248, 255), dragged.sizePx * 1.15f, 0.3f)
                storm.spawnSparks(midX, midY, 16, Color.rgb(244, 248, 255), dragged.sizePx * 3.0f, 180f)
                stormView?.visibility = View.VISIBLE
                vibrateWaveform(longArrayOf(0, 45, 35, 65), intArrayOf(0, 175, 0, 210))
                postFightCooldown = 1.6f
                return
            }
            startBattle(bounds, midX, midY)
        }
    }

    private fun boundsForTouch(): PlaygroundBounds = computeBounds()

    private fun launchBattleAtCenter() {
        if (fightDirector.isActive) return
        val bounds = computeBounds()
        val sizePx = computeSizePx()
        // Fight right around the middle app-icon row (not stuck at the bottom dock!)
        val rows = bounds.getRowFloorYs(settings.iconRowCount, sizePx)
        val midRowY = if (settings.perchOnAppRows && rows.size >= 3) {
            rows[rows.size / 2] + sizePx * 0.44f
        } else {
            bounds.bottom - sizePx * 0.52f
        }
        startBattle(bounds, bounds.width * 0.5f, midRowY)
    }

    private fun startBattle(bounds: PlaygroundBounds, midX: Float, midY: Float) {
        // EXACT 1:1 character height match with roaming heroes (measured from opaque PNG bounds!)
        val fightSize = computeSizePx() * 1.28f
        fightDirector.startFight(bounds, midX, midY, fightSize)
        // Fly Thor & Thanos straight toward the clash spot; Spider-Man cheers/swings overhead!
        entries.forEach {
            it.actor.clearCharge()
            when (it.actor.species) {
                PetSpecies.THOR -> {
                    it.actor.flyTo(fightDirector.centerX - it.actor.sizePx * 0.78f, fightDirector.centerY - it.actor.sizePx * 0.48f)
                    it.actor.flyDuration = 0.4f
                }
                PetSpecies.THANOS -> {
                    it.actor.flyTo(fightDirector.centerX - it.actor.sizePx * 0.18f, fightDirector.centerY - it.actor.sizePx * 0.48f)
                    it.actor.flyDuration = 0.4f
                }
                PetSpecies.SPIDERMAN -> {
                    it.actor.forceState(PetState.WINK, 2.5f) // excited cheering/watching!
                }
                PetSpecies.STUDY_SPIDEY -> Unit
            }
            it.view.visibility = View.VISIBLE
        }
        stormView?.visibility = View.VISIBLE
        updateNotification()
    }

    private fun onFightComplete() {
        val bounds = computeBounds()
        postFightCooldown = 3.5f
        entries.forEachIndexed { idx, entry ->
            val a = entry.actor
            if (a.species == PetSpecies.SPIDERMAN || a.species == PetSpecies.STUDY_SPIDEY) return@forEachIndexed
            a.clearCharge()
            val offset = if (a.species == PetSpecies.THOR) -a.sizePx * 0.9f else a.sizePx * 0.25f
            a.x = (fightDirector.centerX + offset + (idx * 8f)).coerceIn(bounds.left, (bounds.right - a.sizePx).coerceAtLeast(bounds.left))
            a.y = (fightDirector.centerY - a.sizePx * 0.44f).coerceIn(bounds.top, (bounds.bottom - a.sizePx).coerceAtLeast(bounds.top))
            a.snapToNearestRow(bounds, settings)
            a.y = a.perchFloorY
            a.vx = 0f
            a.vy = 0f
            if (a.species == PetSpecies.THOR) {
                a.facing = 1
                a.forceState(PetState.SPECIAL, 2.2f)
            } else {
                a.facing = -1
                a.forceState(PetState.BOUNCE, 1.5f)
            }
            updateWindowPosition(entry)
            entry.view.visibility = View.VISIBLE
        }
        updateNotification()
    }

    private fun updateWindowPosition(entry: PetWindowEntry) {
        val nx = entry.actor.x.roundToInt()
        val ny = entry.actor.y.roundToInt()
        if (entry.params.x != nx || entry.params.y != ny) {
            entry.params.x = nx
            entry.params.y = ny
            try {
                windowManager.updateViewLayout(entry.view, entry.params)
            } catch (_: Exception) {
            }
        }
    }

    private fun vibrateWaveform(timings: LongArray, amplitudes: IntArray) {
        if (!settings.hapticFeedback) return
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(VIBRATOR_SERVICE) as Vibrator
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

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            // Remove older louder channel so devices immediately adopt IMPORTANCE_MIN on update!
            try { mgr.deleteNotificationChannel(LEGACY_CHANNEL_ID) } catch (_: Exception) {}
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pauseIntent = PendingIntent.getService(
            this, 1, Intent(this, PetOverlayService::class.java).setAction(ACTION_TOGGLE_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 2, Intent(this, PetOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        if (isStudyOnly()) {
            val study = entries.first().actor
            val toggleIntent = PendingIntent.getService(
                this, 4, Intent(this, PetOverlayService::class.java).setAction(ACTION_STUDY_TOGGLE),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val resetIntent = PendingIntent.getService(
                this, 5, Intent(this, PetOverlayService::class.java).setAction(ACTION_STUDY_RESET),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val timeStr = study.formatStudyTime()
            val body = when {
                isPaused -> getString(R.string.notif_paused)
                study.studyIsBreak -> getString(R.string.notif_study_break, timeStr)
                study.studyTimerRunning -> getString(R.string.notif_study_focus, timeStr)
                else -> getString(R.string.notif_study_idle)
            }
            return NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_pet_notif)
                .setContentTitle(getString(R.string.notif_study_title))
                .setContentText(body)
                .setContentIntent(openIntent)
                .setOngoing(true)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .addAction(0, if (study.studyTimerRunning) getString(R.string.action_pause) else getString(R.string.action_timer), toggleIntent)
                .addAction(0, getString(R.string.action_reset), resetIntent)
                .addAction(0, getString(R.string.action_stop), stopIntent)
                .build()
        }

        val fightIntent = PendingIntent.getService(
            this, 3, Intent(this, PetOverlayService::class.java).setAction(ACTION_TRIGGER_FIGHT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val subtitle = when {
            isPaused -> getString(R.string.notif_paused)
            fightDirector.isActive -> getString(R.string.notif_fighting)
            else -> getString(R.string.notif_hint_tap_both)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_pet_notif)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(subtitle)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .addAction(0, getString(R.string.action_fight), fightIntent)
            .addAction(0, if (isPaused) getString(R.string.action_resume) else getString(R.string.action_pause), pauseIntent)
            .addAction(0, getString(R.string.action_stop), stopIntent)
            .build()
    }

    private var lastNotifSignature: String = ""

    private fun updateNotification() {
        val sig = "$isPaused|${fightDirector.isActive}|${isStudyOnly()}|${entries.firstOrNull()?.actor?.studyTimerRunning}|${entries.firstOrNull()?.actor?.studyRemainingSec?.toInt() ?: 0}"
        if (sig == lastNotifSignature) return
        lastNotifSignature = sig
        val mgr = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(NOTIFICATION_ID, buildNotification())
    }

    private data class PetWindowEntry(
        val actor: PetActor,
        val view: OverlayHeroView,
        val params: WindowManager.LayoutParams
    )

    @SuppressLint("ViewConstructor")
    private inner class StormOverlayView(context: Context) : View(context) {
        private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dstRect = RectF()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            // 1. Live full-screen translucent web silk ropes + Notification Web-Drop delivery card!
            for (entry in entries) {
                if (entry.actor.activeWebRopeMode() > 0) {
                    renderer.drawScreenWebRopes(canvas, entry.actor, storm.time)
                }
                if (entry.actor.notifDropActive) {
                    renderer.drawNotifDropBadge(canvas, entry.actor, storm.time)
                }
            }

            // 2. Unclipped live Thor storm cloud directly above flying/charged/special Thor!
            if (!fightDirector.isActive || fightDirector.phase == FightDirector.Phase.GATHERING) {
                for (entry in entries) {
                    val a = entry.actor
                    if (a.species == PetSpecies.THOR &&
                        (a.state == PetState.FLYING || a.isCharged || a.state == PetState.SPECIAL)
                    ) {
                        storm.drawFloatingThorCloud(
                            canvas,
                            a.x + a.sizePx * 0.5f,
                            a.y,
                            a.sizePx,
                            energized = a.isCharged || a.state == PetState.SPECIAL
                        )
                    }
                }
            }

            // 2. Sky storm clouds, shockwaves, lightning bolts, speed lines & sparks
            storm.draw(canvas, width.toFloat(), height.toFloat())

            // 2. Active 12-frame Thor vs Thanos fight panel!
            if (fightDirector.isActive && fightDirector.phase != FightDirector.Phase.GATHERING) {
                val bmp = SpriteLibrary.getFightFrame(fightDirector.currentFrame) ?: return
                val half = fightDirector.fightSize * 0.5f * fightDirector.frameScale
                val cx = fightDirector.centerX + fightDirector.shakeX + fightDirector.lungeX
                val cy = fightDirector.centerY + fightDirector.shakeY + fightDirector.lungeY + fightDirector.idlePulseY(storm.time)

                // Zero-allocation layered aura behind active clash frame (smooth, zero GC stutter!)
                val c = fightDirector.glowColor
                glowPaint.color = Color.argb(45, Color.red(c), Color.green(c), Color.blue(c))
                canvas.drawCircle(cx, cy, half * 1.10f, glowPaint)
                glowPaint.color = Color.argb(72, Color.red(c), Color.green(c), Color.blue(c))
                canvas.drawCircle(cx, cy, half * 0.78f, glowPaint)

                canvas.save()
                canvas.translate(cx, cy)
                if (abs(fightDirector.tiltDeg) > 0.1f) canvas.rotate(fightDirector.tiltDeg)
                dstRect.set(-half, -half, half, half)
                canvas.drawBitmap(bmp, null, dstRect, bmpPaint)
                canvas.restore()
            }
        }
    }

    @SuppressLint("ViewConstructor")
    private inner class OverlayHeroView(
        context: Context,
        private val actor: PetActor
    ) : View(context) {

        private var downRawX = 0f
        private var downRawY = 0f
        private var offsetX = 0f
        private var offsetY = 0f
        private var moved = false
        private var wasSleepingOnDown = false
        private var velocityTracker: VelocityTracker? = null

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            renderer.draw(canvas, actor, 0f, 0f)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    velocityTracker?.recycle()
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                    downRawX = event.rawX
                    downRawY = event.rawY
                    offsetX = event.rawX - actor.x
                    offsetY = event.rawY - actor.y
                    moved = false
                    wasSleepingOnDown = actor.sleepingInWebLoop
                    actor.startDrag()
                    vibrateWaveform(longArrayOf(0, 18), intArrayOf(0, 110))
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    velocityTracker?.addMovement(event)
                    if (abs(event.rawX - downRawX) > 12f || abs(event.rawY - downRawY) > 12f) {
                        moved = true
                    }
                    actor.moveDragTo(event.rawX - offsetX, event.rawY - offsetY)
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    velocityTracker?.addMovement(event)
                    velocityTracker?.computeCurrentVelocity(1000)
                    val vx = velocityTracker?.xVelocity ?: 0f
                    val vy = velocityTracker?.yVelocity ?: 0f
                    velocityTracker?.recycle()
                    velocityTracker = null

                    if (!moved && event.actionMasked == MotionEvent.ACTION_UP) {
                        // Do NOT call releaseDrag() before handleHeroTap() on Spider-Man pure taps
                        // (releaseDrag used to teleport him to the top ceiling hang_01 every single tap!).
                        if (actor.species != PetSpecies.SPIDERMAN) {
                            actor.releaseDrag(0f, 0f, boundsForTouch(), settings)
                        }
                        handleHeroTap(actor, wasSleepingOnDown)
                    } else {
                        actor.releaseDrag(vx, vy, boundsForTouch(), settings)
                        if (actor.isWebSwingHang || actor.webZipActive) {
                            SoundEffects.play(ThemePackRegistry.SPIDERMAN.releaseSound)
                        }
                        checkProximityFight(actor)
                    }
                    wasSleepingOnDown = false
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    companion object {
        const val ACTION_START = "com.roamies.screenpets.START"
        const val ACTION_STOP = "com.roamies.screenpets.STOP"
        const val ACTION_RELOAD = "com.roamies.screenpets.RELOAD"
        const val ACTION_TOGGLE_PAUSE = "com.roamies.screenpets.TOGGLE_PAUSE"
        const val ACTION_TRIGGER_FIGHT = "com.roamies.screenpets.TRIGGER_FIGHT"
        const val ACTION_STUDY_TOGGLE = "com.roamies.screenpets.STUDY_TOGGLE"
        const val ACTION_STUDY_RESET = "com.roamies.screenpets.STUDY_RESET"
        const val ACTION_CHARGE_DEMO = "com.roamies.screenpets.CHARGE_DEMO"
        const val ACTION_NOTIF_DELIVERY = "com.roamies.screenpets.NOTIF_DELIVERY"

        private const val LEGACY_CHANNEL_ID = "thunder_clash_overlay_channel"
        private const val CHANNEL_ID = "hero_verse_quiet_channel_v2"
        private const val NOTIFICATION_ID = 4201

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            val intent = Intent(context, PetOverlayService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun reload(context: Context) {
            if (!isRunning) return
            context.startService(Intent(context, PetOverlayService::class.java).setAction(ACTION_RELOAD))
        }

        fun triggerFight(context: Context) {
            if (!isRunning) return
            context.startService(Intent(context, PetOverlayService::class.java).setAction(ACTION_TRIGGER_FIGHT))
        }

        fun toggleStudyTimer(context: Context) {
            if (!isRunning) return
            context.startService(Intent(context, PetOverlayService::class.java).setAction(ACTION_STUDY_TOGGLE))
        }

        fun toggleChargeDemo(context: Context) {
            if (!isRunning) return
            context.startService(Intent(context, PetOverlayService::class.java).setAction(ACTION_CHARGE_DEMO))
        }

        fun triggerNotifDelivery(context: Context) {
            if (!isRunning) return
            context.startService(Intent(context, PetOverlayService::class.java).setAction(ACTION_NOTIF_DELIVERY))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, PetOverlayService::class.java).setAction(ACTION_STOP))
        }
    }
}
