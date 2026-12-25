# AVBox 版本基线

> 记录每个已验收版本的提交、构建号、APK 指纹与交付时间。每次发版更新一行。
> 签名说明：2.02 起用 key1 签名；1.27 用 key0 签名。**key1 签的包不能覆盖安装 key0 签的包**（须先卸载 1.27）；同 key 的版本可直接覆盖安装。

## 当前版本

| 分支 | 版本 | versionCode | 提交 | 构建 run | 状态 |
|------|------|------------|------|----------|------|
| main | 2.26 | 410 | `9af40d4c` | run 47898663803 | 体检导入改 OkHttp + 失败原因直接显示在汇总里 + 逐条间停 500ms 防限流，2026-12-08 |

## 已验收基线

### v2.26（体检导入改 OkHttp + 失败原因直接显示在汇总里 + 逐条间停 500ms 防限流）

- 提交：`9af40d4c`（2.26 单笔提交：站脚本/站 JSON 下载改用 OkHttp + 失败原因分类直接写进“导入失败 N 个”汇总 + 逐条间停 500ms 防限流；版本 410/2.26）
- 构建：run 47898663803，SUCCEEDED
- APK：`AVBox_v2.26_arm64-v8a.apk`，64,204,617 字节
- SHA-256：`3a39bc579e03daf82d30fb1d4e5f7dbeff4ce96b38997d5ea8506aed4c11f365`（发版构建的指纹；本 BASELINE 一推会再触发重建，release asset 会被覆盖成新 SHA，同一份代码，只差 zip 时间戳，以链接实际 serves 的为准）
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验，包内 1 个证书是 key1；二进制 manifest 已验 versionCode 410 / versionName 2.26；dex 内含 stationHttpClient / OkHttpClient / okhttp3 / downloadFailureKind / 连接被重置 / 导入失败 / SSL 握手失败 / 域名解析失败 / 连接失败 / sources-status.json / anhe-player.loc.cc / setTimeout / musicfree:file: / 源位置）
- 内容：①失败原因直接显示：importFromStation 的 Failed 原因改用 downloadFailureKind 分类（超时 / HTTP 码 / 域名解析失败 / 连接失败 / 连接被重置 / SSL 握手失败），“导入失败 N 个”汇总里每个失败源后面跟原因（如“独家音源（连接被重置）、回避聚合（超时）”），不再只写名字、不用再导日志；分类新增“连接被重置”（SocketException / IOException 含 reset、ECONNRESET、unexpected end of stream、broken pipe）和 SSL 握手失败。②下载改用 OkHttp：站脚本下载（fetchScripts）与站 JSON 拉取（fetchStationStatus）都从 HttpURLConnection 改成共用 stationHttpClient（OkHttp 5.5.0，已是工程依赖；连接 15 秒、读 120 秒、写 15 秒，跟随重定向、连接失败重试；UA 不变）。背景：2.25 在 Mike 手机上体检仍只进 2 个（走 GitHub 的星海、全豆要），12 个走安禾站的失败，120 秒超时 + 4 次重试没起效，说明不是单纯慢，是连接被重置/限流；站 JSON 与 12 个脚本地址这边实测全是 HTTP 200、格式全对。③逐条之间停 500ms（autoImportFromStation 内 delay），避免被站方限流。④超时/重试不变（脚本 120 秒、4 次；站 JSON 3 次）；下载失败时本地已有的源留着不动。⑤未动：2.20 的批量删除/导出、2.21 的发现区/歌单广场/最近播放、2.22 的 MF 移植与定时器、2.23/2.24/2.25 的体检自动导入、排序、长按完整链接；release.yml 与签名未动。

### v2.25（长按源位置永不出 null + 体检自动导入逐条下载 120 秒/重试 3 次 + 失败原因分类进悬浮日志）

- 提交：`59ecf666`（2.25 提交链：`e76eceac`（长按源位置永不出 null + 体检自动导入逐条下载 120 秒/重试 3 次 + 失败原因分类进悬浮日志；版本 409/2.25）→ `59ecf666`（修复构建：MusicFreeImport.Kind 没有 MUSIC_FREE，枚举值是 MF/LX/HTML/UNKNOWN，改成 Kind.MF））
- 构建：run 47870323892，SUCCEEDED（`e76eceac` run 47868459599 FAILED——MusicConfigPanel.kt:1904 Unresolved reference 'MUSIC_FREE'，只此一处编译错）
- APK：`AVBox_v2.25_arm64-v8a.apk`，64,200,521 字节
- SHA-256：`95c09c764fdb023156becf9c798b0eb27fe8e7e0aebfb1296af63010991c1fdc`（发版构建的指纹；本 BASELINE 一推会再触发重建，release asset 会被覆盖成新 SHA，同一份代码，只差 zip 时间戳，以链接实际 serves 的为准）
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验，包内 1 个证书是 key1；二进制 manifest 已验 versionCode 409 / versionName 2.25；dex 内含 正在查找下载链接 / sources-status.json / anhe-player.loc.cc / 域名解析失败 / 连接失败 / setTimeout / musicfree:file: / 源位置）
- 内容：①长按源位置永不出 null（Mike 2026-12-08 原话“没有出地址就是错误”）：本地文件（压缩包）导入时就把完整地址存下来——文件名里带站 id（如 _650f22588d.js / remote-qdy）或显示名能对上站条目的，直接把站方下载地址写进 sourceUrl（有 sourceUrl/originUrl 的用那个，没有的拼 https://anhe-player.loc.cc/sources/<id>.js）；长按解析再加一道文件名嵌站 id 匹配（最准，不依赖花体 Unicode 名字）；字面 "null" 存值处处当空处理；重复导入时 incoming 是完整 http 链接就刷新旧的 sourceUrl（2.24 之前重复导入是 Duplicated 直接返回，旧的 null/文件名永远刷不掉）。目标：站里 14 个源长按永远出完整地址；Hello World→https://anhe-player.loc.cc/sources/650f22588d.js。②体检自动导入 12 个失败：逐条脚本下载读超时 60 秒→120 秒、重试 1 次→3 次（共 4 次）；逐条之间仍顺序下，不并发；下载失败时本地已有的源留着不动。③失败原因分类进悬浮日志：music-station-import-failed 后面带 超时 / HTTP 码 / 域名解析失败 / 连接失败。④未动：2.20 的批量删除/导出、2.21 的发现区/歌单广场/最近播放、2.22 的 MF 移植与定时器、2.23/2.24 的体检自动导入与排序；release.yml 与签名未动。

### v2.24（删源只认站方明确不可用 + 0 源也能体检自动导入 + 超时重试 + 增量汇总对数 + 长按给完整链接）

- 提交：`c66a5ddf`（2.24 提交链：`808b8c5e`（删源只认站方明确 unavailable，拉不到站数据/源不在站内一律不删，只关开关；汇总照实写删/关个数；版本 408/2.24）→ `057c96f4`（去掉体检 0 源拦路判断，0 源也能跑体检并自动导入）→ `5051fbb0`（站方 JSON 拉取 60 秒 + 最多 3 次，逐条脚本下载 60 秒 + 各重试 1 次）→ `c66a5ddf`（增量汇总计数对得上 14-2+3=15；长按源位置给完整可下载全 URL））
- 构建：run 47835315178，SUCCEEDED（`808b8c5e` run 47831571044、`057c96f4` run 47832276958、`5051fbb0` run 47833287676 亦 SUCCEEDED）
- APK：`AVBox_v2.24_arm64-v8a.apk`，64,200,521 字节
- SHA-256：`642e82d688b925357a5c7b31f21dd5b1198080d87e01e88210e92bc6ddfc5722`（发版构建的指纹；本 BASELINE 一推会再触发重建，release asset 会被覆盖成新 SHA，同一份代码，只差 zip 时间戳，以链接实际 serves 的为准）
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验，包内 1 个证书是 key1；二进制 manifest 已验 versionCode 408 / versionName 2.24；dex 内含 正在查找下载链接 / 本地文件，无下载链接 / 已是最新 / 源位置 / 检测站推荐 / sources-status.json / musicfree:file: / setTimeout）
- 内容：①删源只认站方明确判 unavailable 才删；拉不到站方数据、或源不在站内时一律不自动删（测下来不能用的只关开关，不删）；部分可用（partial）永远不删；汇总里删的个数照实写，也报关掉的个数。②体检不要因为本地没有源就拒绝跑：去掉“还没有音源，先从上方导入”那道拦体检的判断，本地 0 个源时体检照样跑，拉检测站数据，有好源就自动导入（available + partial 导 14 个，unavailable 20 个不导；失败具名）。③站方 JSON（约 238KB）拉取读超时 10 秒→60 秒 + 最多 3 次，逐条脚本下载读超时 30 秒→60 秒 + 各重试 1 次（2.23 手机上 0 导入的根因：0.29 KB/s 慢网下 10 秒超时必触发，站数据拉不到就整段跳过）。④增量场景汇总对数：导之前记 existedBefore，内容变了被替换的 Added 计“更新”不计“新增”；内容没变的 Current（已是最新）也计入“更新”；14-2+3=15 时汇总显示更新 12、新增 3、已删 2，按全不全重排，无重复。⑤长按源位置给完整可下载全 URL：本地文件导入的源只存了文件名（比如“豆包定制[聚合音源]_f600412fe0.js”），长按时按 ID/名字去检测站数据里找对应的 sourceUrl/originUrl 补全（豆包定制→https://anhe-player.loc.cc/sources/f600412fe0.js，实测 HTTP 200 可下载）；没有站数据时现拉一份再解析；实在没有显示“本地文件，无下载链接”且复制按钮不可用，绝不只给文件名。⑥排序不变：完全可用（5/5）第一，往后按能用平台数 4、3、2、1 降序；豆包定制 5/5 第一。⑦未动：2.20 的批量删除/导出、2.21 的发现区/歌单广场/最近播放、2.22 的 MF 移植与定时器；release.yml 与签名未动。

### v2.23（体检后自动导入检测站好源 + 按“全不全”排序 + 删完全不可用 + 修 remote 404）

- 提交：`01cec5e4`（2.23 提交链：`29e70ba0` 主提交（体检后自动导入 + 推荐区去逐条按钮 + 修 remote 404；版本 407/2.23）→ `01cec5e4` 跟进提交（体检后按“全不全”排序 + 删完全不可用））
- 构建：run 47821067012，SUCCEEDED（主提交 29e70ba0 的 run 47819014352 亦 SUCCEEDED）
- APK：`AVBox_v2.23_arm64-v8a.apk`，64,200,521 字节
- SHA-256：`d3761b24bfaef8264d95a70a98497e972e8859d8dcd591daf82f2122cfbeb9bc`（发版构建的指纹；本 BASELINE 一推会再触发重建，release asset 会被覆盖成新 SHA，同一份代码，只差 zip 时间戳，以链接实际 serves 的为准）
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验，包内 1 个证书是 key1；dex 内含 已删完全不可用 / 自动导入 / 体检完成 / 检测站推荐 / sources-status.json / musicfree:file: / mfjs-timer-）
- 内容：①体检后自动导入：体检跑完，后台逐条把检测站的好源（available / partial）导入并覆盖本地同名/同源，不用逐条点导入/更新；汇总提示（自动导入 N 个、更新 M 个，失败点名、不静默失败）；拉不到检测站数据时不自动导入。②检测站推荐区去掉逐条导入/更新按钮，只展示；顶上三个导入卡、体检、导出、批量入口不动。③修 404：导入地址优先站方 sourceUrl/originUrl（remote 条目在站内根本没有 <id>.js 文件，固定拼站内地址会 404；remote-qdy / remote-xinghai 实测：站内 404，真地址 raw.githubusercontent.com 200），都没有才拼站内地址；非 remote 的站内源继续走站内地址。14 个候选地址按修复后规则实测全是 200。④体检后按“全不全”排序：已导入列表按能用的平台数从多到少（站源按实测 OK 数、本地落雪按声明平台数、本地 MF 记 1；没体检过的排最后；同数保原序，稳定排序；只改展示顺序，不改仓库顺序）；检测站推荐区同规则排；不加列、不加开关。⑤体检后完全不可用的直接删掉：检测站判不可用 + 本地探测完全不可用（加载失败 / 无平台无方法 / 探针异常；开关关闭的 MF 插件不算，不删）；部分可用的不动；不弹确认；先删再自动导入（删掉的坏源若检测站有好版本，自动导入会重新导进来）；汇总里写删了几个。⑥未动：2.20 的批量删除/导出、2.21 的发现区/歌单广场/最近播放、2.22 的 MF 移植与定时器。

### v2.22（MusicFree 移植夫子逻辑）

- 提交：`75b21ab9`（2.22 提交链：`4ec8cb7b` 主提交（MF 导入 id 照夫子 + upsert + origin + 平台条隐藏 + MF 首页两段 + 真 setTimeout；版本 406/2.22）→ `808fa2cb` 修正导入重复根因（文件导入不切分，splitScripts 只在粘贴路径切；删 MusicSource.platform 字段及 LxRuntime 回写）→ `75b21ab9` 修正编译（808fa2cb 删 platform 字段后 MF 榜单卡的 source.platform 引用漏改，改填空串）；发版构建以 75b21ab9 为准）
- 构建：run 47809411046，SUCCEEDED（主提交 4ec8cb7b 的 run 47807034278 亦 SUCCEEDED；808fa2cb 的 run 47807855426 FAILED（编译错误，见下），75b21ab9 修正后重建成功）
- APK：`AVBox_v2.22_arm64-v8a.apk`，64,196,425 字节
- SHA-256：`4866be1e4d194138b38aa530d396fda031f90f8f32ce2ebd1084b29b88bafcde`（发版构建的指纹；本 BASELINE 一推会再触发重建，release asset 会被覆盖成新 SHA，同一份代码，只差 zip 时间戳，以链接实际 serves 的为准）
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验，包内 1 个证书是 key1；dex 内含 musicfree:file: / mfSheetRawById / mfRecommendTags / mfTopLists / mfSheetInfo / mfTopListDetail / mfjs-timer）
- 内容：①MF 导入 id 照夫子（MusicFreeImport.buildFileSource/buildLinkSource）：文件导入 musicfree:file:<平台>-<内容 sha256 前 12 位>.js，链接/订阅导入 musicfree:<插件地址>，不再用内容 MD5（MUSIC_FREE_<MD5-12>）；订阅按插件地址记 sourceUrl，订阅与链接导入同一插件合并成一条。②同 id 原位覆盖并保留 enabled（upsert 语义，照夫子 MusicSourceStore.upsert，替代原来的 Duplicated 分支）；文件更新后内容变了、id 也变了，靠同名/同链替换旧行；展示名用 MusicFreeImport.displayName（平台正式名优先）。③新增 origin 字段（subscription/local），老数据读空串。④MF 平台条隐藏（照夫子 renderPlatformBar：kind != LX 就 GONE），MF 激活时顶栏只显源名；MF 搜索保持聚合全部启用 MF 源，LX 源不参与 MF 搜索。⑤MF 首页两段走 Java 层 MfBrowseSearch（照夫子 loadMfSections）：推荐歌单 = 推荐 tag → 首 tag 第 1 页，排行榜 = getTopLists 全量；缺函数/抛错/空整段省略；原 JSON 留在 mfSheetRawById / mfTopById 里，点卡进详情时原样回传（mfSheetInfo / mfTopListDetail，分页与播放全部复用同一套）；两段“更多”进 MF 推荐面板；MF 推荐面板此前被 2.21 快捷入口清理孤立，现经首页 MF 两段“更多”可达。⑥Kotlin MusicFreeHost 补真 setTimeout/clearTimeout（prelude 的同步立即执行假实现删除；回调经 JS 单线程跑，到期后释放函数；destroy 时清掉）；酷狗搜索与网易/QQ 取链竞速不再立刻拒绝。⑦删源/重导清掉旧 MF 运行时（MusicFreeHost.clear/clearAll），同 id 覆盖后旧代码不残留。⑧808fa2cb 修正导入重复根因：文件导入不切分（一个文件 = 一个源；2.20 的 splitScripts 用 globalThis.lx 判据会把一份脚本切成碎片——墨澜 8 处 globalThis.lx 被切成 8 条；夫子根本没有切分函数），splitScripts 只在 @name 头处切（粘贴路径）；删 MusicSource.platform 字段及 LxRuntime 回写（平台只活在运行时内存 LxRuntime.sourcePlatforms）；MusicStore 里 MF 分支的 platform 引用一并清掉。⑨75b21ab9 修正编译：808fa2cb 删 platform 字段后，MusicHomePage.kt L216（MF 榜单卡 platform = source.platform，全树唯一一处漏改）编译失败，改填空串（MF 榜单卡的 platform 只作列表 key 的一部分，MF 详情走 mfRawJson 不用 platform）。⑩未动：7 个与夫子字节相同的文件（MusicFreeImport、MusicFreeHeaderParser、MusicFreePrelude、MfBrowse、MfBrowseSearch、MusicSource、MusicSourceKind）、AVBox 改进（r427 真实分源用户变量、r425 去 Accept-Encoding、buildMediaItem raw-item 路径、JsMusicHost 短预算重载、MusicSourceLatency 延迟账本）、LxKgBrowse gcid 扩展、hasPlatformId + refillExtra 自愈、同歌换源、请求级取消、testSourceUsable、音乐舞台。注意：核查结论称“MF 定时器已在 2.20”不成立——实测 head 7b33b0da 的 Kotlin MusicFreeHost 仍无 setTimeout（0 处），prelude 仍是假实现（L82 同步执行），2.20 的 e93c0f41 只改了 LxRuntime.kt；2.22 的定时器是首次补，不是重复加。

### v2.21（音乐发现区对齐夫子：推荐歌单/排行榜/热门歌单 + 歌单广场/详情页 + 最近播放）

- 提交：`3c386cda`（2.21 修正提交；前置提交 `c13def19`，版本 405/2.21）
- 构建：run 47802959373，SUCCEEDED
- APK：`AVBox_v2.21_arm64-v8a.apk`，64,196,425 字节
- SHA-256：`24a5ad0dd9038be424751a4c0698100e0e85cd1c43749debda43742cdcf8f2c0`（发版构建的指纹；本 BASELINE 一推会再触发重建，release asset 会被覆盖成新 SHA，同一份代码，只差 zip 时间戳，以链接实际 serves 的为准）
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验，包内 2 个证书都是 key1；dex 内含 MusicDiscoverListPage / MusicDiscoverDetailPage / music_platform_ / 最近播放 / 推荐歌单 / 热门歌单 / 歌单广场 / 全部榜单 / 播放全部 / 收藏歌单）
- 内容：①发现区走 Java 层 LxBrowseSearch（WencoreMusicBridge，按平台取；酷我/酷狗真分页 100 首一页，QQ/网易/咪咕一次拉全；榜单歌曲与歌单详情都能拉全，不再只显示前 30 首）。②新增歌单广场/全部榜单全量页（更多 › 进，滚到底续页）、歌单详情/榜单歌曲页（封面头 + 播放全部 + 收藏歌单）。③最近播放（本机历史，点播复播、长按移除、清空）。④首页快捷入口只留我喜欢/队列/歌手（去掉热门/新歌/榜单/MF 推荐）；歌手入口保留（LxSingerSearch 已通，酷我搜周杰伦 53 条实测）。⑤平台切换：平台集从运行时内存读（LxRuntime.sourcePlatforms），每个源记住自己的平台（KV music_platform_<sourceId>），序号防串台，顶栏显示当前平台；选哪个平台就显示那个平台的真实数据，不支持的段整个不显示。⑥LxDiscover 保留并补缺口（charts/recommend 去运行时 gate，脚本未加载也能出榜单；recommendMigu 走 Java 层 mg 推荐；Java 层返回空时 LxDiscover 作补充）。⑦酷狗 gcid 全球歌单扩展保留（LxKgBrowse 715 行，夫子 444 行）。⑧浏览层单测补上（夫子真实响应固件 lx-browse-*，LxBrowseKwKg67Test / LxBrowseMg67Test / LxBrowseTxWy67Test；release 构建不跑单测，需本地 `./gradlew testDebugUnitTest`）。⑨点播仍过 MusicRepository.hasPlatformId + refillExtra 自愈（未动）。

### v2.20（音源管理批量删除+导出+体检接安禾检测站）

- 提交：`60fd76d8`（2.20 单提交：音源管理页批量删除+导出+体检接安禾检测站；版本 404/2.20）
- 构建：run 47790966490，SUCCEEDED
- APK：`AVBox_v2.20_arm64-v8a.apk`，64,147,273 字节
- SHA-256：`7b40e1ba301779310ecb90c61eef8f58ffc0ca27139d7097449e5184adb3d5e6`（发版构建的指纹；本 BASELINE 一推会再触发重建，release asset 会被覆盖成新 SHA，同一份代码，只差 zip 时间戳，以链接实际 serves 的为准）
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验，包内 1 个证书是 key1；manifest 内 versionName 2.20、versionCode 404、package com.github.avbox.osc.mod；dex 内含 MusicSourceManagePage / fetchStationStatus / matchStationEntry / stationVerdictText / buildSourcesExportJson / anhe-player.loc.cc / sources-status.json / avbox-music-sources）
- 内容：①批量删除：音源管理顶栏新增“批量”按钮，进批量模式后每行行首变勾选框，开关和删除隐藏，点行切换勾选；底栏全选/反选/已选 N 个/删除，删除弹确认框（“确定删除选中的 N 个音源？”），确认后逐个走单删同一条路 MusicStore.remove（清激活态 + 释放运行时）；返回键先退出批量模式（清空勾选），再按才退出本页。②导出：顶栏新增“导出”按钮，把已导入源清单写成 avbox-music-sources-YYYYMMDD.json（名字/种类洛雪或 MusicFree/版本/作者/来源链接/启用状态，不含脚本全文），调系统分享发出去（复用网页源导出的 FileProvider 模式）。③体检接安禾检测站：体检先拉 https://anhe-player.loc.cc/sources-status.json（10 秒超时，每 4 小时自动测一次，实测 34 条）；匹配优先级：导入源下载链接含站点 id（如 f600412fe0）→ 名字归一化（去空格、忽略大小写）后相等或一方包含另一方（站点 sourceUrl/originUrl 常为 null，不能只靠 URL）；匹配上的用检测站 verdict（✓ 可用 / ◐ 部分可用 / ✗ 不可用 + 各平台 key✓/✗ + 检测时间 MM-dd HH:mm 本地时间），不可用的自动关掉；没匹配上的走现有本地 probeSourceHealth；拉不到或解析失败静默回落本地测试，不报错打断体检。④三行导入、体检按钮、单行开关/删除、长按源位置均不动。

### v2.19（舞台视频完整显示+模糊背景+双指缩放）

- 提交：`9d7b64ff`（2.19 单提交：舞台视频前景改 FIT 完整显示 + 背景同一视频模糊放大填满 + 前景双指缩放 0.5x–3.0x 与拖动平移，倍率按舞台存 KV；版本 403/2.19）
- 构建：run 47752813982，SUCCEEDED
- APK：`AVBox_v2.19_arm64-v8a.apk`，64,192,329 字节
- SHA-256：`e5d812aecad19adab8769ea97d8135af3b32471466be2514a6eba5abc9026db2`（发版构建的指纹；本 BASELINE 一推会再触发重建，release asset 会被覆盖成新 SHA，同一份代码，只差 zip 时间戳，以链接实际 serves 的为准）
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验，包内 2 个证书都是 key1；manifest 内 versionName 2.19、versionCode 403、package com.github.avbox.osc.mod；dex 内含 StageVideoBackground / music_stage_video_scale_ / setVideoTextureView / music_stage_video_ / music_stage_lyrics_color_ / StageLyricsColorPresets / StageFollowLyrics；dex 内已无 RESIZE_MODE_ZOOM；dex 内仍无 BianzhuangStageContent / WeimiStageContent）
- 内容：①视频完整显示：前景 PlayerView 由 RESIZE_MODE_ZOOM（center-crop，横屏 16:9 视频横着裁掉快七成）改成 RESIZE_MODE_FIT，完整显示、不裁切。②模糊背景填充：第二个 ExoPlayer（一个播放器只能输出到一个 Surface）播同一视频到 TextureView（走视图层级，Compose Modifier.blur 才能模糊它；SurfaceView 是独立 surface，RenderEffect 模糊不上去），模糊半径 24dp + 黑色遮罩 0.4 压暗，填满整个舞台，无黑边；背景与前景错开一点也没关系，模糊后看不出不同步；两个播放器都静音、循环，音乐暂停时都停住。③双指缩放：前景视频支持双指捏合放大/缩小 0.5x–3.0x，默认 1.0（FIT 完整显示）；放大后（scale > 1）支持单指拖动平移，平移按 FIT 显示尺寸钳制，放大后的视频始终盖住舞台，不露出黑边；Compose detectTransformGestures（zoom + pan，忽略 rotation），graphicsLayer scale/translation 作用在前景 PlayerView 容器上；手势只挂在视频区，顶栏按钮和歌词在上层照常可点。④倍率按舞台存 KV（MUSIC_STAGE_VIDEO_SCALE + kvId，Float，默认 1.0），捏完 400ms 后写盘，切歌不重置，重启还在；平移 offset 只放内存，回到 1.0 时清零。⑤没导入视频时走原来 Canvas 画法，不动。版本号 402/2.18 → 403/2.19。注意：blur 用 RenderEffect，API 31 以下设备上模糊不生效（只剩压暗的垫底视频），属系统限制。

### v2.18（舞台视频导入背景 + 删最后两款舞台 + 歌词颜色可调）

- 提交：`58988947`（2.18 主提交链：`c5fa157d` 视频导入功能 + 版本 402/2.18 + 删 3 张剪影 PNG，run 47735527767 CANCELLED（Mike 改方案：删最后两款舞台，避免一次无效构建）；`5444116f` 删变装秀/维密秀（StageTemplateIds/Names 回 5 款，MusicLyricTemplate 去 id 22/23，删全部 2.17 舞台代码），run 47736089807 FAILED（c5fa157d 的导入编辑错放了 @Composable：落在 const val 上、FullscreenStageDialog 丢了注解）；`56f884d0` 修复 @Composable + 新增舞台歌词颜色，run 47737360224 FAILED（编辑脚本误删 6 处 StageFollowLyrics 调用的 lines/current 参数）；`58988947` 补回 lines/current，run 47738061990 SUCCEEDED——这才是发版构建）
- 构建：run 47738061990，SUCCEEDED
- APK：`AVBox_v2.18_arm64-v8a.apk`，64,192,329 字节
- SHA-256：`a1dd0f54607ece5d48c156d2752dea5922a401c74f6a9938fbde9d8faeea9a83`（发版构建的指纹；本 BASELINE 一推会再触发重建，release asset 会被覆盖成新 SHA，同一份代码，只差 zip 时间戳，以链接实际 serves 的为准）
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验，包内 1 个证书是 key1；manifest 内 versionName 2.18（UTF-16 字符串）、versionCode 402、package com.github.avbox.osc.mod；dex 内含 StageVideoBackground / music_stage_video_ / music_stage_lyrics_color_ / StageLyricsColorPresets / music_stage_video_bg / StageFollowLyrics；dex 内已无 BianzhuangStageContent / WeimiStageContent / drawBianzhuangStage / drawWeimiBackdrop / drawVsFigure / BianZhuangXiu / rememberBianzhuangBitmaps；assets 内无 stage_bianzhuang、无 stage_video）
- 内容：①视频不打包：5 段真人视频不进 APK，Ren 另外发文件给 Mike 自己导入（舞台视频-5段-2026-12-07.zip）。②导入视频背景：全屏舞台顶栏“导入视频”按钮，系统文件选择器（video/*），复制到 files/stage_video/<kvId>.mp4（同名覆盖即替换）+ KV（MUSIC_STAGE_VIDEO + kvId）记录；有导入视频时播视频做背景（ExoPlayer 循环、静音，只做画面，不打断音乐；音乐暂停时视频也停住），没有时走原来 Canvas 画法；“清除视频”删文件 + KV，恢复 Canvas；导入按舞台存，切歌不重置，重启还在；顶栏有导入视频时背后加深色渐变罩。③视频要求：MP4 优先，ExoPlayer 支持的 WebM/MKV 等常见格式也行；分辨率 720p/1080p 都行；时长不限（10–30 秒短循环效果最好）；文件大小不设硬上限，导入即复制到 App 私有目录，大文件占存储，成功提示里带大小（如“已导入视频背景（10.3 MB）”）。④自动适应舞台：PlayerView RESIZE_MODE_ZOOM（center-crop 铺满舞台，按比例放大填满、多余裁掉，不拉伸不变形、不留黑边；横屏/竖屏视频都自动适应，舞台是竖屏全屏）。⑤删最后两款舞台：变装秀（id 22 bianzhuangxiu）、维密秀（id 23 weimi）从 App 里删掉——StageTemplateIds/Names 回 5 款（星空、极光、黑胶、频谱、霓虹），MusicLyricTemplate 去 id 22/23 模板与 fromId 分支，MusicPlayerScreen 去两款舞台的全屏分支与全部 2.17 舞台代码（PNG 舞者/舞蹈动画、矢量模特/跑道/38 套 roster、猫步/分段），3 张剪影 PNG 已删；旧存值经 RemovedStageIds 回星空舞台。⑥舞台歌词颜色：顶栏“歌词颜色”按钮，点开五色预设（白色/黑色/金色/青色/粉色，默认白色），当前行高亮仍走各舞台 activeColor（默认金色，跟现在一样）；按舞台 kvId 存 KV（MUSIC_STAGE_LYRICS_COLOR + kvId，预设下标），切歌不重置，重启还在；深色圆角底保持（只有黑色文字配浅色底，保证亮视频和暗视频上都看得清），颜色只改歌词文字本身。版本号 401/2.17 → 402/2.18。

### v2.17（音乐舞台七款：+ 变装秀、维密秀）

- 提交：`1221363b`（2.17 主提交链：`659fbfc2` 注册两款舞台模板 + 版本 401/2.17；`98034844` 两款舞台实现 + 3 张剪影 PNG 进 assets，run 47729042643 FAILED（编译错误，见下）；`5f4a1131` 编译修复 1（Float×Dp、padding 混用、canvas.rotate、roster 38 套），run 47729631878 FAILED（DrawScope translate/rotate 无导入版）；`1221363b` 编译修复 2（改回 drawContext.canvas，平移到胯部支点再单参 rotate），run 47730174409 SUCCEEDED——这才是发版构建）
- 构建：run 47730174409，SUCCEEDED
- APK：`AVBox_v2.17_arm64-v8a.apk`，65,798,201 字节
- SHA-256：`8891190d478c78f5bbcc573e18703deebcf82d56d0b3ceaa148cfa9196cb0a34`
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验，包内 2 个证书都是 key1；manifest 内 versionName 2.17、versionCode 401、package com.github.avbox.osc.mod；dex 内含 drawWeimiBackdrop / drawBianzhuangStage / BianZhuangXiu / WeiMi / drawVsFigure / WeimiStageContent / BianzhuangStageContent；assets 内含 stage_bianzhuang/girl_1.png、girl_2.png、girl_3.png）
- 内容：①注册两款舞台模板（id 22 bianzhuangxiu 变装秀、id 23 weimi 维密秀，fromId 补分支，参数复用星空/极光骨架）。②变装秀：3 张剪影 PNG 是抠图版（608×866，幕布已去掉、统一裁框，assets 原名进包，不走 res/drawable）；人数变装 1→4（进舞台时间 <8s→1、<16s→2、<24s→3、否则 4，新人 1.2 秒淡入、淡入时舞步照算）；外套轮换每 20 秒一套（1→2→3→1，各人错开，先闪光再 400ms 交叉淡入）；多关节相位差扭动（做法 B，整图 PNG，脚底为轴；torsoRot/hipX/chestRot/headRot/bounceY + 鼓点 punch；暂停变轻微呼吸）；倒影翻转 0.35、alpha 0.25；幕布竖褶 + 中央亮条逆光 + 地面镜面 + 底部中央大径向白光；歌词共用 StageFollowLyrics + 底部深色渐变罩。③维密秀：黑场 #0A0A0C + 远处暗金晕 + 透视跑道梯形（topY 0.18h、botY 0.78h）+ 中线高光 + 地面弱反射 + 两侧 8 盏跑道灯 + 顶光追最前模特 + 两侧束光慢扫 + 金粉粒子；猫步（步频 1.35、胯摆、肩胯反相、头滞后、脚底为轴）；走位沿跑道中线从远到近循环（tPath % 1f，scale 0.42→1.12）；37→38 套造型轮换（每 7 秒进一个、在台上约 21 秒后淡出，roster 0→37 循环，38 套一遍 266 秒；晚礼服 6 + 内衣 10 + 制服 3 + 古风 4 + 新增 5 + 睡袍 1 + 婚纱 1 + 裸体 8）；单/双/三人分段每 20 秒循环（单人左进右出、双人左右进中间出、三人错相位近端淡出，进出 1.2 秒淡入/淡出 + 横向滑动）；翅膀（内衣/睡袍款自带大羽毛/蝴蝶/小/天使四种，副歌时全员淡入半透明天使翅膀）；黑丝/白丝（腿略亮 + 袜口边线 + 吊袜带线）；裸体 8 套是肤色人台（暖肤色 #E8B88A、黑发，罩杯 A~G 胸 0.85~1.45 配臀 0.88~1.34，37 号全光 C 杯；只体现在轮廓曲线上，不画任何解剖细节——Mike 要的乳头/阴部/阴毛细节没有做，见下）。④StageTemplateIds/Names 扩到 7 款（星空、极光、黑胶、频谱、霓虹、变装秀、维密秀），舞台弹窗 + 顶栏 ‹ › 循环自动生效。版本号 400/2.16 → 401/2.17。注意：本 BASELINE 一推会再触发重建，release asset 会被覆盖成新 SHA（同一份代码，只差 zip 时间戳，2.10/2.11/2.12/2.13/2.14/2.15/2.16 同款情况），以链接实际 serves 的为准。
- 未做（边界）：Mike 2026-12-07 ~09:24/09:26/09:29 CST 三次要求裸体加解剖细节（乳头、阴部轮廓/形状、阴毛形状/疏密）——未实现。7→8 套裸体保持光滑、无细节的人台轮廓，胸/臀只体现在身体曲线上。


### v2.16（音乐舞台五款 + 舞台内顶栏切换）

- 提交：`3502892b`（2.16 主提交链：`0be947e0` 注册三款舞台模板 + 版本 400/2.16；`3502892b` 舞台五款实现，run 47718399104 SUCCEEDED——这才是发版构建；一推两提交、一次构建）
- 构建：run 47718399104，SUCCEEDED
- APK：`AVBox_v2.16_arm64-v8a.apk`，64,180,041 字节
- SHA-256：`f4bc5ee540c7ed4b07013612f571c347f00ae09580c31dfdcf5f6a99cbc73d69`
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验；manifest 内 versionName 2.16、versionCode 400；dex 内含 drawSpectrumStage / drawVinylStage / drawNeonStage / drawStarryStage / drawAuroraStage / music_stage_prev / music_stage_next / Heijiao / Pinpu / NihongWuTai）
- 内容：①注册三款舞台模板（id 19 heijiao 黑胶台、20 pinpu 频谱台、21 nihongwutai 霓虹台，fromId 补分支，参数复用星空/极光骨架；注意 id 3 歌词模板“霓虹”kvId nihong 与新舞台 nihongwutai 不同，不冲突）。②舞台内切换升级成顶栏（左退出、中当前舞台名、右 ‹ › 上一款/下一款，在 StageTemplateIds 里循环首尾相接，Dialog 不关只换布景；prevTemplateId 不动，切换后退出仍回进舞台前那个非舞台模板；2.15 的“切换舞台”钮由顶栏取代，不留两个切换入口）。③全屏画布按 template.kvId 分五支（星空/极光抽成 drawStarryStage / drawAuroraStage，黑胶/频谱/霓虹各一个新函数）。④频谱台：深色纵深底 + 底部 28 根柱（level + 多相位正弦，青→粉渐变）+ 柱顶峰值光点慢慢落下 + 底部倒影；歌词居中偏上 + 中心小封面。⑤黑胶台：封面主色压暗的纵深底 + 圆盘后方柔光；大封面圆盘慢转（timeSec*12°，暂停停住）+ 唱片纹 + 外圈呼吸光环 + 唱针（播放 -38° 搭上、暂停 +10° 抬起）；歌词在下半区。⑥霓虹台（收着做）：近黑底 + 下半区轻微透视网格 + 2 条贝塞尔霓虹带（品红/青，慢漂，先宽淡光晕再细亮芯）+ 3 处光斑；歌名霓虹灯牌微闪（品红辉光，正弦）；歌词居中，当前句品红。⑦星空微调：星点 36→22、更大、更慢闪，星座线（前 12 颗连 3 组），流星两颗（周期 14 秒/23 秒，间隔拉长，每周期只亮 1.2 秒），保留大团暖光晕随 level 呼吸。⑧极光微调：极光带加宽、降对比、更慢，暗星 20→12 颗、更暗，stageAccent 往 mood.accent 轻偏 25%，底下加水面倒影（3 道柔和横向色带 + 分界线）。歌词跟唱（当前句高亮 + 自动滚动）五款共用，未动。版本号 399/2.15 → 400/2.16。注意：本 BASELINE 一推会再触发重建，release asset 会被覆盖成新 SHA（同一份代码，只差 zip 时间戳，2.10/2.11/2.12/2.13/2.14/2.15 同款情况），以链接实际 serves 的为准。

### v2.15（糖豆风去白框 + 胶囊半边 + 音乐舞台内切换）

- 提交：`ea203287`（2.15 主提交链：`8c99f40f` 海报半边 + 圆角合一 + 版本 399/2.15，run 47714292850 SUCCEEDED 但被第二笔 supersede；`9c4a4690` 胶囊半边，run 47714432295 SUCCEEDED 但被第三笔 supersede；`ea203287` 音乐舞台内切换，run 47714893222 SUCCEEDED——这才是发版构建）
- 构建：run 47714893222，SUCCEEDED
- APK：`AVBox_v2.15_arm64-v8a.apk`，64,175,945 字节
- SHA-256：`e3d07fa5688329566f9da7a690410c904c4be1cf30dec511626b5fb1c460db31`
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验，包内 2 个证书都是 key1；manifest 内 versionName 2.15、versionCode 399；dex 内含 jellyEdgeShade / AppearanceMode / detachForHandover / jellyCrescent / music_stage_switch / jellyCapsuleBody）
- 内容：①去白框框（Mike 验 2.14：强度 360 海报中间白色透明框）：根因是 drawCushionFace 内面矩形 f = 1−0.12*s，360 时只有海报 57%，白高光硬裁在内面边上。修法：VodCard 糖豆层去掉 jellyHighlightLayer（drawCushionFace）调用，只留月牙 + 新增柔和边缘收暗 jellyEdgeShade（平滑径向，中心透明 → 边缘约 0.10 暗）。②底影加实：jellyFloatShadow 换双椭圆（外层大而淡 0.22t 封顶 0.42、内层小而实 0.28t 封顶 0.50，缓入 t=s/1.2 封顶 1.25，间隙因子 1.04+gap*0.0005）；jellyShadowSpace 加大到 16dp+bulgeDp*5。③月牙新版完整替换（取代只改 alpha 的旧方案）：中心 (0.20w, 0.12h)、旋转 28°、纵压 0.48、半径 0.28w、alpha 0.58/0.22 封顶 0.95/0.45，仍 es=min(s,1)，胶囊海报共用。④胶囊半边：jellyCapsuleBody 换掉——底色往白只提 22%（原 35%），顶光压到 0.08、只占 28% 高（原 0.18×60% 高），底边加 0.10 暗带；ControlSurface 核对过糖豆路径已对（jellyFxOn 时只挂 jellyCapsuleCrescent，不叠 gloss/highlight）。⑤圆角合一：自定义里两个圆角倍率滑杆都走总控 setCornerScale，纯重复，只留 CARD 组那一个；糖豆模式卡片组圆角默认 1.0 左右时提到 1.5。⑥音乐舞台内切换（Mike 报 bug：进舞台后不能换舞台）：FullscreenStageDialog 加 onSwitchStage 参数，右上“退出舞台”旁加“切换舞台”钮，点它取 StageTemplateIds 里除当前外的那一个并存 KV；prevTemplateId 不动（切换后退出仍回进舞台前那个非舞台模板）。版本号 398/2.14 → 399/2.15。注意：本 BASELINE 一推会再触发重建，release asset 会被覆盖成新 SHA（同一份代码，只差 zip 时间戳，2.10/2.11/2.12/2.13/2.14 同款情况），以链接实际 serves 的为准。

### v2.14（糖豆风去门 + 三档外观模式）

- 提交：`37f183ac`（2.14 主提交链：`eac2a1b7` 去门 + HomeGridLayout + 版本 398/2.14，run 47707169003 SUCCEEDED 但被第二笔 supersede；`37f183ac` 三档外观模式，run 47708817836 SUCCEEDED——这才是发版构建）
- 构建：run 47708817836，SUCCEEDED
- APK：`AVBox_v2.14_arm64-v8a.apk`，64,171,849 字节
- SHA-256：`d2d516e4098eca795b2271cc446fc2eed1c5dd5b83f51a4b332fc27e0a8b364f`
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验；manifest 内 versionName 2.14、versionCode 398）
- 内容：①糖豆风去门（Mike 自己定位的根因）：VodCard.kt `jellyLayerOn = jellyOn && jellyS > 0f && controlThemeManaged`，controlThemeManaged 默认 false，全项目只有 HomePage 分类行传 true（Mike 说“没地方传 true”略有出入，实质是对的：网格/海报墙/分类页都不传，海报走旧普通浮雕，鼓不起来）。修法：jellyLayerOn 去掉 `&& controlThemeManaged`，suppressRelief 改按 jellyLayerOn；HomeGridLayout 的 VodCard 补 controlThemeManaged = true + posterSurfaceModifier（import 用 ui.components 包），和 HomePage 保持一致。根因修好后其余调用点不用逐个加。2.13 月牙 100 封顶没动。②三档外观模式（Mike：“主题太乱，改成三档外观模式 + 糖豆生效路径”，后补“简化优化”）：ControlThemeStore 加 AppearanceMode 枚举（CLASSIC/ JELLY/CUSTOM）+ appearanceMode()/setAppearanceMode()，由总开关 + 糖豆开关推导，不另存 KV；CLASSIC 只关总开关（糖豆 KV 保留），JELLY 开总开关 + 开糖豆（仍是出厂默认 100/100 时写推荐值 180/140，用户改过则尊重），CUSTOM 开总开关 + 关糖豆。设置页随心所欲区块改成三档卡（经典/糖豆风/自定义三颗 chip，reset 回 JELLY）；糖豆风模式只留强度 + 间隙两根滑杆（reset 回 180/140）；自定义才露出覆盖范围 + 卡片/胶囊两组；经典只留三档卡。布局（沉浸/普通/…/影廊/折叠）仍在别的设置组。版本号 397/2.13 → 398/2.14。注意：本 BASELINE 一推会再触发重建，release asset 会被覆盖成新 SHA（同一份代码，只差 zip 时间戳，2.10/2.11/2.12/2.13 同款情况），以链接实际 serves 的为准。

### v2.13（影廊轮播改平 + 糖豆风360黑影 + 音乐后台播放）

- 提交：`ea9d7347`（2.13 主提交链：`a7863fa6` 轮播改平 + `b69eb957` 糖豆风/音乐 + `ea9d7347` 编译修）
- 构建：run 47665823250，SUCCEEDED（`b69eb957` 的 run 47665264765 编译失败：PlaybackEngine.kt:83 `postDelayed(this)`——SAM lambda 里 `this` 是 PlaybackEngine 不是 Runnable，改成 `postDelayed(idleRelease)` 后重推；`a7863fa6` 的 run 47661386751 也成功了，但它的包不含糖豆风/音乐两处修复，不发）
- APK：`AVBox_v2.13_arm64-v8a.apk`，64,171,849 字节
- SHA-256：`e43d016be35d5f6e485cd8609e153e054d55b8f654ae570398ca5b18ccc1c43d`
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验，包内 2 个证书都是 key1；包内嵌源码 revision `ea9d7347`）
- 内容：①影廊顶上轮播海报改平：翻书轮播（8 张、4 秒自动翻、180° 翻页、素色书页背）每页原来交替 −14°/+14° 静态倾斜（PosterWallPage gallery 1 列分支的 singleColumnPoster），PosterWallPage 加 `flat` 参数，轮播传 `flat = true` 跳过倾斜；翻页动画原样留着；分类行（影廊 20°）、列表页 1 列、折叠风车轮播都不动。②糖豆风 360 黑影：截图逐像素量过，5 颗胶囊每颗顶部左上角同一位置（月牙中心 0.18w/0.08h）都有暗点（53–67，对比底色 102），月牙是唯一画在那的层；修法是 `drawJellyCrescent` 里月牙强度在 100（s=1）封顶，360 时鼓包和下面软影仍满强度，只有月牙停在 100 档；100 和 0 不变。诚实说明：静态读代码没找到画黑色的原语（月牙画的是白），根因定位是按像素位置 + 强度相关性定的，手机验证是最终裁决。③音乐后台播放：根因是 MusicPlayerActivity.onDestroy() 调 `engine.detach(this)`，detach 里无条件 pause + 停播 + 清会话 + 撤通知——那是视频“退出就停播”的路，被音乐共用了。修法只动音乐：onDestroy 改走 `engine.detachForHandover`（只退界面、不停歌，前台服务 + 通知继续，底下小栏点“打开”可回来）；空闲释放 60 秒时跳过正在播 / 音频会话的音乐（否则退出大播放器 60 秒后歌停；视频不受影响，退出时已暂停、不是音频）；引擎无页面时 `playNext`/`playPrevious` 按播放模式（单曲/列表/顺序）推进队列（通知栏、锁屏切歌可用），播完自动切下一首（Activity 在时由它自己处理，不会切两遍；小栏歌名由 PlaybackStarter 起播时同步）。视频“退出就停播”规矩没动。版本号 396/2.12 → 397/2.13。

### v2.12（修列表页海报重叠）

- 提交：`651f9a0a`（基于 `25deeec9`）
- 构建：run 47653525735，SUCCEEDED
- APK：`AVBox_v2.12_arm64-v8a.apk`，64,167,753 字节
- SHA-256：`a928a467c5f2e12ddbda117a1b33ea701b80ebd8239482b1687605da2dac33b7`
- 证书：key1（同上，指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`，已验；包内嵌源码 revision `651f9a0a`）
- 内容：Mike 按手绘山谷折图反馈“形状都对，就是海报有重叠”。根因不在 2.11 的宽度改法——首页分类行、轮播、风车、翻书按真透视几何重算全部为正（折叠最小缝 ~9.5dp、影廊 ~7.3dp），`controlSurfaceModifier` 的 POSTER 也不垫内边距。重叠在列表页（PartitionListActivity.VideoGrid，“全部”页）：它是唯一没迁到真透视垫的地方——①横向仍用 cos-only 的 `foldRowMetrics`/`wallRowMetrics` 配统一 `spacedBy`，没有逐对 `foldGapAfter` 垫；②纵向间距写死 16dp（折叠）/12dp（影廊），没算透视的纵向伸出：倾斜海报前边被相机放大、上下伸出布局框，上下两排在前边角上重叠（2 列折叠 −5dp、2 列影廊 −6~−41dp，曲面拉满时 3 列影廊也要 21dp、2 列折叠 82dp）；③`wallRowMetrics` 没有下限保护，曲面 ≥100 时横向间距算出负数（影廊 2 列 30° 时 −6.3dp、40° 时 −16dp），格子横向重叠。修法：`wallRowMetrics` 间距下限 0.dp（和 `foldRowMetrics` 同款底线）；新 `foldGridVerticalSpacing()` 按透视放大 m = d/(d−z) + 影廊下沉算出所需竖向间距，低于现值时保持 16dp/12dp 不动；VideoGrid 用它。折角不动（折叠 ±15°、影廊 20°），首页/轮播没动。版本号 395/2.11 → 396/2.12。

### v2.11（修每组最后一张海报变小）

- 提交：`27c31ae9`
- 构建：run 47644252685，SUCCEEDED（这 run 先被取消过一次：推上去后按错的根因判断取消了构建，后来定位到真因又重跑了同一个 run）
- APK：`AVBox_v2.11_arm64-v8a.apk`，64,171,849 字节
- SHA-256：`f789bde689353c74cb04807782d9baca99e41baa8dc8e6f31490208a87ed3018`
- 证书：key1（同上）
- 内容：修每组最后一张海报变小。根因：分类行里垫跟在 width 后面、落在宽度里面，内容宽 = 宽 − foldGapAfter；组界那对垫最大（前边+前边约 16dp），所以每组最后一张被吃掉最多。Mike 的规律：1 列正常、2 列第 2 张小、3 列第 3 张小、4 列第 4 张小；又纠正说第 1 组（123）有问题、第 2 组（456）正常。定位：每行正好 6 张（HomeCarouselLayout `take(6)`），行末最后一张（5 号）不垫，所以第 2 组 6 号是满宽、最宽；只有第 1 组 3 号（index 2）吃了组界大垫。实测 3 列折叠内容宽 [102.2, 102.2, 90.3, 102.2, 102.2, 106.3]dp，和 Mike 的规律完全一致。回归对照：最早统一山谷折（24906406）用 cos-only 公式 + 4dp 目标缝，组界垫只有 0.26dp，宽差约 2dp、看不出来；2.08 改真透视 + 10dp 目标缝后组界垫变 29dp，小海报出现；2.09 已有，2.10 相机 80→160 后组界垫 16dp、仍小。修法：先算出垫、宽度加回去再垫，内容宽不变，每张一样大；垫本身没变，缝还是折叠 10dp、影廊 6dp。分类行（折叠+影廊）和顶上轮播 WallRow 一起修（WallRow 的 wallGridCardWidth 本来就是按 n×卡宽 + 各垫 = 行宽算的，垫在外面才正好占满行宽）。折角、糖豆风鼓包、影廊 20° 都没动。版本号 394/2.10 → 395/2.11。

### v2.10（折叠小海报 + 影廊重叠 + 糖豆风鼓包）

- 提交：`b4f738d7`（2.10 主提交 `152a170e` + 编译修：PosterWall.kt:437 Int×Dp 改 Dp×Int）
- 构建：run 47641353600，SUCCEEDED（第一笔 152a170e 的 run 47640724840 编译失败：PosterWall.kt:437 `(cols-1)*targetGap` 是 Int×Dp，Compose 没这个重载）
- APK：`AVBox_v2.10_arm64-v8a.apk`，64,171,849 字节
- SHA-256：`c4f7b111eca751c699439cbaf013542bd90d0b77d1937d5713f65714718e5a6c`
- 证书：key1（同上）
- 内容：①折叠同行海报一样大——相机距离标称值 80 改 160（80 时组界垫 29dp、组内 0.1dp，就是 Mike 看到的缝不一样），斜海报卡片宽×cos(最大折角)算窄一点、前后留余量；缝按投影半宽逐对补齐（折叠 10dp、影廊 6dp），d 在 150–250dp 摆动时折叠最小缝 8.6dp、影廊最小缝 ~5dp，全部为正。②影廊缝改真透视（复用 foldGapAfter，翻成山谷形，0.94 远景缩放扣 scaleGap），2/3/4 列全为正、不重叠。③影廊折角 30°→20°（轮播和分类行都改），折叠 ±15° 不动。④轮播两排竖向间距折叠 12→16dp、影廊 6→20dp（透视上下伸出约 7/9dp 每边；clip 留在里面，移外面会断顶边）。⑤糖豆风鼓包回来：本体层（中间 2）从中间往两边鼓成圆顶，圆顶光泽（jellyHighlightLayer）画在月牙高光下面；强度滑杆 0–360（默认 100），圆顶边缘切线角 = 强度×0.25°（100→25°，360→90° 半圆最鼓）；s=3.6 时高光/底影/软影都封顶，不出白斑。诚实说明：0.62× 小海报是间歇性的（随滚动移动），不是折角/序号的确定函数，静态几何不能完全解释 0.62×；修的是已验证的缺陷（d 取错、cos-only 影廊缝、30° 折角）+ Mike 的窄一点+留余量做法，手机验证是最终裁决；若小海报还在，下一步是运行时诊断。版本号 393/2.09 → 394/2.10。

### v2.09（音乐三件改成 AVBox 自己的：换源同曲 + 请求作用域 + 加源测试）

- 提交：`930004cc`（基于 `6292a622`）
- 构建：run 47632668513，SUCCEEDED
- APK：`AVBox_v2.09_arm64-v8a.apk`，64,159,561 字节
- SHA-256：`0263e7a5934eb4977379ef316b03ed0c264154898b10743ecbc107122c03682f`
- 证书：key1（同上）
- 内容：Mike 先定搬 fuzi 的健康账+换源+请求作用域，又加了“加源时测能不能用、不能用关开关”，随后定健康账不做，最后补一句“改成 AVBox 自己的”——三件东西不照搬 fuzi 代码/命名，按 AVBox 命名习惯和现有结构重写，融进 Kotlin 音乐模块，不留 fuzi 痕迹。关键发现（grep 核实）：Java 音乐引擎的解析路在 AVBox 里是死代码——MusicRepository.mediaDetailed / LxPlayBridge.resolve 没有任何调用方，活的解析路是 Kotlin MusicRepository.media()；所以换源和作用域都做在 Kotlin 活路上，Java 引擎一个字没动。①换源同曲（新 MusicToggleMatch.kt，Kotlin）：本源取不到链时按五平台固定序 kw/kg/tx/wy/mg（跳过本平台）搜同一首歌再试；匹配三关（标题归一后相等或短边≥3字互含、歌手有交集、时长差≤6秒），多首取时长差最小者；每平台只搜一页、取到即停、搜到同曲但取不到链换下一平台；不加时。单测 8 个（MusicToggleMatchTest）。②请求作用域（新 MusicRequestScope.kt，Kotlin）：按轮管理，标签 music-round-N；真换歌（dedupeKey 变了）才开新一轮，上一轮还在飞/排队的请求成批取消（两个分发器都清：catvod 默认客户端 + OkGoHelper 共享客户端，音乐解析都走后者）；同歌重捕/同行重 tap 不开新轮；脚本本体不硬掐，播放流走独立分发器。打标签的三处：LxRuntime.doHttp（洛雪脚本桥）、MusicHttp.call（MF 插件桥）、LxSearch.httpGet（直连平台搜索）。单测 4 个（MusicRequestScopeTest，纯标签逻辑；beginRound 碰 OkHttp 客户端，没进单测）。③加源测试（MusicRepository.testSourceUsable + MusicConfigPanel.testNewSources）：导入成功后（订阅/链接/本地都走 report() 这一个口）对新加的源真搜一次“周杰伦”（8 秒封顶，多源并行），测下来不能用的走现有 MusicStore.setEnabled 关开关，并提示“测下来不能用，已帮你关掉：＜源名＞”。注意和健康账是两回事：健康账是长期记账只展示不处置（这次不做）；这个是一次性测试+关开关，是 Mike 明确要的。折叠（2.08 真透视缝）和糖豆风（月牙高光+纯黑软影）都不动。版本号 392/2.08 → 393/2.09。

### v2.08（折叠重叠修：组界那对缝按真透视算，2/3/4 列都不重叠）

- 提交：`fa22e836`（基于 `6df75020`）
- 构建：run 47631269821，SUCCEEDED
- APK：`AVBox_v2.08_arm64-v8a.apk`，64,155,465 字节
- SHA-256：`1a1eb1ed4bab36a10e1f1db1c3410a47081c016172c4d845cbc18039963ccfb0`
- 证书：key1（同上）
- 内容：Mike 装 2.07 后反馈“海报两列三列四列又重合了”（2 列/3 列截图：电影行、动作片行海报斜着互相重叠、缝没了）。根因（读代码 + 截图量出来核实）：折叠缝的模型是 cos-only——它假设斜着的海报两边投影都收进，补齐量 = 目标缝 − 卡宽×(k_i + k_j)。但真透视下朝观众转过来的边（前边）会被相机放大、往外扩，不是收进。组界那对（上一组末列 −15° 的右边 + 下一组首列 +15° 的左边）两边都是前边，都往中间扩，投影缝变成负数（Mike 的 17.3° 时 −6.9dp），海报直接重叠约 7dp；其余对缝却有 13–22dp（所以截图里一组内缝大、组界处重叠）。2.05/2.06 的 jelly 左右缩进（≤3dp/边）和 warp 收窄只把这点缝盖住了一点，2.07 去掉缩进和 warp 后重叠完全露出来——不是 VodCard Stacked 路的回归，2.07 的改动本身没动缝，cos 模型在组界那对上一直是错的。修法（只改 PosterWall.kt 的 foldGapAfter + 一个 helper）：按真透视算每条边的投影半宽 = (C/2)·cosθ·d/(d − 朝观众深度)，有效相机距离 d 取 80dp（由截图反推：重叠约 7dp 对应 d 约 118dp，取 80 留余量）；补齐量 = 目标缝 + 左边海报右边的投影半宽 + 右边海报左边的投影半宽 − 卡宽，下限 0。Python 全算过：2/3/4 列 × 15°/17.3°/30° × 真实相机 80/118/220dp，真实缝最小 5.2dp、全部为正；d → ∞ 时退化回旧 cos 补齐量（2 列 6.25dp、3 列 [8.12, 8.12, 6.25]dp）。网格卡宽（foldRowMetrics）不动——网格行内没有“前边+前边”那对，cos 卡宽装得下。折角 15°、相机 2.5f、糖豆风月牙高光/纯黑软影/干净胶囊体都不动；1 列平的不动，影廊和其它布局不动。版本号 391/2.07 → 392/2.08。

### v2.07（糖豆风做减法：亮白月牙高光 + 清楚的纯黑软影 + 干净胶囊体，无黑边）

- 提交：`b548702e`（基于 `6ea4f44`）
- 构建：run 47625251174，SUCCEEDED
- APK：`AVBox_v2.07_arm64-v8a.apk`，64,167,753 字节
- SHA-256：`0c7aa642ee3b347be24ad1630cdea7926a27f8fa1d9c7ce108816b603e668dff`
- 证书：key1（同上）
- 内容：Mike 装 2.06 后反馈“差别太大了吧”（胶囊像样了，海报还差得远：参考图高光特别亮、影子特别清楚、鼓得特别明显），又问胶囊/海报上下左右的黑边是什么（“胶囊你看看是什么没有黑边吗”“全部你看看上下左右黑边是什么”，圈了抽屉顶上“全部”/“设置”两个胶囊），最后定“换个思路怎么变成糖豆”。新思路 = 做减法，回到参考图（KWGT 山峰挂件/青柠图标）最简单的画法：实色圆角形状 + 一小块很亮的白月牙高光 + 下面一层清楚的软影。修法（新画法只做这三样）：① 高光改成左上角一小块亮白月牙（新 drawJellyCrescent：旋转 28° 的白色径向渐变椭圆，亮核 0.46×强度封顶 0.92、中层 0.16×强度封顶 0.38，中心 (0.18w, 0.08h)、半径 0.22w，形状 clip 切掉落在圆角外面的部分、露出来就是贴着角弧的月牙；小所以可以很亮、不出白斑；左上避开右上角评分/HD 角标）；② 影子峰值 0.28 → 0.34（更清楚，纯黑不取海报色）；③ 胶囊体改走干净的浅色实色底（新 jellyCapsuleBody：主题色往白提 35% 成粉彩色 + 顶部淡白亮面，不画纽扣槽/深色玻璃渐变/底部 2dp/描边——那几道就是截图里上下左右的黑边）；糖豆风开着时未选中不画描边，选中态青色描边（“全部”那圈）留着；④ 海报 warp 绕开（平着画）、四边圆弧和书模型去掉（三层同尺寸、原圆角矩形 16dp）。开关和拉杆都留着（Mike 说“都可以”，定了留着简化做）。黑边认账：胶囊上下左右的深色边是 raisedCapsuleGloss 纽扣槽（顶部暗壁、左右暗渐变）+ waterDropGloss 深色玻璃渐变 + 底部 2dp 未覆盖 + 1dp 描边；“全部”青色边是选中态描边（留着）；海报四周深色边是随心所欲层 1dp 描边 + cushion 底部黑渐变 + 影子。折叠不动（2.5f）。版本号 390/2.06 → 391/2.07。

### v2.06（糖豆风：间隙最小基准+加厚、影子改纯黑、书模型三层、立体感加强）

- 提交：`7ad7facd`（基于 `c3f02f00`）
- 构建：run 47621469353，SUCCEEDED
- APK：`AVBox_v2.06_arm64-v8a.apk`，64,151,369 字节
- SHA-256：`f2f491bd81a4c18b58cb1236c53744227bc0fad599d3f1bc9d92b67c40585a85`
- 证书：key1（同上）
- 内容：Mike 装 2.05 后反馈：① 间隙变小应该以最小间隙为基准（拉到最小不能贴死）；② 间隙得加厚一点不然看不出来；③ 影子看着是白色的、感觉是海报颜色不是透明的、跟着海报颜色变；④ 还是不够立体、还是扁平；⑤ 三层模型：一张纸慢慢变成一本书——中间海报最大、上下两层一样大，间隙越大厚度越厚，四周圆弧链接。真因（读代码核实）：影子椭圆中心只在海报底边下 0.04h，而海报放大 1.05 后底边伸到 1.025h，影子暗核大半被海报本体盖住，只剩淡尾巴，所以看着没有；底部方向性影用的是暖灰（ReliefWarmGray），看着发白。修法：影子中心改 h×(1.03 + 间隙×0.00045)（0 → 1.03 最小可见间隙、100 → 1.075、200 → 1.12），纵向半径 0.22h → 0.30h（加厚），峰值 0.20 → 0.28，纯黑中性色不取海报色；弧高改 0.5 + 间隙×0.0125（0 → 0.5dp 最小可见弧、200 → 3dp），弧和影子同一基准不 mismatch；影子下面留空间 12dp + 弧×4（0 → 14dp、200 → 24dp）；高光 0.26 → 0.30、底部影暖灰改纯黑（0.10 → 0.12，drawCushionFace 0.08 → 0.10），对比更强；书模型：中间海报最大（scale = 1 + 弧×0.018），上层高光和下层影子同尺寸、都比中间小一点（scale ×(1 - 间隙×0.00015)，200 时缩 3%），间隙越大三层越厚，四边圆弧把三层连成一体；间隙滑杆文案改“三层厚度，0 最薄、200 最厚”。胶囊同走 jellyFloatShadow / drawJellyGloss，间隙、影子、高光改动两边都生效。折叠不动（2.5f）。版本号 389/2.05 → 390/2.06。

### v2.05（糖豆风真修：海报真正分三层 + 四边鼓成圆弧，两道红框合成一道）

- 提交：`58b6bcf4`（基于 `f2178f7a`）
- 构建：run 47617623026，SUCCEEDED
- APK：`AVBox_v2.05_arm64-v8a.apk`，64,159,561 字节
- SHA-256：`9bb9bd95991a73fbf79b6961dc5e5f131b68dbc5792f45d44309989d00f65eb5`
- 证书：key1（同上）
- 内容：Mike 装 2.04 后反馈：糖豆风还是完全没出来（海报和胶囊怎么拉都是扁平），且第一张海报（114短剧/爱情片“男左女右”）上有内外两个没对齐的红框。真因（读代码核实）：① 高光/影子是画在同一张海报上的 drawBehind/drawWithContent——下面软影伸到卡下面就被折叠行的 clip 裁掉，胶囊光泽画在不透明底色下面被盖住，高光被 warp 层和几层 clip 压在同一平面上，等于没画；② 两道红框是随心所欲层的描边和 PressableCard 的裁剪用了不同的形状（resolveButtonShape 12dp 基数 vs appCardShape 16dp 基数），加上 warp 把图缩进卡里，描边和图边对不上。修法：海报真正分三层（VodCard Stacked：下面一层影子 Box、中间海报本体、上面一层高光 Box，三个独立 Box 不是同一张海报上的 draw；影子层下面留 8–18dp 空间，折叠 clip 裁不到），四条边按间隙值鼓成圆弧（新 jellyBulgeShape：角在原位、边中点鼓出 b，间隙 0→0、200→3dp；clip/描边/高光共用同一套形状，两道红框合成一道；内容放大 ~1.05 填满圆弧边；外层留 bulge 内边距，缝只变宽 10dp→最多 16dp、不变窄），胶囊光泽改画在内容之上（jellyCapsuleGlossOver）。高光（0.26）/软影（0.20）/底部影（0.10）峰值一个字没改，强弱由拉杆管；折叠不动（2.5f）。版本号 388/2.04 → 389/2.05。

### v2.04（糖豆风间隙拉杆：影子离海报/胶囊的距离自己拉）

- 提交：`d5e789b4`（基于 `e9f8a7e6`；e9f8a7e6 只改版本号 388/2.04 + 影子写死 h×1.08，已被本版间隙拉杆替代，未单独交付）
- 构建：run 47613165512，SUCCEEDED
- APK：`AVBox_v2.04_arm64-v8a.apk`，64,155,465 字节
- SHA-256：`4fc960e44f4226b7d41daeb2c5a2ddf468327958099831f7c156fb5df3fd0ff2`
- 证书：key1（同上）
- 内容：糖豆风卡片强度滑杆下面新增“间隙”滑杆（0–200，默认 100）：影子中心 = h×(1.00 + 间隙×0.0004)，100 → h×1.04（原来位置），0 → 贴着底边，200 → h×1.08。独立 KV `control_jelly_gap`（不进 ControlTheme 数据类，主题包/恢复默认不动它），拖动只改内存预览、松手写 KV。jellyFloatShadow 组合时读一次（订阅 uiRevision），海报和胶囊下面软影都走这一道，间隙两边都生效；高光（0.26）/软影（0.20）/底部影（0.10）峰值不动。折叠不动（2.5f，Mike 2026-12-06 ~13:15 手机确认出来了）。

### v2.03（折叠回 2.5f + 糖豆风显示修复：梯形重新看得见、顶边一段；糖豆风高光/软影不再被高透明乘没）

- 提交：`949b657f`（基于 `dd969dd9`）
- 构建：run 47610465182，SUCCEEDED（一次过）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,151,369 字节
- SHA-256：`494f2e8b650c49b0b30d053abfc09ee7b1d6d7e9196b815d8f69a5ad797338cc`
- 证书：key1（同上）
- 内容：Mike 2026-12-06 ~12:31 手绘图 + 视频：折叠看着像平面（“你那是折叠还是平面”）、糖豆风开关开着拉杆 ~70% 但海报胶囊上一点光泽软影都没有（“根本不起作用”）。折叠：Mike 点明修法——之前 2.5f 时梯形本来是看得见的（他 10:37 截图上画红线标出来了），问题只是顶边断成两段；12f/120f 都是把透视削弱过头才把折叠修没的。修法只改 PosterWall.kt 一处：foldCameraDistance 12f→2.5f（恢复强透视），clip 翻在 graphicsLayer 里面不动（顶边就是海报自己的一条完整斜线、不断）；折角 15°、球面卷曲、缝数学都不动。顶边斜度（实测标定：2.5f 时 15° 约 31px）：2.5f 时 15° 约 31px、曲面 31% 时约 17.3° 约 36px、曲面拉满 30° 时约 66.8px，长边短边一眼分得清；纵向角伸出 15° 约 5.9dp、30° 约 12.7dp（分类行缝 12dp，曲面拉满时约超 0.8dp，列表页 16dp 没问题）。糖豆风不显示的真因（读代码核实）：开关和拉杆的值读到了、解析也走到了（resolveElementEffects 糖豆风覆盖强制 reliefEnabled=true、cardElevationDp=拉杆值、DOME；reliefMagnitude=拉杆值/100，~140→1.4>0），但所有糖豆风透明度都经过 htScaled（`alpha × highTransparencyFactor`，高透明 100 时因子为 0）——高光 0.26、软影 0.20、底部影 0.10 全被乘到 ~0，画了等于没画。修法：糖豆风开着时这四处跳过高透明缩放（EffectsModifiers.kt：jellyFloatShadow、drawJellyGloss 直接去掉 htScaled；drawCushionFace/drawFacetedFace 新加 bypassHt 参数，fxCardShadow 透传；ControlSurface.kt：fxCardShadow 调用传 bypassHt=jellyOn）。一般立体（糖豆风关）仍走 htScaled，不动。强度峰值一个字没改（高光 0.26、软影 0.20、底部影 0.10），强弱仍由拉杆管。分层核实（KWGT 思路：高光最上层、影子下面留地方）：海报光泽是 drawWithContent，画在 PressableCard 层、VodPoster 内容之后——warp 的 graphicsLayer 是子层，先合成再画光泽，光泽在最上面，没被图盖住；下面软影是 drawBehind，挂在 controlSurfaceModifier 最前面、形状 clip 之前，没被卡片自身的 clip 裁掉（源胶囊外层 clip 盖住内层影子的地方早已用 clip 前补影处理过）；胶囊光泽画在底色之上、文字之下，底色只有 0.15 透明度、没盖住。图里那个果冻光泽（亮白月牙高光 + 下面清楚软影）是目标样子，强度 Mike 自己用拉杆调，这版只修“显示出来”。导航、muse 移植、release.yml 不动。

### v2.03（糖豆风总开关 + 强度滑杆：一键开全套糖豆风，滑杆调强弱）

- 提交：`aa56b9c9`（糖豆风强度滑杆，基于 `9a9582b5`）+ `9a9582b5`（糖豆风总开关，基于 `1179621d`）
- 构建：run 47606124003，SUCCEEDED（一次过）；开关那笔 run 47605031084 同样 SUCCEEDED，APK 被本版覆盖
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,151,369 字节
- SHA-256：`d6f747fbc289618f990acf2c93afa9b960655cb121b34efc80833aaa36b12b16`
- 证书：key1（同上）
- 内容：Mike 说立体/悬浮/曲面那套开关滑杆不好控，别再一个个补开关了——单独搞一个“糖豆风”总开关，一键开全套；又补一根滑杆调强弱。修法：1）ControlTheme.kt：ControlThemeStore 新加独立 KV 键 `control_jelly_enabled`（默认开）+ `control_jelly_magnitude`（0..200，默认 100），都不进 ControlTheme 数据类——主题包/恢复默认不动它们，切包、重启都不丢；读时订阅 uiRevision，改完 bump 即时生效；强度拖动只改内存预览、松手才写 KV。2）EffectsModifiers.kt：resolveElementEffects 在总开关开且种类被覆盖的前提下，糖豆风开时把解析值强制成 reliefEnabled=true、cardElevationDp=滑杆值、reliefProfile=DOME（reliefMagnitude=滑杆值/100：100=1.0、0=没效果等于关、200=2.0 最鼓），不用开组里“启用浮雕”、不用拉别的滑杆；关时走组值；和组里的立体同时开也不重复画（渲染只读这一份 reliefMagnitude，画一道）。3）ControlSurface.kt：糖豆风开时，影子（drawJellyShadow）和海报光泽（warpGlossOnly）不再被 hidePosterBox 削减——曲面成球时也照常画满（只剩 DOME 中心高光不够清楚），slate 底/描边的 hidePosterBox 逻辑不动。4）ThemeSettingsPage.kt：随心所欲节、总开关卡片下面（覆盖范围上面）新加“糖豆风”卡片——开关（副标题：一键开关：海报、胶囊、卡片都鼓起来、有光泽、下面有软影；关了就是扁平的）+ 下面一根强度滑杆（0..200，开关开时滑杆值就是强度，开关关时滑杆显示 0 且不可拖；重置回开关开 + 强度 100）。仍受总开关和覆盖范围管（总开关关 = 恢复最初的 AVBox；覆盖 chip 决定哪些元素用随心所欲主题）；原立体/曲面控件不动；海报/胶囊/卡片/选集/线路/筛选都跟这一个开关和拉杆走。

### v2.03（折叠回归修：foldCameraDistance 120f→12f + clip 翻到 graphicsLayer 里面，顶边完整斜线、折叠又看得见）

- 提交：`8a9a944b`（基于 `39b49ac0`）
- 构建：run 47603137647，SUCCEEDED（一次过）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,159,561 字节
- SHA-256：`a7865034bc7bd4c5e07153cee62a64c9a3dedb88b8d4034ca0cdd8fec3dc7a3e`
- 证书：key1（同上）
- 内容：修 Mike 2026-12-06 ~11:19 截图（折叠 2 列）“折叠不折叠了呀”——上个包（e4435268）把 foldCameraDistance 从 2.5f 拉到 120f 拉直顶边，结果透视弱到接近正交投影，rotationY 只剩 cos15°≈3.4% 的变窄，山谷折形肉眼看不出来。只改相机距离修不好：折叠要看得见就得有透视，有透视顶边就会斜；真正的毛病是顶边断成两截（一段平一段斜），不是顶边斜本身。修法只改 PosterWall.kt 两处：1）foldCameraDistance 120f→12f，透视回到能看清折叠的程度；2）foldPoster/foldPosterRow/foldGridPoster 的 clip 从 graphicsLayer 外面翻到里面（先裁圆角、再整体旋转），顶边就是海报自己的一条完整斜线、不断（影廊 wallPoster 本来就是这个顺序，一直没出过重叠问题）。算过（实测标定：2.5f 时顶边高低差约 31px，高低差反比于相机距离）：12f 时顶边斜度 15° 约 6.5px、曲面拉满 30° 时约 12.5px，是一条平缓的完整斜线；角伸出量横向为负（海报转后比框窄，不伸出）、纵向最大约 3.2dp（2 列 15°），远小于 10dp 的缝，不会重叠（若超了才需把相机拉到 16f，没用到）。折角 ±15°、缝数学（foldRowMetrics/foldGapAfter）、圆角、糖豆风、风车、翻书、影廊（wallCameraDistance 4f 不动）、导航、muse 移植、release.yml 都不动。

### v2.03（折叠顶边拉直：foldCameraDistance 2.5f→120f）

- 提交：`e4435268`（基于 `020428ee`）
- 构建：run 47600577077，SUCCEEDED（一次过）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,159,561 字节
- SHA-256：`18f61118d1253f6348bf8b66f9277f969b211de62beb2a13d81a73ea1e7369d0`
- 证书：key1（同上）
- 内容：修 Mike 2026-12-06 ~10:44 截图：折叠 3 列“电影”行第一张海报顶边断成两条线（一段平、一段斜），“不应该是一条直线吗”。根因：foldCameraDistance()=2.5f×density，相机太近、透视太强，旋转后海报顶边是斜的；clip 在 graphicsLayer 外面把海报裁回原框，顶边一部分被裁成水平的框顶、一部分露出海报自己的斜边，两段接在一起就是两条线；中间海报 0° 是平的，只有斜的海报顶边断。实测（截图量得）：顶边两端高低差图内约 27.4px（左角 y≈1302、右角 y≈1329），手机上约 31px；高低差反比于相机距离。修法只改 PosterWall.kt 一处：foldCameraDistance 2.5f→120f（12f 算出来还剩 6.5px，不够；120f 时 15° 约 0.7px、曲面拉满 30° 时约 1.3px，都 <1.5px）。折角（rotationY ±15°）不动，山谷折形靠转角和变窄表现；缝数学、风车（风车用 flipCameraDistance，不受影响）、翻书、圆角、糖豆风、影廊（wallCameraDistance 4f 不动）、导航、muse 移植、release.yml 都不动。

### v2.03（回退影廊过度修复：wallRowMetrics/tiltSpacing 恢复原版，折叠修法不动）

- 提交：`8992d269`（基于 `56cf9a66`）
- 构建：run 47597462977，SUCCEEDED（一次过）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,159,561 字节
- SHA-256：`de0af7d35bd37b53b8124410c4e5925026fea79c47a649b2c0215955f5aa14f1`
- 证书：key1（同上）
- 内容：f86746f4 修折叠缝崩溃时顺手把影廊的 wallRowMetrics 和 tiltSpacing 也改了（卡片宽取 min(行宽宽度, targetGap/k)、间距下限 0.dp），结果曲面 0（默认）时影廊海报被压窄——3 列 110→89.57dp、2 列 166→89.57dp，行尾留空，这是回归。影廊根本不用修：崩溃的唯一路径是折叠的 .padding(end = foldGapAfter(...))（负 padding 直接抛 IllegalArgumentException），影廊的负间距只进 Arrangement.spacedBy（容忍负值，默认曲面 0 时只轻微重叠 1.37dp，肉眼看不见），Mike 用影廊几天从没崩过。本次只改 PosterWall.kt 两处：wallRowMetrics 与 tiltSpacing 还原成 2006e441 原版（去掉 minOf 卡宽上限与 coerceAtLeast 下限）；折叠两处修法原样保留（foldRowMetrics 卡片宽上限 min(行宽算的宽, targetGap/maxPairK) + foldGapAfter 返回值下限 0.dp）。算过：曲面 0/100/200 × 2/3/4 列，折叠缝与 padding 全是非负（2 列曲面 100/200 时缝贴到 0.00dp，海报变窄、缝不省）；影廊曲面 0 时 3 列卡宽回到 109.91dp（≈110）、2 列回到 166.06dp（≈166），和旧版一致。其他一律没动：角度、风车、翻书、圆角、糖豆风、导航、muse 移植、release.yml。

### v2.03（折叠缝负数崩修）

- 提交：`f86746f4`（基于 `2006e441`）
- 构建：run 47596045995，SUCCEEDED（一次过）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,159,561 字节
- SHA-256：`8c49179129d6fe749d6d2b203a23ef80447e3e5124865d380bc2644daba36c98`
- 证书：key1（同上）
- 内容：修 Mike 2026-12-06 ~09:52 首页折叠模式 toast 崩溃 `java.lang.IllegalArgumentException: Padding must be non-negative`。真因：曲面开大（tiltScale 最大 2.0，折角 30°）时 foldGapAfter 的 wrap 对 k=0.134，缝算出 10-107*0.134≈-4.4dp，负 padding 直接崩；同类隐患 tiltSpacing（影廊 30° 时 6-110*0.067≈-1.4dp）与两 metrics 的 spacing。修法只改 PosterWall.kt 四处：foldGapAfter / tiltSpacing / foldRowMetrics / wallRowMetrics 的间距结果下限 0.dp；两 metrics 的卡片宽取 min(按行宽算的宽度, targetGap/k)，海报宁可变窄、缝也不省。曲面 0/100/200 × 2/3/4 列全网格算过，缝与 padding 全是非负；曲面 0 时折叠数值与旧版一致。

### v2.03（muse-build 1.10.32-1.10.36 移植：lfFix 链接农场+透明劫持层、锚点A+重复插片、黑屏修复F）

- 提交：`fe76311c`（基于 `4742b0f1` 海报圆角 0 修）
- 构建：run 47589874879，SUCCEEDED（一次过）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,159,561 字节
- SHA-256：`1f4fb2e9244b018f7bd153d7ec604d4b893bb7ed7e687a11666cf9d3a768d921`
- 证书：key1（同上）
- 内容：Mike 2026-12-06 ~08:41 选了“四个全搬”，把 muse-build 1.10.32 起到最新版（1.10.36）的增量搬到 AVBox，逐个 diff 对代码、只补没有的。搬了三件：1）1.10.33 lfFix（漫画部落首页广告区/底部透明劫持层）——CLEAN_JS 新加 lfFix + lfReg：嵌在 href 里带空格的绝对外链农场（父元素 ≥8 条外链、≥8 个不同域名、无图无表单、文字 ≤12 字）整块藏掉，同 href 的其他链接也藏掉，空的 fixed 透明 div（opacity < 0.05、无内容、≥4px）藏掉；sweep() 里 killPreRoll/pruneExtraVideos 之后调一次。2）1.10.35 去广告两条判据落在 AdFilterEngine：锚点 A——r357 异目录比较改按路径比（sameDirPath），正片放另一台主机但路径与主块相同也算同目录（主块目录须 ≥2 级才按前缀认）；重复插片——新 findRepeatAdBlocks，块内每片都在 ≥2 个不同块出现就整块剔（混块/全块重复/块数 <2 就不动），只在 VOD 跑。3）1.10.36 黑屏修复 F——BrowserActivity 首扫前藏页改用近透明：hideWebForClean（alpha 0.01 + mWebHidden 吞触摸）替代 INVISIBLE，showWebAfterClean（恢复不透明）替代三处 setVisibility(VISIBLE)（CLEAN_JS 回调、5 秒兜底、不注 CLEAN_JS 的分支）。跳过三件：1.10.32 正片回传——AVBox 详情页开阅读器时同时关掉所有详情页实例，无 onReclaim/refresh、无 onActivityResult 回传，这类 bug 不存在；1.10.34 gz360 多集推送——AVBox 没有 gz360 探针、没有 applyBrowserLines、浏览器选集没有 stream 字段，VideoDetail 正则也没有对应代码（/VideoDetail/123.html 已被 WebSpider.itemKeyOf 的通用 /数字.html 兜底）；1.10.33/1.10.34 的 FileTransferActivity（浅色配色、底部按钮）——AVBox 没有这个 Activity。没加 HlsAdsParser.java 影子文件：media3 版本对不上风险大，且 AVBox 已走 /adfilter 代理 + AdFilterEngine，两条判据直接落进引擎更对路。

### v2.03（海报圆角 0 真修：卡片组也有圆角倍率滑杆 + 轮播/风车/翻书页背跟解析值走）

- 提交：`4742b0f1`（海报圆角 0 修：卡片组也有圆角倍率滑杆，滑杆走总控同步两组；轮播/风车/翻书页背跟解析值走）
- 构建：run 47589774050，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,159,561 字节
- SHA-256：`1f4fb2e9244b018f7bd153d7ec604d4b893bb7ed7e687a11666cf9d3a768d921`
- 证书：key1（同上）
- 内容：Mike 试 7a4c6926 的包（糖豆风）说胶囊直角了、海报还是圆角（截图 08:40 占位图 + 08:42 有图，折叠 3 列，立体开到最大）。根因（代码核实）：唯一一个圆角滑杆是胶囊组的圆角倍率（ThemeSettingsPage GroupSection，`if (!isCardGroup)`，只写 setGroupCornerScale(CAPSULE)）；卡片组（海报）根本没有圆角滑杆——卡片组 cornerScale 永远是 1.0，解析 min(组, 全局) = 1.0，墙面 8dp/卡片 16dp/随心所欲层 12dp 全是圆的；胶囊读胶囊组值所以已经直角。另有三处漏：顶上 cover-flow 海报和大风车海报用一参 appCardShape()（只读全局，不读解析值），翻书页背是写死 RoundedCornerShape(8.dp)。修法：1）圆角倍率滑杆两组都有，提交走总控 setCornerScale（全局 + 卡片组 + 胶囊组一起走），任意一处拉到 0，海报和胶囊就都是直角。2）cover-flow 海报 clip/shadow、风车海报 clip/shadow、翻书页背改读 wallPosterEffects().cornerScale（解析值）。注意：Mike 之前拖过的胶囊滑杆只写了胶囊组，卡片组还是 1.0——装新包后要把卡片组那个圆角倍率滑杆也拉到 0（或随便动一下任一圆角滑杆，总控会同步三组），海报才是直角。其他一律没动：折叠山谷形、缝 10dp、风车、翻书轮播、胶囊、导航、搜索、音乐、阅读、画面参数、停播逻辑、搜图识片。
- 交付：2026-12-06

### v2.03（糖豆风：圆角0真长方形 + 立体最大档无白影 + 海报/胶囊鼓起浮在背景上）

- 提交：`760b8f99`（糖豆风：圆角0真长方形 + 立体最大档无白影 + 海报/胶囊鼓起浮在背景上）+ `5c133053`（修复：WallRow 里 wallFx 不在作用域，改用行参数 effects 的圆角值）
- 构建：run 47584230054，SUCCEEDED（760b8f99 的 run 47583312612 编译失败：PosterWall.kt WallRow 里 wallFx 不在作用域，已在 5c133053 修好）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,159,561 字节
- SHA-256：`7a4c6926ca809e61bee81accf4b1a10a9ac7b8e83eeadb2cb1a2530c4861b87d`
- 证书：key1（同上）
- 内容：Mike 试 b2cb81c5 的包报了三件：1）圆角拉到 0，海报四个角还是圆的；2）悬浮立体开到最大，海报中间一块白色阴影；3）立体开着但飘不起来，海报不像浮在背景上面；又发了“24h山峰 糖豆风”参考图，要立体 + 曲面一起做成糖豆风，海报和胶囊都得鼓起来浮起来，总开关开着时随心所欲层也要跟上。根因：1）圆角 0 还是圆的——海报有三层裁剪（墙面写死 8dp、随心所欲层读组圆角、卡片本身读全局圆角），各读各的值，取并集（最大半径），只改一处没用；全局圆角滑杆还不同步两组，组值是旧的。2）最大档白影——DOME 高光峰值 0.20×强度，再 ×1.5 光感，拉满到 0.60，中间一团白；DomeFace 峰值 0.36 同款问题。3）飘不起来——上一版把暗面全删了，只剩中间一点高光，没有浮起来的深度感。修法：1）圆角 0 = 真长方形：墙面 8dp 改成 8dp×解析后圆角（11 处调用点都传解析值，WallRow 用行参数 effects 的值）；卡片形状读解析后值（VodCard/PressableCard）；全局圆角滑杆同步两组；解析时取全局/组的小者，任一滑杆拉到 0 就是 0。2）最大档无白影：高光峰值封顶放在 lightScaled 之后（DOME/DomeFace 0.26、FLAT 0.34/0.30），内面收少（0.20→0.12），高光铺开变薄。3）糖豆风：海报/胶囊鼓起来——顶部左上椭圆高光（封顶 0.26）+ 底部一条很淡的方向性影（只在底部 20–25%，封顶 0.08–0.10）；下面一层很软的淡影托着（扁椭圆，只在下面、封顶 0.20，挂在 clip 之前，不是一圈）；曲面成球时只留 DOME 中心高光（warpGlossOnly），球面和鼓起叠加，不再整层跳过立体。4）胶囊也糖豆风：随心所欲层（controlSurfaceModifier/controlButtonModifier/ControlButton）加鼓起光泽 + 下面软影；总开关关时普通 Button 和首页胶囊（fxGroupBevel + 调用点影子）也一样，立体开着就鼓、关掉就干净扁平；选中态、描边、字号、点击不动。5）随心所欲层跟曲面/立体：总开关开时随心所欲层也画鼓起 + 软影 + 成球高光；全局浮雕/曲面滑杆同步两组，免得全局滑杆动了、组值还是旧的。海报边没有暗色圈、中间没有白色阴影；圆角 0 + 立体关 = 完全扁平的长方形。其他一律没动：折叠山谷形、缝 10dp、风车、翻书轮播、导航、搜索、音乐、阅读、画面参数、停播逻辑、搜图识片。注意：云端没法真机看立体效果，Mike 手机上看实物为准。
- 交付：2026-12-06

### v2.03（搜图识片 4 项一次做：trace.moe + 谷歌智能镜头/Yandex/百度 + 反搜历史 + 服务可选）

- 提交：`30b819b3`（搜图识片 4 项一次做：trace.moe + 谷歌智能镜头/Yandex/百度 + 反搜历史 + 服务可选）
- 构建：run 47582532231，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,155,465 字节
- SHA-256：`dd1f4de96d0589ff5c1e6b5453fec4b6e6e0992d236ed30578296458d7f9f6ca`
- 证书：key1（同上）
- 内容：搜图识片“找图出处”一次做全 4 项。1）trace.moe：POST api.trace.moe/search?anilistInfo 传原图字节，返回番名（中文优先）、集数、时间点（第 N 集 mm:ss–mm:ss）、相似度；429/402 报“免费额度用尽，请稍后再试”。2）谷歌智能镜头：截当前帧 POST lens.google.com/v3/upload（encoded_image）拿 vsrid 链接，用应用内浏览器打开看结果；Yandex：multipart POST yandex.com/images/search（upfile），解析 Root div 的 data-state（cbirSites.sites）；百度：graph.baidu.com 上传后解析 window.cardData（same/simipic 列表，simipic 有 firstUrl 时再跟一次）。Yandex/百度不给相似度分数，只当候选、不写假分数。3）反搜历史：搜完自动存一份（时间、标题、摘要、原图小缩略图 + 完整结果），存在应用私有目录 files/reverse_search_history.json，最多 20 条；面板点“历史”回看、删一条/清空。4）服务可选：找图出处面板一排小胶囊（IQDB / SauceNAO / trace.moe / Yandex / 百度 / 谷歌智能镜头），点一下开关并重搜，开关存 Hawk（rev_svc_ 前缀，默认全开）；SauceNAO 仍要填 Key 才生效。找片（番号点进搜索页）一动不动。注意：Lens/Yandex/百度走浏览器上传，海外 IP 实测可能不通，手机实测为准；trace.moe 免费额度有限、云端实测很慢（>75 秒），手机上应该快得多。
- 交付：2026-12-06

### v2.03（悬浮立体透明阴影圈去掉：垫子暗斜面整层删、刻面暗面 0.14→0.04、平面切面右/下暗面删掉）

- 提交：`3eb2cbed`（悬浮立体透明阴影圈去掉：垫子暗斜面整层删（只留中间高光）、刻面暗面 0.14→0.04、平面切面右/下暗面删掉；海报边不再有暗环）
- 构建：run 47541410382，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,102,217 字节
- SHA-256：`b2cb81c52ddc46e8e8d220ef17eb73daa2df827bda2a7be16165730a06594319`
- 证书：key1（同上）
- 内容：Mike 试 88a1af69 的包说悬浮立体一开还是有透明阴影。查完：海报外面已经没有任何阴影代码了——drawCastShadow 早删了，fxGroupShadow 的光晕/挤出没有调用方，海报路径上没有 Modifier.shadow / shadowElevation，所有立体面绘制都 clip 在海报轮廓内。阴影圈就是立体面本身画在海报表面边缘的暗色：DOME 垫子四边暗斜面是每边 20% 宽的暗带（外缘暖灰 0.12，0.22→0.12 调淡后还是像一圈框）、FACETED 背光刻面 0.14 贴着海报边、FLAT 平面切面右/下暗面 0.28。修法（只改 EffectsModifiers.kt，海报面本身）：1）drawCushionFace 四边暗斜面整层删掉，垫子鼓起只靠中间淡白高光（峰值 0.20）读出来，海报边不再有任何暗色。2）drawFacetedFace 背光刻面 0.14→0.04，受光面 0.08 和 0.12 分界线不动，刻面靠分界线可读。3）drawInsetBevelFrame（FLAT）右/下背光暗面删掉，只留顶/左受光面。瓷面/可可/赛博三档有色 profile 不动（本来就不是中性阴影带）。开关关 = 干净海报。其他一律没动：折叠山谷形、缝 10dp、无铰链销、斜度 ±15°、影廊翻书轮播、大风车轮播、沉浸/普通/简约/轮播、主题、导航、播放、搜索、音乐、阅读、画面参数、停播逻辑。注意：云端没法真机看立体效果，Mike 手机上看实物为准。
- 交付：2026-12-06

### v2.03（返回退出一定停播：点播返回键同步停播 + 已暂停也真停 + 直播退出也同步停播）

- 提交：`b4fcc611`（返回退出播放页一定停播：返回键同步停播，stop() 已暂停时也真停）+ `75ed87ef`（直播退出也立即停播：返回键走 closeLivePlayer，不等 onDestroy）
- 构建：run 47536043444，SUCCEEDED（b4fcc611 的 run 47534846726 同样 SUCCEEDED，APK 被本版覆盖）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,102,217 字节
- SHA-256：`88a1af69b808d5a57463c924795b20d701264a2ab6e324e420b13f8617371b65`
- 证书：key1（同上）
- 内容：Mike 报点影片播放、按返回退出播放页，有时候视频还在后台继续播（声音还在），不是每次都这样；又明确规则：返回首页、返回筛选/分类页、退出详情页，三种情况都要停播，不管哪条路径、哪个内核、点播还是直播。根因（只修停播路径，播放本身没动）：1）详情页竖屏返回键只设 mExitingPreview=true 就 finish()，不立刻停播；PlayContainer.hostPause() 在退出预览时故意跳过暂停，停播全靠 onDestroy → releasePlayContainer() → hostDestroy() → engine.detach() 兜底。2）这条兜底不保证走得到：PlaybackEngine.detach() 在引擎已被别的页面重新接管（attachedPage() != page，Android 先跑新页 onResume、后跑旧页 onDestroy，中间窗口里 reattachIfOwnedByOther() 会把引擎接走）或 liveMode 时直接 return、不停播；onDestroy 本身也可能滞后。3）PlaybackService.stopPlaybackSession() 只释放 media session/通知/锁，不暂停、不停引擎；引擎留在前台服务里活着（空闲释放 60 秒，内核预热开着时还被压住），声音就继续。4）FongmiKernelPlayer.stop() 在 lastReportedState == PAUSED 时直接 return false、不真停——detach() 跑到了也只剩“暂停但活着”的内核，之后还能被恢复。5）直播同款：LivePlayActivity 返回键只设 exitingLivePlay=true 就 finish()，onPause 在退出直播时跳过暂停，停播全靠 onDestroy → exitLive()；liveMode 已被点播接管时 exitLive() 直接 return、不释放。修法（只改这两条停播路径）：1）DetailActivity.kt 竖屏返回分支：finish() 前先调 container?.stopForExitFullscreen()（顶部 X 本来就用的同一套：有 claimed playback 时暂停 + 停内核 + 停音乐会话 + 清 ownedPlaybackKey），返回键同步停播，不再等 onDestroy。2）FongmiKernelPlayer.kt stop()：删掉 PAUSED 时 return false 的早退，stop() 一律真停内核（调用方全是退出/切换路径：MiniApp 退出、引擎 detach、内容切换、退出全屏）。3）LivePlayActivity.kt 返回键退出分支：改走 closeLivePlayer()（exitingLivePlay=true + releasePlayerKernel() + finish()），退出直播页同步释放内核，不再等 onDestroy → exitLive()。不动：播放本身、内核选择、音乐转交（handOffToMusicPlayer() 的音频内容故意继续播，不停）、详情页内切集（backToPreviousTarget() 是页内换片，不是退出）、全屏退出先转竖屏（本来就继续播）、主题、折叠、导航、搜索、音乐、阅读、画面参数。注意：云端没法真机听声音，Mike 手机上多试几次为准。
- 交付：2026-12-05

### v2.03（画面参数接真实管线：预设/Anime4K/锐度真的改画面，不再无故报不支持）

- 提交：`40b75369`（画面参数接真实管线：FongmiKernelPlayer.applyVideoEffects 推 ExoPlayer.setVideoEffects / MPV 均衡器；isPictureEffectsActive 读真实状态；PictureEffects.onPrepare/push 在 MPV 下重推）+ `c027e1f3`（构建修复：补 import androidx.media3.common.Effect）
- 构建：run 47534518088，SUCCEEDED（40b75369 的 run 47533866849 编译失败：FongmiKernelPlayer.kt 缺 Effect import，已在 c027e1f3 补上）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,102,217 字节
- SHA-256：`a851bb8184d6bd7ec0f4e5d28228377fbc3ae94a78f43518309b1f4283ed44b2`
- 证书：key1（同上）
- 内容：播放器“更多”里画面参数一直报“当前解码方式不支持画面参数”——根因是 FongmiKernelPlayer.applyVideoEffects 是空实现、isPictureEffectsActive 写死 false，AVBox 的画面参数（PictureEffects，HawkConfig.PICTURE_* 预设/Anime4K/锐度）和 fongmi 层真正能生效的管线（ExoPlayerEffect/MpvPlayerEffect）是两套系统、没接上。修法（只改画面参数对接）：1）applyVideoEffects 真推到底层：EXO 调 ExoPlayer.setVideoEffects(effects)，MPV 把当前 profile 转成 VideoEffectProfile.custom（饱和/对比/亮度/锐度/阴影/伽马/色相/色温）调 MpvVideoEffectController，走均衡器；空列表清掉（EXO 空列表，MPV 均衡器 DEFAULT）。2）isPictureEffectsActive 读真实状态：只有特效推上去且底层报告 VIDEO_EFFECTS_SUPPORTED 才算生效。3）redrawVideoFrame/attachPlayer（内核切换重建后）重推上次的特效，release 时清标志；PictureEffects.onPrepare 总推一次（切回原始时 MPV 均衡器清掉），push 在 MPV 会话开着时重推（均衡器不可 live 改，EXO 的 GlEffect 可 live 改、仍走重绘路径）。4）三种不支持的判断原样保留：隧道开着（提示“关闭隧道并重新起播后生效”）、HDR 片源、解码真的不支持（DRM、MPV 杜比视界直通、渲染器不支持）。限制：MPV 没有 Anime4K（fongmi 的 MPV 路径也没有），MPV 上预设/锐度走均衡器、Anime4K 不生效；EXO（默认解码）全支持。其他播放逻辑、主题、折叠、导航、搜索、音乐、阅读都没动。注意：云端没法真机看画面效果，Mike 手机上看实物为准。
- 交付：2026-12-05


### v2.03（立体暗面调淡 + 占位图也受控：DOME 暗面 0.22→0.12、刻面暗面 0.25→0.14；曲面成球时立体只在图片到手时跳）

- 提交：`39e95462`（立体暗面调淡 + 占位图也受控：DOME 暗面 0.22→0.12、刻面暗面 0.25→0.14；曲面成球时立体只在图片到手时跳，没到手的占位图留着立体）
- 构建：run 47531546201，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,106,313 字节
- SHA-256：`5ba821a9cbd10e7ad0f083fafb341b9ea1f7b5338b53a929a52f8308b2b47904`
- 证书：key1（同上）
- 内容：Mike 试 b1750d8b 的包说有些海报还是有很多阴影，又问没图片的海报（占位图：蓝底大“天”字、灰底大“诸”字、灰色空白框）是不是不受控。修法（只改这两件）：1）立体暗面调淡、高光不动：DOME 垫子四边斜面暗面外缘 0.22→0.12，FACETED 刻面暗面 0.25→0.14（同比例约 0.55 倍）；亮面 0.08、暗线 0.12、高光峰值 0.20 都不动，立体感还在、刻面仍可读，不再有大块阴影。2）占位图也受控——根因：曲面成球时 PressableCard 会跳过整层 fxCardShadow（球自带网格高光），封面流/大风车轮播也是同款跳过逻辑，但 WarpedPosterCanvas 只在位图到手时才画球，图片失败的占位图既没球又没立体，看着就是不受控。修法：成球跳立体只在图片到手时成立——PressableCard 新参数 imageLoaded（默认 true，其他调用处不动），VodCard 在 onImage 里上报到手并传给 Stacked/Overlay 两处；封面流、大风车轮播各加一张海报的 posterLoaded 快照态（onImage 里上报），跳过条件改成 warpDegree > 0 且已到手。立体本身画在卡片层（drawWithContent），不是图片层，所以到没到图都画。占位图种子色底（按片名首字取色）不动——有立体 + 折叠倾斜压在卡片上，看着就是受控的。其他一律没动：折叠山谷形、缝 10dp、无铰链销、斜度 ±15°、影廊翻书轮播、沉浸/普通/简约/轮播、主题、导航、播放、搜索、音乐、阅读。注意：云端没法真机看立体效果，Mike 手机上看实物为准。
- 交付：2026-12-05


### v2.03（立体收紧：去阴影圈 + 垫子鼓起来 + 形态跟圆角走 + 轮播也接立体）

- 提交：`d201cd29`（去阴影圈+收紧立体曲面定义）+ `4bee826e`（DOME 改垫子鼓起来）+ `55eb9ddc`（立体跟圆角走 + 轮播也接立体）
- 构建：run 47528901908，SUCCEEDED（d201cd29 的 run 47527729138 与 4bee826e 的 run 47528308933 同样 SUCCEEDED，APK 被本版覆盖）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,106,313 字节
- SHA-256：`b1750d8b161b33a7bff30502b13423cf2a6c8120f483ded680c3026d42363122`
- 证书：key1（同上）
- 内容：Mike 试 81a53716 的包说折叠中间大海报底部有黑影、下面分类行海报外面围着一圈透明阴影，关掉悬浮立体开关阴影就没了——立体不该在海报外面画阴影圈。修法（只改立体这三件）：1）大风车中间大海报底部的 64dp 黑渐变去掉，标题改白字 + 淡字影（Shadow 黑 0.45、偏移 (0,1)、模糊 4），小海报不动。2）fxCardShadow 的投射阴影圈（drawCastShadow）整个删掉，立体只画在海报面上、按剖面分路：DOME = 垫子鼓起来（drawCushionFace，Mike 手绘图：中间的面浮起来、四边往下斜收到外框，像枕头/软垫；内面淡白高光峰值 0.20、四边斜面淡黑暖灰外缘 0.22，中间亮、四边暗，低透明度、柔和、无不透明色块、不画外面）；FACETED = 立方体/宝石切面（drawFacetedFace，8 个平切面亮度不同、亮面暖灰 0.08、暗面 0.25、暗线 0.12/1.4px→相对值短边 0.5%，不用白）；FLAT = 淡光 + 内收斜面；白圈亮边线不再画。3）形态由圆角定：圆角 0（尖角）= FACETED 切面，圆角 > 0 = DOME 垫子，内面圆角跟着卡片圆角走（圆角 0.1-1 微微圆、越大越圆润）；圆角滑杆拉到哪形态跟到哪；开关关 = 干净海报、无立体。4）六种布局都做在海报表面上：分类行/列表页走 PressableCard 本来就有；封面流、大风车海报新接 fxCardShadow（圆角跟全局走，默认 16dp/8dp、和原来一样；曲面成球时跳过，球自带网格高光，和 PressableCard 的 skipRelief 同款逻辑）；翻书轮播走 VodCard 本来就有立体，不动；影廊/折叠海报倾斜/折叠时光影跟着海报一起转（画在海报本地坐标里），不改排布、斜度、缝、轮播动画。5）1/2/3/4 列全相对值：高光半径、切面、线宽都按海报宽高比例算（刻面线宽 = 短边 0.5%，典型海报约 1.25px，和原来 1.4px 差不多），同一档设置各列看着一致，不改海报大小、缝、列数。曲面（warp）是另一路（整张海报弯曲成球，球自带网格高光，成球时立体跳过不叠画），定义收紧在海报本身上。折叠山谷形、1/2/3/4 列统一、缝 10dp、无铰链销、上下竖缝、斜度 ±15°、影廊翻书轮播、沉浸/普通/简约/轮播、主题、导航、播放、搜索、音乐、阅读都没动。注意：云端没法真机看立体效果，Mike 手机上看实物为准。
- 交付：2026-12-05


### v2.03（曲面和悬浮立体接上六种布局+筛选：墙面折角跟曲面走，浮雕补画，列表页读卡片组）

- 提交：`b5b6a1f5`（曲面和悬浮立体接上六种布局+筛选：墙面折角跟曲面走，浮雕补画，列表页读卡片组）
- 构建：run 47522797408，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,102,217 字节
- SHA-256：`81a53716b42dc74f031ad5e7c681c0ba886a143f71528d21f99741f8eed3458e`
- 证书：key1（同上）
- 内容：Mike 在主题设置里调曲面和悬浮立体，折叠/影廊海报墙和筛选列表页都没反应——墙面折角是写死常量（折叠 ±15°、影廊 ±30°），浮雕没有画路，列表页读的是全局配置、卡片组滑杆够不着。修法（开关关掉时 = 现在的样子）：1）墙面折角跟曲面走：新增 wallTiltScale() = 1 + 0.5 × 曲面强度，关掉时系数 1.0、角度原样（折叠 ±15°、影廊 ±30° 不变）；HomePage 分类行、PosterWallPage、列表页 VideoGrid、影廊 1 列翻页器都传缩放后的角度，缝的算法也按缩放后的角度算。2）浮雕补画：controlSurfaceModifier 在总开关开且浮雕强度 > 0 时给海报画 fxCardShadow（硬边高光），开关关掉不画；普通海报的 PressableCard 原有逻辑不动，不会双画。3）列表页/轮播读卡片组：VodCard 新增 effects 参数，列表页、影廊 1 列翻页器、普通顶上轮播、大风车轮播都传 wallPosterEffects()（卡片组配置），曲面开关和滑杆、浮雕开关和卡片高度都跟得上。6 种布局全接上：沉浸/普通/简约/轮播的普通卡片本来就读卡片组（现在浮雕也补画上了），影廊/折叠墙面折角跟曲面走。关掉曲面/悬浮立体开关：折角、立体感全部恢复成现在这样。折叠山谷形、1/2/3/4 列统一、缝 10dp、无铰链销、上下竖缝、顶上大风车轮播、影廊翻书轮播都没动。
- 交付：2026-12-05


### v2.03（折叠重合修了：缝 4dp→10dp + clip 移到 graphicsLayer 外面 + 铰链销全删）

- 提交：`258c7f16`（折叠重合修了：clip 移到 graphicsLayer 外面 + 缝 4dp 加到 10dp + 铰链销全删）
- 构建：run 47502160612，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,102,217 字节
- SHA-256：`f8bc433356255a3c61fdc06e5cee12002a2979c809bf74e2df6630bf72ef76c6`
- 证书：key1（同上）
- 内容：Mike 试了 24906406 的包说 3 列、4 列还是有两个重合的，又补 2 列也有、整排都重合（2 列 1、2 重合；3 列 1、2、3 都互相重合；4 列 1、2、3、4 都互相重合），先保证缝、铰链去掉。根因：缝的算法只算了 cos 收进，没算透视放大——朝前的边被透视放大伸出卡片框外，又因为 clip 在 graphicsLayer 里面（跟着一起转）拦不住；组与组交界处两边都是朝前的边，一起往同一个 4dp 缝里鼓就重合了。修法（只改折叠）：1）clip 移到 graphicsLayer 外面（先裁、后转）：foldPoster/foldPosterRow/foldGridPoster 里转出来的海报被裁在自己那个框里，伸不到旁边那张上去，布局上的缝就是视觉上的缝的下限。2）折叠目标缝 4dp→10dp（分类行 foldGapAfter 逐对补齐：2 列 6.25dp、3 列 8.12dp、4 列 [7.92, 9.58, 7.92]dp；列表页 foldRowMetrics：4 列卡片 75.29dp、行间距 8.57dp、三对投影缺口 [10.0, 8.86, 10.0]dp；2 列卡片 161.76dp；海报收窄一点，缝不能省）。3）铰链销全部删掉（foldHingePins/foldHingeBrush 删掉，缝里就是一条干净的缝）。不动：折面山谷形（1/2/3/4 列统一）、1 列正常宽、上下竖向缝（12dp/16dp）、顶上大风车轮播、斜度 ±15°；影廊翻书轮播、沉浸/普通/简约/轮播。注意：云端没法真机看折面效果，Mike 手机上看实物为准。
- 交付：2026-12-05


### v2.03（折叠统一+风车轮播：1/2/3/4列同用山谷形，1列正常宽，上下留竖缝，铰链去阴影等海报高，顶上轮播改大风车）

- 提交：`24906406`（折叠统一+风车轮播：1/2/3/4列同用山谷形，1列正常宽，上下留竖缝，铰链去阴影等海报高，顶上轮播改大风车旋转）
- 构建：run 47494877745，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,098,121 字节
- SHA-256：`f80ea256974785916d77dab1bb0d5b39b88abfe81e0a83295d85f37c5c6a3f82`
- 证书：key1（同上）
- 内容：Mike 说“折叠太难看了”后的纠正，一次推。1）1/2/3/4 列的折面全部统一成 3 列那个格式（手绘图 1：山谷形，外边朝前、中间在后；图 2 反方向不要；图是竖着画、横着看：上段=左海报、中段=中间海报、下段=右海报；横向三折叠，铰链竖直，只绕 Y 轴折）：删掉 1 列 N 字形、2 列屋脊形、4 列手风琴，foldStyleAngle 只留山谷公式（3 列 [+15°,0°,-15°]，2 列 [+15°,-15°]，4 列 [+15°,+5°,-5°,-15°]，1 列平的 0°）。2）1 列海报不再挤成窄竖条：删掉 FoldedNPoster（单张竖切三条），1 列分类行和列表页都走正常 VodCard（半宽、平的）。3）上下留竖向缝：PosterWallPage 上下两排之间 4dp→12dp；列表页纵向间距折叠 12dp→16dp；风车轮播里上下叠着的两张小海报之间 12dp。4）铰链销去阴影（渐变黑边改中灰）、长度改成海报高（海报宽/宽高比，从顶边到底边，不压标题）。5）顶上轮播改大风车旋转：不要左右滑动切换，5 个位置保留、中间永远大海报；切换时 5 张海报绕着中间像风车叶片一样沿圆形轨迹转过去（弧线向外鼓、带一点自转）；自动 4 秒转一组、一直循环；点小海报或点圆点就转到那张，点中间大海报进详情。不动：斜度 ±15°、横向 4dp 缝、影廊翻书轮播、沉浸/普通/简约/轮播。注意：云端没法真机看风车和折面效果，Mike 手机上看实物为准。
- 交付：2026-12-05

### v2.03（折叠六件事一次推：斜度±15°+铰链缝+大小海报轮播+手绘折面+分列三折叠）

- 提交：`73552765`（修折叠构建失败：sumOf 重载歧义改显式循环；2 * gap 改 gap * 2；cardWidth.dp 改 Dp(cardWidth)；NStrip 改 RowScope 扩展（weight））+ `a2289b87`（折叠六件事一次推：斜度±28°→±15°；每对海报投影缝4dp+铰链销；顶上改大小海报轮播（中间大、四角小、循环）；折面按手绘图（3列山谷形，外边朝前）；1/2/4列各一种三折叠（N/屋脊/手风琴））
- 构建：run 47487814847，SUCCEEDED（a2289b87 的 run 47487029270 编译失败：sumOf 重载歧义、2 * gap、cardWidth.dp、NStrip weight，已在 73552765 修好）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,126,793 字节
- SHA-256：`6ade5161542473651e504108c53d0ad1ae0febbf79eed9652da8cac76c43fb93`
- 证书：key1（同上）
- 内容：折叠六件事一次推（只改折叠模式；影廊的翻书轮播、沉浸/普通/简约/轮播四个不动）。1）斜度减小：折角 ±28°→±15°，歪得轻、折的感觉还在。2）海报之间都有缝、缝做成铰链链接：每对海报的投影缝逐对补齐（foldGapAfter），都是 4dp，4 列时第 2 张和第 3 张之间也有 4dp、不贴在一起；每张海报左右两边各一条竖直金属销（foldHingePins，2.5dp、中间亮两边暗），缝就是铰链的位置，板与板之间用铰链连着。3）折叠顶上改大小海报轮播（FoldHeroCarousel）：5 个位置（左上、左下、中间、右上、右下），中间永远是大海报、四角小，谁转到中间谁放大；8 张海报轮着进这 5 个位置，2/3/4 张时有几张排几张（中间大、周围小），1 张就中间 1 张大；4 秒自动转一组、手动左右滑、一直循环；圆点保留（点数 = 海报数）；平着的，不斜、不翻书。4）折面按 Mike 手绘图来（图是 3 列的折叠）：上段上宽下窄、中段竖直、下段上窄下宽——外边朝前、中间在后，像一本打开的书（山谷形）；旧方向（折棱朝前）是反的，已翻过来。5）1/2/4 列各一种三折叠样式，列数一切样式跟着变：1 列是 N 字形（单张海报竖切三条，左平、中斜 20°、右平，两条折痕处各有一根铰链销）；2 列是屋脊形（中间折棱朝前、两边向后）；4 列是手风琴（折棱前后交替、之字形）；3 列就是手绘图那个山谷形。6）列表页也按新样式走（网格间距按最挤的那对算，投影缝不小于 4dp；1 列列表是 N 字形卡片竖向排）。注意：折叠 2 列双排墙的卡片宽 164.81dp 时行内补齐量是 -1.62dp（负 padding，Compose 允许，旧代码的负 spacedBy 同款）；云端没法真机看折面和铰链效果，Mike 手机上看实物为准。
- 交付：2026-12-05

### v2.03（顶上轮播翻页改翻书式：一页一页翻过去，8页循环）

- 提交：`ec5789d6`（顶上轮播翻页改成翻书式：一页一页翻过去，8页循环（只改翻页过渡））
- 构建：run 47480160920，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,094,025 字节
- SHA-256：`3712dd4375861031daf572077dd212361edd89f59f424cb167e8cd009061bb8d`
- 证书：key1（同上）
- 内容：Mike 指着红框的顶上轮播说翻书不是折叠分类行里、是顶上轮播要像翻书——顶上轮播（影廊/折叠的 CarouselWallHero cover-flow 翻页器）翻页改成翻书式：页面绕中心翻足 180° 再落回平的，一页一页翻过去；翻过 90° 后露素色书页背（surfaceVariant），不露镜像海报；正向/反向翻页的页面都朝同一个方向翻（像同一本书的书页）；居中和两侧小海报停稳时都是平的（cover-flow 缩放/淡出保留）。顶上轮播取 8 张海报、一页一张、一共 8 页，翻完 8 页循环回第一页（4 秒自动翻用 (currentPage+1)%8；手动滑到头停住，往回滑）。不动：1 列 cover-flow 结构（中间一张、两边小海报、4 秒自动翻、手动滑、圆点）、折叠分类行/列表页、影廊/沉浸/普通/简约/轮播。
- 交付：2026-12-05

### v2.03（推送三态：正文/图集/视频共用一张集表，任意互切）

- 提交：`6dbc84d2`（muse 1.10.30/1.10.31 三态移植：BrowserPlaySpider 起播位载荷 + 详情页按起播位起播；浏览器视频页也收正文/图集探测；playNative/routeContent 建统一三态集表；阅读器跨态回详情页分发；目录形态徽标）
- 构建：run 47463980173，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,094,025 字节
- SHA-256：`be9466e40e8ae19658aec6fb8d06bd00fe99fc211e4c1966e2c3cfc5e374d8ec`
- 证书：key1（同上）
- 内容：同一篇推送（吃瓜、漫画、图文）的正文、图集、视频共用一张集表；入口是浏览器播放按钮，视频页也建三态表（起播视频）；阅读器里目录跳任意集、翻到头进下一态；阅读器返回直接回浏览器原帖（详情页在阅读器打开时已关闭）。
- 交付：2026-12-05

### v2.03（回滚：海阔加底栏 2a9a5504；极光舞台保留）

- 提交：`95364d40`（回滚 2a9a5504：把其动过的 4 个文件 ConfigManageActivity.kt、ConfigManagePage.kt、MainScreen.kt、ControlTheme.kt 恢复到 ffedf978 版本；底部导航恢复 7 项，海阔不进底栏；极光舞台 5fd408c9 不动，文件不重叠）
- 构建：本 BASELINE 推送触发的 run（待构建成功后补 run 号与 APK 指纹）
- APK：`AVBox_v2.03_arm64-v8a.apk`（待构建成功后补）
- 证书：key1（同上）
- 内容：Mike 明确说过不要把海阔加到底栏（“我没说海阔加底栏”“先不加”），但一个被取消的子代理在关闭前还是把海阔那笔（2a9a5504，底部导航加海阔进底栏第 8 项）推上去了。回滚把 2a9a5504 动过的 4 个文件恢复到 ffedf978 版本；已验证新 head 的 MainScreen.kt 无 MINIAPP/海阔、MusicPlayerScreen.kt 还有极光。极光舞台（5fd408c9）保留：极光舞台 + 舞台跟唱歌词（见下节）。
- 交付：2026-12-05（待构建成功）


### v2.03（新增极光舞台；舞台歌词改跟唱列表）

- 提交：`5fd408c9`（新增极光舞台 + 舞台歌词改跟唱列表（星空/极光共用））
- 构建：run 47452947139，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,089,929 字节
- SHA-256：`b90f75230a910d538641d2324426f5d06b89ab845fa972cded0a8f7af6bd47db`
- 证书：key1（同上）
- 内容：Mike 说舞台由 Ren 定义一款新的 + 星空歌词不好看、歌词要跟唱。新增极光舞台（id 18）：深蓝紫底 + 3 条流动极光带（绿/青/紫，横跨画面上方，缓慢波动，几十秒一周期）+ 暗星（20 颗、半亮）；歌名/歌手发光字放中上部；专辑封面居中（170dp 旋转圆封面 + 极光色光晕，跟着音乐轻呼吸）。舞台选择里两款：星空舞台 + 极光舞台。歌词改跟唱列表（星空/极光共用，散词排版已删）：行列表、当前句高亮（星空暖金、极光薄荷绿，加粗稍大）、自动滚动让当前句保持在可视区中部附近、手动拖动后 5 秒内不自动跟随、每行底下半透明暗底保证可读、点行跳播；同步用现成的 lyricIndex + 播放进度，不另写同步。星空舞台本身不动（黑底星空 + 暖橙光晕 + 细网格 + 小星点 + 左侧 THEME）。不动：播放/暂停、歌词同步、切歌、音质、音源。
- 交付：2026-12-05


### v2.03（顶上轮播固定1列cover-flow+竖向收紧；折叠1列单张海报对折）

- 提交：`ab712444`（顶上轮播固定1列cover-flow+竖向收紧；折叠1列单张海报对折）
- 构建：run 47448722236，SUCCEEDED（注：ab712444 自身的 run 47445854160 在 SDK 安装步失败——build-tools;38.0.0 列得出、装不上；同代码经 db4c68f5 钉 37.0.0 + 2e5a68b5 补 PosterWall 缺的 fillMaxSize import 后，在 run 47448722236 成功构建）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,085,833 字节
- SHA-256：`85fa5bed3a6e89fbc84ecdd82326d516069bf3624bfe93793206db53d4294e0f`
- 证书：key1（同上）
- 内容：Mike 说顶上轮播不应该跟随列数、竖向占地还是有点大——顶上轮播（影廊/折叠）固定 1 列 cover-flow：一页一张海报，4 秒自动翻，可左右滑，不跟 1/2/3/4 列走；列数只控制下面的分类行和列表页。竖向收紧：pager 内容边距 72dp→96dp，海报更小，圆点上下留白 12/4dp→8/2dp。折叠 1 列换思路：书不要了，改成单张海报对折——一页只显示一张海报，海报本身在中间对折（左右两半在折痕处折出 ±20°，像一张折起来的卡片），轮播 4 秒翻一张，列表页竖向一张张排开（宽度收一半居中）。不动：影廊 1 列 cover-flow 单张自动翻；折叠 2/3/4 列横向三折叠；折数 = 列数；沉浸/普通/简约/轮播四个原样不动；没有大黑框，每张下面有标题和集数。
- 交付：2026-12-05

### v2.03（音乐舞台只留星空舞台；CI build-tools 钉 37.0.0）

- 提交：`942f194f`（音乐舞台只留星空舞台）+ `db4c68f5`（CI：build-tools 钉在 37.0.0）+ `2e5a68b5`（修编译：PosterWall 补 fillMaxSize import；drawStageDepth 去多余 @Composable）
- 构建：run 47448722236，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,085,833 字节
- SHA-256：`85fa5bed3a6e89fbc84ecdd82326d516069bf3624bfe93793206db53d4294e0f`
- 证书：key1（同上）
- 内容：音乐舞台只留星空舞台一款，演唱会/剧院/沙画/游子归家/武侠全删（舞台弹窗只剩星空舞台；舞台内切舞台入口删掉；底色/主色/星数/布景/光束/歌词排版的全部分发只剩星空；旧存的已删舞台 id 落到星空舞台）。CI 修：build-tools 取最新会抓到刚上架的 38.0.0（列得出、装不上），三跑连死在 SDK 安装步，钉在上次成功跑用过的 37.0.0。编译修：删 StageLyricLine 时留下一个孤儿 @Composable 注解挂到了 drawStageDepth 上，已去掉；PosterWall 补 fillMaxSize import。
- 交付：2026-12-05

### v2.03（影廊1列左右自动翻：一次一张、4秒翻一张；小海报用轮播cover-flow）

- 提交：`33a9fb9e`（影廊1列小海报：轮播那种cover-flow，中间一张两边小海报）与 `c3850c45`（影廊1列左右自动翻：一页一张大海报、4秒翻一张，不再上下竖排）
- 构建：run 47382644820，SUCCEEDED（c3850c45 的 run 47380760597 同样 SUCCEEDED，APK 被本版覆盖）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,102,217 字节
- SHA-256：`3265884f532f14886a4e003ad6215c3248a54583f4ec88e07ed5b281f74ea5a2`
- 证书：key1（同上）
- 内容：Mike 说“影廊一列左右一个自动翻，不要上下两个翻”——影廊 1 列不再是竖向滚动列表（一屏两三张大海报、上下滑着看），改成一次一张、左右自动翻（4 秒翻一张，和轮播/书一样），也能手动左右滑着翻。轮播顶部：影廊 1 列一页一张（不要上下两排），圆点保留；列表页：影廊 1 列不再是竖向网格，改成横向翻页器（一次一张、4 秒自动翻、手动左右滑、页码指示：≤12 页圆点、多于 12 页显示“第 n / 共 m 张”，翻到快末尾预加载下一页，到最后一张有更多就加载更多、没有更多停在最后一张，搜索模式回到第一张继续翻）。Mike 又补“轮播那种小海报就可以”——海报不用特意放大，按轮播 cover-flow 来：中间一张、两边露出小海报（pager 内容边距 72dp、离中心越远越小越淡 1→0.82、透明度 1→0.65，和轮播 CarouselHero 同款），标题和集数在海报下面。不动：折叠 1 列的书（对开左右页、自动翻页）；影廊/折叠 2/3/4 列；首页分类行（已是横向手动滑）；沉浸/普通/简约/轮播四个原样不动。
- 交付：2026-12-05


### v2.03（影廊/折叠一眼分开 + 折叠1列改成书：对开左右页+书脊、4秒自动翻页；影廊1列一张大海报）

- 提交：`40a7e596`（折叠1列改成书：对开左右页+书脊、轮播4秒自动翻页；影廊1列一张大海报）与 `622254b2`（影廊/折叠区分 + 布局胶囊一排 6 个完整两字）
- 构建：run 47370826539，SUCCEEDED（622254b2 的 run 47368063365 同样 SUCCEEDED，APK 被本版覆盖）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,098,121 字节
- SHA-256：`e65a349d095cb2f677e137624b111ed89a517c3447b2f0cd0e3b9b32263d4edd`
- 证书：key1（同上）
- 内容：Mike 说影廊和折叠感觉一样了——折角 ±20° 比影廊 ±30° 还小，折的结构不明显，两个模式都成了“海报斜着立起来”。区分改法：影廊做强“画廊墙”（±30°、下沉 24px→36px、奇数位海报缩小 0.94 倍更靠后、透视 4×、缺口 6dp，每张处在明显不同的前后深度，像墙上挂着的一幅幅画、有深有浅）；折叠靠“折”本身（±28°、透视 2.5×、不下沉、4dp 细缝、V 形折面，三张连成一块折叠屏、中间朝前两边向内折，比影廊更立体）。布局胶囊一排 6 个（沉浸/普通/简约/轮播/影廊/折叠），字号 12sp、左右内边距 6dp、间距 6dp，每个显示完整两个字、不用截断（两排方案作废）。折叠 1 列 = 书：轮播顶部每页一本打开的书（左页+右页各一张海报，中间书脊，书页 ±12° 微折、书脊朝前书页向后微曲），4 秒自动翻一本（复用轮播自动切），手动滑/点翻页；分类行 1 列是左右交替的书页；列表页竖向一本本排开（两两成对，单张时右页留空像空白页）。影廊 1 列 = 一张大海报：像轮播中间那张主海报，大、突出、有主角感，但竖向滚动列表、自己滑着看，不自动切、没有圆点、没有两边小海报；宽度收一半居中、±14° 交替倾斜，别满宽（一张竖向别占大半屏，一屏能看到两三张）。折数 = 列数、1/2/3/4 列选择、分类列表页海报墙、6 种布局、沉浸/普通/简约/轮播四个原样不动，都保留；没有大黑框，每张下面有标题和集数，海报不重叠。
- 交付：2026-12-04


### v2.03（折叠重新设计：折角放缓 ±20°、去掉纵向折、透视 3×、缺口 4dp）

- 提交：`4bc9eaf7`（折叠重新设计：折角放缓到 ±20°、去掉纵向折、透视 3×、缺口 4dp）
- 构建：run 47363204757，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,094,025 字节
- SHA-256：`dacf8ed0a623f768acfe7d9a2ae92d30a4f9c8499f312b01920b197a6ce84bf1`
- 证书：key1（同上）
- 内容：折叠重新设计（Mike 说旧折叠不好看）：折角 ±38°→±20°（像华为 Mate XT 那种轻轻折过去的高级感，不大幅扭过去）；纵向折去掉（上下两排不再往反方向折，只留横向三折叠，中间朝前、两边向内折，三张贴紧成一组）；透视 cameraDistance 3.5×→3×密度（稍强，补折角放缓后的立体感）；缺口 0→4dp（一条细缝，不贴死、不留大空隙；轮播墙第二排顶距 0→4dp）。折叠仍比影廊更立体，靠“折”这个结构本身，不是靠把角度做大。影廊不动（±30°、下沉 24px、透视 4×、缺口 6dp）。折数 = 列数、1/2/3/4 列选择、分类列表页折叠墙、6 种布局、其他四种模式原样不动，都保留。
- 交付：2026-12-04


### v2.03（首页布局加折叠模式：沉浸/普通/简约/轮播/影廊/折叠；影廊立体感加强；海报列数 1-4 列可选；分类列表页也做海报墙）

- 提交：`154dcdf1`（首页布局加折叠模式：影廊立体感加强 + 海报列数 1-4 列可选 + 分类列表页也做海报墙）
- 构建：run 47352892022，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,094,025 字节
- SHA-256：`2803f7baaf7df63514fb93e210e96a2fafcc73fa8fb6295833e94255dab31d8f`
- 证书：key1（同上）
- 内容：首页布局 6 种（沉浸/普通/简约/轮播/影廊/折叠；折叠是新增的第 6 种，HomeSettings.HomeLayout.Fold，值 "fold"，主题包 homeLayout 可写 "fold"，设置页 6 个布局胶囊可点选；沉浸/普通/简约/轮播原样不动）。影廊立体感加强（rotationY ±22°→±30°、透视 cameraDistance 5×→4×密度、下沉 16px→24px）。折叠比影廊更立体（倾斜 ±38°、透视 3.5×密度、纵向折上排 +16°/下排 -16°、不下沉、三张贴紧成一组；折数 = 列数：1 列一折、2 列二折、3 列三折、4 列四折）。海报列数可选（“全部分类”行、“展开”旁边 1列/2列/3列/4列小胶囊，当前列数高亮；存在 KV 里，换页、重启后还在，默认 3 列；只控制影廊/折叠海报墙每排张数）。分类列表页（点分类/“全部 >>”进的那页）在影廊/折叠模式下也做海报墙（影廊样式/折叠样式，列数跟首页走；其他模式还是普通网格）。间距收紧（透视收窄补偿：行间距按卡片宽和折角算，影廊缺口 6dp、折叠缺口 0 贴紧；轮播墙下面到“全部分类”的空 24dp→8dp；列表页纵向间距 16dp→12dp）。每张海报下面都有标题和集数（VodCard Stacked），没有大黑框，海报不重叠、前一张不盖后一张。
- 交付：2026-12-04


### v2.03（首页布局加影廊模式：沉浸/普通/简约/轮播/影廊，海报墙只在影廊里用）

- 提交：`c401b81f`（首页布局加影廊模式：沉浸/普通/简约/轮播/影廊，海报墙只在影廊里用）
- 构建：run 47332707712，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,085,833 字节
- SHA-256：`5e86e5437174fcc5928bf3628ee6b64d70ec430bad7eaec6ae79422c480e2d8c`
- 证书：key1（同上）
- 内容：新增第 5 种首页布局“影廊”（HomeSettings.HomeLayout.Gallery，值 "gallery"，主题包 homeLayout 字段可写 "gallery"；设置页搜索设置里 5 个布局胶囊可点选；影廊模式分类行与顶部都做海报墙，沉浸/普通/简约/轮播原样不动）。海报墙样式（只在影廊里）：去掉大黑框（深色底条/深色渐变墙底都去掉，海报直接排在页面底色上）；海报圆角 8dp；立体感做强（rotationY ±22°、透视 cameraDistance 5×密度、下沉 16px）；每张海报下面都显示影片信息（VodCard Stacked：海报图 + 右上集数徽章 + 下方标题）；海报之间零重叠（间距 0），立体感只靠倾斜和透视。轮播模式恢复 cover-flow 原样（中间大、两边小淡、4 秒切一张）。
- 交付：2026-12-04

### v2.03（撤回鸭子图标：底部导航音乐项恢复 🎵，海报墙保留）

- 提交：`da45b9d4`（撤回：底部导航音乐项恢复 🎵（撤掉弹吉他小黄鸭图标 2b35250b），海报墙保留）
- 构建：run 47326792297，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,077,641 字节
- SHA-256：`ea78f806638bdacb50a0af1ada6f602e30670b25c6cace9042ad66980d5770ad`
- 证书：key1（同上）
- 内容：Mike 2026-12-04 ~19:28 CST 说“音乐不改了”——🎵 保持原样，不换鸭子、不换音符图。撤回 2b35250b：FloatingNavBar.kt 与 MainScreen.kt 恢复成鸭子之前的样子（MUSIC 项用回 R.drawable.ic_config_music，FloatingNavBar 的 ic_music_duck tint 特判删掉），删掉 ic_music_duck.png；APK 里已无任何 ic_music_duck 引用。海报墙（PosterWall.kt、HomeCarouselLayout.kt、HomePage.kt）一动不动
- 交付：2026-12-04

### v2.03（首页轮播改海报墙）

- 提交：`3f1f3f14`（首页轮播改海报墙：透视倾斜、交错重叠、深色底，各分类共用同一套排布）
- 构建：run 47324098381，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,135,041 字节
- SHA-256：`89dc23a1425d734c1b0442aead81f64955f9f579d224b621370a3f55ffcec222`
- 证书：key1（同上）
- 内容：新增 PosterWall.kt（共享海报墙组件：wallTilt/wallPoster 按位置取 rotationY -13/0/+13 度 + 奇数位下沉 12px，cameraDistance 8*密度做透视，圆角 14dp；wallBackground 深色渐变底；PosterWallPage 一页 2 排每排 3 张）；HomeCarouselLayout 的 CarouselHero 改成海报墙轮播（每页一面墙 6 张，4 秒自动切一面墙 + 圆点保留，backdrop seed 取墙面第一张海报，rec 取 12 个凑满两面墙），分区行传 posterWall=true；HomePage PartitionSection 新增 posterWall 参数（默认 false，沉浸布局不受影响），开时 Ready 行用同一套海报墙排布（深色底条、-10dp 重叠间距、wallPoster 倾斜），VodCard 点击/长按/百变控件行为不变。数据源、分类逻辑、点击跳转没动
- 交付：2026-12-04

### v2.03（搜索提速：muse 方式 + 切 py 源秒开）

- 提交：`7c15428e`（含 `d69efd3c` py 蜘蛛去全局锁、`9fb4dcb4` JS 蜘蛛去全局锁 + 直通线程池搜索；首推 9fb4dcb4 因 SearchLoader 返回类型编译失败，已修）
- 构建：run 47315054202，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,077,641 字节
- SHA-256：`2c50c24a2be98981a585a17b8ddb6334be06842b87949702569c0a5aac274cfe`
- 证书：key1（同上）
- 内容：搜 sone-338 对标 muse 秒出。根因是 py/js 蜘蛛创建被全局锁串行（一个慢蜘蛛 init 堵住全部，32 个信号量全占着，18 秒空白）；muse 是锁外创建 + putIfAbsent 去重。改法：pyLoader/JsLoader 删全局 creationLock（锁外创建 + putIfAbsent 去重，慢蜘蛛不再堵其他站）；SearchLoader 新增 searchDirect（直通拿回解析后的 AbsXml，不走 Main 调度器 + EventBus 转发，null 通道只解析不投递），SearchViewModel.search() 改 async(Dispatchers.IO) 直接调 searchDirect、当场更新列表，results 更新全改 results.update 原子 CAS；翻页仍走老 EventBus 路径。缓存结论：py/js/jar 蜘蛛本来就按源缓存（ConcurrentHashMap，建一次复用，只在配置重载时清），web/hk/browser 源不缓存（便宜且可能有状态）；切 py 源慢不是没缓存，是缓存没填满——预热每轮只建 10 个、整批 15 秒就停，728 个源大半是冷的，切过去现建蜘蛛（Python 初始化 + 下载 .py + 导入）转圈，JAR 源没这一步所以秒开。改法：WarmQueue 改后台 10 worker 持续建完全部 py 源进缓存（不再 10 个/15 秒就停），切源命中缓存秒开；暂停跳过的预热取消标记，resume 时重试。搜索语义不变（仍搜全部勾选源，32 并发、单源 30 秒超时、token 校验都在）
- 交付：2026-12-04

### v2.03（建源工坊调模型改流式显示）

- 提交：`2cb0ee7d`（建源工坊调模型改流式显示：模型边写边出，不再数秒子；流式失败退回整段取）
- 构建：run 47300088285，SUCCEEDED（首推 4deff944 因字符串换行转义编译失败，已修）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,077,641 字节
- SHA-256：`cfe7f2939a7aa6e8c4609a0b24a14de07a77b00d3ab3e0de6a70113b0ac4be46`
- 证书：key1（同上）
- 内容：callChatHistory 改 stream:true 接 SSE（choices[0].delta.content 拼起来，reasoning_content 只进实时预览不进返回文本）；任务板新增 streamBegin/streamUpdate/streamEnd，模型边写边显示一行“模型在写…”（正文前 500 字 + “……”，正文没到先显示思考过程），每 400ms 最多刷新一次；“等待模型响应… Ns”心跳删掉；120 秒超时保留；流式失败或模型不支持 stream 时退回非流式整段取；调用方与返回的完整文本不变，extractJsonObject/extractCode 照常用
- 交付：2026-12-04

### v2.03（音乐源管理长按看来源）

- 提交：`1e786594`（音乐源管理：长按音源弹出源位置，可复制）
- 构建：run 47296346496，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,077,641 字节
- SHA-256：`10e8b111929d9b752d6ea9d50dc7c00be145af6f3482dd4e0913122aa4873fa3`
- 证书：key1（同上）
- 内容：MusicSource 新增 sourceUrl 字段（JSONObject 序列化，老数据 optString 读空串，旧源不受影响）；链接导入记下载链接，订阅导入记订阅地址，本地导入记文件名；音源管理页每行可长按，弹对话框（标题源名，内容“源位置：<链接/文件名>”，复制进剪贴板 + toast“已复制”，取消）；老源无 sourceUrl 时从脚本头 @update_url 兜底，再没有显示“未知来源”。另含 a4e4aea8：脚本启动结果（就绪/平台/原因）也写进悬浮日志
- 交付：2026-12-04

### v2.03（日志补全：阅读与海阔失败原因进悬浮日志）

- 提交：`bfad5644`（日志补全：阅读与海阔的失败原因也写进悬浮日志）
- 构建：run 47282531987，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,073,545 字节
- SHA-256：`000f5de6960ce20ba4b47bb8f1c26983a800451c22f7d25316d2afd7e3bf477f`
- 证书：key1（同上）
- 内容：阅读：章节加载失败记书名/章节/源名/真实原因（LegadoChapterProvider 原先吞掉 WebBook 异常）；小说源订阅拉取失败记 URL + HTTP 原因；Edge 朗读失败记具体原因；Legado 系统 TTS 初始化失败（只 toast 不记日志）补记 AppLog，经 DiagHook 进悬浮日志；朗读逐句 onError 同样补记。海阔：导入失败记种类 + 原因 + 输入提示；规则检验失败记具体原因；运行检测记通过/失败数 + 失败步骤原因。新 channel 为 read / miniapp（与 music 并列），无需注册，直接进导出日志
- 交付：2026-12-04

### v2.03（配置管理删音乐 tab；MF 三行全删）

- 提交：`c11412e1`（配置管理删音乐 tab；MF 引擎开关/首选音质/插件市场三行全删，装 MF 插件自动开引擎）
- 构建：run 47279027135，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,073,545 字节
- SHA-256：`889d24ecbbc6c8588adae0ac59b9778c0c1783cab48b3b1267d7fdca2d0ca2b0`
- 证书：key1（同上）
- 内容：配置管理只剩点播/直播/小程序三个 tab（Music 从 visibleModes 过滤，订阅显示开关同步去掉）；音乐页只剩音源列表、三行导入、体检；MF 插件引擎开关、首选音质、插件市场三行全删——音质走默认顺序（先取高音质，没有再往下退），MF 插件照样能装（订阅/链接/本地导入自动识别）；凡是成功存入 MF 插件（importScript 单一入口，覆盖订阅/链接/本地/粘贴）就 setMusicFreeEnabled(true)，只自动开不自动关；空态提示改成点顶部「源管理」导入
- 交付：2026-12-04

### v2.03（本地文件导入修复）

- 提交：`aed667d4`（本地文件导入不再要求 ConfigManageActivity：就地注册文件选择器，🎵 音乐页也能打开）
- 构建：run 47266615620，SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,077,641 字节
- SHA-256：`26148c0a13efa373d6f68f7698bc303a92f61fb71d8a972081826d86d8a48a73`
- 证书：key1（同上）
- 内容：本地文件导入就地 rememberLauncherForActivityResult 注册选择器（OpenMultipleDocuments，一次多选、zip 拆 .js、单文件多脚本 splitScripts 切开），不再要求宿主是 ConfigManageActivity；配置管理页的本地配置文件导入同理；含歌词逐字标签修复（3e347242）
- 交付：2026-12-04


### v2.03（歌词逐字标签修复）

- 提交：`3e347242`（歌词逐字标签修复：解析 YRC 毫秒词标签 <起始,时长[,标志]>，不再原样显示）
- 构建：run 47264256424（attempt 2），SUCCEEDED（attempt 1 因 Chaquopy pip 拉不到 pyquery==2.0.2 失败，重跑后成功，与本次改动无关）
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,077,641 字节
- SHA-256：`16dc916d504068161f921c42b1b65758644640fc7723b7c1078d600432b7e238`
- 证书：key1（同上）
- 内容：MusicLrc/LyricsParser 解析 YRC 毫秒逐字标签（<0,73,0>），歌词正常显示 + 逐字高亮；搜歌词预览与逐字标记也认 YRC 标签；含搜图修复（bc3a71db）与底部导航 🎵（ff5b38d5）
- 交付：2026-12-04


### v2.03（搜图识片修复）

- 提交：`bc3a71db`（搜图识片修复：点番号/缩略图跳正常搜索）
- 构建：run 47257277347（run 99），SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,077,641 字节
- SHA-256：`2063c97e36fc186c242e59360c25758c1773f6105acab8531cfd273de4092a97`
- 证书：key1（同上）
- 内容：搜图识片点番号进搜索（跳正常搜索页、搜索框填好番号自动全源搜；修了 playingCode 卡死）；含底部导航 🎵 入口（ff5b38d5）
- 交付：2026-12-04

### v2.03（音乐导入入口合并）

- 提交：`fac9dc01`（音乐导入入口合并：只留音乐源一个入口，链接/粘贴都走自动识别）
- 构建：run 47233989283（run 95），SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,077,641 字节
- SHA-256：`e9eacb14a6cd34fe41ec4bc92ab7727e5a3dcec056c2f1ca78d75659dcf7113b`
- 证书：key1（同上）
- 内容：音乐导入入口合并（只留音乐源一个入口，链接/粘贴都走自动识别，修了两个识别判据缺口）
- 交付：2026-12-04

### v2.03（秒播优化）

- 提交：`c803cf53`（秒播优化：Exo 跳过净化预拉 + 详情页预取 + 代理缓存干净清单 + m3u8 预载放开 + 起播缓冲 1500ms）
- 构建：run 47226403401（run 93），SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，64,073,545 字节
- SHA-256：`2ac2eabd506ac66ad3ace1be83f239bdf3ac5753816289ecc65ff123dffb3612`
- 证书：key1（同上）
- 内容：秒播优化（Exo 跳过净化预拉 + 详情页预取 + 代理缓存干净清单 + m3u8 预载放开 + 起播缓冲 1500ms）
- 交付：2026-12-04

### v2.03（wencore 移植）

- 提交：`0357916`（移植 wencore 去广告：本机过滤代理 + 新版引擎 + 硬解失败记忆 + 直连重试）
- 构建：run 47172652984（run 89），SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，63,789,926 字节
- SHA-256：`1de050e321edc7c6ca290c75e11ab55c6c642a5bd20c4c1267a67beec79e7c4c`
- 证书：key1，SHA-256 指纹 `E5:5E:B0:14:3B:03:72:C3:B9:3E:2D:BE:9C:24:36:92:55:22:C1:59:26:53:38:DA:47:0F:B8:62:40:F3:28:E1`
- 内容：Edge TTS 迁移 + wencore 移植（本机过滤代理 + 新版引擎 + 硬解失败记忆 + 直连重试）+ 音乐移植（歌手/榜单/MF 推荐/音源管理/独立歌词包/舞台重做）+ m3u8 净化修复
- 交付：2026-12-04

### v2.03（Edge TTS 迁移）

- 提交：`06aa3bd`（Edge TTS 迁新端点：api.msedgeservices.com + v2 令牌）
- 构建：run 47171868041（run 88），SUCCEEDED
- 备注：该构建的 APK 已被 run 89 的同名 release 资产覆盖（同一代码 + wencore 移植），故无独立 SHA-256 记录；小说朗读需真机验证是否出声
- 交付：2026-12-04

### v2.03（m3u8 净化修复）

- 提交：`10aed36`（修复 m3u8 净化卡死：代号同步 + 净化兜底 + 修正 basePath）
- 构建：run 47166857042（run 87），SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，63,794,294 字节
- SHA-256：`20a3dfaedd3ef7943d85526a3cf03c4308b2a6473fe7c4990989750b9b5d4203`
- 证书：key1（同上）
- 内容：音乐移植（歌手/榜单/MF 推荐/音源管理/独立歌词包/舞台重做）+ m3u8 净化修复
- 交付：2026-12-04

### v2.03（第一版）

- 提交：`37d7190`（版本号 2.03，versionCode 387）
- 构建：run 47106227862（run 78），SUCCEEDED
- APK：`AVBox_v2.03_arm64-v8a.apk`，63,604,682 字节
- SHA-256：`629ab7b78acc33491fcbcd969b4921c509bf60a33e49f8e29256a73ea8f04c2a`
- 证书：key1（同上）
- 内容：3.69–3.76（AI 去广告优化、网页去广告、麦田 NB、AI 写源修复、技能包移出内置、悬浮日志优化、贴片结构识别）
- 交付：2026-12-03

### v2.02

- 提交：`a07bf7b4`（2.02 源码，versionCode 386）
- 证书：key1（同上）
- 备注：2.02 起改用 key1 签名；1.27 用户须先卸载再装 2.02/2.03

### v1.27

- APK：`AVBox_v1.27_arm64-v8a.apk`，52,395,844 字节
- 证书：key0，SHA-256 指纹 `21:F9:91:31:78:E5:D5:A3:A6:56:29:56:5E:9B:68:EF:90:0C:11:C7:DA:32:06:2C:66:32:EC:C4:C7:AC:5F:15`
- 备注：key0 密钥库仅存一份，须妥善备份

## 构建说明

- `release.yml` 挂 push 触发：每次 push main 自动打 release 包并覆盖同名 release。
- CI 签名加固：v1 断言已改为 warning（`ae91695`，run 91 绿）——minSdk 24 的包不需要 v1（v1 只对 Android 7.0 以下有意义），v2/v3 + 证书指纹门禁 + DEX 校验仍为硬门禁。
- 发版后把本文件的新一行补上：版本、提交、构建 run 号、APK 大小与 SHA-256、证书指纹、交付时间。
