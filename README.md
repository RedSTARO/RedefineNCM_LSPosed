# RedefineNCM_LSPosed

**RedefineNCM** 是网易云音乐的 LSPosed 模块。它在网易云原有播放页中展示 [RedefineNCM_KMP 播放界面](app/src/main/kotlin/com/leejlredstar/redefinencm/kmp) 和 AMLL 歌词，还可调整浏览页、精简功能入口。音频、队列、通知、锁屏、蓝牙和账号仍由网易云音乐管理。模块自带独立设置 App，不是独立播放器。

适配以[网易官网](https://music.163.com/st/download)的 **9.6.43（9006043）** 为基准。**9.6.48（9006048）** 已在实机验证设置同步、底栏名单、发现频道、日推混排、搜索与侧栏入口，以及播放、切歌、队列和长按随机偏好。没有操作账号收藏；联网内容、游客状态和动态广告的验证范围见 [9.6.48 逐项测试与日志](docs/QA-20261228.md)。播放异常时可选「本次使用原播放器」。另见[早期设备记录](docs/M0.md)。

**9.6.50（9006050）播放页**：实机已验证从迷你条进入、上下首切换、停止时拖动进度、读取已缓存的同步歌词、点行跳转、前后台恢复和本次切回原播放器。测试时原版和新版播放页均提示网络不稳定，未验证持续播放、暂停、歌词自动滚动和在线查词成功。

## 安装与首次同步

1. 准备 Android 9 及以上系统、支持 libxposed API 102 的 LSPosed 和官方网易云音乐。安装模块 APK（`com.redstar.redefinencm`），不需要替换或重签网易云音乐。
2. 在 LSPosed 中启用 **RedefineNCM**，作用域只选官方网易云音乐（`com.netease.cloudmusic`）。
3. 首次安装或更新时，**先退出网易云音乐，再打开 RedefineNCM，最后启动网易云音乐**。模块核对网易云音乐的包名和官方签名后，才授予读取专用设置接口的权限。首次读取前不要在系统中强行停止任一应用，否则可能撤销这次临时授权；若已停止，请重新打开模块再启动网易云音乐。
4. 回到 RedefineNCM，点右上角的「刷新」，查看同步状态和已识别的底栏标签。修改底栏标签或启动项后，需要完全退出并重新启动**网易云音乐**。

首次同步会保留模块端尚未指定的旧偏好。**同步未应答时**，网易云音乐沿用上次同步的设置；模块端已保存不等于宿主已经应用。请检查模块是否启用、作用域是否正确。在 HyperOS 等限制后台自启动的系统上，可允许 RedefineNCM 自启动，或按「先打开独立模块 → 打开网易云音乐 → 返回模块刷新」重试。

此同步仅支持官方签名的网易云音乐。旧集成版、重签版及其他安装 ID 下的私有数据不会跨应用导入。升级后，模块会在宿主启动时移除自己曾发布的动态快捷方式；桌面固定的副本会停用，其他快捷方式不变。

## 打开设置

- **独立 App**：点桌面的 RedefineNCM 图标，或从 LSPosed 的模块设置打开。首页可调整播放页、歌词和浏览页；「更多 → 外观」可选跟随系统、浅色或深色，仅改变独立设置页的外观。
- **RedSTAR 管理器**（可选）：安装与模块同签的 RedSTAR（`com.redstar.lsposed`），点列表中的 RedefineNCM，直接编辑同一份设置。签名不同只能打开独立设置。无需把管理器加入 LSPosed 作用域。
- **桌面图标**：在「更多 → 显示桌面图标」或同签 RedSTAR 的「桌面图标」中切换。隐藏只影响模块的桌面入口，不会停用模块。可从 LSPosed 或 RedSTAR 重新打开设置并恢复图标。

## 浏览与播放

- **浏览页**：底部导航、播放条、独立的播放和队列按钮均由网易云绘制和处理，点击、长按、无障碍和标签选中状态不经模块。
- **悬浮底栏**：在 RedefineNCM 的「浏览页 → 悬浮底栏」开启（默认关闭）。导航和与它相连的迷你播放条共用一圈明暗细边，两行之间不加横线。保留原版背景、图标、文字和点击方式，皮肤已有前景或自带裁剪时不额外描边。这个开关控制外观，不改变底栏标签。
  - 页面始终延伸到底栏下方，不再保留全宽黑色底带；已识别的「推荐」「我的」列表把避让留白放到滚动末尾，未识别或正在加载的列表不额外截断内容。
  - 手机窄屏居中；宽屏（通常 600dp，宽横屏 520dp）从右侧开始，手指落在底栏以外的页面即按落点半区滑到对应侧：触点落下立即移动、不等抬手，也不拦截页面点击；点击底栏本身仍由原版处理、不换边。系统音量、触控指示等悬浮层附带的遮挡标记不再导致换边失效；系统关闭动画时直接换位。
- **屏幕与布局**：「折叠屏与横屏适配」默认开启，跟随系统旋转。需要始终横向浏览时可单独开启「固定横屏」，不修改系统设置。分屏、桌面窗口和画中画以系统给出的实际尺寸为准。重进页面可刷新由宿主缓存的布局。
- **首页与子页**：安全宽度达到 600dp（横屏 520dp）时，首页对可识别的推荐卡和三首歌曲列表分栏；「我的」将头像、资料与统计横向排列，不需要关闭任何精简项。原生纵向列表控制行宽和末尾留白，普通等宽网格可增列；搜索等 RN 页面只调原有内容外框。自定义跨度、空间不足、版本不匹配时保留原布局。
- **折痕与连续性**：按系统报告的分隔折痕和实际可用区域排版；书本态播放控制与歌词左右分区，桌面态上方歌词、下方控制。独立控制区不自动隐藏。小窗滚动、分屏切换焦点及同进程播放页重建保留可用状态，歌曲、进度和权限仍由网易云管理。系统不报告折痕时不猜测铰链位置。
- **正在播放**：点原生播放条的封面或歌曲信息，仍由网易云打开播放 Activity。新版只替换这个 Activity 中的播放内容，不另开播放窗口；「本次使用原播放器」只还原当前页面。
- **播放控制**：竖屏显示网易云当前唱片封面、曲名、艺人、波形进度与播放按钮。点封面或引号进入全屏歌词。宽屏双栏保留大字，收紧句间距，当前歌词与大封面中心对齐；矮窗可改用缩略图。歌词沿窗口上下边缘滚入、滚出，只在底部按钮附近局部淡化。播放、暂停、切歌、进度松手及点行跳转调用宿主播放页业务函数；接口或歌曲无法核实时不发送指令。
- **四个歌曲操作**：歌词控制岛从左到右为 **喜欢、播放队列、评论、播放模式**。竖屏播放页的爱心在曲名旁，其他三项在下方；横屏双栏的模式和爱心在播放控制两侧，队列和评论在右下。喜欢状态和播放模式以网易云音乐为准。
- **歌词**：AMLL 渲染逐字或逐行时间轴，支持合唱、和声、间奏、平滑滚动、译文及罗马音。点有时间轴的行跳转；空白处唤出控制岛，通常 3.6 秒后收起。返回先退出歌词，再退出播放页。无时间基准时展示可滚动的文本，不模拟播放位置。RedefineNCM 的「屏蔽上滑打开歌词」默认开启：播放页上滑不再打开歌词，点封面或歌词按钮仍可进入全屏歌词。

## 网易云精简

打开 RedefineNCM 或 RedSTAR 中的同名模块页，向下找到「分组设置」。

- **查找开关**：「精简 · 首页」等六组包含 [01–60 项开关](app/src/main/kotlin/com/redstar/redefinencm/SlimChoices.kt)，可按编号或名称搜索。在「网易云精简」中开启「只看已停用」可筛选关闭的项目。使用网易云音乐后，返回模块刷新可查看已识别的「细项 · …」。
- **开关含义**：默认开启表示允许加载，关闭表示停用相应入口。恢复某个入口时，还要检查它的上级开关、细项和底栏名单。已打开的页面需重新加载，底栏标签和启动任务需重启网易云音乐。
- **去广告**：在「精简 · 业务与推广」关闭 **45 广告与商业推广**，确认设置已同步后完全退出并重启网易云音乐。只想拦截部分广告时，保持 45 开启，在「细项 · 商业推广」等分组关闭已识别的广告位。**46 激励广告入口** 单独控制，关闭不会获得奖励。
- **分别恢复**：「更多」中有「恢复播放与歌词默认设置」「恢复精简列表（不含底栏）」「恢复原生底栏」。精简列表和底栏名单相互独立，恢复一个不会清除另一个。

### 精简范围

- 识别到细项不表示页面已展示或请求已成功；历史记录也不保证当前版本仍支持。精简规则只记录功能标识、固定文案或预定义短词及选择，不记录用户输入、原始响应、歌曲名或网页 URL。
- [发现页](app/src/main/kotlin/com/redstar/redefinencm/HomeSlim.kt) 在原生卡片解析及任务调度前过滤。对启动时已解析的[推荐页缓存](app/src/main/kotlin/com/redstar/redefinencm/PreloadedRecommendations.kt)，只替换适配器收到的展示副本，不改缓存。08 关闭时混排里的其他卡片仍可用。商业推广与网页预热按独立业务入口处理，不拦截公共网络接口。混合响应的下载、已调度的任务和其他进程不受保证。
- [侧栏和我的](app/src/main/kotlin/com/redstar/redefinencm/DrawerSlim.kt) 过滤展示列表或快捷入口模型，保留原始偏好及歌单；[我的 RN 页面](app/src/main/kotlin/com/redstar/redefinencm/MineChoices.kt) 在原布局上处理，38、39 仅匹配已确认的游客列表，避免误删同名用户歌单。侧栏商城、装扮中心、定时关闭分别受 49、50、60 控制，与广告副标题分开。
- [搜索](app/src/main/kotlin/com/redstar/redefinencm/SearchChoices.kt)：23 关闭时隐藏已识别的[搜索历史区](app/src/main/kotlin/com/redstar/redefinencm/SearchStart.kt)，拦截已确认的原生新增入口，不清空历史。**新版 RN 搜索仍可能自行保存查询，23 不是无痕模式。** 26 同时处理首页识曲按钮和已识别的搜索页快捷栏。
- [商业推广](app/src/main/kotlin/com/redstar/redefinencm/PromoSlim.kt) 涵盖冷、热开屏与预取、首页广告彩蛋和轮播、搜索弹窗与综合结果、评论与回复、每日推荐头图、歌单与榜单、侧栏和「我的」、播放页引导及 MV 相关视频。[RN 侧栏](app/src/main/kotlin/com/redstar/redefinencm/DrawerPromos.kt) 单独处理低价领会员行和已识别的营销副标题，保留会员中心、云贝和消息入口。45 关闭时也会记录实际命中的细项，不改变细项自身偏好。部分规则仅过滤显示数据，不阻止下载。见 [APK 分析和 9.6.48 实测记录](docs/AD_PLACEMENTS.md)。
- [业务开关](app/src/main/kotlin/com/redstar/redefinencm/BusinessChoices.kt) 针对同包明确的页面跳转，不禁用共享 RN 容器、系统功能或整个 SDK。44 保留登录、验证、支付、隐私等必要网页；52、53 仅停用已识别的美颜与直播会话入口；55 不拦截厂商代发通知；60 不会禁用系统蓝牙。动态下发的其他入口可能不在规则内。
- 官网 9.6.43 的 `NeteaseMusicWebView`、`LollipopFixedWebView` 直接继承系统 `android.webkit.WebView`，没有再打包一个可移除的网页内核。[网页预热](app/src/main/kotlin/com/redstar/redefinencm/SystemWebView.kt) 分别控制播放模式与广告落地页的预热入口，不替换网页业务桥或修改系统 WebView 设置。

## 底栏编辑

进入「分组设置 → 底栏编辑」。标签按网易云音乐提供的顺序排列；列表为空时，先打开网易云音乐首页，再回到模块刷新。`main` 和 `mine` 是必留项。

| 名单模式 | 勾选表示 | 新出现的可选标签 |
| --- | --- | --- |
| 黑名单（默认，初始为空） | 移除 | 默认显示 |
| 白名单 | 保留 | 默认隐藏 |

切换模式时会按当前标签转换选择。检查保留项预览，同步后**完全退出并重新启动网易云音乐**。要撤销，点「更多 → 恢复原生底栏」，同步后再次重启。底栏编辑只改变导航入口，不删除业务数据，也不限制从其他入口访问。

## 与上游的对应关系

| 源码 | 本工程实现 |
|---|---|
| [RedefineNCM_KMP 8c2cc52](https://github.com/RedSTARO/RedefineNCM_KMP/tree/8c2cc52c9f6f945b81a0add0782a288f32aba30d) 的 `App.kt` | 只接入播放路由；没有首页替换组件。 |
| `ui/screen`、`ui/amll`、`ui/component`、`ui/theme`、`ui/icon` | [播放路由](app/src/main/kotlin/com/redstar/redefinencm/ui/PlayerScreen.kt) 直接调用 [NowPlayingScreen](app/src/main/kotlin/com/leejlredstar/redefinencm/kmp/ui/screen/NowPlayingScreen.kt) 和 [NativeAmllScreen](app/src/main/kotlin/com/leejlredstar/redefinencm/kmp/ui/amll/NativeAmllScreen.kt)，使用自适应双栏布局、[控制岛](app/src/main/kotlin/com/leejlredstar/redefinencm/kmp/ui/component/AutoHideMiniPlayerController.kt)、取色背景和 Expressive 主题。 |
| [AMLL_Jetpack_Compose e838864](https://github.com/RedSTARO/AMLL_Jetpack_Compose/tree/e838864fffeb29793b3d63b9096efc8d39d26b4a)（与上述 KMP 的 gitlink 一致） | [:amll](amll/UPSTREAM.md) 直接编译移植的 Android 源码和上游测试。保留解析、分组、弹簧、逐字遮罩、手势、键盘和无障碍逻辑。背景复用宿主唱片封面的软件副本，不独立加载视频或网络图片。 |

上游文件保留原包名。[会话适配器](app/src/main/kotlin/com/leejlredstar/redefinencm/kmp/player/PlatformPlayer.kt) 用宿主快照、位图和命令代替 Koin、Coil 和独立音频服务。[四个歌曲操作](app/src/main/kotlin/com/redstar/redefinencm/HostPlayerButtons.kt) 读取网易云当前歌曲页的状态，不另建队列。[喜欢和评论](app/src/main/kotlin/com/redstar/redefinencm/HostSongActions.kt) 按类型找到当前页面已绑定的组件，喜欢使用网易云提供的封面或歌词回调，评论调用对应按钮的原生监听器，不再按版本猜测混淆方法名。登录、权限、防重复点击和歌曲限制仍由网易云处理。无法核实会话、曲目或操作入口时禁用对应操作，可切回原播放器。未接入百科、动态视频封面、独立音量与跨曲混音。

有上游仓库时可执行 `python3 tools/check_kmp_ui.py ../RedefineNCM_KMP`，按固定提交核对每个文件；追加 `--diff ui/screen/NowPlayingScreen.kt` 可看逐行改动。五个通用布局与进度文件严格按字节校验。正常构建不依赖邻接目录。

## 宿主与数据边界

- [:app](app/src/main/kotlin/com/redstar/redefinencm/NcmModule.kt) 检查宿主主进程、网易云类与方法签名，按实际布局识别播放页，未知页面不挂载。[设置入口](app/src/main/AndroidManifest.xml)与播放页分离：RedSTAR 通过同签接口读写模块配置，官方网易云音乐通过单独授权的私有接口同步。两者不共用授权。
- [:playback](playback/src/main/kotlin/com/redstar/redefinencm/playback/PlaybackConnection.kt) 只连接归属明确、去重后唯一的宿主 `MediaController`。集成界面仅观察会话、选曲和元数据，不通过它发指令、取图或推算时间。[播放适配](app/src/main/kotlin/com/redstar/redefinencm/HostTransport.kt) 复核当前选曲、业务能力、原生进度条与跳转范围，失败不补发。
- [封面与进度](app/src/main/kotlin/com/redstar/redefinencm/HostPresentation.kt) 核对宿主播放服务、歌曲和唱片封面键，只复制已加载的 Fresco 实图。进度条和 AMLL 共用按歌曲订阅的网易云原生歌词时钟；回调不可用时补读原生播放进度，读不到新位置则降频。暂停时的补读有次数上限；窗口失焦但仍可见时保留进度更新，停止显示后释放订阅。封面未就绪使用占位图，时间不可用时不模拟推进。
- **会话未就绪**：从原生播放条进入后，若能严格识别歌曲页，先显示该页的曲名、艺人和时间。没有会话时只读；已连接但还没有媒体信息时，不发播放命令、不联网查词。队列和模式按宿主页面状态独立判断；喜欢、评论还要求网易云页面和状态库确认同一首歌，不按标题猜 ID。可选择原播放器；会话就绪后直接更新原页面。曾提供媒体信息的会话丢失时恢复原生界面。
- [歌词仓库](app/src/main/kotlin/com/redstar/redefinencm/lyrics/LyricsRepository.kt) 优先解析内嵌歌词，再尝试复用原播放器已绑定的时间轴。没有内嵌和已绑定的歌词时，通过[宿主只读接口](app/src/main/kotlin/com/redstar/redefinencm/HostLyrics.kt)在后台读取已有的歌词缓存，读取前后均核对当前曲目，不启动原生歌词加载器。只有可信歌曲 ID 才可联网。默认开启网易公开歌词接口和译文，关闭社区 TTML 与罗马音。社区源优先查 GitHub 上的 [AMLL TTML 库](https://github.com/amll-dev/amll-ttml-db)；也开启网易云源时，社区请求未命中、失败或等待超过 1.5 秒即按设置回退，不同时向两边发送。两个联网开关均关闭时，仅使用可用的本地歌词。
- 联网请求不携带宿主 Cookie、凭证或歌名，不跟随重定向，不写磁盘歌词缓存。限制单次响应大小，合并并发请求，内存缓存最近 6 份成功结果；社区 404 短暂缓存 60 秒，其余失败可立即重试。不会按歌词字段中的文件路径读取文件。模块自身不声明 Android 权限；运行时使用宿主已有的网络能力。

## 构建与测试

无需同级工程或 Git 子模块。使用 JDK 17、Android SDK Platform 37.0、Build Tools 37.0.0、Python 3.11+。配置 `JAVA_HOME` 和 `ANDROID_HOME`；首次运行须下载 Gradle 和 Robolectric 依赖。Gradle 9.4.1、AGP 9.2.1 由工程指定。

```powershell
./gradlew.bat clean testDebugUnitTest lintDebug :app:assembleDebug :app:assembleRelease
$env:Path = "$env:ANDROID_HOME\build-tools\37.0.0;$env:Path"
python tools/check_module.py app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/release/app-release-unsigned.apk
```

Linux/macOS 使用 `sh gradlew` 并相应设置 `PATH`。Release 启用 R8 和资源裁剪，默认未签名。要在 RedSTAR 内直接编辑设置，请用同一密钥签署管理器和模块，保留网易云音乐的官方签名。测试渲染图由 Robolectric 生成在 `app/build/reports/screenshots/`，使用测试输入。CI 只编译模块和验证测试，不下载或上传网易云客户端。

仅在缺少 Robolectric 原生库的 Linux ARM64 上，可运行 `sh gradlew -I tools/arm-jvm-tests.gradle testDebugUnitTest` 验证非原生绘制用例。该命令排除了 `PlayerScreenTest` 的原生 Compose 绘制测试，不替代默认全量验证。

可选真机回归：在专用测试设备上运行 `sh gradlew :app:connectedDebugAndroidTest`。此任务会安装调试模块和测试 APK，并可能在结束时卸载它们，勿在需要保留同包名安装的设备上直接执行。测试使用不激活的系统媒体会话与内嵌歌词，在私有显示上检查播放页、歌词控制岛、横屏双栏、四键回调和点行跳转。这些测试不能代替官方客户端上的同步、播放控制及原生回退验证。

首次同步验收可单独运行 `PlayerDisplayTest#officialHostAcknowledgesTheSettingsPage`，传入 `-e checkHost true`。确认官方客户端已退出、模块已启用，看到 `Ready for official host launch` 后正常启动客户端。用例检查只读授权与修订号回执，不修改开关、不操作账号。已有回执时只检查当前状态，不等同于重新验证冷启动。

逐开关回执用例 [FeatureRoundTripTest](app/src/androidTest/kotlin/com/redstar/redefinencm/FeatureRoundTripTest.kt) 默认跳过。仅在获准临时改变开关的空闲测试机上使用，操作条件、命令及局限见[验证记录](docs/QA-20261228.md#复测方法)。

## 许可证

模块源码按 [AGPL-3.0-only](LICENSE) 提供；见[来源与修改说明](THIRD_PARTY_NOTICES.md)。此许可不授予分发网易云音乐、歌曲、封面或歌词的权利。第三方客户端、集成 APK 和密钥均不纳入 Git 源码树。
