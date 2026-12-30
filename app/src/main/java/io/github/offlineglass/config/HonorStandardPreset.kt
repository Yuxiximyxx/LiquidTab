package io.github.offlineglass.config

import kotlin.math.abs

/**
 * 荣耀 MagicOS 11 官方悬浮流光通透底栏标准参数预设。
 *
 * 参数依据与出处：
 * - 材质开关与档位（honorGlassEnabled=true, liquidGlassEnabled=true, solidBarEnabled=false,
 *   glassmioEnabled=false, blurRadius=0f）：依据 honor-glass-sdk 默认档位
 *   （HnGlassEffect + HnMaterialType.LIQUID_GLASS + HnSceneType.GENERAL/IMMERSIVE），
 *   原生流光通透由系统 RenderEngine 驱动，不额外叠软件模糊（blurRadius=0 避免触发
 *   MODE_FROSTED 磨砂分支）。
 * - 轮廓描边（outlineEnabled=true）：依据 honor-glass-sdk HIGH_LIGHT / MagicOS 11 流光通透外轮廓实测。
 * - 条高（barHeight=60f, glasmioBarHeight=60f）：MagicOS 11 系统及荣耀官方应用悬浮胶囊底栏标准规范
 *   56–64 dp 中位（实测 MagicOS 11 悬浮底栏约 60 dp，处于 GlassConfig 50–64 dp 合法范围）。
 * - 圆角（cornerRadiusPercent=50f）：MagicOS 悬浮胶囊底栏全圆角规范（radius = height / 2 = 30 dp，
 *   传给 HnVisualEffectLayout.setCornerRadiusWithClipChildren）。
 * - 单栏宽度（tabWidth=76f）：MagicOS 4–5 槽悬浮底栏单槽标准宽（实测 360–412 dp 屏宽均分约 76–82 dp）。
 * - 左右边距与距底距离（fullBarSideMarginPercent=100f, bottomBarMarginPercent=100f,
 *   bottomPadding=12f）：MagicOS Edge-to-Edge 悬浮底栏安全外边距（左右 16–24 dp、距底避让手势条、
 *   内边距 12 dp，100% 基准与 LiquidTab 屏幕比例换算实测最接近官方）。
 * - 图标尺寸与标签字号（iconScale=1.0f, textSize=10f）：MagicOS 底栏标准 24 dp 图标（100%）与
 *   10 sp 导航标签字号（实测）。
 * - 回落/叠加材质参数（lightAlpha=0.25f, darkAlpha=0.25f, darkBarHighlightStrength=0.60f,
 *   highlightTransparency=0.45f, refractionStrength=100f, liquidViscosity=25f,
 *   flowHorizontalStrength=100f, flowVerticalStrength=100f）：实测最贴近 MagicOS 11 流光通透
 *   75% 通透底色与高光描边；非荣耀设备或原生玻璃加载失败时平滑回落此套参数。
 */
object HonorStandardPreset {
    /** 荣耀流光通透原生玻璃总开关（honor-glass-sdk 默认开启）。 */
    const val HONOR_GLASS_ENABLED = true

    /** 液态玻璃档位（对应 HnMaterialType.LIQUID_GLASS）。 */
    const val LIQUID_GLASS_ENABLED = true

    /** 非纯色、非 Glasmio，确保优先走荣耀原生玻璃路径。 */
    const val SOLID_BAR_ENABLED = false
    const val GLASSMIO_ENABLED = false

    /** 边缘高光与细描边（MagicOS 11 实测）。 */
    const val OUTLINE_ENABLED = true

    /** 底栏条高 60 dp（MagicOS 11 悬浮底栏实测 56–64 dp 中位）。 */
    const val BAR_HEIGHT_DP = 60f

    /** 单栏宽度 76 dp（MagicOS 悬浮底栏实测）。 */
    const val TAB_WIDTH_DP = 76f

    /** 底部内边距 12 dp（MagicOS 悬浮容器标准 12–16 dp）。 */
    const val BOTTOM_PADDING_DP = 12f

    /** 左右边距比例 100%（对应安全外边距 16–20 dp，实测）。 */
    const val FULL_BAR_SIDE_MARGIN_PERCENT = 100f

    /** 距底距离比例 100%（对应手势区安全避让，实测）。 */
    const val BOTTOM_BAR_MARGIN_PERCENT = 100f

    /** 全胶囊圆角 50%（height / 2 = 30 dp，MagicOS 悬浮胶囊规范）。 */
    const val CORNER_RADIUS_PERCENT = 50f

    /** 图标比例 100%（对应 24 dp 标准导航图标）。 */
    const val ICON_SCALE = 1.0f

    /** 标签字号 10 sp（MagicOS 底栏实测）。 */
    const val TEXT_SIZE_SP = 10f

    /** 背景模糊半径 0（液态模式由原生 HnGlassEffect 驱动，不触发磨砂分支）。 */
    const val BLUR_RADIUS = 0f

    /** 浅/深色底色不透明度 25%（即 75% 透明度，MagicOS 11 流光通透实测）。 */
    const val SURFACE_ALPHA = 0.25f

    /** 高光描边强度 60%（MagicOS 11 边缘高光实测）。 */
    const val DARK_BAR_HIGHLIGHT_STRENGTH = 0.60f

    /** 高光透明度 45%（实测）。 */
    const val HIGHLIGHT_TRANSPARENCY = 0.45f

    /** 折射与流动标准值（回落液态玻璃口径，实测）。 */
    const val REFRACTION_STRENGTH = 100f
    const val LIQUID_VISCOSITY = 25f
    const val FLOW_HORIZONTAL_STRENGTH = 100f
    const val FLOW_VERTICAL_STRENGTH = 100f

    /**
     * 将荣耀官方标准写入全局 [GlassConfig]，保留无字模式、主题、语言、折叠等用户功能开关。
     */
    fun applyTo(base: GlassConfig): GlassConfig = base.copy(
        honorGlassEnabled = HONOR_GLASS_ENABLED,
        liquidGlassEnabled = LIQUID_GLASS_ENABLED,
        solidBarEnabled = SOLID_BAR_ENABLED,
        glassmioEnabled = GLASSMIO_ENABLED,
        outlineEnabled = OUTLINE_ENABLED,
        barHeight = BAR_HEIGHT_DP,
        glasmioBarHeight = BAR_HEIGHT_DP,
        tabWidth = TAB_WIDTH_DP,
        bottomPadding = BOTTOM_PADDING_DP,
        fullBarSideMarginPercent = FULL_BAR_SIDE_MARGIN_PERCENT,
        bottomBarMarginPercent = BOTTOM_BAR_MARGIN_PERCENT,
        cornerRadiusPercent = CORNER_RADIUS_PERCENT,
        iconScale = ICON_SCALE,
        textSize = TEXT_SIZE_SP,
        blurRadius = BLUR_RADIUS,
        lightAlpha = SURFACE_ALPHA,
        darkAlpha = SURFACE_ALPHA,
        darkBarHighlightStrength = DARK_BAR_HIGHLIGHT_STRENGTH,
        highlightTransparency = HIGHLIGHT_TRANSPARENCY,
        refractionStrength = REFRACTION_STRENGTH,
        liquidViscosity = LIQUID_VISCOSITY,
        flowHorizontalStrength = FLOW_HORIZONTAL_STRENGTH,
        flowVerticalStrength = FLOW_VERTICAL_STRENGTH,
        glasmioTransparency = GlassConfig.DEFAULT_GLASMIO_TRANSPARENCY,
        glasmioDiffusionFill = GlassConfig.DEFAULT_GLASMIO_STRENGTH,
        glasmioBlendWeight = GlassConfig.DEFAULT_GLASMIO_STRENGTH,
        glasmioDarkRollOff = GlassConfig.DEFAULT_GLASMIO_STRENGTH,
        glasmioBlurRadius = GlassConfig.DEFAULT_GLASMIO_BLUR_RADIUS,
    )

    /** 判断当前全局设置是否已与荣耀官方标准一致。 */
    fun matches(settings: ManagerSettings): Boolean {
        val g = settings.glass
        return settings.honorGlassEnabled == HONOR_GLASS_ENABLED &&
            settings.liquidGlassEnabled == LIQUID_GLASS_ENABLED &&
            settings.solidBarEnabled == SOLID_BAR_ENABLED &&
            !g.glassmioEnabled &&
            settings.outlineEnabled == OUTLINE_ENABLED &&
            near(g.barHeight, BAR_HEIGHT_DP) &&
            near(g.tabWidth, TAB_WIDTH_DP) &&
            near(g.bottomPadding, BOTTOM_PADDING_DP) &&
            near(g.fullBarSideMarginPercent, FULL_BAR_SIDE_MARGIN_PERCENT) &&
            near(g.bottomBarMarginPercent, BOTTOM_BAR_MARGIN_PERCENT) &&
            near(g.iconScale, ICON_SCALE) &&
            near(g.textSize, TEXT_SIZE_SP) &&
            near(g.blurRadius, BLUR_RADIUS) &&
            near(g.lightAlpha, SURFACE_ALPHA)
    }

    private fun near(a: Float, b: Float): Boolean = abs(a - b) < 0.05f
}
