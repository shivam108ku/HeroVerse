package com.roamies.screenpets.theme

import android.graphics.Color
import com.roamies.screenpets.data.PetSpecies

enum class MovementStyle {
    WEB_AND_CRAWL,    // Spider-Man: crawl, stick edges, hang & swing pendulum, web-hammock sleep
    LIGHTNING_FLIGHT, // Thor: fly with storm cloud, lightning strikes
    HEAVY_STRIDE,     // Thanos: heavy march, shockwaves, sword stances
    CALM_HAMMOCK      // Study Spidey: quiet web-hammock reading & Pomodoro
}

enum class SoundCue {
    WEB_THWIP,
    POP,
    SPIDER_SENSE,
    THUNDER,
    HEAVY_THUD,
    CHIME
}

enum class PhoneEvent {
    SCREEN_UNLOCK,
    IDLE_MORNING,
    IDLE_DAY,
    IDLE_NIGHT,
    APP_OPENED,
    NOTIFICATION,
    INCOMING_CALL,
    CHARGING,
    CHARGING_FULL,
    BATTERY_LOW,
    SCREENSHOT,
    MUSIC_PLAYING,
    TAP_REACTION,
    DRAG_HOLD,
    RELEASE_HANG,
    SHAKE_PHONE,
    ERROR_CONFUSED
}

data class PoseRef(val category: String, val frame: Int)

/**
 * Complete Theme Pack contract for every character in Hero Verse.
 * Adding a new character (e.g. Iron Man, Batman) only means adding one entry in ThemePackRegistry!
 */
data class CharacterTheme(
    val species: PetSpecies,
    val title: String,
    val bgColor: Int,
    val cardColor: Int,
    val elevatedColor: Int,
    val strokeColor: Int,
    val primaryColor: Int,
    val secondaryColor: Int,
    val webLineColor: Int,
    val hasCornerWebs: Boolean,
    val hasLightningVeins: Boolean,
    val movementStyle: MovementStyle,
    val tapSound: SoundCue,
    val releaseSound: SoundCue,
    val eventSound: SoundCue,
    val reactions: Map<PhoneEvent, List<PoseRef>>
) {
    fun pickPose(event: PhoneEvent): PoseRef? = reactions[event]?.randomOrNull()
}

object ThemePackRegistry {

    val SPIDERMAN = CharacterTheme(
        species = PetSpecies.SPIDERMAN,
        title = "Spider-Man",
        bgColor = Color.parseColor("#0A0D18"),       // Deep navy-black night city
        cardColor = Color.parseColor("#121728"),
        elevatedColor = Color.parseColor("#1A223B"),
        strokeColor = Color.parseColor("#2A355C"),
        primaryColor = Color.parseColor("#E62429"),  // Iconic Spider red
        secondaryColor = Color.parseColor("#1B3A8F"),// Iconic Spider blue
        webLineColor = Color.argb(46, 255, 255, 255),
        hasCornerWebs = true,
        hasLightningVeins = false,
        movementStyle = MovementStyle.WEB_AND_CRAWL,
        tapSound = SoundCue.POP,
        releaseSound = SoundCue.WEB_THWIP,
        eventSound = SoundCue.SPIDER_SENSE,
        reactions = mapOf(
            PhoneEvent.SCREEN_UNLOCK to listOf(PoseRef("hang", 8), PoseRef("daily", 1)),
            PhoneEvent.IDLE_MORNING to listOf(PoseRef("daily", 6), PoseRef("daily", 1)),
            PhoneEvent.IDLE_DAY to listOf(
                PoseRef("web", 4), PoseRef("hang", 11), PoseRef("hang", 10),
                PoseRef("basic", 5), PoseRef("basic", 6), PoseRef("daily", 2), PoseRef("web", 9)
            ),
            PhoneEvent.IDLE_NIGHT to listOf(PoseRef("emo", 8), PoseRef("hang", 7)),
            PhoneEvent.APP_OPENED to listOf(PoseRef("web", 4), PoseRef("icon", 11)),
            PhoneEvent.NOTIFICATION to listOf(PoseRef("emo", 5), PoseRef("hang", 2)),
            PhoneEvent.INCOMING_CALL to listOf(PoseRef("daily", 2), PoseRef("daily", 10)),
            PhoneEvent.CHARGING to listOf(PoseRef("hang", 6), PoseRef("daily", 8)),
            PhoneEvent.CHARGING_FULL to listOf(PoseRef("daily", 11), PoseRef("hang", 12)),
            PhoneEvent.BATTERY_LOW to listOf(PoseRef("emo", 7), PoseRef("emo", 8)),
            PhoneEvent.SCREENSHOT to listOf(PoseRef("daily", 10), PoseRef("daily", 11)),
            PhoneEvent.MUSIC_PLAYING to listOf(PoseRef("daily", 2), PoseRef("daily", 3)),
            PhoneEvent.TAP_REACTION to listOf(
                PoseRef("emo", 1), PoseRef("daily", 12), PoseRef("daily", 3), PoseRef("daily", 1)
            ),
            PhoneEvent.DRAG_HOLD to listOf(PoseRef("basic", 10)),
            PhoneEvent.RELEASE_HANG to listOf(PoseRef("hang", 1), PoseRef("hang", 2), PoseRef("hang", 3), PoseRef("hang", 4)),
            PhoneEvent.SHAKE_PHONE to listOf(PoseRef("emo", 6)),
            PhoneEvent.ERROR_CONFUSED to listOf(PoseRef("emo", 11))
        )
    )

    val STUDY_SPIDEY = CharacterTheme(
        species = PetSpecies.STUDY_SPIDEY,
        title = "Study Spidey",
        bgColor = Color.parseColor("#0A1212"),
        cardColor = Color.parseColor("#111C1B"),
        elevatedColor = Color.parseColor("#192927"),
        strokeColor = Color.parseColor("#25403B"),
        primaryColor = Color.parseColor("#10B981"),
        secondaryColor = Color.parseColor("#1B3A8F"),
        webLineColor = Color.argb(36, 236, 253, 245),
        hasCornerWebs = true,
        hasLightningVeins = false,
        movementStyle = MovementStyle.CALM_HAMMOCK,
        tapSound = SoundCue.CHIME,
        releaseSound = SoundCue.WEB_THWIP,
        eventSound = SoundCue.CHIME,
        reactions = mapOf(
            PhoneEvent.SCREEN_UNLOCK to listOf(PoseRef("study", 1), PoseRef("study", 2)),
            PhoneEvent.IDLE_MORNING to listOf(PoseRef("study", 10), PoseRef("study", 1)),
            PhoneEvent.IDLE_DAY to listOf(PoseRef("study", 1), PoseRef("study", 2), PoseRef("study", 3), PoseRef("study", 7)),
            PhoneEvent.IDLE_NIGHT to listOf(PoseRef("study", 12)),
            PhoneEvent.CHARGING to listOf(PoseRef("hang", 6), PoseRef("daily", 8)),
            PhoneEvent.CHARGING_FULL to listOf(PoseRef("daily", 11), PoseRef("hang", 12)),
            PhoneEvent.BATTERY_LOW to listOf(PoseRef("emo", 7)),
            PhoneEvent.TAP_REACTION to listOf(PoseRef("study", 11)),
            PhoneEvent.SHAKE_PHONE to listOf(PoseRef("study", 7))
        )
    )

    val THOR = CharacterTheme(
        species = PetSpecies.THOR,
        title = "Thor",
        bgColor = Color.parseColor("#090E18"),
        cardColor = Color.parseColor("#111A2B"),
        elevatedColor = Color.parseColor("#1A2842"),
        strokeColor = Color.parseColor("#263D61"),
        primaryColor = Color.parseColor("#38BDF8"),
        secondaryColor = Color.parseColor("#B91C1C"),
        webLineColor = Color.argb(38, 125, 211, 252),
        hasCornerWebs = false,
        hasLightningVeins = true,
        movementStyle = MovementStyle.LIGHTNING_FLIGHT,
        tapSound = SoundCue.THUNDER,
        releaseSound = SoundCue.THUNDER,
        eventSound = SoundCue.THUNDER,
        reactions = emptyMap()
    )

    val THANOS = CharacterTheme(
        species = PetSpecies.THANOS,
        title = "Thanos",
        bgColor = Color.parseColor("#110D18"),
        cardColor = Color.parseColor("#1B1526"),
        elevatedColor = Color.parseColor("#281E38"),
        strokeColor = Color.parseColor("#3C2D54"),
        primaryColor = Color.parseColor("#E5A93C"),
        secondaryColor = Color.parseColor("#7C3AED"),
        webLineColor = Color.argb(35, 229, 169, 60),
        hasCornerWebs = false,
        hasLightningVeins = false,
        movementStyle = MovementStyle.HEAVY_STRIDE,
        tapSound = SoundCue.HEAVY_THUD,
        releaseSound = SoundCue.HEAVY_THUD,
        eventSound = SoundCue.HEAVY_THUD,
        reactions = emptyMap()
    )

    val NEUTRAL = CharacterTheme(
        species = PetSpecies.SPIDERMAN,
        title = "Hero Verse",
        bgColor = Color.parseColor("#0E1015"),
        cardColor = Color.parseColor("#171A22"),
        elevatedColor = Color.parseColor("#212633"),
        strokeColor = Color.parseColor("#272C3A"),
        primaryColor = Color.parseColor("#64748B"),
        secondaryColor = Color.parseColor("#334155"),
        webLineColor = Color.TRANSPARENT,
        hasCornerWebs = false,
        hasLightningVeins = false,
        movementStyle = MovementStyle.WEB_AND_CRAWL,
        tapSound = SoundCue.POP,
        releaseSound = SoundCue.WEB_THWIP,
        eventSound = SoundCue.SPIDER_SENSE,
        reactions = emptyMap()
    )

    fun forSpecies(species: PetSpecies): CharacterTheme = when (species) {
        PetSpecies.SPIDERMAN -> SPIDERMAN
        PetSpecies.STUDY_SPIDEY -> STUDY_SPIDEY
        PetSpecies.THOR -> THOR
        PetSpecies.THANOS -> THANOS
    }

    fun forActiveSquad(active: List<PetSpecies>): CharacterTheme =
        forSpecies(active.firstOrNull() ?: PetSpecies.SPIDERMAN)
}
