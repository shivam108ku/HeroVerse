package com.roamies.screenpets.data

import android.content.Context

class PetPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(): PetSettings {
        val defaultIds = PetSpecies.SPIDERMAN.id
        val rawIds = prefs.getString(KEY_ACTIVE_HEROES, defaultIds) ?: defaultIds
        val validIds = PetSpecies.entries.map { it.id }.toSet()
        val parsed = rawIds.split(",")
            .map { it.trim() }
            .filter { it in validIds }
            .map { PetSpecies.fromId(it) }
            .take(MAX_HEROES)
            .ifEmpty { listOf(PetSpecies.SPIDERMAN) }

        val defaultPacks = SpideyPack.ALL_IDS.joinToString(",")
        val rawPacks = prefs.getString(KEY_SPIDEY_PACKS, defaultPacks) ?: defaultPacks
        val packs = rawPacks.split(",")
            .map { it.trim() }
            .filter { it in SpideyPack.ALL_IDS }
            .toSet()
            .ifEmpty { SpideyPack.ALL_IDS }

        return PetSettings(
            activeSpecies = parsed,
            enabledSpideyPacks = packs,
            sizePercent = prefs.getInt(KEY_SIZE, 80).coerceIn(55, 130),
            speedPercent = prefs.getInt(KEY_SPEED, 100).coerceIn(50, 190),
            perchOnAppRows = prefs.getBoolean(KEY_PERCH_ROWS, true),
            iconRowCount = prefs.getInt(KEY_ICON_ROWS, 5).coerceIn(3, 7),
            bottomMarginDp = prefs.getInt(KEY_BOTTOM_MARGIN, 36).coerceIn(0, 140),
            allowClimbing = prefs.getBoolean(KEY_CLIMB, true),
            allowGravityFling = prefs.getBoolean(KEY_GRAVITY, true),
            allowSleepAndSpecial = prefs.getBoolean(KEY_SPECIAL, true),
            allowProximityFight = prefs.getBoolean(KEY_PROXIMITY_FIGHT, true),
            batterySaverFps = prefs.getBoolean(KEY_BATTERY_SAVER, true),
            hapticFeedback = prefs.getBoolean(KEY_HAPTIC, true),
            startOnBoot = prefs.getBoolean(KEY_BOOT, false),
            studyFocusMinutes = prefs.getInt(KEY_STUDY_FOCUS_MIN, 25).coerceIn(5, 90),
            studyBreakMinutes = prefs.getInt(KEY_STUDY_BREAK_MIN, 5).coerceIn(1, 30),
            swingOnRelease = prefs.getBoolean(KEY_SWING_RELEASE, true),
            soundEnabled = prefs.getBoolean(KEY_SOUND, true),
            shakeReactionEnabled = prefs.getBoolean(KEY_SHAKE, true),
            characterThemeEnabled = prefs.getBoolean(KEY_CHARACTER_THEME, true),
            sleepStartHour = prefs.getInt(KEY_SLEEP_HOUR, 22).coerceIn(18, 23),
            spideyDeliversNotifs = prefs.getBoolean(KEY_DELIVER_NOTIFS, true),
            hideNotifText = prefs.getBoolean(KEY_HIDE_NOTIF_TEXT, false),
            spideyIconFramesEnabled = prefs.getBoolean(KEY_ICON_FRAMES, true)
        )
    }

    fun saveSettings(settings: PetSettings) {
        val cleaned = settings.activeSpecies.take(MAX_HEROES)
            .ifEmpty { PetSpecies.entries.toList() }
        val cleanedPacks = settings.enabledSpideyPacks.filter { it in SpideyPack.ALL_IDS }
            .ifEmpty { SpideyPack.ALL_IDS }
        prefs.edit()
            .putString(KEY_ACTIVE_HEROES, cleaned.joinToString(",") { it.id })
            .putString(KEY_SPIDEY_PACKS, cleanedPacks.joinToString(","))
            .putInt(KEY_SIZE, settings.sizePercent.coerceIn(55, 130))
            .putInt(KEY_SPEED, settings.speedPercent.coerceIn(50, 190))
            .putBoolean(KEY_PERCH_ROWS, settings.perchOnAppRows)
            .putInt(KEY_ICON_ROWS, settings.iconRowCount.coerceIn(3, 7))
            .putInt(KEY_BOTTOM_MARGIN, settings.bottomMarginDp.coerceIn(0, 140))
            .putBoolean(KEY_CLIMB, settings.allowClimbing)
            .putBoolean(KEY_GRAVITY, settings.allowGravityFling)
            .putBoolean(KEY_SPECIAL, settings.allowSleepAndSpecial)
            .putBoolean(KEY_PROXIMITY_FIGHT, settings.allowProximityFight)
            .putBoolean(KEY_BATTERY_SAVER, settings.batterySaverFps)
            .putBoolean(KEY_HAPTIC, settings.hapticFeedback)
            .putBoolean(KEY_BOOT, settings.startOnBoot)
            .putInt(KEY_STUDY_FOCUS_MIN, settings.studyFocusMinutes.coerceIn(5, 90))
            .putInt(KEY_STUDY_BREAK_MIN, settings.studyBreakMinutes.coerceIn(1, 30))
            .putBoolean(KEY_SWING_RELEASE, settings.swingOnRelease)
            .putBoolean(KEY_SOUND, settings.soundEnabled)
            .putBoolean(KEY_SHAKE, settings.shakeReactionEnabled)
            .putBoolean(KEY_CHARACTER_THEME, settings.characterThemeEnabled)
            .putInt(KEY_SLEEP_HOUR, settings.sleepStartHour.coerceIn(18, 23))
            .putBoolean(KEY_DELIVER_NOTIFS, settings.spideyDeliversNotifs)
            .putBoolean(KEY_HIDE_NOTIF_TEXT, settings.hideNotifText)
            .putBoolean(KEY_ICON_FRAMES, settings.spideyIconFramesEnabled)
            .apply()
    }

    var isServiceEnabled: Boolean
        get() = prefs.getBoolean(KEY_SERVICE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_SERVICE_ENABLED, value).apply()

    var hasSeenOnboarding: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDED, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDED, value).apply()

    companion object {
        const val MAX_HEROES = 4
        private const val PREFS_NAME = "thunder_clash_prefs_v2"
        private const val KEY_ACTIVE_HEROES = "active_heroes_v5"
        private const val KEY_SPIDEY_PACKS = "spidey_packs_v1"
        private const val KEY_SIZE = "size_percent_v4"
        private const val KEY_ONBOARDED = "seen_onboarding_v1"
        private const val KEY_SPEED = "speed_percent"
        private const val KEY_PERCH_ROWS = "perch_on_app_rows"
        private const val KEY_ICON_ROWS = "icon_row_count"
        private const val KEY_BOTTOM_MARGIN = "bottom_margin_dp"
        private const val KEY_CLIMB = "allow_climbing"
        private const val KEY_GRAVITY = "allow_gravity"
        private const val KEY_SPECIAL = "allow_special"
        private const val KEY_PROXIMITY_FIGHT = "allow_proximity_fight"
        private const val KEY_BATTERY_SAVER = "battery_saver_fps"
        private const val KEY_HAPTIC = "haptic"
        private const val KEY_BOOT = "start_on_boot"
        private const val KEY_STUDY_FOCUS_MIN = "study_focus_min"
        private const val KEY_STUDY_BREAK_MIN = "study_break_min"
        private const val KEY_SWING_RELEASE = "swing_on_release"
        private const val KEY_SOUND = "sound_enabled"
        private const val KEY_SHAKE = "shake_reaction_enabled"
        private const val KEY_CHARACTER_THEME = "character_theme_enabled"
        private const val KEY_SLEEP_HOUR = "sleep_start_hour"
        private const val KEY_DELIVER_NOTIFS = "spidey_delivers_notifs"
        private const val KEY_HIDE_NOTIF_TEXT = "hide_notif_text"
        private const val KEY_ICON_FRAMES = "spidey_icon_frames_enabled"
        private const val KEY_SERVICE_ENABLED = "service_enabled"
    }
}
