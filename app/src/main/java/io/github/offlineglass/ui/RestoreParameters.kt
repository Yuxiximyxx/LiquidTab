package io.github.offlineglass.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restore
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.offlineglass.config.GlassConfig
import io.github.offlineglass.config.ManagerSettings
import top.yukonga.miuix.kmp.basic.Icon

// Restored from the deleted HyperOS home-settings file: the generic
// "restore defaults" toolbar button and slider reset are not HyperOS-specific.
@Composable
internal fun RestoreParametersButton(restore: () -> Unit) {
    if (LocalDemoScene.current != null) return SystemToolbarButton("恢复默认", Icons.Filled.Restore, restore)
    Row(
        Modifier.height(48.dp).clickable(onClick = restore).padding(horizontal = 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(4.dp))
        ManagerMiuixText("恢复默认", fontSize = 14.sp, maxLines = 1)
    }
}

internal fun restoreSettingsSliders(settings: ManagerSettings, actions: UiActions) {
    val c = settings.glass
    val defaults = GlassConfig()
    val layout = c.copy(fullBarSideMarginPercent = 100f, bottomBarMarginPercent = 100f)
    val restored = if (settings.usesGlasmioControls) layout.copy(
        glasmioBarHeight = defaults.glasmioBarHeight, glasmioTransparency = defaults.glasmioTransparency,
        glasmioDiffusionFill = defaults.glasmioDiffusionFill,
        glasmioBlendWeight = defaults.glasmioBlendWeight,
        glasmioDarkRollOff = defaults.glasmioDarkRollOff,
        glasmioBlurRadius = defaults.glasmioBlurRadius,
    ) else layout.copy(
        barHeight = defaults.barHeight, liquidViscosity = defaults.liquidViscosity,
        flowHorizontalStrength = defaults.flowHorizontalStrength, flowVerticalStrength = defaults.flowVerticalStrength,
        lightAlpha = defaults.lightAlpha, darkAlpha = defaults.darkAlpha, blurRadius = defaults.blurRadius,
        highlightTransparency = defaults.highlightTransparency, refractionStrength = defaults.refractionStrength,
        darkBarHighlightStrength = defaults.darkBarHighlightStrength,
    )
    actions.previewGlassConfig(restored)
    actions.setGlassConfig(restored)
}
