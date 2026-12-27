# Hero Verse release R8 optimization & keep rules

# Keep entry-point Android components instantiated by system/manifest
-keep class com.roamies.screenpets.ui.MainActivity { *; }
-keep class com.roamies.screenpets.ui.OnboardingActivity { *; }
-keep class com.roamies.screenpets.service.PetOverlayService { *; }
-keep class com.roamies.screenpets.service.BootReceiver { *; }
-keep class com.roamies.screenpets.service.HeroNotifListenerService { *; }
-keep class com.roamies.screenpets.service.IconBoundsAccessibilityService { *; }
-keep class com.roamies.screenpets.widget.HeroVerseClockWidget { *; }

# Keep custom views inflated from XML layouts
-keep public class com.roamies.screenpets.theme.ThemeBackdropView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keep public class com.roamies.screenpets.theme.HeroStageBackdropView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keep public class com.roamies.screenpets.ui.PetPreviewView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keep public class com.roamies.screenpets.ui.PetThumbnailView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# Preserve enum values() / valueOf() for safe SharedPreferences serialization
-keepclassmembers enum com.roamies.screenpets.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Strip verbose/debug/info logs from release binary for smoother & leaner execution
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
