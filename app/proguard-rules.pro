-keep class io.github.offlineglass.hook.HookEntry { *; }
-keep class !io.github.offlineglass.hook.adapters.systemui.**,!io.github.offlineglass.hook.adapters.bilibili_island.**,io.github.offlineglass.hook.** { *; }
-keep class io.github.offlineglass.config.SettingsProvider { *; }
-keepattributes *Annotation*
-keep class io.github.offlineglass.hook.ModernHookEntry { public <init>(); *; }

-keep class io.github.offlineglass.hook.adapters.mi_home.HomeRootHost { public static void main(java.lang.String[]); }

# Honor native glass SDK (vendored from LXgssy/honor-glass-sdk)
-keep class io.github.offlineglass.honorglass.** { *; }
-keep class com.themekit.honorglasstest.** { *; }
-keep class com.hihonor.** { *; }
-keep class androidx.core.graphics.d0 { *; }
-keep class androidx.core.graphics.f0 { *; }
-keep class androidx.core.graphics.g { *; }
-keep class androidx.core.graphics.i { *; }
-keep class androidx.core.graphics.q { *; }
-keep class androidx.core.graphics.s { *; }
-keep class androidx.dynamicanimation.animation.** { *; }
-dontwarn com.hihonor.**
-dontwarn com.themekit.honorglasstest.**
