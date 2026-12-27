package com.roamies.screenpets.engine

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.roamies.screenpets.data.PetSpecies
import com.roamies.screenpets.data.SpideyPack
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Truly lazy, non-blocking sprite cache:
 *  - Decodes only 4 tiny portrait frames on startup (<10ms, zero UI hang!)
 *  - Full animation sets load on a background thread only when a hero is selected
 */
object SpriteLibrary {

    private val loader = Executors.newSingleThreadExecutor()
    private val portraits = mutableMapOf<PetSpecies, Bitmap?>()
    private val heroFrames = mutableMapOf<PetSpecies, Array<Bitmap?>>()
    private val spideyCategories = mutableMapOf<String, Array<Bitmap?>>()
    @Volatile private var fightFrames: Array<Bitmap?>? = null
    @Volatile private var studyFrames: Array<Bitmap?>? = null
    @Volatile private var chargeFrames: Array<Bitmap?>? = null
    @Volatile private var notifFrames: Array<Bitmap?>? = null
    @Volatile private var wallFrames: Array<Bitmap?>? = null
    @Volatile private var shyFrames: Array<Bitmap?>? = null
    @Volatile var thorCloudBitmap: Bitmap? = null
        private set
    @Volatile var spideyCrawlBitmap: Bitmap? = null
        private set
    @Volatile var spideyCrawlBitmapB: Bitmap? = null
        private set
    @Volatile var spideyPeekBitmap: Bitmap? = null
        private set
    @Volatile var notifHangBitmap: Bitmap? = null
        private set

    private val STUDY_FRAME_PATHS = arrayOf(
        "sprites/spiderman/study_jhula_read.webp",
        "sprites/spiderman/daily_09.webp",
        "sprites/spiderman/hang_11.webp",
        "sprites/spiderman/hang_06.webp",
        "sprites/spiderman/hang_05.webp",
        "sprites/spiderman/hang_10.webp",
        "sprites/spiderman/emo_11.webp",
        "sprites/spiderman/emo_12.webp",
        "sprites/spiderman/daily_08.webp",
        "sprites/spiderman/daily_06.webp",
        "sprites/spiderman/daily_11.webp",
        "sprites/spiderman/hang_07.webp"
    )

    private val CHARGE_FRAME_PATHS = arrayOf(
        "sprites/spiderman/hang_01.webp",
        "sprites/spiderman/hang_02.webp",
        "sprites/spiderman/hang_03.webp",
        "sprites/spiderman/hang_04.webp",
        "sprites/spiderman/hang_06.webp",
        "sprites/spiderman/hang_07.webp",
        "sprites/spiderman/hang_12.webp"
    )

    private val NOTIF_FRAME_PATHS = arrayOf(
        "sprites/spiderman/notif_01.webp", // 1: spider-sense surprise
        "sprites/spiderman/notif_02.webp", // 2: web shoot
        "sprites/spiderman/notif_03.webp", // 3: pull down
        "sprites/spiderman/notif_04.webp", // 4: ride down
        "sprites/spiderman/notif_05.webp", // 5: present upside down
        "sprites/spiderman/notif_06.webp"  // 6: delivered wave
    )

    private val decodeOpts = BitmapFactory.Options().apply {
        inPreferredConfig = Bitmap.Config.ARGB_8888
        inScaled = false
    }

    /** Ultra-fast startup call: loads only the 4 tiny card portraits + crawl/peek sprites. */
    @Synchronized
    fun ensureLoaded(context: Context) {
        val assets = context.applicationContext.assets
        if (portraits.isEmpty()) {
            portraits[PetSpecies.THOR] = decodeSafe(assets, "sprites/thor/frame_01.webp")
            portraits[PetSpecies.THANOS] = decodeSafe(assets, "sprites/thanos/frame_01.webp")
            portraits[PetSpecies.SPIDERMAN] = decodeSafe(assets, "sprites/spiderman/basic_01.webp")
            portraits[PetSpecies.STUDY_SPIDEY] = decodeSafe(assets, "sprites/spiderman/study_jhula_read.webp")
        }
        if (spideyCrawlBitmap == null) {
            spideyCrawlBitmap = decodeSafe(assets, "sprites/spiderman/crawl_a.webp")
                ?: decodeSafe(assets, "sprites/spiderman/web_12.webp")
        }
        if (spideyCrawlBitmapB == null) {
            spideyCrawlBitmapB = decodeSafe(assets, "sprites/spiderman/crawl_b.webp")
                ?: decodeSafe(assets, "sprites/spiderman/fight_12.webp")
        }
        if (spideyPeekBitmap == null) {
            spideyPeekBitmap = decodeSafe(assets, "sprites/spiderman/peek_sneaky.webp")
                ?: decodeSafe(assets, "sprites/spiderman/web_09.webp")
        }
        ensureWallSet(assets)
        ensureSpideyCategory(assets, SpideyPack.BASIC.id)
    }

    /** Background preloader — never freezes the UI thread! */
    fun preloadForSpeciesAsync(context: Context, speciesList: Collection<PetSpecies>, spideyPacks: Set<String>) {
        val appCtx = context.applicationContext
        loader.execute {
            val assets = appCtx.assets
            if (PetSpecies.THOR in speciesList) {
                ensureHeroSet(assets, PetSpecies.THOR)
                if (thorCloudBitmap == null) {
                    thorCloudBitmap = decodeSafe(assets, "sprites/vfx/thor_cloud.webp")
                }
            }
            if (PetSpecies.THANOS in speciesList) {
                ensureHeroSet(assets, PetSpecies.THANOS)
            }
            if (PetSpecies.THOR in speciesList && PetSpecies.THANOS in speciesList) {
                ensureFightSet(assets)
            }
            if (PetSpecies.STUDY_SPIDEY in speciesList) {
                ensureStudySet(assets)
                ensureChargeSet(assets)
            }
            if (PetSpecies.SPIDERMAN in speciesList) {
                for (p in spideyPacks) ensureSpideyCategory(assets, p)
                ensureChargeSet(assets)
                ensureNotifSet(assets)
            }
        }
    }

    fun preloadSpideyPacks(context: Context, packs: Set<String>) {
        preloadForSpeciesAsync(context, listOf(PetSpecies.SPIDERMAN), packs)
    }

    @Synchronized
    private fun ensureHeroSet(assets: AssetManager, species: PetSpecies) {
        if (heroFrames.containsKey(species)) return
        val arr = arrayOfNulls<Bitmap>(12)
        for (i in 0 until 12) {
            arr[i] = decodeSafe(assets, String.format(Locale.US, "sprites/%s/frame_%02d.webp", species.assetFolder, i + 1))
        }
        heroFrames[species] = arr
    }

    @Synchronized
    private fun ensureFightSet(assets: AssetManager) {
        if (fightFrames != null) return
        val fights = arrayOfNulls<Bitmap>(12)
        for (i in 0 until 12) {
            fights[i] = decodeSafe(assets, String.format(Locale.US, "sprites/fight/fight_%02d.webp", i + 1))
        }
        fightFrames = fights
    }

    @Synchronized
    private fun ensureStudySet(assets: AssetManager) {
        if (studyFrames != null) return
        studyFrames = Array(STUDY_FRAME_PATHS.size) { idx -> decodeSafe(assets, STUDY_FRAME_PATHS[idx]) }
    }

    @Synchronized
    private fun ensureChargeSet(assets: AssetManager) {
        if (chargeFrames != null) return
        chargeFrames = Array(CHARGE_FRAME_PATHS.size) { idx -> decodeSafe(assets, CHARGE_FRAME_PATHS[idx]) }
    }

    @Synchronized
    fun ensureNotifLoaded(context: Context) {
        ensureNotifSet(context.applicationContext.assets)
    }

    @Synchronized
    private fun ensureWallSet(assets: AssetManager) {
        if (wallFrames != null) return
        val arr = arrayOfNulls<Bitmap>(12)
        for (i in 0 until 12) {
            arr[i] = decodeSafe(assets, String.format(Locale.US, "sprites/spiderman/wall_%02d.webp", i + 1))
        }
        wallFrames = arr
    }

    fun getWallFrame(frame1Based: Int): Bitmap? {
        // Skip goofy waving/jumping poses wall_04/06/08/10 completely — keep clean back-view climbers & peek!
        val safeFrame = when (frame1Based) {
            4, 6 -> 1
            8, 10 -> 5
            else -> frame1Based
        }
        val arr = wallFrames ?: return spideyCrawlBitmap
        val idx = (safeFrame - 1).coerceIn(0, arr.lastIndex)
        return arr[idx] ?: spideyCrawlBitmap
    }

    @Synchronized
    private fun ensureShySet(assets: AssetManager) {
        if (shyFrames != null) return
        val arr = arrayOfNulls<Bitmap>(12)
        for (i in 0 until 12) {
            arr[i] = decodeSafe(assets, String.format(Locale.US, "sprites/spiderman/shy_%02d.webp", i + 1))
        }
        shyFrames = arr
    }

    fun getShyFrame(frame1Based: Int): Bitmap? {
        val arr = shyFrames ?: return portraits[PetSpecies.SPIDERMAN]
        val idx = (frame1Based - 1).coerceIn(0, arr.lastIndex)
        return arr[idx] ?: portraits[PetSpecies.SPIDERMAN]
    }

    @Synchronized
    private fun ensureNotifSet(assets: AssetManager) {
        if (notifHangBitmap == null) {
            notifHangBitmap = decodeSafe(assets, "sprites/spiderman/hang_05.webp")
        }
        if (notifFrames != null) return
        notifFrames = Array(NOTIF_FRAME_PATHS.size) { idx -> decodeSafe(assets, NOTIF_FRAME_PATHS[idx]) }
    }

    @Synchronized
    private fun ensureSpideyCategory(assets: AssetManager, category: String) {
        if (category == "wall") {
            ensureWallSet(assets)
            return
        }
        if (category == "shy") {
            ensureShySet(assets)
            return
        }
        if (spideyCategories.containsKey(category)) return
        val arr = arrayOfNulls<Bitmap>(12)
        for (i in 0 until 12) {
            if (category == "daily" && i == 1) {
                arr[i] = null // daily_02 dance removed permanently
                continue
            }
            arr[i] = decodeSafe(assets, String.format(Locale.US, "sprites/spiderman/%s_%02d.webp", category, i + 1))
        }
        spideyCategories[category] = arr
    }

    fun decodeAssetPath(context: Context, path: String): Bitmap? =
        decodeSafe(context.applicationContext.assets, path)

    private fun decodeSafe(assets: AssetManager, path: String): Bitmap? =
        try {
            assets.open(path).use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        } catch (_: Exception) {
            null
        }

    fun getHeroFrame(species: PetSpecies, frame1Based: Int): Bitmap? {
        if (species == PetSpecies.SPIDERMAN) return getSpideyFrame("basic", frame1Based)
        if (species == PetSpecies.STUDY_SPIDEY) return getStudyFrame(frame1Based)
        val arr = heroFrames[species] ?: return portraits[species]
        val idx = (frame1Based - 1).coerceIn(0, arr.lastIndex)
        return arr[idx] ?: portraits[species]
    }

    fun getStudyFrame(frame1Based: Int): Bitmap? {
        val arr = studyFrames ?: return portraits[PetSpecies.STUDY_SPIDEY]
        val idx = (frame1Based - 1).coerceIn(0, arr.lastIndex)
        return arr[idx] ?: portraits[PetSpecies.STUDY_SPIDEY]
    }

    fun getChargeFrame(frame1Based: Int): Bitmap? {
        val arr = chargeFrames ?: return portraits[PetSpecies.SPIDERMAN]
        val idx = (frame1Based - 1).coerceIn(0, arr.lastIndex)
        return arr[idx] ?: arr[0]
    }

    fun getNotifFrame(frame1Based: Int): Bitmap? {
        val arr = notifFrames ?: return portraits[PetSpecies.SPIDERMAN]
        val idx = (frame1Based - 1).coerceIn(0, arr.lastIndex)
        return arr[idx] ?: arr[0]
    }

    fun getSpideyFrame(category: String, frame1Based: Int): Bitmap? {
        if (category == "wall") return getWallFrame(frame1Based)
        if (category == "shy") return getShyFrame(frame1Based)
        if (category == "daily" && frame1Based == 2) return getWallFrame(4) ?: portraits[PetSpecies.SPIDERMAN]
        val arr = spideyCategories[category] ?: spideyCategories["basic"] ?: return portraits[PetSpecies.SPIDERMAN]
        val idx = (frame1Based - 1).coerceIn(0, arr.lastIndex)
        return arr[idx] ?: spideyCategories["basic"]?.get(0) ?: portraits[PetSpecies.SPIDERMAN]
    }

    fun getFightFrame(frame1Based: Int): Bitmap? =
        fightFrames?.let { arr -> arr[(frame1Based - 1).coerceIn(0, arr.lastIndex)] ?: arr[0] }
}
