package io.github.offlineglass.config

import android.graphics.Color
import android.os.Bundle

/** The material values travel together, including during transient previews. */
data class GlasmioFace(
    val transparency: Float = GlassConfig.DEFAULT_GLASMIO_TRANSPARENCY,
    val diffusionFill: Float = GlassConfig.DEFAULT_GLASMIO_STRENGTH,
    val blendWeight: Float = GlassConfig.DEFAULT_GLASMIO_STRENGTH,
    val darkRollOff: Float = GlassConfig.DEFAULT_GLASMIO_STRENGTH,
    val blurRadius: Float = 0f,
)

/** Locally persisted appearance and behavior settings for the glass navigation bar. */
data class GlassConfig(
    val enabled: Boolean = true,
    val themeMode: Int = THEME_SYSTEM,
    val tabWidth: Float = 76f,
    val bottomPadding: Float = 12f,
    val blurRadius: Float = 0f,
    /** Corner radius as a percentage of the current bar/indicator height. */
    val cornerRadiusPercent: Float = 50f,
    val cornerSmoothing: Float = -1f,
    val barHeight: Float = 56f,
    val glasmioBarHeight: Float = DEFAULT_GLASMIO_BAR_HEIGHT,
    val glasmioTransparency: Float = DEFAULT_GLASMIO_TRANSPARENCY,
    val glasmioDiffusionFill: Float = DEFAULT_GLASMIO_STRENGTH,
    val glasmioBlendWeight: Float = DEFAULT_GLASMIO_STRENGTH,
    val glasmioDarkRollOff: Float = DEFAULT_GLASMIO_STRENGTH,
    val glasmioBlurRadius: Float = DEFAULT_GLASMIO_BLUR_RADIUS,
    val lightAlpha: Float = 0.80f,
    val darkAlpha: Float = 0.80f,
    /** Multiplier for the outer bar bloom stroke in dark mode only. */
    val darkBarHighlightStrength: Float = 0.60010695f,
    val highlightTransparency: Float = 0.45689443f,
    val iconScale: Float = 1.0f,
    val textSize: Float = 11f,
    val iconOnly: Boolean = false,
    val hiddenMask: Int = 0,
    val entryOrder: String = "",
    val detachedPublish: Boolean = false,
    val meituanDetachedXiaotuan: Boolean = true,
    /** Domestic Bilibili home-only low-power edge treatments. */
    val bilibiliInDetachedSearch: Boolean = false,
    val bilibiliDetachedSearch: Boolean = false,
    val bilibiliInVideoAmbient: Boolean = false,
    val bilibiliVideoAmbient: Boolean = false,
    val douyinTopBar: Boolean = true,
    val hongguoDetachedSearch: Boolean = false,
    val hongguoAutoCollapse: Boolean = true,
    val hongguoCollapseSeconds: Int = 30,
    val douyinDetachedSearch: Boolean = false,
    val tiktokDetachedSearch: Boolean = false,
    val xhsScrollCollapse: Boolean = false,
    val feedScrollCollapse: Boolean = true,
    val douyinAutoCollapse: Boolean = true,
    val douyinCollapseSeconds: Int = 30,
    val xhsDetachedSearch: Boolean = false,
    val weiboHomeTopBar: Boolean = true,
    val managerLanguage: ManagerLanguage = ManagerLanguage.CHINESE,
    /** Translate only adapter-painted bottom labels; native clicks/accessibility remain untouched. */
    val managerEnglishNavigationLabels: Boolean = false,
    val tiktokPinnedTabs: String = io.github.offlineglass.config.TikTokTopChannels.DEFAULT_PINS,
    val douyinPinnedTabs: String = DouyinTopChannels.DEFAULT_PINS,
    val tiktokTallVideoFill: Boolean = false,
    val showPostButton: Boolean = true,
    val customAccentEnabled: Boolean = false,
    val customAccentColor: Int = DEFAULT_ACCENT,
    val showChannel: Boolean = false,
    val backdropCapture: Boolean = true,
    val nativeBlur: Boolean = false,
    val selectedAccent: Boolean = false,
    /** Spotify-only song-colored mini-player progress surface. */
    val spotifyProgressFill: Boolean = true,
    val spotifyBarOpacity: Float = 1f,
    val shortVideoBarOpacity: Float = 1f,
    val shortVideoBarCustom: Boolean = false,
    val wechatDetachedFoldButton: Boolean = false,
    val wechatRebuildMenu: Boolean = false,
    val appleMusicClassicAccent: Boolean = false,
    /** X-only：信息流滚动时是否自动隐藏底栏（帖子详情页始终隐藏）。 */
    val xAutoHideBar: Boolean = false,
    val spotifyThreeTabFullWidth: Boolean = true,
    val spotifyPremiumAvailable: Boolean = true,
    val spotifyCreateCommand: Boolean = false,
    /** Global optical-effect gate. Navigation, blur and touch routing stay active. */
    val liquidGlassEnabled: Boolean = true,
    /** Native Honor MagicOS 11 transparency glass backdrop (primary bottom bar only). */
    val honorGlassEnabled: Boolean = true,
    val glassmioEnabled: Boolean = false,
    /** Global gate for page-bottom progressive blur veils. */
    val bottomGradientBlurEnabled: Boolean = false,
    val solidBarEnabled: Boolean = false,
    val outlineEnabled: Boolean = true,
    val postureEffectsEnabled: Boolean = false,
    val indicatorInteractionLightEnabled: Boolean = true,
    val simplifyTabSwitch: Boolean = true,
    /** Shared liquid motion: low values rebound, high values resist flow. */
    val liquidViscosity: Float = 25f,
    val refractionStrength: Float = 100.937164f,
    val flowHorizontalStrength: Float = 100f,
    val flowVerticalStrength: Float = 100f,
    val classicNavigation: Boolean = false,
    val fullBarSideMarginPercent: Float = 100f,
    val bottomBarMarginPercent: Float = 100f,
    val bottomBarIconOnly: Boolean = true,
    val topGradientBlurEnabled: Boolean = false,
    /** Live device dark state, stamped by the module-side provider. */
    val systemDark: Boolean = false,
) {
    internal val glasmioFace = GlasmioFace(
        glasmioTransparency, glasmioDiffusionFill, glasmioBlendWeight, glasmioDarkRollOff, glasmioBlurRadius,
    )

    internal val activeGlasmioFace: GlasmioFace?
        get() = if (glassmioEnabled && liquidGlassEnabled && !solidBarEnabled) glasmioFace else null



    val localizeNavigationLabels: Boolean
        get() = managerEnglishNavigationLabels || managerLanguage != ManagerLanguage.CHINESE

    /** One physical tint alpha in both themes; RGB may still follow the theme. */
    fun surfaceTintColor(dark: Boolean): Int {
        val a = ((if (lightAlpha.isFinite()) lightAlpha else 0.40f).coerceIn(0f, 0.8f) * 255f).toInt()
        return if (dark) Color.argb(a, 33, 31, 38) else Color.argb(a, 255, 255, 255)
    }

    fun withSurfaceOpacity(color: Int): Int = if (Color.alpha(color) == 0 || solidBarEnabled) color
        else (color and 0x00ffffff) or (Color.alpha(surfaceTintColor(false)) shl 24)

    val refractionScale: Float get() = refractionStrength / 100f
    val refractionPaddingScale: Float get() = refractionScale.coerceAtLeast(1f)

    @JvmOverloads
    fun isYouTubeCreateVisible(): Boolean =
        showPostButton && (hiddenMask and (1 shl 2)) == 0

    fun isTiebaPublishVisible(): Boolean =
        showPostButton && (hiddenMask and (1 shl 2)) == 0

    // Keep the persisted alpha multiplier compatible with existing installs.
    // A stock alpha of 1 used to mean no adjustment. Keep following the
    // Glasmio default until the user picks a value, including explicit 0%.
    val spotifyTransparency: Float get() {
        if (shortVideoBarCustom) return 100f - 100f * shortVideoBarOpacity
        val base = if (glassmioEnabled) glasmioTransparency else if (solidBarEnabled) 0f else 100f * (1f - lightAlpha.coerceIn(0f, .8f))
        return 100f - (100f - base) * spotifyBarOpacity
    }

    val hasShortVideoTint: Boolean get() = shortVideoBarCustom || shortVideoBarOpacity != 1f
    val shortVideoBarTransparency: Float get() =
        if (glassmioEnabled && !hasShortVideoTint) glasmioTransparency
        else 100f - shortVideoBarOpacity * 100f

    fun withShortVideoTransparency(percent: Float) = copy(
        shortVideoBarOpacity = (100f - percent.coerceIn(0f, 100f)) / 100f, shortVideoBarCustom = true,
    )


    fun normalized(packageName: String = ""): GlassConfig = copy(
        // Resolve only after the renderer is selected. Keep the stored legacy preference intact.
        outlineEnabled = outlineEnabled || (packageName.isNotEmpty() && activeGlasmioFace != null &&
            !GlassMaterialMode.usesIndependentSettings(packageName)),
        douyinCollapseSeconds = douyinCollapseSeconds.coerceIn(15, 120),
        hongguoCollapseSeconds = hongguoCollapseSeconds.coerceIn(15, 120),
        douyinTopBar = true,
        bilibiliDetachedSearch = bilibiliDetachedSearch &&
            (packageName != "tv.danmaku.bili" || hiddenMask and 31 != 0),
        detachedPublish = detachedPublish &&
            (packageName != "com.baidu.tieba" || isTiebaPublishVisible()) &&
            (packageName != "com.google.android.youtube" || isYouTubeCreateVisible()) &&
            (packageName != "com.zhiliaoapp.musically" || (hiddenMask and 4 == 0 && !tiktokDetachedSearch)) &&
            (packageName != "com.ss.android.ugc.aweme" || (hiddenMask and 4 == 0 && !douyinDetachedSearch)) &&
            (packageName != "com.xingin.xhs" || hiddenMask and (1 shl 2) == 0) &&
            (packageName != "com.taobao.idlefish" || hiddenMask and (1 shl 2) == 0) &&
            (packageName != "tv.danmaku.bili" ||
                (hiddenMask and (1 shl 2) == 0 && !(bilibiliDetachedSearch && hiddenMask and 31 != 0))),
        tiktokPinnedTabs = io.github.offlineglass.config.TikTokTopChannels.pins(tiktokPinnedTabs).joinToString("\n"),
        douyinPinnedTabs = DouyinTopChannels.pins(douyinPinnedTabs).joinToString("\n"),
        themeMode = themeMode.coerceIn(THEME_SYSTEM, THEME_DARK),
        tabWidth = tabWidth.coerceIn(64f, 92f),
        bottomPadding = bottomPadding.coerceIn(4f, 28f),
        blurRadius = blurRadius.coerceIn(0f, 16f),
        liquidViscosity = if (liquidViscosity.isFinite()) liquidViscosity.coerceIn(0f, 100f) else 25f,
        refractionStrength = if (refractionStrength.isFinite()) refractionStrength.coerceIn(0f, 200f) else 100f,
        flowHorizontalStrength = if (flowHorizontalStrength.isFinite()) flowHorizontalStrength.coerceIn(0f, 100f) else 100f,
        flowVerticalStrength = if (flowVerticalStrength.isFinite()) flowVerticalStrength.coerceIn(0f, 100f) else 100f,
        spotifyBarOpacity = if (spotifyBarOpacity.isFinite()) spotifyBarOpacity.coerceIn(0f, 1f) else 1f,
        shortVideoBarOpacity = if (shortVideoBarOpacity.isFinite()) shortVideoBarOpacity.coerceIn(0f, 1f) else 1f,
        cornerRadiusPercent = 50f,
        cornerSmoothing = -1f,
        barHeight = barHeight.coerceIn(MIN_BAR_HEIGHT, MAX_BAR_HEIGHT),
        glasmioBarHeight = glasmioBarHeight.takeIf(Float::isFinite)?.coerceIn(MIN_BAR_HEIGHT, MAX_BAR_HEIGHT) ?: DEFAULT_GLASMIO_BAR_HEIGHT,
        glasmioTransparency = glasmioTransparency.takeIf(Float::isFinite)?.coerceIn(0f, 100f) ?: DEFAULT_GLASMIO_TRANSPARENCY,
        glasmioDiffusionFill = glasmioDiffusionFill.takeIf(Float::isFinite)?.coerceIn(0f, MAX_GLASMIO_DIFFUSION_FILL) ?: DEFAULT_GLASMIO_STRENGTH,
        glasmioBlendWeight = glasmioBlendWeight.takeIf(Float::isFinite)?.coerceIn(0f, 100f) ?: DEFAULT_GLASMIO_STRENGTH,
        glasmioDarkRollOff = glasmioDarkRollOff.takeIf(Float::isFinite)?.coerceIn(0f, 100f) ?: DEFAULT_GLASMIO_STRENGTH,
        glasmioBlurRadius = glasmioBlurRadius.takeIf(Float::isFinite)?.coerceIn(0f, MAX_GLASMIO_BLUR_RADIUS) ?: DEFAULT_GLASMIO_BLUR_RADIUS,
        fullBarSideMarginPercent = fullBarSideMarginPercent.takeIf(Float::isFinite)?.coerceIn(50f, 200f) ?: 100f,
        bottomBarMarginPercent = bottomBarMarginPercent.takeIf(Float::isFinite)?.coerceIn(50f, 200f) ?: 100f,
        lightAlpha = if (lightAlpha.isFinite()) lightAlpha.coerceIn(0f, 0.80f) else 0.40f,
        darkAlpha = if (lightAlpha.isFinite()) lightAlpha.coerceIn(0f, 0.80f) else 0.40f,
        darkBarHighlightStrength = darkBarHighlightStrength.coerceIn(0f, 1.7f),
        highlightTransparency = highlightTransparency.coerceIn(0f, 1f),
        // Per-app adapters such as QQ need a wider range because their source
        // navigation row is projected into a much narrower floating panel.
        iconScale = iconScale.coerceIn(0.70f, 1.40f),
        textSize = textSize.coerceIn(9f, 14f),
        customAccentColor = customAccentColor or Color.BLACK,
    )

    fun toBundle(packageName: String): Bundle = Bundle().apply {
        val value = normalized(packageName)
        putString(ConfigContract.KEY_PACKAGE, packageName)
        putBoolean(ConfigContract.KEY_ENABLED, value.enabled)
        putInt(ConfigContract.KEY_THEME_MODE, value.themeMode)
        putFloat(ConfigContract.KEY_TAB_WIDTH, value.tabWidth)
        putFloat(ConfigContract.KEY_BOTTOM_PADDING, value.bottomPadding)
        putFloat(ConfigContract.KEY_BLUR_RADIUS, value.blurRadius)
        putFloat(ConfigContract.KEY_CORNER_RADIUS_PERCENT, value.cornerRadiusPercent)
        putFloat(ConfigContract.KEY_CORNER_SMOOTHING, value.cornerSmoothing)
        putFloat(ConfigContract.KEY_BAR_HEIGHT, value.barHeight)
        putFloat(ConfigContract.KEY_GLASMIO_BAR_HEIGHT, value.glasmioBarHeight)
        putFloat(ConfigContract.KEY_GLASMIO_TRANSPARENCY, value.glasmioTransparency)
        putFloat(ConfigContract.KEY_GLASMIO_DIFFUSION_FILL, value.glasmioDiffusionFill)
        putFloat(ConfigContract.KEY_GLASMIO_BLEND_WEIGHT, value.glasmioBlendWeight)
        putFloat(ConfigContract.KEY_GLASMIO_DARK_ROLL_OFF, value.glasmioDarkRollOff)
        putFloat(ConfigContract.KEY_GLASMIO_BLUR_RADIUS, value.glasmioBlurRadius)
        putFloat(ConfigContract.KEY_LIGHT_ALPHA, value.lightAlpha)
        putFloat(ConfigContract.KEY_DARK_ALPHA, value.darkAlpha)
        putFloat(ConfigContract.KEY_DARK_BAR_HIGHLIGHT_STRENGTH, value.darkBarHighlightStrength)
        putFloat(ConfigContract.KEY_HIGHLIGHT_TRANSPARENCY, value.highlightTransparency)
        putFloat(ConfigContract.KEY_ICON_SCALE, value.iconScale)
        putFloat(ConfigContract.KEY_TEXT_SIZE, value.textSize)
        putBoolean(ConfigContract.KEY_ICON_ONLY, value.iconOnly)
        putString(ConfigContract.KEY_ENTRY_ORDER, value.entryOrder)
        putInt(ConfigContract.KEY_HIDDEN_MASK, value.hiddenMask)
        putBoolean(ConfigContract.KEY_DETACHED_PUBLISH, value.detachedPublish)
        putBoolean(ConfigContract.KEY_MEITUAN_DETACHED_XIAOTUAN, value.meituanDetachedXiaotuan)
        putBoolean(ConfigContract.KEY_BILIBILI_IN_DETACHED_SEARCH, value.bilibiliInDetachedSearch)
        putBoolean(ConfigContract.KEY_BILIBILI_DETACHED_SEARCH, value.bilibiliDetachedSearch)
        putBoolean(ConfigContract.KEY_BILIBILI_IN_VIDEO_AMBIENT, value.bilibiliInVideoAmbient)
        putBoolean(ConfigContract.KEY_BILIBILI_VIDEO_AMBIENT, value.bilibiliVideoAmbient)
        putBoolean(ConfigContract.KEY_DOUYIN_TOP_BAR, value.douyinTopBar)
        putBoolean(ConfigContract.KEY_HONGGUO_DETACHED_SEARCH, value.hongguoDetachedSearch)
        putBoolean(ConfigContract.KEY_HONGGUO_AUTO_COLLAPSE, value.hongguoAutoCollapse)
        putInt(ConfigContract.KEY_HONGGUO_COLLAPSE_SECONDS, value.hongguoCollapseSeconds)
        putBoolean(ConfigContract.KEY_DOUYIN_DETACHED_SEARCH, value.douyinDetachedSearch)
        putBoolean(ConfigContract.KEY_TIKTOK_DETACHED_SEARCH, value.tiktokDetachedSearch)
        putBoolean(ConfigContract.KEY_XHS_SCROLL_COLLAPSE, value.xhsScrollCollapse)
        putBoolean(ConfigContract.KEY_FEED_SCROLL_COLLAPSE, value.feedScrollCollapse)
        putBoolean(ConfigContract.KEY_DOUYIN_AUTO_COLLAPSE, value.douyinAutoCollapse)
        putInt(ConfigContract.KEY_DOUYIN_COLLAPSE_SECONDS, value.douyinCollapseSeconds)
        putBoolean(ConfigContract.KEY_XHS_DETACHED_SEARCH, value.xhsDetachedSearch)
        putBoolean(ConfigContract.KEY_WEIBO_HOME_TOP_BAR, value.weiboHomeTopBar)
        putString(ConfigContract.KEY_MANAGER_LANGUAGE, value.managerLanguage.value)
        putBoolean(ConfigContract.KEY_MANAGER_ENGLISH_LABELS, value.managerEnglishNavigationLabels)
        putString(ConfigContract.KEY_TIKTOK_PINNED_TABS, value.tiktokPinnedTabs)
        putString(ConfigContract.KEY_DOUYIN_PINNED_TABS, value.douyinPinnedTabs)
        putBoolean(ConfigContract.KEY_TIKTOK_TALL_VIDEO_FILL, value.tiktokTallVideoFill)
        putBoolean(ConfigContract.KEY_SHOW_POST, value.showPostButton)
        putBoolean(ConfigContract.KEY_CUSTOM_ACCENT_ENABLED, value.customAccentEnabled)
        putInt(ConfigContract.KEY_CUSTOM_ACCENT_COLOR, value.customAccentColor)
        putBoolean(ConfigContract.KEY_SHOW_CHANNEL, value.showChannel)
        putBoolean(ConfigContract.KEY_BACKDROP_CAPTURE, value.backdropCapture)
        putBoolean(ConfigContract.KEY_NATIVE_BLUR, value.nativeBlur)
        putBoolean(ConfigContract.KEY_SELECTED_ACCENT, value.selectedAccent)
        putFloat(ConfigContract.KEY_SPOTIFY_BAR_OPACITY, value.spotifyBarOpacity)
        putFloat(ConfigContract.KEY_SHORT_VIDEO_BAR_OPACITY, value.shortVideoBarOpacity)
        putBoolean(ConfigContract.KEY_SHORT_VIDEO_BAR_CUSTOM, value.shortVideoBarCustom)
        putBoolean(ConfigContract.KEY_SPOTIFY_PROGRESS_FILL, value.spotifyProgressFill)
        putBoolean(ConfigContract.KEY_WECHAT_DETACHED_FOLD_BUTTON, value.wechatDetachedFoldButton)
        putBoolean(ConfigContract.KEY_WECHAT_REBUILD_MENU, value.wechatRebuildMenu)
        putBoolean(ConfigContract.KEY_APPLE_MUSIC_CLASSIC_ACCENT, value.appleMusicClassicAccent)
        putBoolean(ConfigContract.KEY_X_AUTO_HIDE_BAR, value.xAutoHideBar)
        putBoolean(ConfigContract.KEY_SPOTIFY_THREE_TAB_FULL_WIDTH, value.spotifyThreeTabFullWidth)
        putBoolean(ConfigContract.KEY_SPOTIFY_PREMIUM_AVAILABLE, value.spotifyPremiumAvailable)
        putBoolean(ConfigContract.KEY_SPOTIFY_CREATE_COMMAND, value.spotifyCreateCommand)
        putBoolean(ConfigContract.KEY_GLASSMIO, value.glassmioEnabled)
        putBoolean(ConfigContract.KEY_LIQUID_GLASS_ENABLED, value.liquidGlassEnabled)
        putBoolean(ConfigContract.KEY_HONOR_GLASS_ENABLED, value.honorGlassEnabled)
        putBoolean(ConfigContract.KEY_BOTTOM_GRADIENT_BLUR_ENABLED, value.bottomGradientBlurEnabled)
        putBoolean(ConfigContract.KEY_SOLID_BAR_ENABLED, value.solidBarEnabled)
        putBoolean(ConfigContract.KEY_OUTLINE_ENABLED, value.outlineEnabled)
        putBoolean(ConfigContract.KEY_POSTURE_EFFECTS, value.postureEffectsEnabled)
        putBoolean(ConfigContract.KEY_INDICATOR_INTERACTION_LIGHT, value.indicatorInteractionLightEnabled)
        putBoolean(ConfigContract.KEY_SIMPLIFY_TAB_SWITCH, value.simplifyTabSwitch)
        putFloat(ConfigContract.KEY_LIQUID_VISCOSITY, value.liquidViscosity)
        putFloat(ConfigContract.KEY_REFRACTION_STRENGTH, value.refractionStrength)
        putFloat(ConfigContract.KEY_FLOW_HORIZONTAL, value.flowHorizontalStrength)
        putFloat(ConfigContract.KEY_FLOW_VERTICAL, value.flowVerticalStrength)
        putBoolean(ConfigContract.KEY_CLASSIC_NAVIGATION, value.classicNavigation)
        putFloat(ConfigContract.KEY_FULL_BAR_SIDE_MARGIN_PERCENT, value.fullBarSideMarginPercent)
        putFloat(ConfigContract.KEY_BOTTOM_BAR_MARGIN_PERCENT, value.bottomBarMarginPercent)
        putBoolean(ConfigContract.KEY_BOTTOM_BAR_ICON_ONLY, value.bottomBarIconOnly)
        putBoolean(ConfigContract.KEY_TOP_GRADIENT_BLUR_ENABLED, value.topGradientBlurEnabled)
    }

    companion object {
        const val DEFAULT_GLASMIO_BAR_HEIGHT = 58f
        const val DEFAULT_GLASMIO_TRANSPARENCY = 80f
        const val DEFAULT_GLASMIO_STRENGTH = 100f
        const val MAX_GLASMIO_DIFFUSION_FILL = 300f
        const val DEFAULT_GLASMIO_BLUR_RADIUS = 0f
        const val MAX_GLASMIO_BLUR_RADIUS = 30f
        const val MIN_BAR_HEIGHT = 50f
        const val MAX_BAR_HEIGHT = 64f
        const val THEME_SYSTEM = 0
        const val THEME_LIGHT = 1
        const val THEME_DARK = 2
        const val DEFAULT_ACCENT: Int = -30208

        fun fromBundle(bundle: Bundle?): GlassConfig {
            if (bundle == null) return GlassConfig()
            return GlassConfig(
                enabled = bundle.getBoolean(ConfigContract.KEY_ENABLED, true),
                themeMode = bundle.getInt(ConfigContract.KEY_THEME_MODE, THEME_SYSTEM),
                tabWidth = bundle.getFloat(ConfigContract.KEY_TAB_WIDTH, 76f),
                bottomPadding = bundle.getFloat(ConfigContract.KEY_BOTTOM_PADDING, 12f),
                blurRadius = bundle.getFloat(ConfigContract.KEY_BLUR_RADIUS, 2f),
                cornerRadiusPercent = bundle.getFloat(ConfigContract.KEY_CORNER_RADIUS_PERCENT, 50f),
                cornerSmoothing = bundle.getFloat(ConfigContract.KEY_CORNER_SMOOTHING, -1f),
                barHeight = bundle.getFloat(ConfigContract.KEY_BAR_HEIGHT, 56f),
                glasmioBarHeight = bundle.getFloat(ConfigContract.KEY_GLASMIO_BAR_HEIGHT, DEFAULT_GLASMIO_BAR_HEIGHT),
                glasmioTransparency = bundle.getFloat(ConfigContract.KEY_GLASMIO_TRANSPARENCY, DEFAULT_GLASMIO_TRANSPARENCY),
                glasmioDiffusionFill = bundle.getFloat(ConfigContract.KEY_GLASMIO_DIFFUSION_FILL, DEFAULT_GLASMIO_STRENGTH),
                glasmioBlendWeight = bundle.getFloat(ConfigContract.KEY_GLASMIO_BLEND_WEIGHT, DEFAULT_GLASMIO_STRENGTH),
                glasmioDarkRollOff = bundle.getFloat(ConfigContract.KEY_GLASMIO_DARK_ROLL_OFF, DEFAULT_GLASMIO_STRENGTH),
                glasmioBlurRadius = bundle.getFloat(ConfigContract.KEY_GLASMIO_BLUR_RADIUS, DEFAULT_GLASMIO_BLUR_RADIUS),
                lightAlpha = bundle.getFloat(ConfigContract.KEY_LIGHT_ALPHA, 0.40f),
                darkAlpha = bundle.getFloat(ConfigContract.KEY_DARK_ALPHA, 0.40f),
                darkBarHighlightStrength = bundle.getFloat(ConfigContract.KEY_DARK_BAR_HIGHLIGHT_STRENGTH, 0.5f),
                highlightTransparency = bundle.getFloat(ConfigContract.KEY_HIGHLIGHT_TRANSPARENCY, 0f),
                iconScale = bundle.getFloat(ConfigContract.KEY_ICON_SCALE, 1f),
                textSize = bundle.getFloat(ConfigContract.KEY_TEXT_SIZE, 11f),
                iconOnly = bundle.getBoolean(ConfigContract.KEY_ICON_ONLY, false),
                entryOrder = bundle.getString(ConfigContract.KEY_ENTRY_ORDER).orEmpty(),
                hiddenMask = bundle.getInt(ConfigContract.KEY_HIDDEN_MASK, 0),
                detachedPublish = bundle.getBoolean(ConfigContract.KEY_DETACHED_PUBLISH, false),
                meituanDetachedXiaotuan = bundle.getBoolean(ConfigContract.KEY_MEITUAN_DETACHED_XIAOTUAN, true),
                bilibiliInDetachedSearch = bundle.getBoolean(ConfigContract.KEY_BILIBILI_IN_DETACHED_SEARCH, false),
                bilibiliDetachedSearch = bundle.getBoolean(ConfigContract.KEY_BILIBILI_DETACHED_SEARCH, false),
                bilibiliInVideoAmbient = bundle.getBoolean(ConfigContract.KEY_BILIBILI_IN_VIDEO_AMBIENT, false),
                bilibiliVideoAmbient = bundle.getBoolean(ConfigContract.KEY_BILIBILI_VIDEO_AMBIENT, false),
                hongguoDetachedSearch = bundle.getBoolean(ConfigContract.KEY_HONGGUO_DETACHED_SEARCH),
                hongguoAutoCollapse = bundle.getBoolean(ConfigContract.KEY_HONGGUO_AUTO_COLLAPSE, true),
                hongguoCollapseSeconds = bundle.getInt(ConfigContract.KEY_HONGGUO_COLLAPSE_SECONDS, 30),
                douyinDetachedSearch = bundle.getBoolean(ConfigContract.KEY_DOUYIN_DETACHED_SEARCH),
                tiktokDetachedSearch = bundle.getBoolean(ConfigContract.KEY_TIKTOK_DETACHED_SEARCH),
                xhsScrollCollapse = bundle.getBoolean(ConfigContract.KEY_XHS_SCROLL_COLLAPSE),
                feedScrollCollapse = bundle.getBoolean(ConfigContract.KEY_FEED_SCROLL_COLLAPSE),
                douyinAutoCollapse = bundle.getBoolean(ConfigContract.KEY_DOUYIN_AUTO_COLLAPSE, true),
                douyinCollapseSeconds = bundle.getInt(ConfigContract.KEY_DOUYIN_COLLAPSE_SECONDS, 30),
                xhsDetachedSearch = bundle.getBoolean(ConfigContract.KEY_XHS_DETACHED_SEARCH),
                weiboHomeTopBar = bundle.getBoolean(ConfigContract.KEY_WEIBO_HOME_TOP_BAR, true),
                managerLanguage = ManagerLanguage.fromValue(bundle.getString(ConfigContract.KEY_MANAGER_LANGUAGE)),
                managerEnglishNavigationLabels = bundle.getBoolean(ConfigContract.KEY_MANAGER_ENGLISH_LABELS, false),
                tiktokPinnedTabs = bundle.getString(ConfigContract.KEY_TIKTOK_PINNED_TABS,
                    io.github.offlineglass.config.TikTokTopChannels.DEFAULT_PINS).orEmpty(),
                douyinPinnedTabs = bundle.getString(ConfigContract.KEY_DOUYIN_PINNED_TABS, DouyinTopChannels.DEFAULT_PINS).orEmpty(),
                tiktokTallVideoFill = bundle.getBoolean(ConfigContract.KEY_TIKTOK_TALL_VIDEO_FILL, false),
                showPostButton = bundle.getBoolean(ConfigContract.KEY_SHOW_POST, true),
                customAccentEnabled = bundle.getBoolean(ConfigContract.KEY_CUSTOM_ACCENT_ENABLED, false),
                customAccentColor = bundle.getInt(ConfigContract.KEY_CUSTOM_ACCENT_COLOR, DEFAULT_ACCENT),
                showChannel = bundle.getBoolean(ConfigContract.KEY_SHOW_CHANNEL, false),
                backdropCapture = bundle.getBoolean(ConfigContract.KEY_BACKDROP_CAPTURE, true),
                nativeBlur = bundle.getBoolean(ConfigContract.KEY_NATIVE_BLUR, false),
                selectedAccent = bundle.getBoolean(ConfigContract.KEY_SELECTED_ACCENT, false),
                spotifyBarOpacity = bundle.getFloat(ConfigContract.KEY_SPOTIFY_BAR_OPACITY, 1f),
                shortVideoBarOpacity = bundle.getFloat(ConfigContract.KEY_SHORT_VIDEO_BAR_OPACITY, 1f),
                shortVideoBarCustom = bundle.getBoolean(ConfigContract.KEY_SHORT_VIDEO_BAR_CUSTOM, false),
                spotifyProgressFill = bundle.getBoolean(ConfigContract.KEY_SPOTIFY_PROGRESS_FILL, true),
                wechatDetachedFoldButton = bundle.getBoolean(ConfigContract.KEY_WECHAT_DETACHED_FOLD_BUTTON, false),
                wechatRebuildMenu = bundle.getBoolean(ConfigContract.KEY_WECHAT_REBUILD_MENU, false),
                appleMusicClassicAccent = bundle.getBoolean(ConfigContract.KEY_APPLE_MUSIC_CLASSIC_ACCENT),
                xAutoHideBar = bundle.getBoolean(ConfigContract.KEY_X_AUTO_HIDE_BAR, false),
                spotifyThreeTabFullWidth = bundle.getBoolean(ConfigContract.KEY_SPOTIFY_THREE_TAB_FULL_WIDTH, true),
                spotifyPremiumAvailable = bundle.getBoolean(ConfigContract.KEY_SPOTIFY_PREMIUM_AVAILABLE, true),
                spotifyCreateCommand = bundle.getBoolean(ConfigContract.KEY_SPOTIFY_CREATE_COMMAND, false),
                glassmioEnabled = bundle.getBoolean(ConfigContract.KEY_GLASSMIO, false),
                liquidGlassEnabled = bundle.getBoolean(ConfigContract.KEY_LIQUID_GLASS_ENABLED, true),
                honorGlassEnabled = bundle.getBoolean(ConfigContract.KEY_HONOR_GLASS_ENABLED, true),
                bottomGradientBlurEnabled = bundle.getBoolean(ConfigContract.KEY_BOTTOM_GRADIENT_BLUR_ENABLED, false),
                solidBarEnabled = bundle.getBoolean(ConfigContract.KEY_SOLID_BAR_ENABLED, false),
                outlineEnabled = bundle.getBoolean(ConfigContract.KEY_OUTLINE_ENABLED, true),
                postureEffectsEnabled = bundle.getBoolean(ConfigContract.KEY_POSTURE_EFFECTS, true),
                indicatorInteractionLightEnabled = bundle.getBoolean(ConfigContract.KEY_INDICATOR_INTERACTION_LIGHT, true),
                simplifyTabSwitch = bundle.getBoolean(ConfigContract.KEY_SIMPLIFY_TAB_SWITCH, true),
                liquidViscosity = bundle.getFloat(ConfigContract.KEY_LIQUID_VISCOSITY, 25f),
                refractionStrength = bundle.getFloat(ConfigContract.KEY_REFRACTION_STRENGTH, 100f),
                flowHorizontalStrength = bundle.getFloat(ConfigContract.KEY_FLOW_HORIZONTAL, 100f),
                flowVerticalStrength = bundle.getFloat(ConfigContract.KEY_FLOW_VERTICAL, 100f),
                classicNavigation = false,
                fullBarSideMarginPercent = bundle.getFloat(ConfigContract.KEY_FULL_BAR_SIDE_MARGIN_PERCENT, 100f),
                bottomBarMarginPercent = bundle.getFloat(ConfigContract.KEY_BOTTOM_BAR_MARGIN_PERCENT, 100f),
                bottomBarIconOnly = bundle.getBoolean(ConfigContract.KEY_BOTTOM_BAR_ICON_ONLY, false),
                topGradientBlurEnabled = bundle.getBoolean(ConfigContract.KEY_TOP_GRADIENT_BLUR_ENABLED, false),
                systemDark = bundle.getBoolean(ConfigContract.KEY_SYSTEM_DARK, false),
            ).normalized(bundle.getString(ConfigContract.KEY_PACKAGE).orEmpty())
        }
    }
}
