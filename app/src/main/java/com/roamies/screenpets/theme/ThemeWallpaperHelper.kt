package com.roamies.screenpets.theme

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import com.roamies.screenpets.data.PetSpecies
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Clean, minimal, character-free Theme Wallpapers (0 KB bundled assets!).
 * Zero baked-in character images so your app icons and live floating Hero stay ultra-crisp!
 */
object ThemeWallpaperHelper {

    fun applyThemeWallpaper(context: Context, theme: CharacterTheme): Boolean = try {
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels.coerceAtLeast(720)
        val h = dm.heightPixels.coerceAtLeast(1280)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        when (theme.species) {
            PetSpecies.SPIDERMAN -> drawMinimalSpiderBackdrop(canvas, w.toFloat(), h.toFloat(), dm.density)
            PetSpecies.STUDY_SPIDEY -> drawMinimalStudyBackdrop(canvas, w.toFloat(), h.toFloat(), dm.density)
            PetSpecies.THOR -> drawMinimalStormBackdrop(canvas, w.toFloat(), h.toFloat(), dm.density)
            PetSpecies.THANOS -> drawMinimalCosmicBackdrop(canvas, w.toFloat(), h.toFloat(), dm.density)
        }
        val wm = WallpaperManager.getInstance(context.applicationContext)
        wm.setBitmap(bmp)
        bmp.recycle()
        true
    } catch (_: Exception) {
        false
    }

    /** Clean modern dark-slate comic backdrop: soft crimson + teal mist, geometric horizon, faint corner web arc (NO characters!) */
    private fun drawMinimalSpiderBackdrop(canvas: Canvas, w: Float, h: Float, d: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(Color.rgb(10, 14, 24), Color.rgb(18, 22, 36), Color.rgb(12, 16, 28)),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null

        // Soft tasteful crimson & slate-teal ambient glow (never loud neon!)
        p.color = Color.argb(46, 214, 40, 40)
        canvas.drawCircle(w * 0.86f, h * 0.16f, w * 0.54f, p)
        p.color = Color.argb(58, 37, 67, 84)
        canvas.drawCircle(w * 0.12f, h * 0.72f, w * 0.62f, p)

        // Subtle delicate diagonal mesh texture lines (clean editorial feel)
        val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (0.9f * d * 0.7f).coerceAtLeast(1f)
            color = Color.argb(18, 255, 255, 255)
        }
        val step = w * 0.16f
        var x = -h
        while (x < w + h) {
            canvas.drawLine(x, 0f, x + h * 0.55f, h, grid)
            x += step
        }

        // Ultra-clean minimal layered dusk skyline silhouette (very subtle, zero clutter!)
        p.color = Color.argb(165, 8, 11, 20)
        val rnd = Random(314)
        var bx = -8f
        while (bx < w + 8f) {
            val bw = w * (0.09f + rnd.nextFloat() * 0.10f)
            val bh = h * (0.12f + rnd.nextFloat() * 0.14f)
            canvas.drawRect(bx, h - bh, bx + bw - 4f, h, p)
            bx += bw
        }

        // Crisp subtle glowing horizon accent hairline near bottom dock
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (1.6f * d * 0.65f).coerceAtLeast(1.8f)
            color = Color.argb(72, 230, 36, 41)
        }
        canvas.drawLine(w * 0.08f, h * 0.875f, w * 0.92f, h * 0.875f, rim)

        // Single whisper-faint top-right corner web arc (pure minimalist style!)
        val web = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (1.0f * d * 0.75f).coerceAtLeast(1.2f)
            color = Color.argb(46, 248, 250, 252)
        }
        drawMinimalWeb(canvas, w, 0f, w * 0.36f, 90f, 180f, web)
    }

    /** Calm serene minimal sage-navy gradient for Study Focus mode (zero images!) */
    private fun drawMinimalStudyBackdrop(canvas: Canvas, w: Float, h: Float, d: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rnd = Random(12)
        p.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(Color.rgb(9, 16, 18), Color.rgb(14, 28, 30), Color.rgb(8, 12, 16)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null
        p.color = Color.argb(42, 16, 185, 129)
        canvas.drawCircle(w * 0.5f, h * 0.28f, w * 0.52f, p)
        for (i in 0..40) {
            p.color = Color.argb(50 + rnd.nextInt(95), 220, 252, 231)
            canvas.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h * 0.65f, (0.8f + rnd.nextFloat() * 1.4f) * d * 0.48f, p)
        }
    }

    /** Clean minimal storm slate gradient for Thor */
    private fun drawMinimalStormBackdrop(canvas: Canvas, w: Float, h: Float, d: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(Color.rgb(8, 13, 24), Color.rgb(15, 29, 52), Color.rgb(8, 12, 20)),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null
        p.color = Color.argb(56, 56, 189, 248)
        canvas.drawCircle(w * 0.75f, h * 0.22f, w * 0.52f, p)
    }

    /** Clean minimal obsidian violet-gold gradient for Thanos */
    private fun drawMinimalCosmicBackdrop(canvas: Canvas, w: Float, h: Float, d: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(Color.rgb(14, 10, 22), Color.rgb(34, 20, 48), Color.rgb(12, 9, 18)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null
        p.color = Color.argb(52, 229, 169, 60)
        canvas.drawCircle(w * 0.28f, h * 0.30f, w * 0.46f, p)
    }

    private fun drawMinimalWeb(canvas: Canvas, cx: Float, cy: Float, maxR: Float, startDeg: Float, endDeg: Float, p: Paint) {
        val spokes = 5
        val rings = 3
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
                path.quadTo(cx + (cos(midA) * radius * 0.88f).toFloat(), cy + (sin(midA) * radius * 0.88f).toFloat(), x2, y2)
            }
            canvas.drawPath(path, p)
        }
    }
}
