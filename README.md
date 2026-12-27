# Hero Verse

An Android screen-companion & character theme app built with native Kotlin, Material 3 ViewBinding, and lightweight transparent WebP sprite animation. Chibi heroes live right over your home screen and apps—crawling across icons, swinging on webs, reacting to phone events, delivering notifications with a Spider-Sense drop, and clashing in Thor vs Thanos storm battles.

---

## Key Features

- **Character Theme System (`CharacterTheme`)**
  - Each hero defines its own color palette, minimal backdrop style, widget styling, movement style, sound cues, and phone-event reactions.
  - Toggle the inbuilt character theme ON/OFF anytime (enabled by default for Spider-Man).
- **Spider-Man (Black Hoodie Edition)**
  - **Athletic wall/icon crawl:** 2-frame alternating crouched crawl (`crawl_a.webp` / `crawl_b.webp`) across detected home-screen app icons.
  - **Hide behind app icons:** Tap Spider-Man on the home screen to duck behind the nearest real icon (`clipOutRect`), peek with a `LURK` badge, and crawl back out.
  - **Pendulum web swing:** Release after dragging to shoot a web to the top of the screen and swing smoothly with damping physics.
  - **Spider-Sense Notification Drop:** When a new notification arrives (`NotificationListenerService`), a compact frosted-glass pill bar triggers a yellow Spider-Sense lightning tingle, then a tiny upside-down Spidey rappels down on a glowing white web line. Respects privacy hide-text setting, call/DND quiet mode, and queues up to 3 notifications (`+N` badge).
  - **Phone Event Reactions & Comic Badges:** Reacts to unlock, notification, incoming call, charging, battery low, music playback, shake, and tap gestures with procedural comic stickers (`LURK`, `LOL`, `HI`, `GG`, `ZZZ`, anger vein, sparkles).
  - **Home-Screen Icon Frames:** Optional non-touchable rounded-square comic frames drawn around detected home-screen app icons (auto-hides inside apps).
- **Study Spidey (Focus Mode)**
  - Distraction-free web-hammock reading companion with a built-in Pomodoro timer (`15/3`, `25/5`, `45/10`), gentle hammock sway, and calm break poses.
- **Live Charging Mode**
  - Automatically reacts when plugged in with swinging/hammock/juice/thumbs-up animations, energy pulses sliding down web silk, and a compact battery pill.
- **Thor & Thanos**
  - Roam independently, perch on app-icon rows, charge with tap haptics/aura, and unleash a 12-frame Thor vs Thanos storm battle with floating clouds, lightning bolts, and shockwaves.
- **Lightweight & Smooth**
  - All 130 sprites live as optimized transparent WebPs (`~1.12 MB` total in `app/src/main/assets/`).
  - Lazy background sprite loading, adaptive 60/30/15 FPS Choreographer loop, zero heavy game engine, R8 minification & resource shrinking (`~3.0 MB` release APK).
- **Synthesized Sound Effects (`SoundEffects`)**
  - On-device procedural audio cues (`thwip`, `ting`, pop, battle cues) routed via `USAGE_GAME` (`44.1 kHz`) so they play cleanly even on vibrate mode.
- **Premium Glassmorphism UI & Onboarding**
  - 3-slide onboarding flow, frosted dark-navy glass cards, gradient pill CTAs with spring press & shimmer, clock widget, edge-to-edge `WindowInsetsCompat` padding, and optional clean minimal wallpaper generator (no baked-in character image).

---

## Tech Stack

- **Language:** Kotlin (`JVM 17`)
- **UI:** Android Views, ViewBinding, Material 3, `ViewPager2`, `ConstraintLayout`
- **Overlay & System APIs:** `WindowManager` foreground service (`stopWithTask="false"` + `AlarmManager` restart), `NotificationListenerService`, opt-in `AccessibilityService` (icon bounds), `AppWidgetProvider`, `AudioTrack`, `Choreographer`
- **SDK Targets:** `minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`
- **Version:** `1.1.0` (`versionCode = 2`)
- **Package ID:** `com.roamies.screenpets`

---

## Project Structure

```text
app/src/main/
├── assets/sprites/                  # Optimized transparent WebP sprites (~1.12 MB)
├── java/com/roamies/screenpets/
│   ├── data/                        # PetModels, PetPreferences
│   ├── engine/                      # PetActor, MascotRenderer, SpriteLibrary,
│   │                                # FightDirector, StormVfxEngine, ShakeDetector
│   ├── service/                     # PetOverlayService, HeroNotifListenerService,
│   │                                # NotifDeliveryView, NotifQueueRepository,
│   │                                # IconBoundsAccessibilityService, BootReceiver
│   ├── theme/                       # CharacterTheme, SoundEffects, ThemeBackdropView,
│   │                                # HeroStageBackdropView, ThemeWallpaperHelper
│   ├── ui/                          # MainActivity, OnboardingActivity, MotionFx,
│   │                                # PetPreviewView, PetThumbnailView
│   └── widget/                      # HeroVerseClockWidget
└── res/                             # Layouts, drawables, adaptive launcher icon, values
```

---

## Permissions & Privacy

All processing happens strictly on-device with zero network tracking or cloud uploads:

- **Display over other apps (`SYSTEM_ALERT_WINDOW`):** Renders the floating hero companion and compact notification drop.
- **Notification Access (`NotificationListenerService`, optional):** Enables the Spider-Sense web-drop notification preview. Notifications are never auto-dismissed or uploaded, and message body text can be hidden in Settings.
- **Accessibility Service (`IconBoundsAccessibilityService`, optional):** Detects home-screen icon bounding rectangles on-device so heroes can crawl across and hide behind real icons. On Android 13+, sideloaded APKs require enabling *Allow restricted settings* in App Info first.
- **Platform Note:** Default Android launchers do not allow third-party apps to replace other apps' inner icon artwork directly; the optional icon-frame toggle renders lightweight themed borders over detected home-screen icons instead.

---

## Build Instructions

1. Install **Android Studio** (or **JDK 17** + **Android SDK 36** + **Gradle 8.14+**).
2. Open the project folder in Android Studio, or build from the command line:

```bash
gradle assembleRelease
```

3. The release APK is output to:

```text
app/build/outputs/apk/release/app-release.apk
```

4. Install via ADB:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

> Note: Raw unpacked PNG source packs and build artifacts are excluded via `.gitignore`. All runtime WebP sprites required to build and run the app are already included under `app/src/main/assets/sprites/`.
