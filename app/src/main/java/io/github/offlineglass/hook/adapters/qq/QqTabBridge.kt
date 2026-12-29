/*
 * Portions of this file are ported from AieXile/WeChat_LiquidGlass:
 *   Repository: https://github.com/AieXile/WeChat_LiquidGlass
 *   License: MIT License
 *   Copyright (c) 2026 liuran001
 *
 * Specifically ported for QQ (com.tencent.mobileqq) home bottom bar only:
 * - HostApp.java: QQ package, SplashActivity, QQTabWidget/QQTabLayout,
 *   setCurrentTab/getCurrentTab, QQBlurViewWrapper, TabDragAnimationView definitions.
 * - TabBarBridge.java: QQ tab view discovery (class + unique-shape fallback),
 *   tab row/slot indexing, setCurrentTab hook & getCurrentTab reflective bridge.
 * - LiquidGlassInstaller.java: QQ home bottom bar blur/hairline/background cleanup,
 *   TabWidget strip disabling, bottom frost suppression, content extension and
 *   scrollable bottom padding (including QQ guild/channel pager bottom scrim).
 */
package io.github.offlineglass.hook.adapters.qq

import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TabWidget
import io.github.offlineglass.hook.GlassHostLayout
import io.github.offlineglass.hook.compat.XC_MethodHook
import io.github.offlineglass.hook.compat.XposedBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import kotlin.math.abs

/**
 * QQ 首页底栏定位、切换桥接与原底栏/内容区修整工具。
 *
 * 所有 hook 与反射均遵循「宿主不崩铁律」：捕获 Throwable，失败静默放弃，不影响宿主原样运行。
 */
internal object QqTabBridge {
    const val QQ_PACKAGE = "com.tencent.mobileqq"
    const val LAUNCHER_ACTIVITY = "com.tencent.mobileqq.activity.SplashActivity"
    const val TAB_SWITCH_METHOD = "setCurrentTab"
    const val CURRENT_INDEX_METHOD = "getCurrentTab"
    const val BLUR_WRAPPER_CLASS = "com.tencent.qui.quiblurview.QQBlurViewWrapper"
    const val ICON_CLASS_SUFFIX = "TabDragAnimationView"

    val TAB_VIEW_CLASSES = arrayOf(
        "com.tencent.mobileqq.widget.QQTabWidget",
        "com.tencent.mobileqq.widget.QQTabLayout",
    )

    private const val GUILD_VIEW_PAGER_CONTAINER =
        "com.tencent.mobileqq.guild.discoveryv2.widget.GuildViewPagerContainer"
    private const val DISCOVERY_NEST_SCROLL_VIEW =
        "com.tencent.mobileqq.guild.discoveryv2.widget.DiscoveryNestScrollView"
    private const val CLIPPABLE_CONSTRAINT_LAYOUT =
        "com.tencent.mobileqq.guild.widget.ClippableConstraintLayout"
    private const val OPAQUE_CHROME_ID = "kmr"

    private const val MIN_TABS = 3
    private const val MAX_TABS = 5
    private const val MIN_TAB_HEIGHT_DP = 32f

    @Volatile
    private var switchHooksInstalled = false
    private val lastHookedIndices = WeakHashMap<View, Int>()
    private val frostMethods = HashMap<Class<*>, Pair<Method, Method>>()
    private val noFrostClasses = HashSet<Class<*>>()

    fun isTabViewClass(className: String?): Boolean {
        if (className.isNullOrEmpty()) return false
        for (target in TAB_VIEW_CLASSES) {
            if (target == className) return true
        }
        return false
    }

    fun isHiddenSibling(className: String?): Boolean =
        className == BLUR_WRAPPER_CLASS

    fun isTabIconClass(className: String?): Boolean =
        !className.isNullOrEmpty() && className.endsWith(ICON_CLASS_SUFFIX)

    fun isOpaqueChromeView(view: View): Boolean = try {
        isHiddenSibling(view.javaClass.name) ||
            (view.id != View.NO_ID &&
                view.resources.getResourceEntryName(view.id) == OPAQUE_CHROME_ID)
    } catch (_: Throwable) {
        false
    }

    /**
     * Hook QQTabWidget / QQTabLayout 的 setCurrentTab(int) 以追踪原生选中态并触发重绑。
     * 任一类或方法在特定 QQ 版本不存在时静默跳过。
     */
    fun installTabSwitchHooks(
        classLoader: ClassLoader,
        onTabChanged: (View, Int) -> Unit,
    ) {
        if (switchHooksInstalled) return
        try {
            val hookedMethods = HashSet<Method>()
            var hookedCount = 0
            for (className in TAB_VIEW_CLASSES) {
                val cls = try {
                    classLoader.loadClass(className)
                } catch (_: Throwable) {
                    continue
                }
                val method = try {
                    findSwitchMethod(cls, TAB_SWITCH_METHOD)
                } catch (_: Throwable) {
                    continue
                }
                if (method.returnType != Void.TYPE || Modifier.isStatic(method.modifiers)) continue
                if (!hookedMethods.add(method)) continue
                val inherited = method.declaringClass != cls
                try {
                    XposedBridge.hookMethod(method, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            try {
                                val view = param.thisObject as? View ?: return
                                val index = param.args.firstOrNull() as? Int ?: return
                                if (inherited && !isTabViewClass(view.javaClass.name)) return
                                synchronized(lastHookedIndices) {
                                    lastHookedIndices[view] = index
                                }
                                onTabChanged(view, index)
                            } catch (_: Throwable) {
                            }
                        }
                    })
                    hookedCount++
                    XposedBridge.log("[OfflineGlass][QQ] hooked $className.$TAB_SWITCH_METHOD(int)")
                } catch (_: Throwable) {
                }
            }
            if (hookedCount > 0) {
                switchHooksInstalled = true
            }
        } catch (_: Throwable) {
        }
    }

    private fun findSwitchMethod(cls: Class<*>, name: String): Method = try {
        cls.getDeclaredMethod(name, Int::class.javaPrimitiveType)
    } catch (_: NoSuchMethodException) {
        cls.getMethod(name, Int::class.javaPrimitiveType)
    }

    fun lastSelectedIndex(tabView: View?): Int? {
        if (tabView == null) return null
        return synchronized(lastHookedIndices) { lastHookedIndices[tabView] }
    }

    /**
     * 定位 QQ 首页底栏容器：
     * 1) 首选按类名匹配可见、位于屏幕底部的 QQTabWidget / QQTabLayout；
     * 2) 兜底沿用 AieXile/WeChat_LiquidGlass 的唯一形态匹配 (3..5 个等宽底栏项)。
     */
    fun locateTabView(root: View): ViewGroup? = try {
        findTabViewByClass(root) ?: findUniqueTabViewByShape(root)
    } catch (_: Throwable) {
        null
    }

    private fun findTabViewByClass(root: View): ViewGroup? {
        if (root.width <= 0 || root.height <= 0) return null
        val rootRect = Rect()
        if (!root.getGlobalVisibleRect(rootRect)) return null
        val candidates = ArrayList<Pair<ViewGroup, Rect>>(2)
        val stack = ArrayDeque<Pair<View, Int>>()
        stack += root to 0
        var visited = 0
        while (stack.isNotEmpty() && visited++ < 4_000) {
            val (view, depth) = stack.removeLast()
            if (view is GlassHostLayout) continue
            if (view is ViewGroup && view.visibility == View.VISIBLE &&
                view.width > 0 && view.height > 0 &&
                isTabViewClass(view.javaClass.name) &&
                !isOpaqueChromeView(view)
            ) {
                val rect = Rect()
                if (view.getGlobalVisibleRect(rect) &&
                    rect.bottom >= rootRect.top + root.height * 0.72f
                ) {
                    candidates += view to rect
                }
            }
            if (view is ViewGroup && depth < 18) {
                for (i in view.childCount - 1 downTo 0) {
                    stack += view.getChildAt(i) to (depth + 1)
                }
            }
        }
        return candidates.minWithOrNull(
            compareBy<Pair<ViewGroup, Rect>> { abs(rootRect.bottom - it.second.bottom) }
                .thenBy { it.first.height },
        )?.first
    }

    private fun findUniqueTabViewByShape(root: View): ViewGroup? {
        val matches = ArrayList<ViewGroup>(2)
        collectShapes(root, matches, 0)
        return if (matches.size == 1) matches[0] else null
    }

    private fun collectShapes(view: View, matches: MutableList<ViewGroup>, depth: Int) {
        if (depth > 18 || matches.size > 1) return
        if (view !is ViewGroup || view is GlassHostLayout || view.visibility != View.VISIBLE) return
        if (isOpaqueChromeView(view)) return
        if (looksLikeTabRow(view)) {
            val wrapper = tightestWrapper(view)
            if (!isOpaqueChromeView(wrapper) && matches.none { it === wrapper }) {
                matches += wrapper
            }
        }
        for (i in 0 until view.childCount) {
            collectShapes(view.getChildAt(i), matches, depth + 1)
        }
    }

    private fun looksLikeTabRow(view: ViewGroup): Boolean {
        if (view.width <= 0 || view.height <= 0) return false
        var firstVisible: View? = null
        var prevRight = Int.MIN_VALUE
        var visibleCount = 0
        var selectedCount = 0
        var sequentialTags = true
        for (i in 0 until view.childCount) {
            val child = view.getChildAt(i) ?: continue
            if (child.visibility != View.VISIBLE) continue
            if (firstVisible == null) {
                firstVisible = child
            } else if (abs(child.width - firstVisible.width) > 2) {
                return false
            }
            if (child.left < prevRight) return false
            prevRight = child.right
            val tag = child.tag
            if (tag !is Int || tag != i) sequentialTags = false
            if (child.isSelected) selectedCount++
            visibleCount++
        }
        if (firstVisible == null || visibleCount !in MIN_TABS..MAX_TABS) return false
        val rootView = view.rootView ?: return false
        if (rootView.width <= 0 || rootView.height <= 0) return false
        if (view.width < rootView.width * 0.6f) return false
        val minTabHeightPx = view.resources.displayMetrics.density * MIN_TAB_HEIGHT_DP
        if (firstVisible.height < minTabHeightPx) return false
        val viewLoc = IntArray(2).also(view::getLocationOnScreen)
        val rootLoc = IntArray(2).also(rootView::getLocationOnScreen)
        val bottomGap = (rootLoc[1] + rootView.height) - (viewLoc[1] + view.height)
        if (bottomGap > rootView.height * 0.25f) return false
        return sequentialTags || selectedCount == 1
    }

    private fun tightestWrapper(row: ViewGroup): ViewGroup {
        var current = row
        var parent = row.parent
        while (parent is ViewGroup && parent !is GlassHostLayout) {
            if (parent.height > row.height * 1.6f) break
            current = parent
            parent = parent.parent
        }
        return current
    }

    fun findTabRow(tabView: ViewGroup?): ViewGroup? {
        if (tabView == null) return null
        var fallback: ViewGroup? = null
        for (i in 0 until tabView.childCount) {
            val child = tabView.getChildAt(i)
            if (child is LinearLayout && child.orientation == LinearLayout.HORIZONTAL && child.childCount >= 2) {
                if (child.visibility == View.VISIBLE) return child
                if (fallback == null) fallback = child
            }
        }
        if ((tabView is LinearLayout && tabView.orientation == LinearLayout.HORIZONTAL && tabView.childCount >= 2) ||
            looksLikeTabRow(tabView)
        ) {
            return tabView
        }
        return fallback
    }

    fun tabCount(row: ViewGroup?): Int {
        if (row == null) return 0
        var count = 0
        for (i in 0 until row.childCount) {
            if (row.getChildAt(i)?.visibility != View.GONE) count++
        }
        return count
    }

    fun tabAt(row: ViewGroup?, slotIndex: Int): View? {
        if (row == null || slotIndex < 0) return null
        var visibleIdx = 0
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i) ?: continue
            if (child.visibility != View.GONE) {
                if (visibleIdx == slotIndex) return child
                visibleIdx++
            }
        }
        return null
    }

    fun slotForIndex(row: ViewGroup?, rawIndex: Int): Int {
        if (row == null || rawIndex < 0) return -1
        var fallback = -1
        var visibleIdx = 0
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i) ?: continue
            if (child.visibility != View.GONE) {
                val tag = child.tag
                if (tag is Int && tag == rawIndex) return visibleIdx
                if (i == rawIndex) fallback = visibleIdx
                visibleIdx++
            }
        }
        return fallback
    }

    fun selectedIndex(row: ViewGroup?): Int {
        if (row == null) return -1
        var visibleIdx = 0
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i) ?: continue
            if (child.visibility != View.GONE) {
                if (child.isSelected) return visibleIdx
                visibleIdx++
            }
        }
        return -1
    }

    /**
     * 读取 QQ 底栏当前选中槽位：
     * 1) 优先查可见子项的 isSelected；
     * 2) 其次反射调用 getCurrentTab() 并经 slotForIndex 映射；
     * 3) 最后回落到 setCurrentTab hook 记录的下标。
     */
    fun currentIndex(tabView: View?): Int {
        if (tabView == null) return -1
        val row = (tabView as? ViewGroup)?.let(::findTabRow)
        val bySelected = selectedIndex(row)
        if (bySelected >= 0) return bySelected
        try {
            val raw = tabView.javaClass.getMethod(CURRENT_INDEX_METHOD).invoke(tabView)
            if (raw is Int) {
                val mapped = if (row != null) slotForIndex(row, raw) else raw
                if (mapped >= 0) return mapped
            }
        } catch (_: Throwable) {
        }
        val hooked = lastSelectedIndex(tabView) ?: return -1
        return if (row != null) slotForIndex(row, hooked).takeIf { it >= 0 } ?: hooked else hooked
    }

    /** 查找与底栏同级面积最大的可见内容/背景容器 (排除 QQBlurViewWrapper 与 GlassHostLayout)。 */
    fun findBackdropSibling(parent: ViewGroup, bar: View): ViewGroup? {
        var best: ViewGroup? = null
        var bestArea = 0
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i) ?: continue
            if (child === bar || child is GlassHostLayout) continue
            if (child !is ViewGroup || child.visibility != View.VISIBLE) continue
            if (isHiddenSibling(child.javaClass.name)) continue
            val area = child.width * child.height
            if (area > bestArea) {
                bestArea = area
                best = child
            }
        }
        return best
    }

    /** 隐藏 QQ 自身模糊底栏壳 (QQBlurViewWrapper)，防止玻璃条后残留实色/重模糊带。 */
    fun hideOwnBlurLayers(parent: ViewGroup, bar: View) {
        try {
            for (i in 0 until parent.childCount) {
                val child = parent.getChildAt(i) ?: continue
                if (child === bar || child is GlassHostLayout) continue
                if (isHiddenSibling(child.javaClass.name)) {
                    if (child.visibility != View.INVISIBLE) child.visibility = View.INVISIBLE
                    if (child.alpha != 0f) child.alpha = 0f
                }
            }
        } catch (_: Throwable) {
        }
    }

    /** 隐藏底栏上方 1–2px 全宽分割线。 */
    fun hideBarHairline(parent: ViewGroup, bar: View) {
        try {
            val maxHairlinePx = (parent.resources.displayMetrics.density * 1.5f).toInt().coerceAtLeast(2)
            for (i in 0 until parent.childCount) {
                val child = parent.getChildAt(i) ?: continue
                if (child === bar || child is ViewGroup) continue
                if (child.visibility == View.VISIBLE &&
                    child.height in 1..maxHairlinePx &&
                    child.width >= parent.width * 0.9f &&
                    child.background != null
                ) {
                    child.visibility = View.INVISIBLE
                }
            }
        } catch (_: Throwable) {
        }
    }

    /** 清除底栏及两层子容器上的实色背景。 */
    fun stripSolidBackgrounds(view: View) {
        try {
            if (view.background != null) view.background = ColorDrawable(Color.TRANSPARENT)
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    val child = view.getChildAt(i) ?: continue
                    if (child.background != null && !isTabIconClass(child.javaClass.name)) {
                        child.background = null
                    }
                    if (child is ViewGroup) {
                        for (j in 0 until child.childCount) {
                            val grand = child.getChildAt(j) ?: continue
                            if (grand.background != null && !isTabIconClass(grand.javaClass.name)) {
                                grand.background = null
                            }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun disableTabWidgetStrips(view: View) {
        try {
            if (view is TabWidget) {
                view.isStripEnabled = false
                view.setDividerDrawable(null)
            }
        } catch (_: Throwable) {
        }
    }

    /** 清除页面视图可能自带的底部磨砂高度 (getBottomBlurAreaHeight / setBottomBlurAreaHeight)。 */
    fun dropBottomFrost(view: View) {
        try {
            val cls = view.javaClass
            var pair = frostMethods[cls]
            if (pair == null && cls !in noFrostClasses) {
                pair = try {
                    cls.getMethod("getBottomBlurAreaHeight") to
                        cls.getMethod("setBottomBlurAreaHeight", Int::class.javaPrimitiveType)
                } catch (_: Throwable) {
                    noFrostClasses += cls
                    null
                }
                if (pair != null) frostMethods[cls] = pair
            }
            if (pair != null) {
                val current = pair.first.invoke(view) as? Int ?: 0
                if (current != 0) pair.second.invoke(view, 0)
            }
        } catch (_: Throwable) {
        }
    }

    /**
     * 将内容区向下延展至底栏后方，并为内部垂直可滚动列表补足底部 paddingBottom + clipToPadding=false，
     * 保证最后一项可滚出悬浮底栏上方；原始 padding 记录在 patchedScrollers 中避免重复累加。
     */
    fun extendPagesAndPadScrollers(
        backdrop: ViewGroup,
        reservePx: Int,
        barHeightPx: Int,
        patchedScrollers: MutableMap<ViewGroup, Pair<Int, Int>>,
    ) {
        try {
            val parent = backdrop.parent as? ViewGroup
            if (parent != null) stretchToBottom(backdrop, parent.height)
            val height = backdrop.height
            for (i in 0 until backdrop.childCount) {
                val child = backdrop.getChildAt(i) as? ViewGroup ?: continue
                dropBottomFrost(child)
                stretchToBottom(child, height)
                if (child.paddingBottom > 0) {
                    child.clipToPadding = false
                    child.setPadding(child.paddingLeft, child.paddingTop, child.paddingRight, 0)
                }
                for (j in 0 until child.childCount) {
                    val grand = child.getChildAt(j) ?: continue
                    if (grand.visibility == View.VISIBLE && height > 0 && grand.height >= height / 2) {
                        stretchToBottom(grand, height)
                    }
                }
                if (reservePx > 0) {
                    padScrollersBottom(child, reservePx, barHeightPx, patchedScrollers, 0)
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun stretchToBottom(view: View, parentHeight: Int) {
        if (parentHeight <= 0 || parentHeight - view.bottom <= 8) return
        val params = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        var changed = false
        if (params.bottomMargin != 0) {
            params.bottomMargin = 0
            changed = true
        }
        if (params.height >= 0) {
            params.height = ViewGroup.LayoutParams.MATCH_PARENT
            changed = true
        }
        if (changed) view.layoutParams = params
    }

    private fun padScrollersBottom(
        group: ViewGroup,
        reservePx: Int,
        barHeightPx: Int,
        patchedScrollers: MutableMap<ViewGroup, Pair<Int, Int>>,
        depth: Int,
    ) {
        if (depth > 12) return
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i) ?: continue
            if (child.visibility == View.GONE || child is GlassHostLayout) continue
            if (isViewPager2Recycler(child)) {
                extendQqChannelPager(group, child, barHeightPx)
                padScrollersBottom(child as ViewGroup, reservePx, barHeightPx, patchedScrollers, depth + 1)
            } else if (child is ViewGroup && child.javaClass.name == DISCOVERY_NEST_SCROLL_VIEW) {
                padScrollersBottom(child, reservePx, barHeightPx, patchedScrollers, depth + 1)
            } else if (isVerticalScroller(child)) {
                val scroller = child as ViewGroup
                if (child.top <= 8 && group.height - child.bottom > 8) {
                    stretchToBottom(child, group.height)
                }
                applyScrollerPadding(scroller, reservePx, patchedScrollers)
            } else if (child is ViewGroup) {
                padScrollersBottom(child, reservePx, barHeightPx, patchedScrollers, depth + 1)
            }
        }
    }

    private fun applyScrollerPadding(
        scroller: ViewGroup,
        reservePx: Int,
        patchedScrollers: MutableMap<ViewGroup, Pair<Int, Int>>,
    ) {
        val targetBottom = synchronized(patchedScrollers) {
            val prev = patchedScrollers[scroller]
            if (prev != null) {
                val (origBottom, appliedExtra) = prev
                if (appliedExtra == reservePx &&
                    scroller.paddingBottom >= origBottom + reservePx &&
                    !scroller.clipToPadding
                ) {
                    return
                }
                patchedScrollers[scroller] = origBottom to reservePx
                origBottom + reservePx
            } else {
                val origBottom = scroller.paddingBottom
                patchedScrollers[scroller] = origBottom to reservePx
                origBottom + reservePx
            }
        }
        if (scroller.clipToPadding) scroller.clipToPadding = false
        if (scroller.paddingBottom < targetBottom) {
            scroller.setPadding(
                scroller.paddingLeft,
                scroller.paddingTop,
                scroller.paddingRight,
                targetBottom,
            )
        }
    }

    private fun extendQqChannelPager(parent: ViewGroup, pagerRecycler: View, barHeightPx: Int) {
        if (barHeightPx <= 0) return
        val grandParent = parent.parent as? ViewGroup ?: return
        if (grandParent.javaClass.name != GUILD_VIEW_PAGER_CONTAINER) return
        hideQqChannelBottomScrim(grandParent, barHeightPx)
        val gap = parent.height - pagerRecycler.bottom
        if (gap <= 8 || abs(gap - barHeightPx) > 8 || pagerRecycler.top > 8) return
        val pb = parent.paddingBottom
        if (pb in 1..(gap + 8)) {
            parent.setPadding(parent.paddingLeft, parent.paddingTop, parent.paddingRight, 0)
        }
        stretchToBottom(pagerRecycler, parent.height)
    }

    private fun hideQqChannelBottomScrim(start: ViewGroup, barHeightPx: Int) {
        var current = start.parent
        while (current is ViewGroup) {
            if (current.javaClass.name == CLIPPABLE_CONSTRAINT_LAYOUT) {
                for (i in 0 until current.childCount) {
                    val child = current.getChildAt(i) ?: continue
                    if (child.javaClass == View::class.java &&
                        !child.isClickable && !child.isFocusable &&
                        child.alpha != 0f &&
                        child.left == 0 && child.right == current.width &&
                        child.bottom == current.bottom - current.top &&
                        abs(child.height - barHeightPx) <= 8
                    ) {
                        child.alpha = 0f
                    }
                }
                return
            }
            current = current.parent
        }
    }

    private fun isViewPager2Recycler(view: View): Boolean {
        if (view !is ViewGroup) return false
        var cls: Class<*>? = view.javaClass
        while (cls != null && cls != ViewGroup::class.java) {
            if (cls.name == "androidx.viewpager2.widget.ViewPager2\$RecyclerViewImpl") return true
            cls = cls.superclass
        }
        return false
    }

    private fun isVerticalScroller(view: View): Boolean {
        if (view !is ViewGroup) return false
        if (view is ScrollView || view is AbsListView) return true
        var cls: Class<*>? = view.javaClass
        var hops = 0
        while (cls != null && cls != ViewGroup::class.java && hops++ < 6) {
            val name = cls.name
            if (name == "androidx.recyclerview.widget.RecyclerView" ||
                name == "androidx.core.widget.NestedScrollView"
            ) {
                return true
            }
            cls = cls.superclass
        }
        return false
    }

    fun unclipAncestors(start: ViewGroup?) {
        try {
            var current = start
            var depth = 0
            while (current != null && depth++ < 12) {
                if (current.clipChildren) current.clipChildren = false
                if (current.clipToPadding) current.clipToPadding = false
                if (current.id == android.R.id.content) return
                current = current.parent as? ViewGroup
            }
        } catch (_: Throwable) {
        }
    }
}
