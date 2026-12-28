# 广告位静态核对与实机调试（2026-12-27）

第一轮仅分析本地 `com.netease.cloudmusic` 安装包。用 `android analyze --analysis=basic` 核对版本，读取各 DEX 的方法定义、访问标志、常量和调用引用，再反汇编入口及其调用方。两版分别核对了 61 个相关方法的签名（包括辅助方法，并非 61 个广告位）。没有把宿主包、反汇编文件或响应样本加入仓库。

| 版本 | versionCode | APK SHA-256 |
| --- | --- | --- |
| 9.6.43 | 9006043 | `4740f70fa2fa0c48641bf727fb1db530312292a8316f981132d8a185a041954b` |
| 9.6.48 | 9006048 | `e31c7e8feab5ba667fe6c3826029e3746b66bbad6952d033556662c03080f822` |

## 为什么旧规则漏拦

旧版的混淆名在新版中可能不存在，也可能对应另一个业务。例如 9.6.48 的 `qs.a` 是点击监听器，9.6.43 的 `wm1.c` 是关注控件。安装规则时按整组方法签名查找，不单凭短类名或版本号；一组失配不影响其他广告位。

| 路径 | 9.6.43 | 9.6.48 | 处理方式 |
| --- | --- | --- | --- |
| `LoadingAdManager$LoadingManager` | `a0 → V/X`，辅助 `O/d0` | `Y → S/V`，辅助 `N/b0` | 两条分支均为 `private void (boolean, boolean)`。只把首参 `shouldRequestLoadingAd` 置假，原样传递 `shouldWaitSlogan`，不跳过启动任务。新版 `X()` 已无参数。 |
| 首页旧卡片 / 混排 | `tl.o.n` / `qs.a.h` | `ll.o.n` / `is.a.h` | 旧卡片恢复原有 `home.banner` 整块轮播与 `home.promotion` 规则。混排在每块解析前过滤，保留游标、其他块和原输入。 |
| 轮播广告刷新 / 开屏回填 | `tl.k.x` / `pd0.j.d` | `ll.k.x` / `fd0.j.d` | `homepage/banner/ad/get` 独立请求返回空列表，`dr.a` / `vq.a` 的 `realOnPostExecute` 直接结束。`AdInfo.homepageBlockInfo` 读取为空时，`qq.r` / `iq.r` 的 `X/Y` 不再向列表插入联动块。不改缓存写入或全局 `Banner`。 |
| 已有轮播的联动替换 | `pm.c.a/h/i` | `hm.c.a/h/i` | 仅当缓存中存在 `linkageBanner` 时阻止替换。不能把 `pd0.j.f` / `fd0.j.f` 置空：`h/i` 会先清空普通列表再加入返回值。 |
| 综合搜索 | `ln1.c.b` | `wm1.c.b` | `a → b(JSONArray,String,String,String)` 只读首参中完整的 `blockCode=search_block_ad`。与 27/28 共用一次过滤；`SearchAdManager.d` 是另一条弹窗请求。 |
| 引导分发 | `ia0.n.w` | `y90.n.w` | 仅匹配 `templateType=2` 的自定义模板。复制过滤后的列表，即使为空也让宿主继续合并、移除旧视图。 |
| 我的横幅 | `ui2.g.u2/B3` | `mg2.g.W1/d3` | `MyResourceDataList` 发布到 V3/V4 前剔除 `MINE_BANNER_ADVERTISEMENT`；可发布空列表以清除旧卡片。`memberBanner` 仍归 32。 |
| 开屏落地页预热 | `LoadingAdFragment.Ud → v40.l0.o(Context,o20.g1)` | `LoadingAdFragment.ed → l40.l0.o(Context,e20.g1)` | 仅匹配 `AdInfo`，不影响普通网页、登录或验证。 |

## 新增过滤依据

以下为两版共有的分支。普通模块沿用 **45 广告与商业推广** 的允许/停用语义；`promo.*` 细项可分别停用。开关允许、类型不符或解析失败时保留原调用。只记录固定标识和判据，不保存广告 ID、查询、评论或原始 JSON。

- **推荐、精选、搜索轮播**：`RecommendFragment$a`、`FeatureFragment$g` 和 `MixSearchFragment$h` 把 `nativeData.banners` 交给 `NeteaseMusicApiImpl.m8/n8`。限定 `nativeConfig.showType` 为 `RECOMMEND_BANNER`、`RECOMMEND_OPERATE_BANNER`、`RECOMMEND_NEW_USER_BANNER` 或 `DISCOVERY_BANNER`。按 `Banner.isAdBanner()` 的 `adid` 判据删除单项，保留空值及字面量 `"null"`，删空才移除整块。搜索海报整块开关仍为 20。
- **标题栏与播放页**：`HomeNavRightItemView` 也承载普通导航，需同时满足 `HintData.extraJSON.channelCode=homeRightItemAdRcmd`。`MineNavRightAdItemView` 是「我的」专用广告模板。播放器增加 `PlayerAdMenuView`、`playViewAdDialog`、`playViewAdDialogExternal` 和 `playerVinylBottomRightAdYunbei/Contract`；原 `PlayerAdBubbleView` 仍使用原细项。`PlayerIncentiveAdView` 和 `incentiveAdGuide` 仅按 **46** 处理，不改 `adMotivationCountdown`、奖励状态或播放权限。
- **侧栏**：`VipItem.getSidebarAdItem()` 仅有原生 `AccountVipStatusViewHolder` 和混合 `VipCardViewManager` 的 `renderAdCard` 两处引用。它们在空值时只折叠广告子控件，会员信息、账户操作仍由宿主处理。
- **评论和楼层**：`CommentExposure.fromJsonObject` 的唯一直接调用者 `music.biz.comment.q.B` 跳过空值。对齐 `k.F0/C0` 选择广告视图的条件，仅移除 `type == 11` 且 `getAd() != null` 的曝光。旧版列表另起广告任务，`utils.k.A0` 仅在 [已核实的广告位数组](../app/src/main/kotlin/com/redstar/redefinencm/FeedAds.kt) 匹配时返回新空 `SparseArray`。不改评论请求、排序、偏移或分页。
- **每日推荐和 MV**：`AdDataProcess.getData$lambda-0` 的非空广告映射改为空值，仍执行原回调；初载进入 `ResourceAdPriorityManager.a()` 的 `adIgnore` 分支，刷新仍按原逻辑重置。`RelatedVideoView.setVideos(List,Ad,String,boolean,boolean)` 只清空第二参，保留视频列表及标题，让原控件回收旧广告。
- **歌单**：普通歌单走 Link。`LunaPlaylistDSLAdLinkView.init` 已创建子视图，单纯跳过绑定可能留下旧卡片；因此仅在 `onBindData` 的 `value.showType=AD` 时折叠专用原控件、跳过本次广告绑定。下次非广告、识别失败或允许时恢复模块改动的可见性。不碰 `LunaPlaylistDSLLinkView`。RN 和旧版路径的 `PLResourceGuideUIController$a.b` 只把 `isAd()` 的结果换成宿主自带的无效空配置，避免空引用触发重取。
- **官方榜单**：`PLResourceGuideUIController.f(long)` 的专用解析回调经 `g(JSONObject)` 返回响应。仅在成功响应的副本中去掉 `data.adResource` 及 `commonResourceList` 里 `showType=AD` 的项；其余轮播资源、返回码及外层字段不变。

## 9.6.48 实机调试

设备为 Android 17 / SDK 37，LSPosed 2.2.3，1672×2364，440 dpi。宿主摘要与上表 9.6.48 一致。保留已有设置，45、46 均已关闭。

- **命中回传**：之前 45 停用时在登记细项前就返回，导致过滤生效与否无法从细项判断。修复后从桌面别名冷启动进入 `MainActivity`，配置修订号和回执均为 6，实际记录到 `promo.cold_request`、`promo.full_egg` 和 `promo.rotate_gallery`。这些记录说明进入了拦截分支，不代表服务器下发过素材。
- **页面与返回**：首页 → 每日推荐 → 歌曲更多菜单 → 评论，展开回复、切换最热和最新、滚动两次，再逐级返回日推和首页。首页 → 搜索起始页 → 排行榜 → 飙升榜再返回；`billboardTitleSponsor` 当时是网易云标识，不能直接隐藏该控件。另检查了「我的」和返回推荐页。这些路径可用，但未收到日推、评论、榜单广告位的命中回执，不能算已验证对应广告被拦截。
- **侧栏残留**：`rn-sidebar` 自行生成 `DC_FlatList`，不经过原生侧栏展示列表。仅在 `mainDrawerContainer → mainAccountContainer → rn_root_view → rn_content` 下处理匹配的菜单；使用 RN 自己的行索引读取已裁剪行，保留点击监听和子项顺序。关闭、移除或布局不符时还原。首版实测 `promo.sidebar_offer` 和 `promo.sidebar_caption` 命中，低价推广行和云贝兑换副标题消失，会员中心、消息和云贝仍在；滚动后点击上移的「设置」能正常进入「播放与下载」「通用」所在页面。
- **重开复现与最终安装**：从设置返回再打开侧栏，促销副标题轮换后，首版漏掉只剩「1分钱领会员」的行。最终改为在限定布局中匹配完整行标题，并补充无副标题的复用测试。最终调试模块 SHA-256 `af3849492da5cf8965c34a1421a09bb27d5f54fc3ee63b505a9165a2dda9f2a1`，已覆盖安装并比对设备端摘要。因正在播放，最后按要求只安装，未重启宿主，最终版的重开场景仍待实机复验。

## 离线测试及未验证项

离线 JVM / Robolectric 使用测试模型验证反射匹配、同名冲突、开关与细项、混排过滤、空结果、复用恢复及异常时原调用只执行一次。Linux ARM64 按仓库脚本排除依赖原生绘制的 `PlayerScreenTest`。最终三模块测试报告合计 387 项通过。Debug 构建和打包校验通过，`:app:lintDebug` 报告 0 错误、49 警告、3 提示。

```sh
./gradlew --offline -I tools/arm-jvm-tests.gradle --max-workers=2 testDebugUnitTest :app:assembleDebug :app:lintDebug
python3 tools/check_module.py app/build/outputs/apk/debug/app-debug.apk
```

**2026-12-28 复验**：以 `af3849492da5` 为基线，滚动进入设置、返回重开侧栏再回顶部，未再出现低价领会员行。允许 45 后可见该行和推广副标题；关闭 45 后继续保留会员中心、我的消息、云贝。另按 49、50、60 隐藏 RN 侧栏对应业务行，实测上移后的「设置」仍打开宿主设置页。已复核前后台、切歌及热启动命中，见[逐项记录](QA-20261228.md)。

待实机确认：首页刷新、综合搜索翻页、日推刷新、普通歌单、MV、激励广告实际素材和其他未下发模板。其他进程、已下发缓存或早于模块安装的请求不保证覆盖。9.6.43 本轮只做了静态核对。
