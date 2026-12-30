package com.roamies.screenpets.ui

import android.animation.ObjectAnimator
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.roamies.screenpets.R
import com.roamies.screenpets.data.PetPreferences
import com.roamies.screenpets.databinding.ActivityOnboardingBinding
import com.roamies.screenpets.databinding.ItemOnboardSlideBinding
import com.roamies.screenpets.engine.SpriteLibrary

class OnboardingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOnboardingBinding
    private lateinit var prefs: PetPreferences
    private val dots = mutableListOf<TextView>()
    private val slideBitmaps = arrayOfNulls<Bitmap>(3)
    private var shimmerAnim: ObjectAnimator? = null

    private data class Slide(
        val badge: String,
        val titleRes: Int,
        val descRes: Int,
        val assetPath: String
    )

    private val slides = listOf(
        Slide(
            badge = "Default · 80% size",
            titleRes = R.string.onboard_1_title,
            descRes = R.string.onboard_1_desc,
            assetPath = "sprites/spiderman/basic_01.webp"
        ),
        Slide(
            badge = "Home screen apps",
            titleRes = R.string.onboard_2_title,
            descRes = R.string.onboard_2_desc,
            assetPath = "sprites/spiderman/web_04.webp"
        ),
        Slide(
            badge = "Study focus mode",
            titleRes = R.string.onboard_3_title,
            descRes = R.string.onboard_3_desc,
            assetPath = "sprites/spiderman/study_jhula_read.webp"
        )
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = PetPreferences(this)

        val d = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(binding.onboardRoot) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.updatePadding(
                top = bars.top + (16 * d).toInt(),
                bottom = bars.bottom + (20 * d).toInt()
            )
            insets
        }

        binding.onboardPager.adapter = SlideAdapter()
        binding.onboardPager.setPageTransformer(MotionFx.smoothFadeSlideTransformer())
        setupDots()
        updateChrome(0)

        MotionFx.attachSpringPress(binding.btnOnboardNextWrap)
        MotionFx.attachSpringPress(binding.btnSkip)

        binding.onboardPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) = updateChrome(position)
        })

        binding.btnSkip.setOnClickListener { finishOnboarding() }
        binding.btnOnboardNextWrap.setOnClickListener {
            val cur = binding.onboardPager.currentItem
            if (cur < slides.lastIndex) {
                binding.onboardPager.currentItem = cur + 1
            } else {
                finishOnboarding()
            }
        }

        binding.btnOnboardNextWrap.post {
            shimmerAnim = MotionFx.startShimmerSweep(binding.shimmerOnboardCta, binding.btnOnboardNextWrap.width.toFloat())
        }
    }

    override fun onDestroy() {
        shimmerAnim?.cancel()
        slideBitmaps.forEach { bmp -> if (bmp != null && !bmp.isRecycled) bmp.recycle() }
        super.onDestroy()
    }

    private fun setupDots() {
        binding.dotsContainer.removeAllViews()
        dots.clear()
        val d = resources.displayMetrics.density
        repeat(slides.size) {
            val dot = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams((8 * d).toInt(), (8 * d).toInt()).apply {
                    marginEnd = (8 * d).toInt()
                }
            }
            dots.add(dot)
            binding.dotsContainer.addView(dot)
        }
    }

    private fun updateChrome(pos: Int) {
        val d = resources.displayMetrics.density
        dots.forEachIndexed { idx, tv ->
            val active = idx == pos
            tv.layoutParams = LinearLayout.LayoutParams(
                ((if (active) 24 else 8) * d).toInt(),
                (8 * d).toInt()
            ).apply {
                if (idx < dots.lastIndex) marginEnd = (8 * d).toInt()
            }
            tv.background = GradientDrawable().apply {
                cornerRadius = 8 * d
                if (active) {
                    orientation = GradientDrawable.Orientation.LEFT_RIGHT
                    colors = intArrayOf(
                        ContextCompat.getColor(this@OnboardingActivity, R.color.accent_primary),
                        ContextCompat.getColor(this@OnboardingActivity, R.color.accent_blue)
                    )
                } else {
                    setColor(ContextCompat.getColor(this@OnboardingActivity, R.color.card_stroke))
                }
            }
        }
        val isLast = pos == slides.lastIndex
        binding.tvOnboardNext.setText(if (isLast) R.string.onboard_start else R.string.onboard_next)
    }

    private fun finishOnboarding() {
        prefs.hasSeenOnboarding = true
        if (intent.getBooleanExtra(EXTRA_REPLAY, false)) {
            finish()
        } else {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
    }

    private inner class SlideAdapter : RecyclerView.Adapter<SlideAdapter.VH>() {
        inner class VH(val b: ItemOnboardSlideBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(ItemOnboardSlideBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount(): Int = slides.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val s = slides[position]
            holder.b.tvSlideBadge.text = s.badge
            holder.b.tvSlideTitle.setText(s.titleRes)
            holder.b.tvSlideDesc.setText(s.descRes)
            val bmp = slideBitmaps[position]
                ?: SpriteLibrary.decodeAssetPath(this@OnboardingActivity, s.assetPath).also { slideBitmaps[position] = it }
            holder.b.ivSlideHero.setImageBitmap(bmp)
        }
    }

    companion object {
        const val EXTRA_REPLAY = "extra_replay"
    }
}
