package com.roamies.screenpets.data

import android.graphics.Color

enum class PetSpecies(
    val id: String,
    val assetFolder: String,
    val displayName: String,
    val tagLine: String,
    val primaryColor: Int,
    val secondaryColor: Int,
    val accentColor: Int,
    val badgeColor: Int
) {
    THOR(
        id = "thor",
        assetFolder = "thor",
        displayName = "Thor",
        tagLine = "God of Thunder",
        primaryColor = Color.parseColor("#38BDF8"),
        secondaryColor = Color.parseColor("#DC2626"),
        accentColor = Color.parseColor("#7DD3FC"),
        badgeColor = Color.parseColor("#0C2640")
    ),
    THANOS(
        id = "thanos",
        assetFolder = "thanos",
        displayName = "Thanos",
        tagLine = "Mad Titan",
        primaryColor = Color.parseColor("#F5B731"),
        secondaryColor = Color.parseColor("#8B5CF6"),
        accentColor = Color.parseColor("#FDE047"),
        badgeColor = Color.parseColor("#33220B")
    ),
    SPIDERMAN(
        id = "spiderman",
        assetFolder = "spiderman",
        displayName = "Spider-Man",
        tagLine = "107 Actions",
        primaryColor = Color.parseColor("#EF4444"),
        secondaryColor = Color.parseColor("#E5E7EB"),
        accentColor = Color.parseColor("#F87171"),
        badgeColor = Color.parseColor("#381116")
    ),
    STUDY_SPIDEY(
        id = "study_spidey",
        assetFolder = "spiderman",
        displayName = "Study Spidey",
        tagLine = "Calm Focus · Study",
        primaryColor = Color.parseColor("#10B981"),
        secondaryColor = Color.parseColor("#FBBF24"),
        accentColor = Color.parseColor("#6EE7B7"),
        badgeColor = Color.parseColor("#0A271E")
    );

    companion object {
        fun fromId(id: String): PetSpecies = entries.firstOrNull { it.id == id } ?: THOR
    }
}

enum class SpideyPack(val id: String, val label: String) {
    BASIC("basic", "Basic"),
    DAILY("daily", "Cute Daily"),
    WEB("web", "Web Moves"),
    EMO("emo", "Emotions"),
    FIGHT("fight", "Fight"),
    HANG("hang", "Web Swing"),
    ICON("icon", "App Icons"),
    WALL("wall", "Wall Crawl"),
    SHY("shy", "Shy Cute");

    companion object {
        val ALL_IDS: Set<String> = entries.map { it.id }.toSet()
    }
}

enum class PetState {
    IDLE,
    WALK_LEFT,
    WALK_RIGHT,
    SIT,
    SIT_DANGLE,
    SLEEP,
    CLIMB_LEFT,
    CLIMB_RIGHT,
    CLIMB_CEILING,
    FALLING,
    BOUNCE,
    DRAGGING,
    FLINGING,
    TRIPPING,
    WINK,
    SPECIAL,
    FLYING,
    DEFEND_COVER,
    HIDE_BEHIND_ICON,
    CRAWL_ON_ICON
}

data class PetSettings(
    val activeSpecies: List<PetSpecies> = listOf(PetSpecies.SPIDERMAN),
    val enabledSpideyPacks: Set<String> = SpideyPack.ALL_IDS,
    val sizePercent: Int = 80,         // 55 .. 130 (compact 80% default!)
    val speedPercent: Int = 100,       // 50 .. 190
    val perchOnAppRows: Boolean = true,
    val iconRowCount: Int = 5,         // 3 .. 7 typical launcher rows
    val bottomMarginDp: Int = 36,      // Lift cleanly above home dock / gesture bar
    val allowClimbing: Boolean = true,
    val allowGravityFling: Boolean = true,
    val allowSleepAndSpecial: Boolean = true,
    val allowProximityFight: Boolean = true,
    val batterySaverFps: Boolean = true,    // Smooth adaptive frame rate
    val hapticFeedback: Boolean = true,
    val startOnBoot: Boolean = false,
    val studyFocusMinutes: Int = 25,
    val studyBreakMinutes: Int = 5,
    val swingOnRelease: Boolean = true,
    val soundEnabled: Boolean = true,
    val shakeReactionEnabled: Boolean = true,
    val characterThemeEnabled: Boolean = true,
    val sleepStartHour: Int = 22,
    val spideyDeliversNotifs: Boolean = true,
    val hideNotifText: Boolean = false
)

data class PlaygroundBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(1f)
    val height: Float get() = (bottom - top).coerceAtLeast(1f)

    fun getRowFloorYs(rowCount: Int, actorSizePx: Float): List<Float> {
        val count = rowCount.coerceIn(3, 7)
        val usableTop = top + actorSizePx * 0.25f
        val usableBottom = (bottom - actorSizePx).coerceAtLeast(usableTop + 10f)
        if (count == 1) return listOf(usableBottom)
        return (0 until count).map { i ->
            val t = i.toFloat() / (count - 1).toFloat()
            usableTop + (usableBottom - usableTop) * t
        }
    }
}
