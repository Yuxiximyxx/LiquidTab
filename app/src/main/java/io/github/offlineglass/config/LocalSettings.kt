package io.github.offlineglass.config

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import io.github.offlineglass.targets.AppCatalog

enum class UiMode(val value: String) {
    MIUIX("miuix"),
    MATERIAL("material");

    companion object {
        fun fromValue(value: String?): UiMode = if (value == MATERIAL.value) MATERIAL else MIUIX
    }
}

data class ManagerSettings(
    val uiMode: UiMode,
    val dynamicColor: Boolean,
    val liquidGlassEnabled: Boolean,
    val honorGlassEnabled: Boolean = true,
    val bottomGradientBlurEnabled: Boolean,
    val solidBarEnabled: Boolean,
    val outlineEnabled: Boolean,
    val glass: GlassConfig,
    val appEnabled: Map<String, Boolean>,
    val installedPackages: Set<String>,
    val installedVersions: Map<String, String> = emptyMap(),
    val appConfigs: Map<String, GlassConfig>,
    val appOverrides: Set<String>,
    val lastActivePackage: String?,
    val lastActiveTime: Long,
    val appEntryLabels: Map<String, List<String>> = emptyMap(),
    val language: ManagerLanguage = ManagerLanguage.CHINESE,
    val douyinTopChannels: List<DouyinTopChannel> = emptyList(),
    val tiktokTopChannels: List<io.github.offlineglass.config.TikTokTopChannel> = emptyList(),
) {
    /** Manager controls follow the liquid-glass switch, never a second saved flag. */
    val iosStyle: Boolean get() = liquidGlassEnabled
    val frostedGlassEnabled: Boolean
        get() = GlassMaterialMode.resolve(solidBarEnabled, liquidGlassEnabled, glass.blurRadius) == GlassMaterialMode.FROSTED
}

object LocalSettings {
    private const val PREFS = "offline_glass"
    private const val GLOBAL = "glass_"
    private const val PREVIOUS_LIQUID_GLASS = "previous_liquid_glass_enabled"
    private const val FORMAL_DEFAULTS_V1 = "formal_defaults_v1"
    private const val GLOBAL_DEFAULTS_V2 = "global_defaults_v2"

    private fun prefs(context: Context): SharedPreferences {
        // directBootAware lets the provider start while the user is still
        // locked, in which case its context points at device-protected
        // storage (DE) — a separate offline_glass.xml from the one the
        // manager UI writes (CE). Once unlocked, always resolve to the
        // credential-protected context so provider reads and UI writes hit
        // the same file; before unlock, CE is unreadable so fall back to DE.
        val ctx = if (!context.isDeviceProtectedStorage) {
            context
        } else {
            val unlocked = runCatching {
                context.getSystemService(android.os.UserManager::class.java)?.isUserUnlocked
            }.getOrNull()
            if (unlocked == true) {
                runCatching {
                    context.createPackageContext(context.packageName, 0)
                }.getOrDefault(context)
            } else {
                context
            }
        }
        // Modern service exports an atomic mirror; never use deprecated world-readable files.
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        SharedPreferenceMigration.importLatest(ctx, prefs, PREFS)
        // Cold-start migration: copy existing settings from device-protected
        // storage (where earlier versions wrote) to the default credential-
        // protected storage that XSharedPreferences reads from, so the hook
        // code in target processes always sees the latest values.
        if (!ctx.isDeviceProtectedStorage && !prefs.contains("_migrated_from_de")) {
            val de = context.createDeviceProtectedStorageContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (de.all.isNotEmpty()) {
                prefs.edit().apply {
                    de.all.forEach { (k, v) ->
                        // Existing CE values are the user's current settings,
                        // not a destination to overwrite with an old DE copy.
                        if (prefs.contains(k)) return@forEach
                        when (v) {
                            is String -> putString(k, v)
                            is Boolean -> putBoolean(k, v)
                            is Int -> putInt(k, v)
                            is Long -> putLong(k, v)
                            is Float -> putFloat(k, v)
                            is Set<*> -> @Suppress("UNCHECKED_CAST") putStringSet(k, v as Set<String>)
                        }
                    }
                    putBoolean("_migrated_from_de", true)
                    apply()
                }
            } else {
                prefs.edit().putBoolean("_migrated_from_de", true).apply()
            }
        }
        // Undo the temporary blur-only migration once for affected installs.
        // New installs use the optical default; later manual choices still win.
        if (prefs.getBoolean("blur_only_debug_defaults_20261001", false) &&
            !prefs.getBoolean("liquid_glass_defaults_restored_20261001", false)) {
            prefs.edit()
                .putBoolean(ConfigContract.KEY_LIQUID_GLASS_ENABLED, true)
                .putBoolean("liquid_glass_defaults_restored_20261001", true)
                .commit()
        }
        return prefs
    }

    internal fun exportPreferences(context: Context): SharedPreferences = prefs(context)

    fun snapshot(context: Context, knownInstalledPackages: Set<String>? = null, knownVersions: Map<String, String>? = null): ManagerSettings {
        val p = prefs(context)
        val liquidGlassEnabled = p.getBoolean(ConfigContract.KEY_LIQUID_GLASS_ENABLED, true)
        val honorGlassEnabled = p.getBoolean(ConfigContract.KEY_HONOR_GLASS_ENABLED, true)
        val solidBarEnabled = p.getBoolean(ConfigContract.KEY_SOLID_BAR_ENABLED, false)
        val rawGlobal = readConfig(p, GLOBAL, GlassConfig())
        val outlineEnabled = (liquidGlassEnabled && !solidBarEnabled && rawGlobal.glassmioEnabled) ||
            p.getBoolean(ConfigContract.KEY_OUTLINE_ENABLED, true)
        val global = rawGlobal.normalized().copy(
            classicNavigation = rawGlobal.classicNavigation,
            liquidGlassEnabled = liquidGlassEnabled,
            honorGlassEnabled = honorGlassEnabled,
            solidBarEnabled = solidBarEnabled,
            outlineEnabled = outlineEnabled,
        )
        val apps = AppCatalog.targets.associate { target ->
            target.packageName to p.getBoolean("app_${target.packageName}", true)
        }
        val versions = mutableMapOf<String, String>()
        val installedPackages = knownInstalledPackages ?: AppCatalog.targets.mapNotNullTo(linkedSetOf()) { target ->
            val pkg = target.packageName
            val info = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.getOrNull()
                ?: return@mapNotNullTo null
            info.versionName?.trim()?.takeIf { it.isNotEmpty() }?.let { versions[pkg] = it }
            pkg
        }
        val overrides = AppCatalog.targets.mapNotNullTo(linkedSetOf()) { target ->
            target.packageName.takeIf { p.getBoolean(overrideKey(it), false) }
        }
        val configs = AppCatalog.targets.associate { target ->
            val enabled = apps[target.packageName] != false
            val defaults = defaultsFor(target.packageName, global)
            val value = if (target.packageName in overrides) {
                readConfig(p, appPrefix(target.packageName), defaults)
            } else {
                defaults
            }
            target.packageName to value.copy(
                enabled = enabled,
                blurRadius = global.blurRadius,
                cornerRadiusPercent = 50f,
                cornerSmoothing = global.cornerSmoothing,
                barHeight = global.barHeight,
                glasmioBarHeight = global.glasmioBarHeight,
                glasmioTransparency = global.glasmioTransparency,
                glasmioDiffusionFill = global.glasmioDiffusionFill,
                glasmioBlendWeight = global.glasmioBlendWeight,
                glasmioDarkRollOff = global.glasmioDarkRollOff,
                glasmioBlurRadius = global.glasmioBlurRadius,
                fullBarSideMarginPercent = global.fullBarSideMarginPercent,
                bottomBarMarginPercent = global.bottomBarMarginPercent,
                feedScrollCollapse = global.feedScrollCollapse,
                lightAlpha = global.lightAlpha,
                darkAlpha = global.darkAlpha,
                darkBarHighlightStrength = global.darkBarHighlightStrength,
                highlightTransparency = global.highlightTransparency,
                honorGlassEnabled = honorGlassEnabled,
            ).normalized(target.packageName)
        }
        return ManagerSettings(
            language = ManagerLanguage.fromValue(p.getString(ConfigContract.KEY_MANAGER_LANGUAGE, "zh")),
            uiMode = UiMode.fromValue(p.getString("ui_mode", UiMode.MIUIX.value)),
            dynamicColor = p.getBoolean("dynamic_color", false),
            liquidGlassEnabled = liquidGlassEnabled,
            honorGlassEnabled = honorGlassEnabled,
            solidBarEnabled = solidBarEnabled,
            outlineEnabled = outlineEnabled,
            bottomGradientBlurEnabled = global.bottomGradientBlurEnabled,
            glass = global,
            appEnabled = apps,
            installedPackages = installedPackages,
            installedVersions = knownVersions ?: versions,
            appConfigs = configs,
            appOverrides = overrides,
            lastActivePackage = p.getString(ConfigContract.KEY_LAST_ACTIVE_PACKAGE, null),
            lastActiveTime = p.getLong(ConfigContract.KEY_LAST_ACTIVE_TIME, 0L),
            appEntryLabels = AppCatalog.targets.associate { target ->
                target.packageName to runCatching {
                    val array = org.json.JSONArray(p.getString("navigation_labels_${target.packageName}", "[]"))
                    List(array.length()) { array.getString(it) }
                }.getOrDefault(emptyList())
            },
            douyinTopChannels = DouyinTopChannels.decode(p.getString(ConfigContract.KEY_DOUYIN_TOP_TABS, "[]").orEmpty()),
            tiktokTopChannels = io.github.offlineglass.config.TikTokTopChannels.decode(p.getString(ConfigContract.KEY_TIKTOK_TOP_CHANNELS, "[]").orEmpty()),
        )
    }

    fun configFor(context: Context, packageName: String): GlassConfig {
        val p = prefs(context)
        val canonicalPackage = AppCatalog.forPackage(packageName)?.packageName ?: packageName
        val liquidGlassEnabled = p.getBoolean(ConfigContract.KEY_LIQUID_GLASS_ENABLED, true)
        val honorGlassEnabled = p.getBoolean(ConfigContract.KEY_HONOR_GLASS_ENABLED, true)
        val solidBarEnabled = p.getBoolean(ConfigContract.KEY_SOLID_BAR_ENABLED, false)
        val outlineEnabled = p.getBoolean(ConfigContract.KEY_OUTLINE_ENABLED, true)
        val global = readConfig(p, GLOBAL, GlassConfig()).copy(
            classicNavigation = readConfig(p, GLOBAL, GlassConfig()).classicNavigation,
            liquidGlassEnabled = liquidGlassEnabled,
            honorGlassEnabled = honorGlassEnabled,
            solidBarEnabled = solidBarEnabled,
            outlineEnabled = outlineEnabled,
        )
        val defaults = defaultsFor(packageName, global)
        val config = if (p.getBoolean(overrideKey(canonicalPackage), false)) {
            readConfig(p, appPrefix(canonicalPackage), defaults)
        } else {
            defaults
        }
        return config.copy(
            enabled = p.getBoolean("app_$canonicalPackage", true),
            blurRadius = global.blurRadius,
            cornerRadiusPercent = 50f,
            cornerSmoothing = global.cornerSmoothing,
            glassmioEnabled = global.glassmioEnabled && global.liquidGlassEnabled && !global.solidBarEnabled,
            barHeight = if (global.glassmioEnabled && global.liquidGlassEnabled && !global.solidBarEnabled)
                global.glasmioBarHeight else global.barHeight,
            glasmioBarHeight = global.glasmioBarHeight,
            glasmioTransparency = global.glasmioTransparency,
            glasmioDiffusionFill = global.glasmioDiffusionFill,
            glasmioBlendWeight = global.glasmioBlendWeight,
            glasmioDarkRollOff = global.glasmioDarkRollOff,
            glasmioBlurRadius = global.glasmioBlurRadius,
            fullBarSideMarginPercent = global.fullBarSideMarginPercent,
            bottomBarMarginPercent = global.bottomBarMarginPercent,
            feedScrollCollapse = global.feedScrollCollapse,
            lightAlpha = global.lightAlpha,
            darkAlpha = global.darkAlpha,
            darkBarHighlightStrength = global.darkBarHighlightStrength,
            highlightTransparency = global.highlightTransparency,
            liquidGlassEnabled = liquidGlassEnabled,
            honorGlassEnabled = honorGlassEnabled,
            solidBarEnabled = solidBarEnabled,
            outlineEnabled = outlineEnabled,
        ).normalized(canonicalPackage)
    }

    fun setUiMode(context: Context, value: UiMode) = edit(context) { putString("ui_mode", value.value) }
    @Synchronized
    fun setLanguage(context: Context, value: ManagerLanguage) {
        // Publish the selected module language as part of the normal versioned
        // config so adapter-painted labels update in already-running targets.
        edit(context) {
            putString(ConfigContract.KEY_MANAGER_LANGUAGE, value.value)
            putBoolean(GLOBAL + ConfigContract.KEY_MANAGER_ENGLISH_LABELS, value == ManagerLanguage.ENGLISH)
        }
    }
    fun setDynamicColor(context: Context, value: Boolean) = edit(context) { putBoolean("dynamic_color", value) }
    fun setLiquidGlassEnabled(context: Context, value: Boolean, glassmio: Boolean = false) =
        edit(context) {
            putBoolean(ConfigContract.KEY_GLASSMIO, value && glassmio)
            if (value) putBoolean(ConfigContract.KEY_SOLID_BAR_ENABLED, false)
            putBoolean(ConfigContract.KEY_LIQUID_GLASS_ENABLED, value)
        }

    fun setHonorGlassEnabled(context: Context, value: Boolean) =
        edit(context) { putBoolean(ConfigContract.KEY_HONOR_GLASS_ENABLED, value) }

    /**
     * 一键写入荣耀官方标准到全局配置并广播至全部适配应用。
     * 不清空任何单应用覆盖（appcfg_<pkg>_override），单应用已有微调保持不变且仍可继续微调。
     */
    fun applyHonorStandard(context: Context) {
        val p = prefs(context)
        val currentGlobal = readConfig(p, GLOBAL, GlassConfig())
        val updated = HonorStandardPreset.applyTo(currentGlobal).normalized()
        edit(context) {
            putBoolean(ConfigContract.KEY_HONOR_GLASS_ENABLED, HonorStandardPreset.HONOR_GLASS_ENABLED)
            putBoolean(ConfigContract.KEY_LIQUID_GLASS_ENABLED, HonorStandardPreset.LIQUID_GLASS_ENABLED)
            putBoolean(ConfigContract.KEY_GLASSMIO, HonorStandardPreset.GLASSMIO_ENABLED)
            putBoolean(ConfigContract.KEY_SOLID_BAR_ENABLED, HonorStandardPreset.SOLID_BAR_ENABLED)
            putBoolean(ConfigContract.KEY_OUTLINE_ENABLED, HonorStandardPreset.OUTLINE_ENABLED)
            writeConfig(GLOBAL, updated)
        }
    }

    fun setFrostedGlassEnabled(context: Context, value: Boolean) {
        val p = prefs(context)
        edit(context) {
            putBoolean(ConfigContract.KEY_GLASSMIO, false)
            putBoolean(ConfigContract.KEY_SOLID_BAR_ENABLED, false)
            putBoolean(ConfigContract.KEY_LIQUID_GLASS_ENABLED, !value)
            if (value && p.getFloat(GLOBAL + ConfigContract.KEY_BLUR_RADIUS, 0f) == 0f) {
                putFloat(GLOBAL + ConfigContract.KEY_BLUR_RADIUS, 4f)
            }
        }
    }

    /** Applies the public 1.0 defaults once, including when upgrading from a debug build. */
    fun applyFormalDefaultsOnce(context: Context) {
        val p = prefs(context)
        val edit = p.edit()
        var changed = false
        if (!p.getBoolean("douyin_apk_top_defaults_20261024", false)) {
            edit.putBoolean("douyin_apk_top_defaults_20261024", true)
                .putString(appPrefix("com.ss.android.ugc.aweme") + ConfigContract.KEY_DOUYIN_PINNED_TABS,
                    DouyinTopChannels.DEFAULT_PINS)
            changed = true
        }
        if (!p.getBoolean(FORMAL_DEFAULTS_V1, false)) {
            edit.putBoolean(FORMAL_DEFAULTS_V1, true)
            if (!p.contains(ConfigContract.KEY_LIQUID_GLASS_ENABLED) &&
                !p.contains(ConfigContract.KEY_SOLID_BAR_ENABLED) &&
                !p.contains(ConfigContract.KEY_GLASSMIO)) {
                edit.putBoolean(ConfigContract.KEY_LIQUID_GLASS_ENABLED, true)
                    .putBoolean(ConfigContract.KEY_GLASSMIO, true)
                    .putBoolean(ConfigContract.KEY_SOLID_BAR_ENABLED, false)
            }
            if (!p.contains(ConfigContract.KEY_OUTLINE_ENABLED)) {
                edit.putBoolean(ConfigContract.KEY_OUTLINE_ENABLED, true)
            }
            changed = true
        }
        if (!p.getBoolean(GLOBAL_DEFAULTS_V2, false)) {
            edit.putBoolean(GLOBAL_DEFAULTS_V2, true)
                .putFloat(GLOBAL + ConfigContract.KEY_BLUR_RADIUS,
                    p.getFloat(GLOBAL + ConfigContract.KEY_BLUR_RADIUS, 0f))
                .putFloat(GLOBAL + ConfigContract.KEY_CORNER_RADIUS_PERCENT, 50f)
                .putFloat(GLOBAL + ConfigContract.KEY_CORNER_SMOOTHING, -1f)
                .putFloat(GLOBAL + ConfigContract.KEY_BAR_HEIGHT, 56f)
            changed = true
        }
        if (!p.getBoolean("manager_defaults_20261002", false)) {
            edit.putBoolean("manager_defaults_20261002", true)
                .putFloat(GLOBAL + ConfigContract.KEY_DARK_BAR_HIGHLIGHT_STRENGTH, 0.5f)
                .putFloat(GLOBAL + ConfigContract.KEY_HIGHLIGHT_TRANSPARENCY, 0f)
            changed = true
        }
        // A first launch must export a versioned snapshot before any manual toggle.
        if (changed || !p.contains("revision")) {
            edit.putLong("revision", maxOf(System.currentTimeMillis(), p.getLong("revision", 0L) + 1L))
            check(edit.commit()) { "Initial settings export failed" }
        }
        synchronized(this) { ModernSettingsBridge.publish(p) }
    }

    fun setSolidBarEnabled(context: Context, value: Boolean) {
        val p = prefs(context)
        val previousLiquid = p.getBoolean(ConfigContract.KEY_LIQUID_GLASS_ENABLED, true)
        edit(context) {
            putBoolean(ConfigContract.KEY_GLASSMIO, false)
            putBoolean(ConfigContract.KEY_SOLID_BAR_ENABLED, value)
            if (value) {
                putBoolean(PREVIOUS_LIQUID_GLASS, previousLiquid)
                putBoolean(ConfigContract.KEY_LIQUID_GLASS_ENABLED, false)
            } else {
                putBoolean(
                    ConfigContract.KEY_LIQUID_GLASS_ENABLED,
                    p.getBoolean(PREVIOUS_LIQUID_GLASS, true),
                )
            }
        }
    }
    fun setOutlineEnabled(context: Context, value: Boolean) =
        edit(context) { putBoolean(ConfigContract.KEY_OUTLINE_ENABLED, value) }
    fun setAppEnabled(context: Context, packageName: String, value: Boolean) =
        edit(context) { putBoolean("app_$packageName", value) }

    fun setGlassConfig(context: Context, value: GlassConfig) {
        android.util.Log.i(
            "LiquidTabUI",
            "setGlassConfig pkg=${context.packageName} blur=${value.blurRadius}",
        )
        edit(context) {
            writeConfig(GLOBAL, value.normalized())
        }
    }

    fun setAppConfig(context: Context, packageName: String, value: GlassConfig, spotifyNativeOrigin: Boolean = false) = edit(context) {
        if (packageName == "com.netease.cloudmusic") {
            val changed = (configFor(context, packageName).hiddenMask xor value.hiddenMask) and 6
            if (changed != 0) putInt(NETEASE_PENDING, prefs(context).getInt(NETEASE_PENDING, 0) or changed)
        }
        if (packageName == "com.spotify.music") {
            val old = configFor(context, packageName)
            putBoolean(appPrefix(packageName) + ConfigContract.KEY_SPOTIFY_CREATE_COMMAND,
                !spotifyNativeOrigin && (old.spotifyCreateCommand || ((old.hiddenMask xor value.hiddenMask) and 16 != 0)))
        }
        putBoolean(overrideKey(packageName), true)
        writeConfig(appPrefix(packageName), value.normalized(packageName))
    }

    fun clearAppConfig(context: Context, packageName: String) = edit(context) {
        if (packageName == "com.netease.cloudmusic") remove(NETEASE_PENDING)
        putBoolean(overrideKey(packageName), false)
    }

    private const val NETEASE_PENDING = "netease_pending_tabs"

    // A native observation acknowledges only edits already reflected in the real row.
    @Synchronized
    internal fun reconcileNeteaseTabs(context: Context, observed: Int): android.os.Bundle {
        val pkg = "com.netease.cloudmusic"
        val current = configFor(context, pkg)
        val pending = prefs(context).getInt(NETEASE_PENDING, 0)
        val remaining = pending and (current.hiddenMask xor observed) and 6
        val next = (current.hiddenMask and 6.inv()) or (observed and 6 and pending.inv()) or
            (current.hiddenMask and pending)
        if (pending != remaining || next != current.hiddenMask) edit(context) {
            putInt(NETEASE_PENDING, remaining)
            if (!prefs(context).getBoolean(overrideKey(pkg), false)) {
                putBoolean(overrideKey(pkg), true)
            }
            putInt(appPrefix(pkg) + ConfigContract.KEY_HIDDEN_MASK, next)
        }
        return android.os.Bundle().apply {
            putInt("pending", remaining)
            putInt(ConfigContract.KEY_HIDDEN_MASK, next and 6)
        }
    }

    /** Publishes the current complete configuration as one apply revision. */
    fun applyChanges(context: Context) = edit(context) { }

    fun reportActive(context: Context, packageName: String) = edit(context) {
        putString(ConfigContract.KEY_LAST_ACTIVE_PACKAGE, packageName)
        putLong(ConfigContract.KEY_LAST_ACTIVE_TIME, System.currentTimeMillis())
    }

    private fun readConfig(p: SharedPreferences, prefix: String, defaults: GlassConfig): GlassConfig = GlassConfig(
        postureEffectsEnabled = p.getBoolean(GLOBAL + ConfigContract.KEY_POSTURE_EFFECTS, false),
        indicatorInteractionLightEnabled = p.getBoolean(GLOBAL + ConfigContract.KEY_INDICATOR_INTERACTION_LIGHT, true),
        simplifyTabSwitch = p.getBoolean(GLOBAL + ConfigContract.KEY_SIMPLIFY_TAB_SWITCH, true),
        liquidViscosity = p.getFloat(GLOBAL + ConfigContract.KEY_LIQUID_VISCOSITY, 25f),
        refractionStrength = p.getFloat(GLOBAL + ConfigContract.KEY_REFRACTION_STRENGTH, 100f),
        flowHorizontalStrength = p.getFloat(GLOBAL + ConfigContract.KEY_FLOW_HORIZONTAL, 100f),
        flowVerticalStrength = p.getFloat(GLOBAL + ConfigContract.KEY_FLOW_VERTICAL, 100f),
        classicNavigation = false, // Bottom spacing is now controlled solely by the margin slider.
        bottomBarIconOnly = p.getBoolean(GLOBAL + ConfigContract.KEY_BOTTOM_BAR_ICON_ONLY, true),
        topGradientBlurEnabled = p.getBoolean(GLOBAL + ConfigContract.KEY_TOP_GRADIENT_BLUR_ENABLED, false),
        enabled = defaults.enabled,
        themeMode = p.getInt(prefix + ConfigContract.KEY_THEME_MODE, defaults.themeMode),
        tabWidth = p.getFloat(prefix + ConfigContract.KEY_TAB_WIDTH, defaults.tabWidth),
        bottomPadding = p.getFloat(prefix + ConfigContract.KEY_BOTTOM_PADDING, defaults.bottomPadding),
        blurRadius = p.getFloat(prefix + ConfigContract.KEY_BLUR_RADIUS, defaults.blurRadius),
        cornerRadiusPercent = p.getFloat(prefix + ConfigContract.KEY_CORNER_RADIUS_PERCENT, defaults.cornerRadiusPercent),
        cornerSmoothing = p.getFloat(prefix + ConfigContract.KEY_CORNER_SMOOTHING, defaults.cornerSmoothing),
        barHeight = p.getFloat(prefix + ConfigContract.KEY_BAR_HEIGHT, defaults.barHeight),
        glasmioBarHeight = p.getFloat(GLOBAL + ConfigContract.KEY_GLASMIO_BAR_HEIGHT, defaults.glasmioBarHeight),
        glasmioTransparency = p.getFloat(GLOBAL + ConfigContract.KEY_GLASMIO_TRANSPARENCY, defaults.glasmioTransparency),
        glasmioDiffusionFill = p.getFloat(GLOBAL + ConfigContract.KEY_GLASMIO_DIFFUSION_FILL, defaults.glasmioDiffusionFill),
        glasmioBlendWeight = p.getFloat(GLOBAL + ConfigContract.KEY_GLASMIO_BLEND_WEIGHT, defaults.glasmioBlendWeight),
        glasmioDarkRollOff = p.getFloat(GLOBAL + ConfigContract.KEY_GLASMIO_DARK_ROLL_OFF, defaults.glasmioDarkRollOff),
        glasmioBlurRadius = p.getFloat(GLOBAL + ConfigContract.KEY_GLASMIO_BLUR_RADIUS, defaults.glasmioBlurRadius),
        fullBarSideMarginPercent = p.getFloat(GLOBAL + ConfigContract.KEY_FULL_BAR_SIDE_MARGIN_PERCENT, 100f),
        bottomBarMarginPercent = p.getFloat(GLOBAL + ConfigContract.KEY_BOTTOM_BAR_MARGIN_PERCENT, 100f),
        lightAlpha = p.getFloat(prefix + ConfigContract.KEY_LIGHT_ALPHA, defaults.lightAlpha),
        darkAlpha = p.getFloat(prefix + ConfigContract.KEY_DARK_ALPHA, defaults.darkAlpha),
        darkBarHighlightStrength = p.getFloat(prefix + ConfigContract.KEY_DARK_BAR_HIGHLIGHT_STRENGTH, defaults.darkBarHighlightStrength),
        highlightTransparency = p.getFloat(prefix + ConfigContract.KEY_HIGHLIGHT_TRANSPARENCY, defaults.highlightTransparency),
        iconScale = p.getFloat(prefix + ConfigContract.KEY_ICON_SCALE, defaults.iconScale),
        textSize = p.getFloat(prefix + ConfigContract.KEY_TEXT_SIZE, defaults.textSize),
        iconOnly = p.getBoolean(prefix + ConfigContract.KEY_ICON_ONLY, defaults.iconOnly),
        entryOrder = p.getString(prefix + ConfigContract.KEY_ENTRY_ORDER, "").orEmpty(),
        hiddenMask = p.getInt(prefix + ConfigContract.KEY_HIDDEN_MASK, defaults.hiddenMask),
        detachedPublish = p.getBoolean(prefix + ConfigContract.KEY_DETACHED_PUBLISH, defaults.detachedPublish),
        meituanDetachedXiaotuan = p.getBoolean(prefix + ConfigContract.KEY_MEITUAN_DETACHED_XIAOTUAN, defaults.meituanDetachedXiaotuan),
        bilibiliInDetachedSearch = p.getBoolean(prefix + ConfigContract.KEY_BILIBILI_IN_DETACHED_SEARCH, defaults.bilibiliInDetachedSearch),
        bilibiliDetachedSearch = p.getBoolean(prefix + ConfigContract.KEY_BILIBILI_DETACHED_SEARCH, defaults.bilibiliDetachedSearch),
        bilibiliInVideoAmbient = p.getBoolean(prefix + ConfigContract.KEY_BILIBILI_IN_VIDEO_AMBIENT, defaults.bilibiliInVideoAmbient),
        bilibiliVideoAmbient = p.getBoolean(prefix + ConfigContract.KEY_BILIBILI_VIDEO_AMBIENT, defaults.bilibiliVideoAmbient),
        hongguoDetachedSearch = p.getBoolean(prefix + ConfigContract.KEY_HONGGUO_DETACHED_SEARCH, defaults.hongguoDetachedSearch),
        hongguoAutoCollapse = p.getBoolean(prefix + ConfigContract.KEY_HONGGUO_AUTO_COLLAPSE, defaults.hongguoAutoCollapse),
        hongguoCollapseSeconds = p.getInt(prefix + ConfigContract.KEY_HONGGUO_COLLAPSE_SECONDS, defaults.hongguoCollapseSeconds),
        douyinDetachedSearch = p.getBoolean(prefix + ConfigContract.KEY_DOUYIN_DETACHED_SEARCH, defaults.douyinDetachedSearch),
        tiktokDetachedSearch = p.getBoolean(prefix + ConfigContract.KEY_TIKTOK_DETACHED_SEARCH, defaults.tiktokDetachedSearch),
        xhsScrollCollapse = p.getBoolean(prefix + ConfigContract.KEY_XHS_SCROLL_COLLAPSE, defaults.xhsScrollCollapse),
        feedScrollCollapse = p.getBoolean(prefix + ConfigContract.KEY_FEED_SCROLL_COLLAPSE, defaults.feedScrollCollapse),
        douyinAutoCollapse = p.getBoolean(prefix + ConfigContract.KEY_DOUYIN_AUTO_COLLAPSE, defaults.douyinAutoCollapse),
        douyinCollapseSeconds = p.getInt(prefix + ConfigContract.KEY_DOUYIN_COLLAPSE_SECONDS, defaults.douyinCollapseSeconds),
        xhsDetachedSearch = p.getBoolean(prefix + ConfigContract.KEY_XHS_DETACHED_SEARCH, defaults.xhsDetachedSearch),
        weiboHomeTopBar = p.getBoolean(prefix + ConfigContract.KEY_WEIBO_HOME_TOP_BAR, defaults.weiboHomeTopBar),
        glassmioEnabled = p.getBoolean(ConfigContract.KEY_GLASSMIO, !p.contains(ConfigContract.KEY_LIQUID_GLASS_ENABLED)),
        managerLanguage = io.github.offlineglass.config.ManagerLanguage.fromValue(
            p.getString(ConfigContract.KEY_MANAGER_LANGUAGE, null)),
        managerEnglishNavigationLabels = if (prefix == GLOBAL)
            ManagerLanguage.fromValue(p.getString(ConfigContract.KEY_MANAGER_LANGUAGE, null)) == ManagerLanguage.ENGLISH
            else defaults.managerEnglishNavigationLabels,
        tiktokPinnedTabs = p.getString(prefix + ConfigContract.KEY_TIKTOK_PINNED_TABS, defaults.tiktokPinnedTabs).orEmpty(),
        douyinPinnedTabs = p.getString(prefix + ConfigContract.KEY_DOUYIN_PINNED_TABS, defaults.douyinPinnedTabs).orEmpty(),
        tiktokTallVideoFill = p.getBoolean(prefix + ConfigContract.KEY_TIKTOK_TALL_VIDEO_FILL, defaults.tiktokTallVideoFill),
        showPostButton = p.getBoolean(prefix + ConfigContract.KEY_SHOW_POST, defaults.showPostButton),
        customAccentEnabled = p.getBoolean(prefix + ConfigContract.KEY_CUSTOM_ACCENT_ENABLED, defaults.customAccentEnabled),
        customAccentColor = p.getInt(prefix + ConfigContract.KEY_CUSTOM_ACCENT_COLOR, defaults.customAccentColor),
        showChannel = p.getBoolean(prefix + ConfigContract.KEY_SHOW_CHANNEL, defaults.showChannel),
        backdropCapture = p.getBoolean(prefix + ConfigContract.KEY_BACKDROP_CAPTURE, defaults.backdropCapture),
        nativeBlur = p.getBoolean(prefix + ConfigContract.KEY_NATIVE_BLUR, defaults.nativeBlur),
        selectedAccent = p.getBoolean(prefix + ConfigContract.KEY_SELECTED_ACCENT, defaults.selectedAccent),
        spotifyBarOpacity = p.getFloat(prefix + ConfigContract.KEY_SPOTIFY_BAR_OPACITY, defaults.spotifyBarOpacity),
        shortVideoBarOpacity = p.getFloat(prefix + ConfigContract.KEY_SHORT_VIDEO_BAR_OPACITY, defaults.shortVideoBarOpacity),
        shortVideoBarCustom = p.getBoolean(prefix + ConfigContract.KEY_SHORT_VIDEO_BAR_CUSTOM, defaults.shortVideoBarCustom),
        spotifyProgressFill = p.getBoolean(prefix + ConfigContract.KEY_SPOTIFY_PROGRESS_FILL, defaults.spotifyProgressFill),
        wechatDetachedFoldButton = p.getBoolean(prefix + ConfigContract.KEY_WECHAT_DETACHED_FOLD_BUTTON, defaults.wechatDetachedFoldButton),
        wechatRebuildMenu = p.getBoolean(prefix + ConfigContract.KEY_WECHAT_REBUILD_MENU, defaults.wechatRebuildMenu),
        appleMusicClassicAccent = p.getBoolean(prefix + ConfigContract.KEY_APPLE_MUSIC_CLASSIC_ACCENT, defaults.appleMusicClassicAccent),
        xAutoHideBar = p.getBoolean(prefix + ConfigContract.KEY_X_AUTO_HIDE_BAR, defaults.xAutoHideBar),
        spotifyThreeTabFullWidth = p.getBoolean(prefix + ConfigContract.KEY_SPOTIFY_THREE_TAB_FULL_WIDTH, defaults.spotifyThreeTabFullWidth),
        spotifyPremiumAvailable = p.getBoolean(prefix + ConfigContract.KEY_SPOTIFY_PREMIUM_AVAILABLE, defaults.spotifyPremiumAvailable),
        spotifyCreateCommand = p.getBoolean(prefix + ConfigContract.KEY_SPOTIFY_CREATE_COMMAND, false),
        liquidGlassEnabled = defaults.liquidGlassEnabled,
        honorGlassEnabled = defaults.honorGlassEnabled,
        bottomGradientBlurEnabled = p.getBoolean(GLOBAL + ConfigContract.KEY_BOTTOM_GRADIENT_BLUR_ENABLED, false),
        solidBarEnabled = defaults.solidBarEnabled,
        outlineEnabled = defaults.outlineEnabled,
    ).normalized()

    private fun SharedPreferences.Editor.writeConfig(prefix: String, value: GlassConfig) {
        putBoolean(prefix + ConfigContract.KEY_POSTURE_EFFECTS, value.postureEffectsEnabled)
        putBoolean(prefix + ConfigContract.KEY_INDICATOR_INTERACTION_LIGHT, value.indicatorInteractionLightEnabled)
        putBoolean(prefix + ConfigContract.KEY_SIMPLIFY_TAB_SWITCH, value.simplifyTabSwitch)
        putFloat(prefix + ConfigContract.KEY_LIQUID_VISCOSITY, value.liquidViscosity)
        if (prefix == GLOBAL) putFloat(prefix + ConfigContract.KEY_REFRACTION_STRENGTH, value.refractionStrength)
        putFloat(prefix + ConfigContract.KEY_FLOW_HORIZONTAL, value.flowHorizontalStrength)
        putFloat(prefix + ConfigContract.KEY_FLOW_VERTICAL, value.flowVerticalStrength)
        if (prefix == GLOBAL) putBoolean(prefix + ConfigContract.KEY_CLASSIC_NAVIGATION, value.classicNavigation)
        if (prefix == GLOBAL) putFloat(prefix + ConfigContract.KEY_FULL_BAR_SIDE_MARGIN_PERCENT, value.fullBarSideMarginPercent)
        if (prefix == GLOBAL) putFloat(prefix + ConfigContract.KEY_BOTTOM_BAR_MARGIN_PERCENT, value.bottomBarMarginPercent)
        if (prefix == GLOBAL) putBoolean(prefix + ConfigContract.KEY_BOTTOM_BAR_ICON_ONLY, value.bottomBarIconOnly)
        if (prefix == GLOBAL) {
            putBoolean(prefix + ConfigContract.KEY_TOP_GRADIENT_BLUR_ENABLED, value.topGradientBlurEnabled)
            putBoolean(prefix + ConfigContract.KEY_BOTTOM_GRADIENT_BLUR_ENABLED, value.bottomGradientBlurEnabled)
        }
        putInt(prefix + ConfigContract.KEY_THEME_MODE, value.themeMode)
        putFloat(prefix + ConfigContract.KEY_TAB_WIDTH, value.tabWidth)
        putFloat(prefix + ConfigContract.KEY_BOTTOM_PADDING, value.bottomPadding)
        putFloat(prefix + ConfigContract.KEY_BLUR_RADIUS, value.blurRadius)
        putFloat(prefix + ConfigContract.KEY_CORNER_RADIUS_PERCENT, value.cornerRadiusPercent)
        putFloat(prefix + ConfigContract.KEY_CORNER_SMOOTHING, value.cornerSmoothing)
        putFloat(prefix + ConfigContract.KEY_BAR_HEIGHT, value.barHeight)
        if (prefix == GLOBAL) putFloat(GLOBAL + ConfigContract.KEY_GLASMIO_BAR_HEIGHT, value.glasmioBarHeight)
        if (prefix == GLOBAL) putFloat(GLOBAL + ConfigContract.KEY_GLASMIO_TRANSPARENCY, value.glasmioTransparency)
        if (prefix == GLOBAL) putFloat(GLOBAL + ConfigContract.KEY_GLASMIO_DIFFUSION_FILL, value.glasmioDiffusionFill)
        if (prefix == GLOBAL) putFloat(GLOBAL + ConfigContract.KEY_GLASMIO_BLEND_WEIGHT, value.glasmioBlendWeight)
        if (prefix == GLOBAL) putFloat(GLOBAL + ConfigContract.KEY_GLASMIO_DARK_ROLL_OFF, value.glasmioDarkRollOff)
        if (prefix == GLOBAL) putFloat(GLOBAL + ConfigContract.KEY_GLASMIO_BLUR_RADIUS, value.glasmioBlurRadius)
        putFloat(prefix + ConfigContract.KEY_LIGHT_ALPHA, value.lightAlpha)
        putFloat(prefix + ConfigContract.KEY_DARK_ALPHA, value.darkAlpha)
        putFloat(prefix + ConfigContract.KEY_DARK_BAR_HIGHLIGHT_STRENGTH, value.darkBarHighlightStrength)
        putFloat(prefix + ConfigContract.KEY_HIGHLIGHT_TRANSPARENCY, value.highlightTransparency)
        putFloat(prefix + ConfigContract.KEY_ICON_SCALE, value.iconScale)
        putFloat(prefix + ConfigContract.KEY_TEXT_SIZE, value.textSize)
        putBoolean(prefix + ConfigContract.KEY_ICON_ONLY, value.iconOnly)
        putString(prefix + ConfigContract.KEY_ENTRY_ORDER, value.entryOrder)
        putInt(prefix + ConfigContract.KEY_HIDDEN_MASK, value.hiddenMask)
        putBoolean(prefix + ConfigContract.KEY_DETACHED_PUBLISH, value.detachedPublish)
        putBoolean(prefix + ConfigContract.KEY_MEITUAN_DETACHED_XIAOTUAN, value.meituanDetachedXiaotuan)
        putBoolean(prefix + ConfigContract.KEY_BILIBILI_IN_DETACHED_SEARCH, value.bilibiliInDetachedSearch)
        putBoolean(prefix + ConfigContract.KEY_BILIBILI_DETACHED_SEARCH, value.bilibiliDetachedSearch)
        putBoolean(prefix + ConfigContract.KEY_BILIBILI_IN_VIDEO_AMBIENT, value.bilibiliInVideoAmbient)
        putBoolean(prefix + ConfigContract.KEY_BILIBILI_VIDEO_AMBIENT, value.bilibiliVideoAmbient)
        putBoolean(prefix + ConfigContract.KEY_DOUYIN_TOP_BAR, value.douyinTopBar)
        putBoolean(prefix + ConfigContract.KEY_HONGGUO_DETACHED_SEARCH, value.hongguoDetachedSearch)
        putBoolean(prefix + ConfigContract.KEY_HONGGUO_AUTO_COLLAPSE, value.hongguoAutoCollapse)
        putInt(prefix + ConfigContract.KEY_HONGGUO_COLLAPSE_SECONDS, value.hongguoCollapseSeconds)
        putBoolean(prefix + ConfigContract.KEY_DOUYIN_DETACHED_SEARCH, value.douyinDetachedSearch)
        putBoolean(prefix + ConfigContract.KEY_TIKTOK_DETACHED_SEARCH, value.tiktokDetachedSearch)
        putBoolean(prefix + ConfigContract.KEY_XHS_SCROLL_COLLAPSE, value.xhsScrollCollapse)
        putBoolean(prefix + ConfigContract.KEY_FEED_SCROLL_COLLAPSE, value.feedScrollCollapse)
        putBoolean(prefix + ConfigContract.KEY_DOUYIN_AUTO_COLLAPSE, value.douyinAutoCollapse)
        putInt(prefix + ConfigContract.KEY_DOUYIN_COLLAPSE_SECONDS, value.douyinCollapseSeconds)
        putBoolean(prefix + ConfigContract.KEY_XHS_DETACHED_SEARCH, value.xhsDetachedSearch)
        putBoolean(prefix + ConfigContract.KEY_WEIBO_HOME_TOP_BAR, value.weiboHomeTopBar)
        if (prefix == GLOBAL) putBoolean(prefix + ConfigContract.KEY_MANAGER_ENGLISH_LABELS, value.managerEnglishNavigationLabels)
        putString(prefix + ConfigContract.KEY_TIKTOK_PINNED_TABS, value.tiktokPinnedTabs)
        putString(prefix + ConfigContract.KEY_DOUYIN_PINNED_TABS, value.douyinPinnedTabs)
        putBoolean(prefix + ConfigContract.KEY_TIKTOK_TALL_VIDEO_FILL, value.tiktokTallVideoFill)
        putBoolean(prefix + ConfigContract.KEY_SHOW_POST, value.showPostButton)
        putBoolean(prefix + ConfigContract.KEY_CUSTOM_ACCENT_ENABLED, value.customAccentEnabled)
        putInt(prefix + ConfigContract.KEY_CUSTOM_ACCENT_COLOR, value.customAccentColor)
        putBoolean(prefix + ConfigContract.KEY_SHOW_CHANNEL, value.showChannel)
        putBoolean(prefix + ConfigContract.KEY_BACKDROP_CAPTURE, value.backdropCapture)
        putBoolean(prefix + ConfigContract.KEY_NATIVE_BLUR, value.nativeBlur)
        putBoolean(prefix + ConfigContract.KEY_SELECTED_ACCENT, value.selectedAccent)
        putFloat(prefix + ConfigContract.KEY_SPOTIFY_BAR_OPACITY, value.spotifyBarOpacity)
        putFloat(prefix + ConfigContract.KEY_SHORT_VIDEO_BAR_OPACITY, value.shortVideoBarOpacity)
        putBoolean(prefix + ConfigContract.KEY_SHORT_VIDEO_BAR_CUSTOM, value.shortVideoBarCustom)
        putBoolean(prefix + ConfigContract.KEY_SPOTIFY_PROGRESS_FILL, value.spotifyProgressFill)
        putBoolean(prefix + ConfigContract.KEY_WECHAT_DETACHED_FOLD_BUTTON, value.wechatDetachedFoldButton)
        putBoolean(prefix + ConfigContract.KEY_WECHAT_REBUILD_MENU, value.wechatRebuildMenu)
        putBoolean(prefix + ConfigContract.KEY_APPLE_MUSIC_CLASSIC_ACCENT, value.appleMusicClassicAccent)
        putBoolean(prefix + ConfigContract.KEY_X_AUTO_HIDE_BAR, value.xAutoHideBar)
        putBoolean(prefix + ConfigContract.KEY_SPOTIFY_THREE_TAB_FULL_WIDTH, value.spotifyThreeTabFullWidth)
        putBoolean(prefix + ConfigContract.KEY_SPOTIFY_PREMIUM_AVAILABLE, value.spotifyPremiumAvailable)
    }

    private inline fun edit(context: Context, block: SharedPreferences.Editor.() -> Unit) {
        synchronized(this) {
        val p = prefs(context)
        val now = maxOf(System.currentTimeMillis(), p.getLong("revision", 0L) + 1L)
        check(p.edit().apply(block).putLong("revision", now).commit()) { "Settings commit failed" }
        }
        enqueuePublication(context.applicationContext)
    }

    private val publicationExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread(task, "LiquidTab-SettingsPublish").apply { isDaemon = true }
    }
    private val publicationLock = Any()
    private var publicationDirty = false
    private var publicationRunning = false

    /** Keep commit/read-your-write on the caller; no IPC fan-out in an animation frame. */
    private fun enqueuePublication(context: Context) {
        synchronized(publicationLock) {
            publicationDirty = true
            if (publicationRunning) return
            publicationRunning = true
        }
        publicationExecutor.execute {
            while (true) {
                synchronized(publicationLock) {
                    if (!publicationDirty) { publicationRunning = false; return@execute }
                    publicationDirty = false
                }
                try {
                    publishCommittedSettings(context)
                } catch (error: Exception) {
                    android.util.Log.e("LiquidTabSettings", "Configuration publication failed", error)
                }
            }
        }
    }

    private fun publishCommittedSettings(context: Context) {
        ModernSettingsBridge.publish(prefs(context))
        context.contentResolver.notifyChange(ConfigContract.URI, null)
        // A provider notification does not wake an otherwise idle injected
        // View, so polling alone cannot make a released slider visible in all
        // running targets. Push one complete snapshot per target only after
        // the setting commit; slider drag frames remain local to the manager.
        AppCatalog.targets.forEach { publishConfig(context, it.packageName) }
    }

    /** Same versioned snapshot for provider, push and cold-start request/reply. */
    @Synchronized
    fun configSnapshot(context: Context, packageName: String): android.os.Bundle =
        configFor(context, packageName).copy(systemDark = SystemTheme.isDark(context))
            .toBundle(packageName).apply {
                putLong(ConfigContract.KEY_REVISION, prefs(context).getLong("revision", 0L))
            }

    fun publishConfig(context: Context, packageName: String) {
        val spec = AppCatalog.forPackage(packageName) ?: return
        val targets = buildList {
            add(spec.packageName)
            addAll(spec.aliasPackages)
        }
        targets.forEach { targetPackage ->
            context.sendBroadcast(
                Intent(ConfigContract.ACTION_CONFIG_RESPONSE)
                    .setPackage(targetPackage)
                    .putExtras(configSnapshot(context, targetPackage)),
            )
        }
    }

    fun reportNavigationLabels(context: Context, packageName: String, labels: List<String>) {
        if (AppCatalog.forPackage(packageName) == null || labels.size !in 2..7) return
        val value = org.json.JSONArray(labels).toString()
        val p = prefs(context)
        val key = "navigation_labels_$packageName"
        if (p.getString(key, null) == value) return
        p.edit().putString(key, value).apply()
        context.contentResolver.notifyChange(ConfigContract.URI, null)
    }

    fun reportDouyinTopChannels(context: Context, value: String) {
        val channels = DouyinTopChannels.decode(value)
        if (channels.isEmpty()) return
        val normalized = DouyinTopChannels.encode(channels)
        val p = prefs(context)
        if (p.getString(ConfigContract.KEY_DOUYIN_TOP_TABS, null) == normalized) return
        p.edit().putString(ConfigContract.KEY_DOUYIN_TOP_TABS, normalized).apply()
        context.contentResolver.notifyChange(ConfigContract.URI, null)
    }

    fun reportTikTokTopChannels(context: Context, value: String) {
        val p = prefs(context)
        if (p.getString(ConfigContract.KEY_TIKTOK_TOP_CHANNELS, null) == value) return
        p.edit().putString(ConfigContract.KEY_TIKTOK_TOP_CHANNELS, value).apply()
        context.contentResolver.notifyChange(ConfigContract.URI, null)
    }

    private fun isSystemDarkNow(): Boolean {
        val mask = android.content.res.Configuration.UI_MODE_NIGHT_MASK
        val night = android.content.res.Configuration.UI_MODE_NIGHT_YES
        return android.content.res.Resources.getSystem().configuration.uiMode and mask == night
    }

    private fun appPrefix(packageName: String) = "appcfg_${packageName}_"
    private fun overrideKey(packageName: String) = "appcfg_${packageName}_override"

    private fun defaultsFor(packageName: String, global: GlassConfig): GlassConfig {
        val spec = AppCatalog.forPackage(packageName)
        val canonicalPackage = spec?.packageName ?: packageName
        val material = global.materialDefaultsFor(canonicalPackage)
        if (spec == null) return material
        return material.copy(
            iconOnly = spec.defaultIconOnly || global.iconOnly,
            hiddenMask = global.hiddenMask or spec.defaultHiddenMask,
            customAccentColor = spec.defaultAccentColor,
            detachedPublish = spec.defaultDetachedPublish || global.detachedPublish,
        )
    }
}
