# 广告位静态核对（2026-12-27）

仅分析本地 `com.netease.cloudmusic` 安装包，未安装、启动或连接设备。用 `android analyze --analysis=basic` 核对版本，读取各 DEX 的方法定义、访问标志、常量和调用引用，再反汇编入口及其调用方。两版分别核对了 61 个相关方法的签名（包括辅助方法，并非 61 个广告位）。没有把宿主包、反汇编文件或响应样本加入仓库。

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

## 验证边界

离线 JVM / Robolectric 使用测试模型验证反射匹配、同名冲突、开关与细项、混排过滤、空结果、复用恢复及异常时原调用只执行一次。Linux ARM64 按仓库脚本排除依赖原生绘制的 `PlayerScreenTest`。本次三模块测试报告合计 381 项通过，其中 44 项来自广告和精简相关测试类。Debug 构建和打包校验通过，`:app:lintDebug` 报告 0 错误、52 警告、3 提示。

```sh
./gradlew --offline -I tools/arm-jvm-tests.gradle --max-workers=2 testDebugUnitTest :app:assembleDebug :app:lintDebug
python3 tools/check_module.py app/build/outputs/apk/debug/app-debug.apk
```

以上不证明 LSPosed 已实际命中，也不能保证动态模板、其他进程、已下发缓存或早于模块安装的请求均被拦截。

待实机确认：冷启动和前后台往返、首页缓存后刷新、综合搜索翻页、评论热门/最新及楼层、日推刷新、普通歌单与榜单返回、播放页连续切歌、MV 和侧栏复用。重点检查普通内容能否点击、有无空白占位或回填，并在重新允许 45/46 后重启验证原生回退。
