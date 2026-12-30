package io.github.offlineglass.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.offlineglass.config.GlassConfig
import io.github.offlineglass.config.ManagerSettings
import io.github.offlineglass.config.UiMode
import io.github.offlineglass.targets.TargetSpecRegistry

enum class ManagerPage(
    private val baseTitle: String,
    private val baseSelectedIcon: ImageVector,
    private val baseUnselectedIcon: ImageVector,
) {
    HOME("主页", Icons.Filled.Home, Icons.Outlined.Home),
    APPS("应用", Icons.Filled.Apps, Icons.Outlined.Apps),
    SETTINGS("设置", Icons.Filled.Settings, Icons.Outlined.Settings),
    ;

    val title: String get() = baseTitle
    val selectedIcon: ImageVector get() = baseSelectedIcon
    val unselectedIcon: ImageVector get() = baseUnselectedIcon

    companion object {
        val available: List<ManagerPage> get() = entries
    }
}

internal enum class ManagerHomeSubpage(val title: String) {
    NONE("主页"),
    DONATION("赞助本项目"),
    ACKNOWLEDGEMENTS("致谢"),
    AUTHOR("作者"),
}

data class UiActions(
    val setLanguage: (io.github.offlineglass.config.ManagerLanguage) -> Unit,
    val setUiMode: (UiMode) -> Unit,
    val setDynamicColor: (Boolean) -> Unit,
    val selectGlassmio: () -> Unit,
    val setLiquidGlassEnabled: (Boolean) -> Unit,
    val setHonorGlassEnabled: (Boolean) -> Unit,
    val applyHonorStandard: () -> Unit,
    val setFrostedGlassEnabled: (Boolean) -> Unit,
    val setSolidBarEnabled: (Boolean) -> Unit,
    val setOutlineEnabled: (Boolean) -> Unit,
    val setAppEnabled: (String, Boolean) -> Unit,
    val setGlassConfig: (GlassConfig) -> Unit,
    val previewGlassConfig: (GlassConfig) -> Unit,
    val setAppConfig: (String, GlassConfig) -> Unit,
    val clearAppConfig: (String) -> Unit,
    val applyChanges: () -> Unit,
)

internal fun entryLabels(targetKey: String, settings: io.github.offlineglass.config.ManagerSettings? = null): List<String> {
    val spec = TargetSpecRegistry.all.firstOrNull { it.key == targetKey }
    // YouTube controls retain semantic bit positions, with unavailable roles omitted.
    if (targetKey == "youtube" || targetKey == "netease") return spec?.entryLabels.orEmpty()
    settings?.appEntryLabels?.get(spec?.packageName)?.takeIf { it.isNotEmpty() }?.let { labels ->
        return if (targetKey == "zhihu")
            labels.mapIndexed { index, label -> if (index == 2) "发布" else label }
        else labels
    }
    return when (targetKey) {
    "qq" -> listOf("消息", "联系人", "动态")
    else -> TargetSpecRegistry.all.firstOrNull { it.key == targetKey }?.entryLabels ?: emptyList()
}
}

internal fun GlassConfig.withEntryVisibilityMask(targetKey: String, mask: Int): GlassConfig =
    copy(
        hiddenMask = mask,
        detachedPublish = detachedPublish &&
            !((targetKey == "zhihu" || targetKey == "xianyu" || targetKey == "tiktok" || targetKey == "youtube") &&
                ((hiddenMask or mask) and (1 shl 2)) != 0),
    )

internal val managerMaterialItems = listOf("纯色", "磨砂玻璃", "液态玻璃（glasmio）", "液态玻璃（旧版）")

internal enum class GlasmioParameter(
    val title: String,
    val read: (GlassConfig) -> Float,
    val update: (GlassConfig, Float) -> GlassConfig,
    default: Float = GlassConfig.DEFAULT_GLASMIO_STRENGTH,
    maximum: Float = 100f,
    val suffix: String = "%",
) {
    Blur("背景模糊半径\n默认 0 dp", GlassConfig::glasmioBlurRadius,
        { c, value -> c.copy(glasmioBlurRadius = value) },
        GlassConfig.DEFAULT_GLASMIO_BLUR_RADIUS, GlassConfig.MAX_GLASMIO_BLUR_RADIUS, " dp"),
    Fog("雾状扩散填充强度\n默认 100%", GlassConfig::glasmioDiffusionFill,
        { c, value -> c.copy(glasmioDiffusionFill = value) }, maximum = GlassConfig.MAX_GLASMIO_DIFFUSION_FILL),
    Blend("浅色、深色混合权重\n默认 100%", GlassConfig::glasmioBlendWeight,
        { c, value -> c.copy(glasmioBlendWeight = value) }),
    Tint("玻璃底色透明度\n默认 80% · 100% 为完全透明", GlassConfig::glasmioTransparency,
        { c, value -> c.copy(glasmioTransparency = value) }, GlassConfig.DEFAULT_GLASMIO_TRANSPARENCY),
    DarkRollOff("深色模式亮度压制\n默认 100%", GlassConfig::glasmioDarkRollOff,
        { c, value -> c.copy(glasmioDarkRollOff = value) });

    val range = 0f..maximum
    val detents = listOf(SliderDetent(default, default.toInt().toString() + suffix))
    val formatter: ((Float) -> String)? = if (suffix == " dp") {
        { value -> "%.1f dp".format(value) }
    } else null
}

internal val ManagerSettings.managerMaterialIndex: Int
    get() = when {
        solidBarEnabled -> 0
        liquidGlassEnabled && glass.glassmioEnabled -> 2
        liquidGlassEnabled -> 3
        frostedGlassEnabled -> 1
        else -> -1
    }

internal fun UiActions.selectManagerMaterial(index: Int) {
    when (index) {
        0 -> setSolidBarEnabled(true)
        1 -> setFrostedGlassEnabled(true)
        2 -> selectGlassmio()
        3 -> setLiquidGlassEnabled(true)
    }
}

internal val io.github.offlineglass.config.ManagerSettings.usesGlasmioControls: Boolean
    get() = glass.glassmioEnabled && liquidGlassEnabled && !solidBarEnabled
