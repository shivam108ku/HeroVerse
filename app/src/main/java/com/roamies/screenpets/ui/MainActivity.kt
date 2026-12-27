package com.roamies.screenpets.ui

import android.Manifest
import android.animation.ObjectAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.chip.Chip
import com.google.android.material.slider.Slider
import com.roamies.screenpets.R
import com.roamies.screenpets.data.PetPreferences
import com.roamies.screenpets.data.PetSettings
import com.roamies.screenpets.data.PetSpecies
import com.roamies.screenpets.data.SpideyPack
import com.roamies.screenpets.databinding.ActivityMainBinding
import com.roamies.screenpets.databinding.ItemPetCardBinding
import com.roamies.screenpets.databinding.PageCharactersBinding
import com.roamies.screenpets.databinding.PageControlsBinding
import com.roamies.screenpets.databinding.PageHeroesBinding
import com.roamies.screenpets.service.IconBoundsRepository
import com.roamies.screenpets.service.NotifDeliveryItem
import com.roamies.screenpets.service.NotifQueueRepository
import com.roamies.screenpets.service.PetOverlayService
import com.roamies.screenpets.theme.SoundEffects
import com.roamies.screenpets.theme.ThemePackRegistry
import com.roamies.screenpets.theme.ThemeWallpaperHelper
import com.roamies.screenpets.widget.HeroVerseClockWidget
import java.util.Calendar

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var homeBinding: PageHeroesBinding
    private lateinit var charsBinding: PageCharactersBinding
    private lateinit var settingsBinding: PageControlsBinding

    private lateinit var prefs: PetPreferences
    private lateinit var settings: PetSettings
    private val cardBindings = mutableMapOf<PetSpecies, ItemPetCardBinding>()
    private var activeFilter = "all"
    private var suppressingToggleSync = false

    private var heroFloatAnim: ObjectAnimator? = null
    private var shimmerHomeAnim: ObjectAnimator? = null
    private var shimmerUsePetAnim: ObjectAnimator? = null
    private var shimmerSaveAnim: ObjectAnimator? = null

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshPermissionAndToggleUI()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PetPreferences(this)

        if (!prefs.hasSeenOnboarding) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets()

        val inflater = LayoutInflater.from(this)
        homeBinding = PageHeroesBinding.inflate(inflater)
        charsBinding = PageCharactersBinding.inflate(inflater)
        settingsBinding = PageControlsBinding.inflate(inflater)

        settings = prefs.loadSettings()
        SoundEffects.init(this)
        updateGreeting()

        setupPager()
        setupHomeScreen()
        setupCharactersScreen()
        setupSettingsScreen()
        syncAllTogglesFromSettings()
        applyActiveTheme()
        refreshPermissionAndToggleUI()
    }

    private fun applySystemBarInsets() {
        val d = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            binding.headerContainer.updatePadding(top = bars.top + (12 * d).toInt())
            binding.bottomNavBar.updateLayoutParams<FrameLayout.LayoutParams> {
                bottomMargin = bars.bottom + (12 * d).toInt()
            }
            insets
        }
    }

    private fun updateGreeting() {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        binding.tvGreeting.text = when (h) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
        binding.tvHeaderSubtitle.text = "Hero Verse · ${ThemePackRegistry.forActiveSquad(settings.activeSpecies).title}"
    }

    override fun onResume() {
        super.onResume()
        if (!::homeBinding.isInitialized) return
        val onHome = binding.mainPager.currentItem == 0
        homeBinding.petPreview.setPreviewActive(onHome)
        startAmbientMotion(onHome)
        refreshPermissionAndToggleUI()
    }

    override fun onPause() {
        stopAmbientMotion()
        if (::homeBinding.isInitialized) homeBinding.petPreview.setPreviewActive(false)
        super.onPause()
    }

    private fun startAmbientMotion(onHome: Boolean) {
        if (onHome && heroFloatAnim == null) {
            heroFloatAnim = MotionFx.startFloatCard(homeBinding.heroStageCard, dp(5).toFloat())
        }
        homeBinding.ctaPrimaryWrap.post {
            if (shimmerHomeAnim == null && homeBinding.ctaPrimaryWrap.width > 0) {
                shimmerHomeAnim = MotionFx.startShimmerSweep(homeBinding.shimmerHomeCta, homeBinding.ctaPrimaryWrap.width.toFloat())
            }
        }
        charsBinding.btnUsePetWrap.post {
            if (shimmerUsePetAnim == null && charsBinding.btnUsePetWrap.width > 0) {
                shimmerUsePetAnim = MotionFx.startShimmerSweep(charsBinding.shimmerUsePet, charsBinding.btnUsePetWrap.width.toFloat())
            }
        }
        settingsBinding.btnSaveSettingsWrap.post {
            if (shimmerSaveAnim == null && settingsBinding.btnSaveSettingsWrap.width > 0) {
                shimmerSaveAnim = MotionFx.startShimmerSweep(settingsBinding.shimmerSaveCta, settingsBinding.btnSaveSettingsWrap.width.toFloat())
            }
        }
    }

    private fun stopAmbientMotion() {
        heroFloatAnim?.cancel(); heroFloatAnim = null
        shimmerHomeAnim?.cancel(); shimmerHomeAnim = null
        shimmerUsePetAnim?.cancel(); shimmerUsePetAnim = null
        shimmerSaveAnim?.cancel(); shimmerSaveAnim = null
    }

    private fun setupPager() {
        val pages = listOf(homeBinding.root, charsBinding.root, settingsBinding.root)
        binding.mainPager.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val v = pages[viewType]
                (v.parent as? ViewGroup)?.removeView(v)
                v.layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                return object : RecyclerView.ViewHolder(v) {}
            }

            override fun getItemViewType(position: Int): Int = position
            override fun getItemCount(): Int = pages.size
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
        }
        binding.mainPager.offscreenPageLimit = 2
        binding.mainPager.setPageTransformer(MotionFx.smoothFadeSlideTransformer())
        binding.mainPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateTabBar(position)
                homeBinding.petPreview.setPreviewActive(position == 0)
                if (position == 0) {
                    if (heroFloatAnim == null) heroFloatAnim = MotionFx.startFloatCard(homeBinding.heroStageCard, dp(5).toFloat())
                } else {
                    heroFloatAnim?.cancel(); heroFloatAnim = null
                    homeBinding.heroStageCard.translationY = 0f
                }
            }
        })

        binding.tabHome.setOnClickListener { binding.mainPager.currentItem = 0 }
        binding.tabChars.setOnClickListener { binding.mainPager.currentItem = 1 }
        binding.tabSettings.setOnClickListener { binding.mainPager.currentItem = 2 }
        updateTabBar(0)
    }

    private fun updateTabBar(active: Int) {
        val bgs = listOf(binding.tabHomeBg, binding.tabCharsBg, binding.tabSettingsBg)
        val icons = listOf(binding.tabHomeIcon, binding.tabCharsIcon, binding.tabSettingsIcon)
        val labels = listOf(binding.tabHomeLabel, binding.tabCharsLabel, binding.tabSettingsLabel)
        for (i in 0..2) {
            val sel = i == active
            bgs[i].visibility = if (sel) View.VISIBLE else View.INVISIBLE
            icons[i].animate().alpha(if (sel) 1f else 0.52f).scaleX(if (sel) 1.05f else 0.94f).scaleY(if (sel) 1.05f else 0.94f).setDuration(180L).start()
            labels[i].setTextColor(ContextCompat.getColor(this, if (sel) R.color.text_primary else R.color.text_muted))
        }
    }

    private fun setupHomeScreen() {
        homeBinding.petPreview.applySettings(settings)
        MotionFx.attachSpringPress(homeBinding.ctaPrimaryWrap)
        MotionFx.attachSpringPress(homeBinding.chipMoodSpidey)
        MotionFx.attachSpringPress(homeBinding.chipMoodStudy)
        MotionFx.attachSpringPress(homeBinding.chipPillTheme)
        MotionFx.attachSpringPress(homeBinding.btnActFeed)
        MotionFx.attachSpringPress(homeBinding.btnActPlay)
        MotionFx.attachSpringPress(homeBinding.btnActSleep)
        MotionFx.attachSpringPress(homeBinding.btnActGift)
        MotionFx.attachSpringPress(homeBinding.tvIconHelperBanner)

        homeBinding.tvIconHelperBanner.setOnClickListener { binding.mainPager.currentItem = 2 }

        homeBinding.ctaPrimaryWrap.setOnClickListener { toggleOverlayRunning() }

        // Mood / Swing / Theme pills (all cleanly toggle ON <-> OFF!)
        homeBinding.chipMoodSpidey.setOnClickListener {
            updateSettings(settings.copy(swingOnRelease = !settings.swingOnRelease))
            syncAllTogglesFromSettings()
            updateHeroStageLabels()
        }
        homeBinding.chipMoodStudy.setOnClickListener {
            val studyOnly = settings.activeSpecies.isNotEmpty() && settings.activeSpecies.all { it == PetSpecies.STUDY_SPIDEY }
            if (studyOnly) {
                applyPreset(listOf(PetSpecies.SPIDERMAN))
            } else {
                applyPreset(listOf(PetSpecies.STUDY_SPIDEY))
            }
        }
        homeBinding.chipPillTheme.setOnClickListener {
            setCharacterThemeEnabled(!settings.characterThemeEnabled)
        }

        // 4 Round frosted-glass quick action buttons
        homeBinding.btnActFeed.setOnClickListener {
            highlightActionCircle(homeBinding.btnActFeed)
            if (PetSpecies.SPIDERMAN !in settings.activeSpecies && PetSpecies.STUDY_SPIDEY !in settings.activeSpecies) {
                applyPreset(listOf(PetSpecies.SPIDERMAN))
            }
            SoundEffects.play(ThemePackRegistry.forActiveSquad(settings.activeSpecies).tapSound)
            triggerChargeView()
        }
        homeBinding.btnActPlay.setOnClickListener {
            highlightActionCircle(homeBinding.btnActPlay)
            val studyOnly = settings.activeSpecies.isNotEmpty() && settings.activeSpecies.all { it == PetSpecies.STUDY_SPIDEY }
            if (studyOnly) {
                if (PetOverlayService.isRunning) PetOverlayService.toggleStudyTimer(this)
                else homeBinding.petPreview.toggleStudyTimerPreview()
            } else {
                if (PetOverlayService.isRunning) PetOverlayService.triggerFight(this)
                else homeBinding.petPreview.triggerFightNow()
            }
        }
        homeBinding.btnActSleep.setOnClickListener {
            highlightActionCircle(homeBinding.btnActSleep)
            applyPreset(listOf(PetSpecies.STUDY_SPIDEY))
        }
        homeBinding.btnActGift.setOnClickListener {
            highlightActionCircle(homeBinding.btnActGift)
            applyPreset(listOf(PetSpecies.THOR, PetSpecies.THANOS, PetSpecies.SPIDERMAN))
            if (!PetOverlayService.isRunning) homeBinding.petPreview.triggerFightNow()
        }

        // Quick toggles on Home synced with Settings!
        homeBinding.homeSwitchTheme.setOnCheckedChangeListener { _, checked ->
            if (suppressingToggleSync) return@setOnCheckedChangeListener
            setCharacterThemeEnabled(checked)
        }
        homeBinding.homeSwitchSwing.setOnCheckedChangeListener { _, checked ->
            if (suppressingToggleSync) return@setOnCheckedChangeListener
            updateSettings(settings.copy(swingOnRelease = checked))
            syncAllTogglesFromSettings()
        }
        homeBinding.homeSwitchSound.setOnCheckedChangeListener { _, checked ->
            if (suppressingToggleSync) return@setOnCheckedChangeListener
            SoundEffects.enabled = checked
            updateSettings(settings.copy(soundEnabled = checked))
            syncAllTogglesFromSettings()
            if (checked) SoundEffects.play(ThemePackRegistry.forActiveSquad(settings.activeSpecies).releaseSound)
        }
    }

    private fun highlightActionCircle(selected: View) {
        listOf(homeBinding.btnActFeed, homeBinding.btnActPlay, homeBinding.btnActSleep, homeBinding.btnActGift).forEach { v ->
            v.setBackgroundResource(if (v === selected) R.drawable.bg_icon_circle_active else R.drawable.bg_icon_circle)
        }
    }

    private fun triggerChargeView() {
        if (PetSpecies.SPIDERMAN !in settings.activeSpecies && PetSpecies.STUDY_SPIDEY !in settings.activeSpecies) {
            applyPreset(listOf(PetSpecies.SPIDERMAN))
        }
        if (PetOverlayService.isRunning) PetOverlayService.toggleChargeDemo(this)
        else homeBinding.petPreview.toggleChargePreview()
    }

    private fun setupCharactersScreen() {
        MotionFx.attachSpringPress(charsBinding.btnUsePetWrap)
        charsBinding.btnUsePetWrap.setOnClickListener {
            if (!PetOverlayService.isRunning) {
                toggleOverlayRunning()
            } else {
                PetOverlayService.reload(this)
                binding.mainPager.currentItem = 0
            }
        }

        val filters = listOf(
            charsBinding.filterAll to "all",
            charsBinding.filterWeb to "web",
            charsBinding.filterStudy to "study",
            charsBinding.filterFight to "fight"
        )
        filters.forEach { (view, key) ->
            MotionFx.attachSpringPress(view)
            view.setOnClickListener {
                activeFilter = key
                filters.forEach { (tv, k) ->
                    val on = k == key
                    tv.setBackgroundResource(if (on) R.drawable.bg_cta_gradient else R.drawable.bg_cta_secondary_glass)
                    tv.setTextColor(ContextCompat.getColor(this, if (on) R.color.text_primary else R.color.text_secondary))
                }
                rebuildSpeciesCards()
            }
        }

        charsBinding.btnStudy15.setOnClickListener { updateSettings(settings.copy(studyFocusMinutes = 15, studyBreakMinutes = 3)); updateStudyPresetChipsUI() }
        charsBinding.btnStudy25.setOnClickListener { updateSettings(settings.copy(studyFocusMinutes = 25, studyBreakMinutes = 5)); updateStudyPresetChipsUI() }
        charsBinding.btnStudy45.setOnClickListener { updateSettings(settings.copy(studyFocusMinutes = 45, studyBreakMinutes = 10)); updateStudyPresetChipsUI() }

        rebuildSpeciesCards()
        setupSpideyPackChips()
    }

    private fun rebuildSpeciesCards() {
        charsBinding.petGrid.removeAllViews()
        cardBindings.clear()
        val inflater = LayoutInflater.from(this)
        val filtered = PetSpecies.entries.filter { sp ->
            when (activeFilter) {
                "web" -> sp == PetSpecies.SPIDERMAN || sp == PetSpecies.STUDY_SPIDEY
                "study" -> sp == PetSpecies.STUDY_SPIDEY
                "fight" -> sp == PetSpecies.THOR || sp == PetSpecies.THANOS
                else -> true
            }
        }
        for (species in filtered) {
            val card = ItemPetCardBinding.inflate(inflater, charsBinding.petGrid, false)
            card.petThumb.setSpecies(species)
            card.petName.text = species.displayName
            card.petTag.text = species.tagLine
            MotionFx.attachSpringPress(card.root)
            card.root.setOnClickListener { toggleSpecies(species) }
            card.btnAddOne.setOnClickListener { addSpeciesCopy(species) }
            cardBindings[species] = card
            charsBinding.petGrid.addView(card.root)
        }
        updateSpeciesCardsUI()
    }

    private fun styleSpideyChip(chip: Chip) {
        val checked = chip.isChecked
        chip.chipBackgroundColor = ColorStateList.valueOf(
            if (checked) Color.parseColor("#33E62429")
            else Color.parseColor("#14FFFFFF")
        )
        chip.chipStrokeColor = ColorStateList.valueOf(
            if (checked) Color.parseColor("#E62429")
            else Color.parseColor("#38FFFFFF")
        )
        chip.setTextColor(Color.WHITE)
    }

    private fun setupSpideyPackChips() {
        charsBinding.chipGroupSpidey.removeAllViews()
        for (pack in SpideyPack.entries) {
            val chip = Chip(this).apply {
                text = pack.label
                isCheckable = true
                isChecked = pack.id in settings.enabledSpideyPacks
                isCheckedIconVisible = true
                chipStrokeWidth = dp(1).toFloat()
                styleSpideyChip(this)
                setOnClickListener {
                    val next = settings.enabledSpideyPacks.toMutableSet()
                    if (isChecked) {
                        next.add(pack.id)
                    } else {
                        if (next.size <= 1) {
                            isChecked = true
                            styleSpideyChip(this)
                            Toast.makeText(this@MainActivity, R.string.toast_keep_one_pack, Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        next.remove(pack.id)
                    }
                    styleSpideyChip(this)
                    updateSettings(settings.copy(enabledSpideyPacks = next))
                }
            }
            charsBinding.chipGroupSpidey.addView(chip)
        }
        updateSpideyPackCardVisibility()
    }

    private fun updateSpideyPackCardVisibility() {
        charsBinding.cardSpideyPacks.visibility =
            if (PetSpecies.SPIDERMAN in settings.activeSpecies) View.VISIBLE else View.GONE
        val hasStudy = PetSpecies.STUDY_SPIDEY in settings.activeSpecies
        val studyOnly = settings.activeSpecies.isNotEmpty() && settings.activeSpecies.all { it == PetSpecies.STUDY_SPIDEY }
        charsBinding.cardStudyFocus.visibility = if (hasStudy) View.VISIBLE else View.GONE
        homeBinding.tvPreviewHint.setText(if (studyOnly) R.string.preview_hint_study else R.string.preview_hint)
        updateStudyPresetChipsUI()
    }

    private fun updateStudyPresetChipsUI() {
        val f = settings.studyFocusMinutes
        listOf(charsBinding.btnStudy15 to 15, charsBinding.btnStudy25 to 25, charsBinding.btnStudy45 to 45).forEach { (view, mins) ->
            val on = f == mins
            view.setBackgroundResource(if (on) R.drawable.bg_cta_gradient else R.drawable.bg_cta_secondary_glass)
            view.setTextColor(ContextCompat.getColor(this, if (on) R.color.text_primary else R.color.text_secondary))
        }
    }

    private fun toggleSpecies(species: PetSpecies) {
        val current = settings.activeSpecies.toMutableList()
        var enableThemeOnPick = false
        if (current.contains(species)) {
            if (current.size <= 1) {
                Toast.makeText(this, R.string.toast_keep_one, Toast.LENGTH_SHORT).show()
                return
            }
            current.removeAll { it == species }
        } else {
            if (current.size >= PetPreferences.MAX_HEROES) {
                Toast.makeText(this, R.string.toast_max_pets, Toast.LENGTH_SHORT).show()
                return
            }
            current.add(species)
            if (species == PetSpecies.SPIDERMAN) enableThemeOnPick = true
        }
        val nextThemeFlag = if (enableThemeOnPick) true else settings.characterThemeEnabled
        updateSettings(settings.copy(activeSpecies = current, characterThemeEnabled = nextThemeFlag))
        if (enableThemeOnPick) {
            applyActiveTheme()
            syncAllTogglesFromSettings()
        }
        updateSpeciesCardsUI()
    }

    private fun addSpeciesCopy(species: PetSpecies) {
        val current = settings.activeSpecies.toMutableList()
        if (current.size >= PetPreferences.MAX_HEROES) {
            Toast.makeText(this, R.string.toast_max_pets, Toast.LENGTH_SHORT).show()
            return
        }
        current.add(species)
        updateSettings(settings.copy(activeSpecies = current))
        updateSpeciesCardsUI()
    }

    private fun applyPreset(squad: List<PetSpecies>) {
        updateSettings(settings.copy(activeSpecies = squad))
        updateSpeciesCardsUI()
    }

    private fun updateSpeciesCardsUI() {
        val total = settings.activeSpecies.size
        val primary = settings.activeSpecies.firstOrNull() ?: PetSpecies.SPIDERMAN
        charsBinding.tvActiveCount.text = getString(R.string.active_count_fmt, total, PetPreferences.MAX_HEROES)
        charsBinding.ivSelectedMini.setSpecies(primary)
        charsBinding.tvSelectedLabel.text = "Selected: ${primary.displayName}"
        for ((species, card) in cardBindings) {
            val count = settings.activeSpecies.count { it == species }
            val selected = count > 0
            card.cardRoot.setBackgroundResource(if (selected) R.drawable.bg_glass_card_selected else R.drawable.bg_glass_card)
            card.checkBadge.visibility = if (selected) View.VISIBLE else View.GONE
            card.tvCountBadge.visibility = if (selected && count > 1) View.VISIBLE else View.GONE
            card.tvCountBadge.text = "×$count"
            card.btnAddOne.visibility = if (selected && total < PetPreferences.MAX_HEROES) View.VISIBLE else View.GONE
        }
        updateSpideyPackCardVisibility()
        updateHeroStageLabels()
    }

    private fun updateHeroStageLabels() {
        val primary = settings.activeSpecies.firstOrNull() ?: PetSpecies.SPIDERMAN
        val studyOnly = settings.activeSpecies.isNotEmpty() && settings.activeSpecies.all { it == PetSpecies.STUDY_SPIDEY }
        homeBinding.tvHeroStageName.text = primary.displayName
        homeBinding.tvHeroStageSub.text = when {
            studyOnly -> "Calm Web-Hammock Study Buddy"
            primary == PetSpecies.SPIDERMAN -> "Your Chibi Screen Companion"
            primary == PetSpecies.THOR -> "God of Thunder · Storm Mode"
            else -> "Mad Titan · Heavy Clash"
        }
        homeBinding.tvPillSwing.text = if (settings.swingOnRelease) "ON" else "OFF"
        homeBinding.tvPillSwing.setTextColor(Color.parseColor(if (settings.swingOnRelease) "#38BDF8" else "#8390AE"))
        homeBinding.tvPillMood.text = if (studyOnly) "Focus" else "Happy"
        homeBinding.tvPillMood.setTextColor(Color.parseColor(if (studyOnly) "#34D399" else "#FBBF24"))
        homeBinding.tvPillTheme.text = if (settings.characterThemeEnabled) "ON" else "OFF"
        homeBinding.tvPillTheme.setTextColor(Color.parseColor(if (settings.characterThemeEnabled) "#E62429" else "#8390AE"))
    }

    private fun setupSettingsScreen() {
        MotionFx.attachSpringPress(settingsBinding.btnGrantOverlay)
        MotionFx.attachSpringPress(settingsBinding.btnSetupA11y)
        MotionFx.attachSpringPress(settingsBinding.btnGuideA11y)
        MotionFx.attachSpringPress(settingsBinding.btnGuideAppinfo)
        MotionFx.attachSpringPress(settingsBinding.btnSetupNotifListener)
        MotionFx.attachSpringPress(settingsBinding.btnTryNotifAnim)
        MotionFx.attachSpringPress(settingsBinding.btnApplyWallpaper)
        MotionFx.attachSpringPress(settingsBinding.btnSaveSettingsWrap)
        MotionFx.attachSpringPress(settingsBinding.btnReplayTour)

        settingsBinding.btnGrantOverlay.setOnClickListener { openOverlayPermissionSettings() }
        settingsBinding.btnSetupA11y.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        settingsBinding.btnGuideA11y.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        settingsBinding.btnGuideAppinfo.setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        }
        settingsBinding.btnSetupNotifListener.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        MotionFx.attachSpringPress(settingsBinding.btnHideStockBanners)
        settingsBinding.btnHideStockBanners.setOnClickListener {
            showManagePopupsDialog()
        }
        settingsBinding.btnTryNotifAnim.setOnClickListener {
            if (!PetOverlayService.isRunning) {
                Toast.makeText(this, "Tap Show on screen first!", Toast.LENGTH_SHORT).show()
                binding.mainPager.currentItem = 0
                return@setOnClickListener
            }
            val demo = NotifDeliveryItem(
                packageName = packageName,
                appName = "Hero Verse",
                title = "Spider-Man",
                text = if (settings.hideNotifText) "" else "Hey! Your web notification delivery works!",
                appIcon = ContextCompat.getDrawable(this, R.drawable.app_icon),
                contentIntent = null
            )
            NotifQueueRepository.enqueue(demo)
            PetOverlayService.triggerNotifDelivery(this)
        }
        settingsBinding.btnApplyWallpaper.setOnClickListener {
            val theme = ThemePackRegistry.forActiveSquad(settings.activeSpecies)
            settingsBinding.btnApplyWallpaper.isEnabled = false
            Thread {
                val ok = ThemeWallpaperHelper.applyThemeWallpaper(this, theme)
                runOnUiThread {
                    settingsBinding.btnApplyWallpaper.isEnabled = true
                    Toast.makeText(this, if (ok) R.string.toast_wallpaper_ok else R.string.toast_wallpaper_fail, Toast.LENGTH_SHORT).show()
                }
            }.start()
        }
        settingsBinding.btnReplayTour.setOnClickListener {
            startActivity(Intent(this, OnboardingActivity::class.java).putExtra(OnboardingActivity.EXTRA_REPLAY, true))
        }
        settingsBinding.btnSaveSettingsWrap.setOnClickListener {
            prefs.saveSettings(settings)
            PetOverlayService.reload(this)
            Toast.makeText(this, R.string.toast_saved, Toast.LENGTH_SHORT).show()
        }

        // Sliders with live value chips
        settingsBinding.sliderSize.value = settings.sizePercent.toFloat().coerceIn(55f, 130f)
        settingsBinding.tvSizeValue.text = "${settings.sizePercent}%"
        settingsBinding.sliderSize.addOnChangeListener { _: Slider, value: Float, _: Boolean ->
            val v = value.toInt()
            settingsBinding.tvSizeValue.text = "$v%"
            updateSettings(settings.copy(sizePercent = v), reloadService = false)
        }
        settingsBinding.sliderSize.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) = Unit
            override fun onStopTrackingTouch(slider: Slider) = PetOverlayService.reload(this@MainActivity)
        })

        settingsBinding.sliderSpeed.value = settings.speedPercent.toFloat().coerceIn(50f, 190f)
        settingsBinding.tvSpeedValue.text = "${"%.1f".format(settings.speedPercent / 100f)}×"
        settingsBinding.sliderSpeed.addOnChangeListener { _: Slider, value: Float, _: Boolean ->
            val v = value.toInt()
            settingsBinding.tvSpeedValue.text = "${"%.1f".format(v / 100f)}×"
            updateSettings(settings.copy(speedPercent = v))
        }

        settingsBinding.sliderRows.value = settings.iconRowCount.toFloat().coerceIn(3f, 7f)
        settingsBinding.tvRowsValue.text = "${settings.iconRowCount} rows"
        settingsBinding.sliderRows.addOnChangeListener { _: Slider, value: Float, _: Boolean ->
            val v = value.toInt()
            settingsBinding.tvRowsValue.text = "$v rows"
            updateSettings(settings.copy(iconRowCount = v))
        }

        settingsBinding.sliderDock.value = settings.bottomMarginDp.toFloat().coerceIn(0f, 120f)
        settingsBinding.tvDockValue.text = "${settings.bottomMarginDp} dp"
        settingsBinding.sliderDock.addOnChangeListener { _: Slider, value: Float, _: Boolean ->
            val v = value.toInt()
            settingsBinding.tvDockValue.text = "$v dp"
            updateSettings(settings.copy(bottomMarginDp = v))
        }

        // Premium Toggles
        settingsBinding.switchDeliverNotifs.setOnCheckedChangeListener { _, checked ->
            if (!suppressingToggleSync) updateSettings(settings.copy(spideyDeliversNotifs = checked))
        }
        settingsBinding.switchHideNotifText.setOnCheckedChangeListener { _, checked ->
            if (!suppressingToggleSync) updateSettings(settings.copy(hideNotifText = checked))
        }
        settingsBinding.switchCharacterTheme.setOnCheckedChangeListener { _, checked ->
            if (suppressingToggleSync) return@setOnCheckedChangeListener
            setCharacterThemeEnabled(checked)
        }
        settingsBinding.switchSwing.setOnCheckedChangeListener { _, checked ->
            if (suppressingToggleSync) return@setOnCheckedChangeListener
            updateSettings(settings.copy(swingOnRelease = checked))
            syncAllTogglesFromSettings()
        }
        settingsBinding.switchShake.setOnCheckedChangeListener { _, checked ->
            if (suppressingToggleSync) return@setOnCheckedChangeListener
            updateSettings(settings.copy(shakeReactionEnabled = checked))
        }
        settingsBinding.switchSound.setOnCheckedChangeListener { _, checked ->
            if (suppressingToggleSync) return@setOnCheckedChangeListener
            SoundEffects.enabled = checked
            updateSettings(settings.copy(soundEnabled = checked))
            syncAllTogglesFromSettings()
            if (checked) SoundEffects.play(ThemePackRegistry.forActiveSquad(settings.activeSpecies).releaseSound)
        }
        settingsBinding.switchPerchRows.setOnCheckedChangeListener { _, checked ->
            if (!suppressingToggleSync) updateSettings(settings.copy(perchOnAppRows = checked))
        }
        settingsBinding.switchProximity.setOnCheckedChangeListener { _, checked ->
            if (!suppressingToggleSync) updateSettings(settings.copy(allowProximityFight = checked))
        }
        settingsBinding.switchClimb.setOnCheckedChangeListener { _, checked ->
            if (!suppressingToggleSync) updateSettings(settings.copy(allowClimbing = checked))
        }
        settingsBinding.switchGravity.setOnCheckedChangeListener { _, checked ->
            if (!suppressingToggleSync) updateSettings(settings.copy(allowGravityFling = checked))
        }
        settingsBinding.switchSpecial.setOnCheckedChangeListener { _, checked ->
            if (!suppressingToggleSync) updateSettings(settings.copy(allowSleepAndSpecial = checked))
        }
        settingsBinding.switchBatterySaver.setOnCheckedChangeListener { _, checked ->
            if (!suppressingToggleSync) updateSettings(settings.copy(batterySaverFps = checked))
        }
        settingsBinding.switchHaptic.setOnCheckedChangeListener { _, checked ->
            if (!suppressingToggleSync) updateSettings(settings.copy(hapticFeedback = checked))
        }
        settingsBinding.switchBoot.setOnCheckedChangeListener { _, checked ->
            if (!suppressingToggleSync) updateSettings(settings.copy(startOnBoot = checked))
        }
    }

    private fun syncAllTogglesFromSettings() {
        suppressingToggleSync = true
        homeBinding.homeSwitchTheme.isChecked = settings.characterThemeEnabled
        homeBinding.homeSwitchSwing.isChecked = settings.swingOnRelease
        homeBinding.homeSwitchSound.isChecked = settings.soundEnabled
        settingsBinding.switchCharacterTheme.isChecked = settings.characterThemeEnabled
        settingsBinding.switchDeliverNotifs.isChecked = settings.spideyDeliversNotifs
        settingsBinding.switchHideNotifText.isChecked = settings.hideNotifText
        settingsBinding.switchSwing.isChecked = settings.swingOnRelease
        settingsBinding.switchShake.isChecked = settings.shakeReactionEnabled
        settingsBinding.switchSound.isChecked = settings.soundEnabled
        settingsBinding.switchPerchRows.isChecked = settings.perchOnAppRows
        settingsBinding.switchProximity.isChecked = settings.allowProximityFight
        settingsBinding.switchClimb.isChecked = settings.allowClimbing
        settingsBinding.switchGravity.isChecked = settings.allowGravityFling
        settingsBinding.switchSpecial.isChecked = settings.allowSleepAndSpecial
        settingsBinding.switchBatterySaver.isChecked = settings.batterySaverFps
        settingsBinding.switchHaptic.isChecked = settings.hapticFeedback
        settingsBinding.switchBoot.isChecked = settings.startOnBoot
        suppressingToggleSync = false
    }

    private fun toggleOverlayRunning() {
        if (PetOverlayService.isRunning) {
            PetOverlayService.stop(this)
            prefs.isServiceEnabled = false
            binding.root.postDelayed({ refreshPermissionAndToggleUI() }, 180)
        } else {
            if (!hasOverlayPermission()) {
                binding.mainPager.currentItem = 2
                openOverlayPermissionSettings()
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission()) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            PetOverlayService.start(this)
            binding.root.postDelayed({ refreshPermissionAndToggleUI() }, 240)
        }
    }

    private fun setCharacterThemeEnabled(enabled: Boolean) {
        updateSettings(settings.copy(characterThemeEnabled = enabled), reloadService = false)
        applyActiveTheme()
        syncAllTogglesFromSettings()
        if (!enabled) {
            Thread {
                val res = ThemeWallpaperHelper.restoreOriginalWallpaper(this)
                runOnUiThread {
                    val msg = when (res) {
                        ThemeWallpaperHelper.RestoreStatus.RESTORED_ORIGINAL -> "Original wallpaper restored!"
                        ThemeWallpaperHelper.RestoreStatus.CLEARED_DEFAULT -> "Theme off · wallpaper reset to default"
                        ThemeWallpaperHelper.RestoreStatus.NOT_APPLIED -> "Character theme turned OFF"
                        ThemeWallpaperHelper.RestoreStatus.NEEDS_MANUAL -> "Theme off · change wallpaper manually in phone settings"
                    }
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                }
            }.start()
        }
    }

    private fun applyActiveTheme() {
        val theme = if (settings.characterThemeEnabled) {
            ThemePackRegistry.forActiveSquad(settings.activeSpecies)
        } else {
            ThemePackRegistry.NEUTRAL
        }
        binding.themeBackdrop.applyTheme(theme)
        homeBinding.heroStageBackdrop.applyTheme(theme)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = theme.bgColor
        SoundEffects.enabled = settings.soundEnabled
        updateGreeting()
        updateHeroStageLabels()
        HeroVerseClockWidget.refreshAll(this)
    }

    private fun updateSettings(next: PetSettings, reloadService: Boolean = true) {
        val themeChanged = next.activeSpecies.firstOrNull() != settings.activeSpecies.firstOrNull()
        settings = next
        prefs.saveSettings(settings)
        homeBinding.petPreview.applySettings(settings)
        if (themeChanged) applyActiveTheme()
        if (reloadService) PetOverlayService.reload(this)
    }

    private fun hasOverlayPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)

    private fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun showManagePopupsDialog() {
        val priorityPkgs = listOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.instagram.android",
            "org.telegram.messenger",
            "com.snapchat.android",
            "com.google.android.apps.messaging",
            "com.facebook.orca",
            "com.google.android.gm",
            "com.twitter.android",
            "com.discord"
        )
        val installed = mutableListOf<Pair<String, String>>()
        val seen = mutableSetOf<String>()
        for (pkg in priorityPkgs) {
            try {
                val ai = packageManager.getApplicationInfo(pkg, 0)
                val label = packageManager.getApplicationLabel(ai).toString()
                installed.add(pkg to label)
                seen.add(pkg)
            } catch (_: Exception) {
            }
        }
        // Also append other installed user apps (sorted cleanly)
        try {
            val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val others = packageManager.queryIntentActivities(launchIntent, 0)
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == packageName || pkg in seen) return@mapNotNull null
                    val lbl = ri.loadLabel(packageManager)?.toString()?.trim().orEmpty()
                    if (lbl.isEmpty()) null else pkg to lbl
                }
                .distinctBy { it.first }
                .sortedBy { it.second.lowercase() }
                .take(25)
            installed.addAll(others)
        } catch (_: Exception) {
        }

        if (installed.isEmpty()) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
            return
        }

        val labels = installed.map { it.second }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.popup_picker_title)
            .setItems(labels) { _, which ->
                val (pkg, _) = installed[which]
                openAppNotificationSettings(pkg)
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openAppNotificationSettings(pkg: String) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
        }
        try {
            startActivity(intent)
            Toast.makeText(this, R.string.toast_hide_stock_hint, Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun openOverlayPermissionSettings() {
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }

    private fun refreshPermissionAndToggleUI() {
        val overlayGranted = hasOverlayPermission()
        settingsBinding.cardPermission.visibility = if (overlayGranted) View.GONE else View.VISIBLE

        val a11yOn = IconBoundsRepository.isServiceConnected
        val iconCount = IconBoundsRepository.icons.size
        homeBinding.tvIconHelperBanner.visibility = if (a11yOn) View.GONE else View.VISIBLE
        if (a11yOn) {
            settingsBinding.tvA11yDesc.text = if (iconCount > 0) {
                getString(R.string.a11y_card_on, iconCount)
            } else {
                getString(R.string.a11y_card_on_waiting)
            }
            settingsBinding.btnSetupA11y.text = getString(R.string.a11y_btn_on)
            settingsBinding.btnSetupA11y.setBackgroundResource(R.drawable.bg_cta_emerald)
            settingsBinding.btnSetupA11y.setTextColor(Color.parseColor("#022C22"))
        } else {
            settingsBinding.tvA11yDesc.text = getString(R.string.a11y_card_off)
            settingsBinding.btnSetupA11y.text = getString(R.string.a11y_btn_setup)
            settingsBinding.btnSetupA11y.setBackgroundResource(R.drawable.bg_cta_secondary_glass)
            settingsBinding.btnSetupA11y.setTextColor(Color.WHITE)
        }

        val running = PetOverlayService.isRunning
        homeBinding.tvPrimaryCta.text = getString(if (running) R.string.btn_stop_pets else R.string.btn_start_pets)

        val notifOn = NotifQueueRepository.isListenerConnected
        settingsBinding.tvNotifAccessDesc.setText(if (notifOn) R.string.notif_card_desc_on else R.string.notif_card_desc_off)
        settingsBinding.btnSetupNotifListener.setText(if (notifOn) R.string.a11y_btn_on else R.string.a11y_btn_setup)
        settingsBinding.btnSetupNotifListener.setBackgroundResource(if (notifOn) R.drawable.bg_cta_emerald else R.drawable.bg_cta_secondary_glass)
        settingsBinding.btnSetupNotifListener.setTextColor(if (notifOn) Color.parseColor("#022C22") else Color.WHITE)
        binding.tvStatusChip.text = getString(if (running) R.string.status_active else R.string.status_idle)
        binding.tvStatusChip.setTextColor(
            ContextCompat.getColor(this, if (running) R.color.status_on else R.color.text_secondary)
        )
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
