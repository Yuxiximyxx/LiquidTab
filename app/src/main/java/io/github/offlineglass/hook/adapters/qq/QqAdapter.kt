package io.github.offlineglass.hook.adapters.qq

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.RelativeLayout
import io.github.offlineglass.hook.GlassHostLayout
import io.github.offlineglass.hook.HookCoordinator
import io.github.offlineglass.hook.NavigationCandidate
import io.github.offlineglass.hook.adapters.AppNavigationState
import io.github.offlineglass.hook.adapters.TargetAdapter
import io.github.offlineglass.hook.compat.callbacks.XC_LoadPackage
import io.github.offlineglass.targets.TargetSpec
import java.util.WeakHashMap
import kotlin.math.abs

/**
 * QQ (com.tencent.mobileqq) 首页底栏专属适配器。
 *
 * 复用 LiquidTab 既有底栏渲染管线 (GlassHostLayout + HonorGlassEngine，由 honorGlassEnabled
 * 统一控制并在不可用时自动回落原材质；同时沿用 GlassHostLayout 内置的 QQ 徽章/聊天页隐藏/
 * 图标缩放支持)，本适配器负责：
 * 1. 基于 AieXile/WeChat_LiquidGlass 移植的 QQTabWidget / QQTabLayout 精准定位与唯一形态兜底；
 * 2. Hook setCurrentTab(int) + 反射 getCurrentTab() 实现选中态同步；
 * 3. 隐藏原宿主底栏背景、QQBlurViewWrapper 模糊壳与分割线，消除条后实色带；
 * 4. 放开内容区底部约束并为可滚动列表补足 paddingBottom，保证最后一项可滚出底栏上方。
 *
 * 宿主不崩铁律：所有 hook 与反射均 catch Throwable，定位失败静默放弃、宿主保持原样。
 */
internal object QqAdapter : TargetAdapter {
    override val key = targetSpec.key

    // 保留通用扫描兜底：findNavigation 命中时优先使用，未命中时允许 NavigationFinder 兜底。
    override val ownsNavigationFinding = false
    override val recheckNavigationBindingOnLayout = true
    override val keepNavigationOverlayOnTop = true
    override val clearSourceSelectionSurfaces = true
    override val preserveNativeSourceMetrics = true
    override val hasTransientPageVisibility = true

    private const val SCROLL_PADDING_SCAN_INTERVAL_MS = 400L
    private const val LAST_ROW_GAP_DP = 10f

    private val lastContentScanAt = WeakHashMap<ViewGroup, Long>()
    private val patchedScrollers = WeakHashMap<ViewGroup, Pair<Int, Int>>()

    override fun installHooks(lpparam: XC_LoadPackage.LoadPackageParam, spec: TargetSpec) {
        try {
            QqTabBridge.installTabSwitchHooks(lpparam.classLoader) { view, _ ->
                if (view is ViewGroup && view.isAttachedToWindow) {
                    HookCoordinator.onNavigationView(view, spec)
                }
            }
        } catch (_: Throwable) {
        }
    }

    override fun findNavigation(root: View, spec: TargetSpec): NavigationCandidate? {
        return try {
            val bar = QqTabBridge.locateTabView(root) ?: return null
            if (!acceptsNavigationSource(bar)) return null
            val row = QqTabBridge.findTabRow(bar)
            val slots = QqTabBridge.tabCount(row).takeIf { it in 2..6 }
                ?: spec.preferredSlots.first
            NavigationCandidate(bar, slots, 1_000)
        } catch (_: Throwable) {
            null
        }
    }

    override fun acceptsNavigationSource(navigation: ViewGroup): Boolean {
        return try {
            if (QqTabBridge.isOpaqueChromeView(navigation)) return false
            if (navigation.height <= 0) return true
            val density = navigation.resources.displayMetrics.density
            navigation.height <= (200f * density).toInt()
        } catch (_: Throwable) {
            false
        }
    }

    override fun estimateSlotCount(group: ViewGroup, spec: TargetSpec): Int? {
        return try {
            val row = QqTabBridge.findTabRow(group)
            QqTabBridge.tabCount(row).takeIf { it in 2..6 }
        } catch (_: Throwable) {
            null
        }
    }

    override fun createNavigationState(context: Context): AppNavigationState = QqNavigationState()

    override fun suppressNativeBottomChrome(navigation: ViewGroup) {
        stripChrome(navigation, forceContentPass = false)
    }

    override fun suppressNativeBottomChromeOnRebind(navigation: ViewGroup) {
        synchronized(lastContentScanAt) { lastContentScanAt.remove(navigation) }
        stripChrome(navigation, forceContentPass = true)
    }

    private fun stripChrome(navigation: ViewGroup, forceContentPass: Boolean) {
        try {
            QqTabBridge.stripSolidBackgrounds(navigation)
            QqTabBridge.disableTabWidgetStrips(navigation)

            val density = navigation.resources.displayMetrics.density
            val parent = navigation.parent as? ViewGroup
            if (parent != null) {
                QqTabBridge.hideOwnBlurLayers(parent, navigation)
                QqTabBridge.hideBarHairline(parent, navigation)
                clearBottomBarAncestors(navigation, density)
                QqTabBridge.unclipAncestors(parent)
            }

            val now = SystemClock.uptimeMillis()
            val lastScan = synchronized(lastContentScanAt) { lastContentScanAt[navigation] ?: 0L }
            if (forceContentPass || now - lastScan >= SCROLL_PADDING_SCAN_INTERVAL_MS) {
                synchronized(lastContentScanAt) { lastContentScanAt[navigation] = now }
                extendContentAndPadLists(navigation, density)
            }
        } catch (_: Throwable) {
        }
    }

    /** 仅清底栏尺寸量级的直接/近邻壳层背景，绝不触碰页面级容器背景。 */
    private fun clearBottomBarAncestors(navigation: ViewGroup, density: Float) {
        try {
            val navLoc = IntArray(2).also(navigation::getLocationInWindow)
            val navBottom = navLoc[1] + navigation.height
            val maxShellHeight = (196f * density).toInt()
            val bottomTolerance = (20f * density).toInt()
            var current = navigation.parent as? ViewGroup
            var depth = 0
            while (current != null && depth++ < 3) {
                if (current is GlassHostLayout) break
                val loc = IntArray(2).also(current::getLocationInWindow)
                val bottomDelta = abs((loc[1] + current.height) - navBottom)
                val qualifies = current.height in 1..maxShellHeight &&
                    bottomDelta <= bottomTolerance &&
                    current.width >= navigation.width
                if (!qualifies) break
                if (current.background != null) {
                    current.background = ColorDrawable(Color.TRANSPARENT)
                }
                QqTabBridge.hideOwnBlurLayers(current, navigation)
                QqTabBridge.hideBarHairline(current, navigation)
                current = current.parent as? ViewGroup
            }
        } catch (_: Throwable) {
        }
    }

    /**
     * 让内容区铺至底栏后方，并为可滚动列表补足底部留白，保证最后一项不被悬浮底栏遮挡。
     */
    private fun extendContentAndPadLists(navigation: ViewGroup, density: Float) {
        try {
            val barHeight = navigation.height.takeIf { it > 0 } ?: (56f * density).toInt()
            val reservePx = barHeight + (LAST_ROW_GAP_DP * density).toInt()
            var chainChild: View = navigation
            var ancestor = navigation.parent as? ViewGroup
            var depth = 0
            while (ancestor != null && depth++ < 4) {
                if (ancestor is RelativeLayout) {
                    releaseRelativeAbove(ancestor, chainChild, barHeight, density)
                }
                val backdrop = QqTabBridge.findBackdropSibling(ancestor, chainChild)
                if (backdrop != null && ancestor.height > 0 && backdrop.height >= ancestor.height * 0.45f) {
                    QqTabBridge.extendPagesAndPadScrollers(
                        backdrop = backdrop,
                        reservePx = reservePx,
                        barHeightPx = barHeight,
                        patchedScrollers = patchedScrollers,
                    )
                    return
                }
                chainChild = ancestor
                ancestor = ancestor.parent as? ViewGroup
            }
        } catch (_: Throwable) {
        }
    }

    private fun releaseRelativeAbove(
        layout: RelativeLayout,
        chainChild: View,
        barHeight: Int,
        density: Float,
    ) {
        try {
            if (layout.height <= 0) return
            val layoutLoc = IntArray(2).also(layout::getLocationInWindow)
            val layoutBottom = layoutLoc[1] + layout.height
            val bandSlack = barHeight + (64f * density).toInt()
            for (i in 0 until layout.childCount) {
                val child = layout.getChildAt(i) ?: continue
                if (child === chainChild || child is GlassHostLayout) continue
                val params = child.layoutParams as? RelativeLayout.LayoutParams ?: continue
                val anchorId = params.getRule(RelativeLayout.ABOVE)
                if (anchorId == 0 || child.height < layout.height * 0.4f) continue
                val anchor = layout.findViewById<View>(anchorId) ?: continue
                if (anchor.parent !== layout) continue
                val qualifies = anchor === chainChild || run {
                    val anchorLoc = IntArray(2).also(anchor::getLocationInWindow)
                    layoutBottom - (anchorLoc[1] + anchor.height) in 0..bandSlack
                }
                if (!qualifies) continue
                params.removeRule(RelativeLayout.ABOVE)
                params.height = ViewGroup.LayoutParams.MATCH_PARENT
                child.layoutParams = params
            }
        } catch (_: Throwable) {
        }
    }

    override fun dispatchNavigationTap(source: ViewGroup?, index: Int, slotCount: Int): Boolean {
        val src = source ?: return false
        return try {
            val row = QqTabBridge.findTabRow(src) ?: return false
            val target = QqTabBridge.tabAt(row, index) ?: return false
            if (!target.isAttachedToWindow || target.width <= 0 || target.height <= 0) return false
            if (target.hasOnClickListeners() && target.performClick()) return true
            val now = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, target.width / 2f, target.height / 2f, 0)
            val up = MotionEvent.obtain(now, now + 40L, MotionEvent.ACTION_UP, target.width / 2f, target.height / 2f, 0)
            try {
                target.dispatchTouchEvent(down)
                target.dispatchTouchEvent(up)
                true
            } finally {
                down.recycle()
                up.recycle()
            }
        } catch (_: Throwable) {
            false
        }
    }
}

private class QqNavigationState : AppNavigationState {
    override fun resolveSelectedIndex(source: ViewGroup?, slotCount: Int): Int? {
        val src = source ?: return null
        return try {
            val index = QqTabBridge.currentIndex(src)
            if (index in 0 until slotCount) index else null
        } catch (_: Throwable) {
            null
        }
    }
}
