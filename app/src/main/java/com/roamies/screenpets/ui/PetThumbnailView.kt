package com.roamies.screenpets.ui

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View
import com.roamies.screenpets.data.PetSpecies
import com.roamies.screenpets.engine.MascotRenderer
import com.roamies.screenpets.engine.PetActor
import com.roamies.screenpets.engine.SpriteLibrary
import kotlin.math.min

/**
 * Renders a crisp hero portrait thumbnail inside the selector cards.
 */
class PetThumbnailView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val renderer = MascotRenderer()
    private var actor: PetActor? = null

    init {
        SpriteLibrary.ensureLoaded(context)
    }

    fun setSpecies(species: PetSpecies) {
        actor = PetActor(0, species, 120f, 0f, 0f).apply {
            setIdlePose()
            isStudyThumbnail = species == PetSpecies.STUDY_SPIDEY
            facing = if (species == PetSpecies.THOR || species == PetSpecies.STUDY_SPIDEY) 1 else -1
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val a = actor ?: return
        val size = min(width, height).toFloat() * 0.96f
        a.sizePx = size
        a.animTime += 0.02f
        val x = (width - size) * 0.5f
        val y = (height - size) * 0.5f
        renderer.draw(canvas, a, x, y)
    }
}
