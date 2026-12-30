# LiquidTab 全适配应用荣耀流光通透（Honor Glass）接入审计

> 审计范围：`app/src/main/java/io/github/offlineglass/hook/adapters/` 全部 43 个目录 + `targets/TargetSpecRegistry.kt`（41 个注册目标）+ `targets/AppCatalog.kt`（38 个活跃目标 + 3 个归档目标）。
> 判定口径：底栏是否经由 `GlassHostLayout` + `HonorGlassEngine`（`honorGlassEnabled` 生效、父容器通过 `canAttachHonorSibling`、主窗口通过 `!isIndependentPopupWindow`、非 `solidBarEnabled`），且任何加载/运行期失败均通过 `failHonorGlass()` 自动回落 LiquidTab 原材质。

## 总体结论

- **活跃适配应用（38 个）**：**全部 38 个应用的主底栏均已接入荣耀流光通透原生玻璃路径**（36 个由 `GlassInstaller` 挂载到 `android.R.id.content` (`FrameLayout`)；`Reddit` 挂载到 `RedditDrawer.content` (`FrameLayout`)；`ChatGPT` 由 `ChatGptBottomBar` 直接构建 `GlassHostLayout` 挂载到 `android.R.id.content` (`FrameLayout`)；`小红书` 在 `wantsHonorGlass() == true` 时自动让出 `XhsGlasmio` 改走荣耀原生玻璃）。
- **独立发布圆钮（如掌盟、小黑盒、小红书、贴吧、抖音、TikTok、闲鱼、B站等）**：当 `AdapterBarLayout.actionSize > 0` 时，`GlassHostLayout` 同步挂载 `honorActionView`，主条与发布圆钮各自独立成形。
- **常见体感「未接上荣耀底栏」的两类客观原因**：
  1. **作用域未预置（10 个活跃应用）**：`arrays.xml` 的 `xposedscope` 未包含掌盟、小黑盒、QQ、Spotify、Apple Music、Apple Music 古典乐、微信读书、番茄免费小说、华为运动健康、X，需在 LSPosed 管理器手动勾选（本分支遵循约束不改动作用域）。
  2. **非底栏次级悬浮件主动回落**：独立子窗口（`PopupWindow`）、流式容器（`LinearLayout` 等）内的顶栏/菜单，以及使用定制 `RenderNode` / `GlasmioControls` 的页内搜索框、评论栏、购物车按钮、FAB 等无法安全插入同级 `HnVisualEffectLayout`，主动保留原材质渲染。

---

## 全量审计清单

### 一、活跃适配应用（38 个）

| # | 应用名 | 目录 Key | 包名 | 主底栏接入荣耀材质 | 挂载路径与回落 / 未接原因说明 |
|---|---|---|---|---|---|
| 1 | 哔哩哔哩 | `bilibili` | `tv.danmaku.bili` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。次级件：`BilibiliSearchMenu` 为独立 `PopupWindow` 子窗口（`isIndependentPopupWindow` 拦截回落）；评论/播放列表/搜索页控件走 `GlasmioControls`（非 `GlassHostLayout`）。 |
| 2 | 哔哩哔哩国际版 | `bilibili_in` | `com.bilibili.app.in` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。 |
| 3 | 美团外卖 | `meituan` | `com.sankuai.meituan.takeoutnew` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。 |
| 4 | 美团 | `meituan_main` | `com.sankuai.meituan` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。次级件：购物车液态按钮 `MeituanMainCartLiquidButtons` 走 `GlasmioControls`。 |
| 5 | 网易云音乐 | `netease` | `com.netease.cloudmusic` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。 |
| 6 | QQ音乐 | `qqmusic` | `com.tencent.qqmusic` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效；迷你播放器 `QqMusicPlayerGlass` 走 `GlassHostLayout`（父容器为流式容器时自动回落）。 |
| 7 | 掌上英雄联盟 | `qtl` | `com.tencent.qt.qtl` | **是** | 主底栏及独立发布圆钮经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，主条与发布钮断开、条身透明；失败自动回落。注：不在 `xposedscope` 默认列表，需手动勾选作用域。 |
| 8 | 小黑盒 | `heybox` | `com.max.xiaoheihe` | **是** | 主底栏及独立发布圆钮经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。注：不在 `xposedscope` 默认列表，需手动勾选作用域。 |
| 9 | Spotify | `spotify` | `com.spotify.music` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效。次级顶栏（`SpotifyHomeTopBar` 等）若挂载于 `LinearLayout` 流式容器则由 `canAttachHonorSibling` 拦截回落。注：需手动勾选作用域。 |
| 10 | Apple Music | `apple_music` | `com.apple.android.music` | **是** | 主底栏、紧凑栏、迷你播放器走 `GlassHostLayout` 生效。次级件：`AppleMusicOverflowMenu` 为独立 `PopupWindow` 子窗口回落；艺人/歌单页控件走 `GlasmioControls`。注：需手动勾选作用域。 |
| 11 | Apple Music 古典乐 | `apple_classical` | `com.apple.android.music.classical` | **是** | 主底栏、紧凑栏、迷你播放器、顶栏均走 `GlassHostLayout` 生效，失败自动回落。注：需手动勾选作用域。 |
| 12 | 小红书 | `xhs` | `com.xingin.xhs` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`)，`wantsHonorGlass() == true` 时关闭 `isGlasmioNavigation` 并走荣耀原生玻璃，失败自动回落至 `XhsGlasmio`/原材质。次级件：笔记页按钮 `XhsNoteButtons` 走 `XhsGlasmio`；流式顶栏按父容器回落。 |
| 13 | 拼多多 | `pdd` | `com.xunmeng.pinduoduo` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。 |
| 14 | 淘宝 | `taobao` | `com.taobao.taobao` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。次级件：购物车原生按钮 `TaobaoCartNativeButtons` 走 `GlasmioControls`。 |
| 15 | 高德地图 | `amap` | `com.autonavi.minimap` | **是（主底栏）** | 主底栏（`LiteTabBar`）经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。次级件：首页搜索框与地图浮层（`AmapHomeMaterial` / `AmapFloatGlassOverlay` / `AmapSearchGlass`）使用定制 `RenderNode.setBackdropRenderEffect` 与 `Drawable` 绘制，不经 `GlassHostLayout`，保留定制渲染。 |
| 16 | 抖音 | `douyin` | `com.ss.android.ugc.aweme` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。次级件：聊天输入栏/评论条/顶栏若挂在 `LinearLayout` 流式容器则由 `canAttachHonorSibling` 拦截回落。 |
| 17 | 红果免费短剧 | `hongguo` | `com.phoenix.read` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，顶栏 `HongguoTopBar` 经 `TopBarChannelHost` 走 `GlassHostLayout`，失败自动回落。 |
| 18 | TikTok | `tiktok` | `com.zhiliaoapp.musically` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效；顶栏 `TikTokTopBar` 若挂在流式容器内则自动回落。 |
| 19 | 菜鸟 | `cainiao` | `com.cainiao.wireless` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。 |
| 20 | 闲鱼 | `xianyu` | `com.taobao.idlefish` | **是** | 主底栏及独立快捷键经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。 |
| 21 | 京东 | `jd` | `com.jingdong.app.mall` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。次级件：购物车按钮 `JdCartLiquidButtons` 走 `GlasmioControls`。 |
| 22 | 百度贴吧 | `tieba` | `com.baidu.tieba` | **是** | 主底栏及独立发布钮经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效；顶栏 `TiebaTopBar` 视父容器回落。 |
| 23 | YouTube | `youtube` | `com.google.android.youtube` | **是** | 主底栏及独立创作钮经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。 |
| 24 | 微博 | `weibo` | `com.sina.weibo` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效；顶栏 `WeiboHomeTopBar` 与详情条 `WeiboDetailGlass` 走 `GlassHostLayout`，失败自动回落。 |
| 25 | 微信 | `wechat` | `com.tencent.mm` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。次级件：`WeChatConversationGlassPanel`、`WeChatMessageMenuGlass` 挂于独立 `PopupWindow` 子窗口（`isIndependentPopupWindow` 拦截回落）；`WeChatTopActions` 挂于流式容器时回落；`WeChatFoldTouchProxy` 走 `GlasmioControls`。 |
| 26 | QQ | `qq` | `com.tencent.mobileqq` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。注：不在 `xposedscope` 默认列表，需手动勾选作用域。 |
| 27 | 微信读书 | `weread` | `com.tencent.weread` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。注：需手动勾选作用域。 |
| 28 | 番茄免费小说 | `fanqie` | `com.dragon.read` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。注：需手动勾选作用域。 |
| 29 | 移动交通大学 | `xjtu` | `com.supwisdom.xjtu` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。 |
| 30 | 知乎 | `zhihu` | `com.zhihu.android` | **是** | 主底栏及独立发布钮经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。 |
| 31 | ChatGPT | `chatgpt` | `com.openai.chatgpt` | **是** | 主底栏由 `ChatGptBottomBar` 直接构造 `GlassHostLayout` 并挂载至 `android.R.id.content` (`FrameLayout`)，非 `externalNavigationConfig`，荣耀材质路径正常生效并支持失败回落。次级件：`ChatGptNativeMaterial` 走 `GlasmioControls`。 |
| 32 | 华为运动健康 | `huawei_health` | `com.huawei.health` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。注：需手动勾选作用域。 |
| 33 | X | `x` | `com.twitter.android` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。次级件：`XFloatingFab` / `XReplyMaterial` 走 `GlasmioControls`。注：需手动勾选作用域。 |
| 34 | Instagram | `instagram` | `com.instagram.android` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。 |
| 35 | Facebook | `facebook` | `com.facebook.katana` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。 |
| 36 | Reddit | `reddit` | `com.reddit.frontpage` | **是** | 主底栏经 `GlassInstaller` 挂载至 `RedditDrawer.content`（`FrameLayout`，通过 `canAttachHonorSibling`），顶栏 `RedditTopChrome` 亦走 `GlassHostLayout`，失败自动回落。 |
| 37 | Quora | `quora` | `com.quora.android` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效；顶栏 `QuoraTopBar` 若挂在流式容器内则自动回落。 |
| 38 | Telegram | `telegram` | `org.telegram.messenger` | **是** | 主底栏经 `GlassInstaller` → `GlassHostLayout` (`FrameLayout`) 生效，失败自动回落。 |

### 二、已归档适配目标（3 个，在 `AppCatalog.archivedKeys` 中未启用）

| # | 应用名 | 目录 Key | 包名 | 主底栏接入荣耀材质 | 未接 / 状态说明 |
|---|---|---|---|---|---|
| 39 | 哈啰 | `hellobike` | `com.jingyao.easybike` | 否（已归档） | 在 `AppCatalog.archivedKeys` 中停用，运行期不挂载底栏；底层通用路径具备 `GlassHostLayout` 能力。 |
| 40 | 汽水音乐 | `qishui` | `com.luna.music` | 否（已归档） | 在 `AppCatalog.archivedKeys` 中停用，运行期不挂载底栏；底层具备 `GlassHostLayout` 能力。 |
| 41 | 系统选择器 | `system_picker` | `com.android.intentresolver` | 否（已归档） | 在 `AppCatalog.archivedKeys` 中停用，且为系统弹窗场景，非常规应用底栏。 |

### 三、非应用辅助目录（2 个，无 `TargetSpec`）

| 目录 | 用途 | 荣耀材质说明 |
|---|---|---|
| `bilibili_ambient` | B站视频氛围光渲染引擎 | 非底栏（视频边缘环境光效，使用独立 Window/Surface 渲染）。 |
| `home_glass` | 桌面玻璃光晕/边缘色彩辅助工具 | 非独立应用底栏。 |
