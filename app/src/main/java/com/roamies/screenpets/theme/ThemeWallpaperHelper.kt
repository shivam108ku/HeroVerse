package com.roamies.screenpets.theme

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import com.roamies.screenpets.data.PetSpecies
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Theme Wallpaper manager with safe Original Wallpaper backup & restore:
 *  - Before applying a Hero Verse theme wallpaper, attempts to back up the phone's
 *    existing wallpaper to `filesDir/orig_wallpaper_backup.jpg` so toggling the theme OFF
 *    restores the user's original wallpaper automatically!
 *  - Spider-Man uses the bundled ultra-premium AMOLED 9:19.5 atmospheric wallpaper
 *    (`assets/wallpapers/spider_amoled.jpg` — ZERO character images!).
 */
object ThemeWallpaperHelper {

    private const val PREFS_NAME = "hero_verse_wallpaper_state"
    private const val KEY_APPLIED_BY_APP = "applied_by_app"
    private const val KEY_HAS_BACKUP = "has_backup"
    private const val BACKUP_FILE = "orig_wallpaper_backup.jpg"

    enum class RestoreStatus {
        NOT_APPLIED,
        RESTORED_ORIGINAL,
        CLEARED_DEFAULT,
        NEEDS_MANUAL
    }

    fun hasAppliedWallpaper(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_APPLIED_BY_APP, false)

    private fun backupCurrentWallpaperIfNeeded(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_APPLIED_BY_APP, false) && prefs.getBoolean(KEY_HAS_BACKUP, false)) {
            return // keep the user's true pre-HeroVerse wallpaper intact!
        }
        try {
            val wm = WallpaperManager.getInstance(context.applicationContext)
            val drawable = wm.drawable ?: return
            val bmp = when (drawable) {
                is BitmapDrawable -> drawable.bitmap
                else -> {
                    val w = drawable.intrinsicWidth.coerceAtLeast(720)
                    val h = drawable.intrinsicHeight.coerceAtLeast(1280)
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                        val c = Canvas(it)
                        drawable.setBounds(0, 0, w, h)
                        drawable.draw(c)
                    }
                }
            }
            val file = File(context.applicationContext.filesDir, BACKUP_FILE)
            FileOutputStream(file).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            if (file.exists() && file.length() > 1024L) {
                prefs.edit().putBoolean(KEY_HAS_BACKUP, true).apply()
            }
        } catch (_: Exception) {
            // Android 13+ may restrict reading the current system wallpaper without media permission.
        }
    }

    fun applyThemeWallpaper(context: Context, theme: CharacterTheme): Boolean {
        return try {
            val appCtx = context.applicationContext
            backupCurrentWallpaperIfNeeded(appCtx)

            val dm = appCtx.resources.displayMetrics
            val w = dm.widthPixels.coerceAtLeast(720)
            val h = dm.heightPixels.coerceAtLeast(1280)
            val wm = WallpaperManager.getInstance(appCtx)

            if (theme.species == PetSpecies.SPIDERMAN) {
                val assetBmp = try {
                    appCtx.assets.open("wallpapers/spider_amoled.jpg").use { BitmapFactory.decodeStream(it) }
                } catch (_: Exception) {
                    null
                }
                if (assetBmp != null) {
                    wm.setBitmap(assetBmp)
                    assetBmp.recycle()
                    appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit().putBoolean(KEY_APPLIED_BY_APP, true).apply()
                    return true
                }
            }

            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            when (theme.species) {
                PetSpecies.SPIDERMAN -> drawSpiderBackdropFallback(canvas, w.toFloat(), h.toFloat(), dm.density)
                PetSpecies.STUDY_SPIDEY -> drawStudyBackdrop(canvas, w.toFloat(), h.toFloat(), dm.density)
                PetSpecies.THOR -> drawStormBackdrop(canvas, w.toFloat(), h.toFloat(), dm.density)
                PetSpecies.THANOS -> drawCosmicBackdrop(canvas, w.toFloat(), h.toFloat(), dm.density)
            }
            wm.setBitmap(bmp)
            bmp.recycle()
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_APPLIED_BY_APP, true).apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Restores the phone's pre-theme wallpaper (or clears back to system default if Android restricted backup). */
    fun restoreOriginalWallpaper(context: Context): RestoreStatus {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_APPLIED_BY_APP, false)) return RestoreStatus.NOT_APPLIED

        val wm = WallpaperManager.getInstance(appCtx)
        val file = File(appCtx.filesDir, BACKUP_FILE)
        if (prefs.getBoolean(KEY_HAS_BACKUP, false) && file.exists() && file.length() > 1024L) {
            try {
                val orig = BitmapFactory.decodeFile(file.absolutePath)
                if (orig != null) {
                    wm.setBitmap(orig)
                    orig.recycle()
                    prefs.edit().putBoolean(KEY_APPLIED_BY_APP, false).apply()
                    return RestoreStatus.RESTORED_ORIGINAL
                }
            } catch (_: Exception) {
            }
        }
        return try {
            wm.clear()
            prefs.edit().putBoolean(KEY_APPLIED_BY_APP, false).apply()
            RestoreStatus.CLEARED_DEFAULT
        } catch (_: Exception) {
            RestoreStatus.NEEDS_MANUAL
        }
    }

    private fun drawSpiderBackdropFallback(canvas: Canvas, w: Float, h: Float, d: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(Color.rgb(6, 12, 26), Color.rgb(4, 6, 12), Color.rgb(2, 3, 6)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(0f, h * 0.46f, w * 0.55f, intArrayOf(Color.argb(120, 230, 36, 41), 0), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w, h * 0.46f, w * 0.55f, intArrayOf(Color.argb(120, 43, 108, 255), 0), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null
        val web = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (1.1f * d * 0.7f).coerceAtLeast(1.3f)
            color = Color.argb(125, 235, 245, 255)
        }
        drawMinimalWeb(canvas, 0f, 0f, w * 0.42f, 0f, 90f, web, 6, 4)
        drawMinimalWeb(canvas, w, 0f, w * 0.42f, 90f, 180f, web, 6, 4)
        canvas.drawLine(w * 0.5f, 0f, w * 0.5f, h * 0.30f, web)
        canvas.drawCircle(w * 0.5f, h * 0.34f, w * 0.08f, web)
    }

    private fun drawStudyBackdrop(canvas: Canvas, w: Float, h: Float, d: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rnd = Random(12)
        p.shader = LinearGradient(
            0f, 0f, w * 0.4f, h,
            intArrayOf(Color.rgb(14, 48, 56), Color.rgb(20, 68, 66), Color.rgb(12, 28, 38)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.5f, h * 0.26f, w * 0.66f, intArrayOf(Color.argb(95, 52, 211, 153), 0), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null
        for (i in 0..55) {
            p.color = Color.argb(65 + rnd.nextInt(120), 220, 252, 231)
            canvas.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h * 0.72f, (0.9f + rnd.nextFloat() * 1.8f) * d * 0.48f, p)
        }
    }

    private fun drawStormBackdrop(canvas: Canvas, w: Float, h: Float, d: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(Color.rgb(18, 40, 82), Color.rgb(28, 62, 118), Color.rgb(16, 32, 68)),
            floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.72f, h * 0.22f, w * 0.65f, intArrayOf(Color.argb(120, 56, 189, 248), 0), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null
    }

    private fun drawCosmicBackdrop(canvas: Canvas, w: Float, h: Float, d: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(Color.rgb(36, 20, 68), Color.rgb(66, 32, 98), Color.rgb(28, 16, 52)),
            floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.30f, h * 0.28f, w * 0.58f, intArrayOf(Color.argb(115, 245, 183, 49), 0), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null
    }

    private fun drawMinimalWeb(canvas: Canvas, cx: Float, cy: Float, maxR: Float, startDeg: Float, endDeg: Float, p: Paint, spokes: Int, rings: Int) {
        val path = Path()
        for (i in 0..spokes) {
            val rad = (startDeg + (endDeg - startDeg) * (i.toFloat() / spokes)) * PI / 180.0
            canvas.drawLine(cx, cy, cx + (cos(rad) * maxR).toFloat(), cy + (sin(rad) * maxR).toFloat(), p)
        }
        for (r in 1..rings) {
            val radius = maxR * (r.toFloat() / rings)
            path.reset()
            for (i in 0 until spokes) {
                val a1 = (startDeg + (endDeg - startDeg) * (i.toFloat() / spokes)) * PI / 180.0
                val a2 = (startDeg + (endDeg - startDeg) * ((i + 1).toFloat() / spokes)) * PI / 180.0
                val midA = (a1 + a2) * 0.5
                val x1 = cx + (cos(a1) * radius).toFloat()
                val y1 = cy + (sin(a1) * radius).toFloat()
                val x2 = cx + (cos(a2) * radius).toFloat()
                val y2 = cy + (sin(a2) * radius).toFloat()
                if (i == 0) path.moveTo(x1, y1)
                path.quadTo(cx + (cos(midA) * radius * 0.87f).toFloat(), cy + (sin(midA) * radius * 0.87f).toFloat(), x2, y2)
            }
            canvas.drawPath(path, p)
        }
    }
}
