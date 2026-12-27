package com.roamies.screenpets.ui

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.viewpager2.widget.ViewPager2
import kotlin.math.abs

/**
 * Lightweight premium motion system:
 *  - Spring press scale 0.97 on buttons & cards
 *  - Gentle floating animation on the Home hero glass card
 *  - Single clean shimmer sweep across primary gradient CTAs
 *  - Smooth 250ms fade/slide page transition for ViewPager2
 */
object MotionFx {

    @SuppressLint("ClickableViewAccessibility")
    fun attachSpringPress(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate()
                        .scaleX(0.97f)
                        .scaleY(0.97f)
                        .setDuration(90L)
                        .setInterpolator(AccelerateDecelerateInterpolator())
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(240L)
                        .setInterpolator(OvershootInterpolator(2.1f))
                        .start()
                }
            }
            false // preserve normal click ripple & OnClickListener!
        }
    }

    fun startFloatCard(view: View, distancePx: Float): ObjectAnimator =
        ObjectAnimator.ofFloat(view, View.TRANSLATION_Y, 0f, -distancePx, 0f).apply {
            duration = 3400L
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }

    fun startShimmerSweep(shimmerView: View, parentWidthPx: Float): ObjectAnimator {
        val travel = parentWidthPx.coerceAtLeast(360f)
        shimmerView.translationX = -travel * 0.6f
        return ObjectAnimator.ofFloat(shimmerView, View.TRANSLATION_X, -travel * 0.6f, travel * 1.25f).apply {
            duration = 2600L
            startDelay = 600L
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    fun smoothFadeSlideTransformer(): ViewPager2.PageTransformer =
        ViewPager2.PageTransformer { page, pos ->
            val a = abs(pos)
            page.alpha = (1f - a * 0.45f).coerceIn(0.45f, 1f)
            page.translationX = -pos * page.width * 0.08f
            val sc = (1f - a * 0.03f).coerceIn(0.95f, 1f)
            page.scaleX = sc
            page.scaleY = sc
        }
}
