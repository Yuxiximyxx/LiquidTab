package io.github.offlineglass.hook.adapters.qq

import io.github.offlineglass.targets.AdapterSource
import io.github.offlineglass.targets.TargetSpec

/**
 * QQ (com.tencent.mobileqq) 首页底栏适配规格。
 *
 * 定位特征参考来源:
 * - AieXile/WeChat_LiquidGlass (https://github.com/AieXile/WeChat_LiquidGlass),
 *   MIT License, Copyright (c) 2026 liuran001 (QQ 9.3.70 / 9.3.90 首页底栏真机验证记录)。
 * - LiquidTab 既有 QQ 9.3.30+ 管线信号 (SplashActivity / MainFragment / QQTabLayout /
 *   QQBlurViewWrapper / TabDragAnimationView)。
 *
 * 说明:
 * - 主 Activity: com.tencent.mobileqq.activity.SplashActivity。
 * - 底栏控件类: com.tencent.mobileqq.widget.QQTabWidget / com.tencent.mobileqq.widget.QQTabLayout。
 * - 底栏文字: QQ 标准 3 槽位为「消息 / 联系人 / 动态」，部分版本/设置下可能开启频道或小世界
 *   (4–5 槽位，具体标签随版本与开关变化，不硬编码未核实的第 4/5 槽文案)。entryLabels 与
 *   UiModels.kt 保持一致为 3 项，preferredSlots 放宽至 3..5 以兼容多槽位。
 * - 资源 ID 在 QQ 不同版本中多为混淆名 (如 9.3.30 的 kmr 为底栏背景壳而非 Tab 行)，
 *   idHints 仅保留通用兜底提示，实际定位由 QqAdapter.findNavigation 按类名与结构优先完成。
 */
internal val targetSpec: TargetSpec = TargetSpec(
    key = "qq",
    packageName = "com.tencent.mobileqq",
    displayName = "QQ",
    source = AdapterSource.DEDICATED,
    activityHints = setOf(
        "com.tencent.mobileqq.activity.SplashActivity",
    ),
    idHints = setOf("tabs", "tab_bar", "bottom_tab"),
    classHints = setOf(
        "QQTabWidget",
        "QQTabLayout",
        "TabDragAnimationView",
    ),
    textHints = setOf("消息", "联系人", "动态"),
    preferredSlots = 3..5,
    defaultAccentColor = 0xFF0099FF.toInt(),
    entryLabels = listOf("消息", "联系人", "动态"),
    drawsNavigationInOptics = true,
    glassAccentColor = 0xFF0099FF.toInt(),
    sceneVisibilityAnimation = true,
)
