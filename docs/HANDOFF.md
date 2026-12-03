# 影梭 GoGoGo 项目交接说明（最新 · 给下一个 AI）

> 更新时间：2026-11-29 21:47。**接手 AI 请先完整读本文件，再动手。** 本文件是唯一的项目说明，已合并 11-28、11-29 全部改动并更正过时描述；旧的 `HANDOFF_INTERACTION_2026-11-28.md` 已删除。  
> 项目根目录：`D:\GoGoGo`，包名 `com.zcshou.gogogo`，版本 **1.12.3**，Git 分支 `master`。  
> **所有改动均未提交 Git**（工作区 + 未跟踪文件都在），不要擅自 commit。  
> 11-28 交付：全面代码体检 + 修复 14 个问题 + 3 项交互改造 + **搜索目的地步行路线规划（两处导航按钮）** + **首页视觉整改（去白边/顶部收成一行/搜索态让位）+ 编号标记改版 + 通知栏运行统计**（见 §11），最终 APK 14:44 已装包到设备 `64a0d0fc`。**§10 原「未实现」评估已作废，功能已落地。**  
> 11-29 交付：**全局代码审查 + 修复 9 个问题**（见 §12），编译通过、QA 回归全过，21:14 已装包到 `64a0d0fc`。另记录了两个"非代码 bug"的结论：小米运动健康步数=0 是能力边界（§13.1）、新设备首页飞到大西洋是 AK 填错（§13.2）。

---

## 0. 先读：用户协作铁律（比技术细节更重要）

1. **只改用户明确点名的范围**。除"功能错误"外，不要顺手改其他东西、不要主动重构、不要自行加需求。
2. **真机自查必须先请求用户同意**。用户没点头，就只编译/装包，不做截图和交互验证。用户常说"你告诉我怎么操作，你只读数值"——照做。
3. 用户偏好"直给方法、少讲理论、严格按材料不编造"。密钥/账号等凭据一律让用户自己提供。
4. 改完先编译验证，再问是否装包；默认不 commit。
5. 用户多次说"先理解 / 我让你做再做"——遇到新需求先讲清理解，等确认再实现。
6. 用户对反复失败的方向会直接喊停（"算了，不管了"）。喊停后**不要再自作主张继续**，写进文档留给下家即可。
7. **没有理解到的地方就询问用户，不要自己猜**。需求、指令有歧义或信息缺失时，先向用户确认清楚再动手，禁止凭猜测自行补全或执行。

---

## 1. 这个软件是干什么的

影梭（VirtGO）是一款 **Android 位置模拟 App**：用百度地图选点或画线路，通过系统模拟位置接口把本机位置固定到某点，或沿线路连续移动；还可悬浮窗跨应用用摇杆手动控制方向。常用于地图/定位流程开发测试。通常不需要 Root，但要在系统开发者选项里把它设为"模拟位置信息应用"。

当前界面是 **白系配色**（`#FFFFFF` / `#F5F6F8` / 主色青 `#0E7C86`）。早期交接文档中的 Ardot 深色设计稿 `#08090A` / `#22D3EE` 已过时，**不要再按深色稿改**。

底部胶囊导航只有三页：**位置（MainActivity）/ 收藏（HistoryActivity）/ 设置（SettingsActivity）**。原独立「线路页」`RouteActivity.java` 已删除，线路编辑已融合进首页地图。

---

## 2. 软件怎么用（用户视角）

### 2.1 准备

安装 APK → 授予定位权限、悬浮窗权限 → 系统开发者选项中设为模拟位置应用 → 设置页填百度 AK 与安全码 → **重启 App**（SDK 只在进程启动时读 AK）→ 关闭 WiFi（App 会提示，避免定位漂移）。

已删除两个历史遗留的多余权限：**通话状态 `READ_PHONE_STATE`**、**照片/音频/视频 `READ_EXTERNAL_STORAGE`**。授权页现在只剩定位权限申请，不要把它们加回来。

### 2.2 首页选点与模拟

- **默认点模式**：单击地图任意位置落点（会显示标记，并作为路线节点）；点地名/POI **不会**标点和加点（`onMapPoiClick` 空实现，用户明确要求）；长按仍走反地理编码。
- 顶部搜索栏搜地点，或右侧输入坐标按钮手动输入经纬度（BD09 / WGS84 可选）。搜索结果 / 定位类历史条目被点击时，除了落针脚、写历史，还会把该点记入 `mNavDestination`，供两处「导航」按钮算路（见 §2.6）。
- 点左侧 `faBtnStart` 开始/停止模拟；已启动时再点地图新位置是"传送到新位置"。启动时会检查网络、GPS、悬浮窗权限、模拟位置权限。
- **国外路线免落点启动（11-30 新增）**：从收藏弹窗载入一条路线后，即使没在地图上手动落点，直接点「开始模拟」也会用该路线**第 1 个点**作起点启动（`startGoLocationFromRoute()`），不再卡"必须先点地图/搜位置"的前提。原先国外路线因落点坐标转换失准走不了，就是这个前提挡的；去掉后按路线原始坐标走。
- 地图上的**方向箭头**：自动走线路时跟随回放朝向（服务每帧算的 bearing，经 `ServiceGoBinder.getPlaybackBearing()` 传出）；非回放时用手机传感器方向。
- **首页「结束模拟」（11-28 改）**：= 停服务 + **清空地图上所有编号路线点**（`mPlanner.clear()` + `refreshRouteOverlay()`），之后地图变空，再点开始提示"请先点击地图位置"与界面一致。注意：这是**首页**按钮，与悬浮窗的暂停/续播是两套，互不影响。见 §4「标记清理」。

### 2.3 多点路线与画模式

- 底部路线栏显示 `已添加 N 个点 | xxx m`，按钮依次为：**撤销 / 清空 / 收藏整条路线 / 打开收藏 / 导航**（`btn_route_nav`；「打开收藏」后新增的第五个按钮）。点「导航」= 从当前位置算到已搜索目的地的步行路线并覆盖灌入，见 §2.6。
- 顶部左侧「点 / 画」切换，默认点。
  - 点模式：每单击一次地图追加一个节点，旧点不清空，按序编号，绿色折线连接。
  - 画模式：锁住地图手势，手指滑动按真实地理坐标连续采样落点，**小于 3m 忽略**（11-28 由 6m 统一为 3m，见 §9），不做平滑；松手后若首尾距离 <10m 自动闭环并补画闭合线。
- 闭环后路线栏出现圈数输入（1–99，默认 1），按设定圈数循环回放。11-28 起输入超范围会**回写钳制值**到输入框（原显示 200 实际按 99 回放的显示不一致已修）。
- 草稿自动存 SharedPreferences（含闭环与圈数）；收藏按整条线路保存到 RouteStore，可从收藏弹窗重新载入。

**收藏弹窗的两个扩展（11-30 新增，入口在「打开收藏」弹窗）**：

- **路线导入 / 导出**：弹窗**顶部**加「导入 / 导出」两个按钮；**长按单条**线路多一项「导出这一条」。
  - 导入支持 **GPX（track 与 route 都认）、KML、GeoJSON（LineString/MultiLineString/Point/MultiPoint）**，走系统文件选择器（`OpenDocument`，无新增存储权限）；按文件里出现的顺序兜底编号，GPX/KML 带 `ele` 的读入海拔。坐标按 **WGS84 直连不换算**；闭环/圈数写入扩展字段。
  - 导出用 `CreateDocument` 让用户选保存位置，默认 `gogogo-routes.gpx`，也能导出 KML（多选导出全部、长按导出单条）。
  - 实现在 `util/RouteFileCodec.java`（内置 SAX/`JSONObject` 极简解析，无第三方库），12 个单测覆盖 round-trip 与外部样例。
- **海拔曲线**：长按单条线路 → 「海拔曲线」，弹出「里程-海拔」剖面图（Canvas 纯绘制折线 + 渐变填充，自动标最高/最低点）。统计 9 项：总里程、最高、最低、累计爬升/下降、平均海拔、最大坡度、起点/终点海拔。图表下方有拖动把手，**可上下调整图表高度（120~480dp），松手记住**，下次打开沿用。数据在 `util/ElevationProfile.java`，视图 `widget/ElevationChartView.java`。

### 2.4 悬浮窗（11-28 已改为三态按钮 + 导航按钮）

点「开始模拟」后常驻显示，跨应用可用。包含：圆形摇杆 / 按钮方向两种模式、走 / 跑 / 骑三档，面板可拖动（触屏 slop 区分点击与拖动）、自动边界钳制、可收起到小入口再展开。

**底部按钮（11-28 改造，权威行为见 §4「悬浮窗起停与三态」）**：

| 按钮     | 行为                                                                     |
| ------ | ---------------------------------------------------------------------- |
| **开始** | 第一次点（IDLE）→ 归零回到路线第 1 号点、**停住不动**（UI 切暂停态）；**再点一次** → 才从第 1 号点起步走      |
| **暂停** | 冻结当前里程/坐标，原地不动（**不归零**）                                                |
| **续播** | 从暂停冻结的位置继续沿路线往下走                                                       |
| **导航** | `joystick_nav`，常亮、**不参与三态门禁**（任何状态可点）；点它发广播给 MainActivity 算步行路线，见 §2.6 |

档位机制：

- 走路：步频 × 步幅 ÷ 60 = 等效速度，按步推进（一步一停）。默认 100 步/分 × 0.72m = 1.2m/s。
- 跑步：同上，默认 180 × 1.2m = 3.6m/s。
- 骑行：连续推进，速度直接取 `setting_bike`（默认 10.0m/s），**不走步频步幅**。

**回放进度控制（11-30 新增）**：回放中**点通知不再只回首页，而是直接弹进度弹窗**（没在回放时提示"当前没有正在回放的线路"）。

- 弹窗里一根滑块覆盖**全程里程**（闭环多圈按总里程算，可跨圈拖）；文字显示"已跑 X / 共 Y、第 N/M 圈、运行中/已暂停"。
- **开始拖动即自动暂停**，松手跳到目标位置并**保持暂停**，要继续需手动点悬浮窗「续播」。跳转由 `seekTo()` 完成，暂停态也刷新地图帧。
- 通知栏多圈时标题旁显示「第 N/M 圈」（RemoteViews 只加文字，不加 SeekBar）。悬浮窗三态按钮布局不动（`joystick.xml` 是红线）。

### 2.5 设置页

Preference 键一览（`preferences_main.xml`，顺序已稳定，改动前先确认红线）：

- 运动参数：`setting_walk_cadence` / `setting_walk_stride` / `setting_run_cadence` / `setting_run_stride`、`setting_bike`、`setting_altitude`。
- **速度平滑波动（11-30 新增）**：`setting_speed_wave_enabled`（开关，默认关）、`setting_speed_wave_amplitude`（幅度 0~40%，默认 20%）、`setting_speed_wave_period`（周期 100~500m，默认 200m）。开启后按 `系数 = 1 + 幅度 × sin(2π × 里程 / 周期)` 连续起伏，**只作用于连续推进分支（骑行档）**，走/跑的步频步幅分支不受影响；按里程计算，同输入同输出可复现。幅度上限与周期下限经过收窄，避免"过山车"式忽快忽慢。
- 移动方向 / 定位基础：`setting_move_direction`、`setting_location_accuracy`、`setting_update_interval`。
- **定位高级参数（11-27 新增，已实测生效）**：`setting_gps_vertical_accuracy`（GPS 垂直精度，默认 5.0m）、`setting_network_accuracy`（网络定位精度，默认 50.0m）、`setting_satellites_range`（卫星数量范围，默认 `7-10`，范围内随机取）、`setting_speed_accuracy`（速度精度因子，默认 0.5m/s）。
  - **生效时机**：ServiceGo 在 `onCreate` 读一次参数，改完设置需「结束模拟 → 重新开始」才生效。
  - 方位角沿用 `setting_move_direction`，不算新增项。
- 夜间地图样式：`setting_night_style_id`（样式 ID，默认 `fd0bb059fe89a45c8711c1e20c3e5f08`，可随时更换）、`setting_night_style_file`（本地 .sty 路径）、`setting_night_style_file_clear`（清除本地文件）——详见 §7。
- 四个地图密钥：`setting_map_key` / `setting_map_safe_code` / `setting_amap_key` / `setting_tencent_key`，**顺序与 SummaryProvider 不要动**。
- 设置页标题下原副标题「调整模拟速度、摇杆与运动参数」已删除（用户要求）。
- 历史记录有效期：`setting_history_expiration`（11-28 修正了 HistoryActivity 原来读错成 `setting_pos_history` 的 bug）。

> 注意：11-27 真机验证高级定位参数时，测试值是**直接写 SP** 的（vAcc=9.9 / net=88.8 / 卫星=20-25 / sAcc=0.7）。**2026-11-28 用户已在设置页改回正式默认值**（5.0 / 50.0 / `7-10` / 0.5），此事项已关闭，不要再复位、不要用测试值覆盖。

### 2.6 搜索目的地 → 步行路线导航（11-28 新增，已实现）

两处入口都能触发**同一套**算路逻辑 `MainActivity.requestWalkRoute()`：

1. 首页底部路线栏的「导航」按钮 `btn_route_nav`（`main_map.xml`）；
2. 悬浮窗的「导航」按钮 `joystick_nav`（跨应用使用，经广播 `com.zcshou.gogogo.NAV_REQUEST` 回传 MainActivity）。

完整用户流程与权威行为：

1. **先搜索目的地**：搜索结果 / 定位类历史列表条目被点击时，除落针脚、写历史外，还把 BD09 坐标存入 `mNavDestination`（结束模拟**不清**这个字段，悬浮窗在别的 App 上也能算路）。没搜过就点导航 → toast「请先搜索位置」。
2. **起点判断**：正在模拟 → 用 Binder `getCurrentPositionWgs84()` 拿服务当前位置（WGS84 `{lng,lat}`）再 `wgs2bd09` 转 BD09；未在模拟 → 用手机真实 GPS `mCurrentLat/mCurrentLon`（已是 BD09），没定位到就 toast「定位失败」。
3. **算路**：`WalkRouteFetcher`（`util/WalkRouteFetcher.java`）调百度 `RoutePlanSearch.walkingSearch()`，取第一条 `WalkingRouteLine` 全部 step 的 `wayPoints`，按 **8 米抽稀**（首尾必留），主线程回调 `List<LatLng>`（BD09）。失败区分「无可行路线」/「规划失败」两个 toast。
4. **灌路线**：成功后 `mPlanner.clear()` → 逐点 `addBd09Point()`（内部转 WGS84）→ 圈数输入框复位 1 → `refreshRouteOverlay()` 重绘并 `syncRouteToService()` 推给服务。**点数 <2 时不清空用户已画路线**。地图自动缩放到路线范围。
5. **起步**：算路成功即置 `setNavRouteOnceStart(true)`，于是点一次悬浮窗「开始」就**直接从 1 号点走**（单程，忽略闭环多圈）；到终点停住。这跟普通画线的「开始两步走」（先归位暂停、再点才走）是两套逻辑，见 §4。
6. **未在模拟时**：算路成功会自动 `startGoLocationAt(start)` 拉起服务与悬浮窗、把人停在起点（不写历史、不清图、保留 `mNavDestination`），再手动点「开始」起步。
7. **收藏**：算出的路线就是普通路线点集，可用路线栏「收藏整条路线」正常收藏，从收藏弹窗重新载入。

### 2.7 设备自检（11-30 新增）

侧边一级菜单「设备自检」（`nav_diagnostic`）进入，一屏列出排查所需状态，可点「导出自检报告」分享纯文本。检查项：芯片架构、系统版本、地图密钥 AK、**AK 有效性校验**、**安全码校验**、定位权限、模拟位置授权、省电策略、服务断连记录、百度定位诊断。前几项即时读，后 2 项（断连 / 百度诊断）只记**最近一次**、重启 App 清空，是事后排查线索不主动修复。

- **AK 有效性校验**：发一次**单次定位**（临时 `LocationClient`，15 秒超时兜底，离开页面自动 stop），用定位回调码判断——`505` AK 不存在/非法、`506` AK 未勾选定位服务、`61`/`161` 定位成功即有效、其他码按环境问题处理。定位 SDK 与地图 SDK 共用 `SDKInitializer.setApiKey()` 设的 AK，校验对象就是设置页填的那个。
- **安全码校验**：纯本地比对，不联网。读设置里的安全码（`SHA1;包名` 格式）→ 占位符（内置禁用值）→ 格式 → 包名（与 `getPackageName` 比）→ SHA1（与当前签名证书比，API28+ 用 `SigningInfo`，低版本走旧接口）逐段判定。当初走 Web 逆地理编码接口返回 `status=240` 是**服务没开通**的假警报、不是安全码错，那种联网校验已废弃。
- 进页面自动校验这两项一次，也可点「重新校验」重来。校验不打印 AK / 安全码明文。

---

## 3. 工程地图（改哪里）

| 文件                                                                   | 职责                                                                                                                                                                                                                  |
| -------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `MainActivity.java`                                                  | 首页总控：地图回调、点/画模式、路线编排入口、开始/停止模拟、收藏、搜索、历史、夜间样式加载、导航算路与灌线                                                                                                                                                              |
| `util/WalkRouteFetcher.java`（11-28 新增）                               | 百度步行算路封装：`walkingSearch` → `wayPoints` → 8m 抽稀 → 主线程回调 BD09 点集；`mRequestGeneration` 防连点旧结果覆盖（11-29 重写：内部类 `WalkResultListener(gen)` 捕获发起时代号，见 §12）；`destroy()` 必须随宿主 onDestroy                                      |
| `main_map.xml` / `main_content.xml`                                  | 首页地图布局、路线栏、模式 chip、悬浮开始按钮；`btn_route_nav`（路线栏第五个按钮）                                                                                                                                                                 |
| `util/RoutePlanner.java`                                             | 路线唯一真相：WGS84 节点、编号、撤销/清空/重排、闭环、圈数、距离                                                                                                                                                                                |
| `util/RouteMapOverlay.java`                                          | 编号 marker + 绿色折线渲染，闭环补首点                                                                                                                                                                                            |
| `util/RouteDraftStore.java`                                          | 草稿持久化（JSON + 闭环 + 圈数）                                                                                                                                                                                               |
| `util/RouteStore.java` / `model/RouteLine.java`                      | 线路收藏序列化；RouteLine 含 `closed` / `loopCount` 兼容字段                                                                                                                                                                     |
| `widget/RouteFavoritesDialog.java`                                   | 收藏线路弹窗                                                                                                                                                                                                              |
| `service/ServiceGo.java`（实际路径 `com/zcshou/service/ServiceGo.java`）   | 前台服务 + Binder：`setRoute(nodes, closed, loops)`、定位推送、起停回放、回放 bearing、高级定位参数注入；悬浮窗三态按钮 + 导航回调、`mArmedAtStart` 归位标志、`mNavRouteOnceStart` 导航一次就走标志、Binder `getCurrentPositionWgs84()` / `setNavRouteOnceStart()`、导航广播发送 |
| `service/RoutePlaybackController.java`                               | 按节点插值回放；步态按步推进，闭环按圈数循环；`start/pause/resume/stop/getState` 已完备，11-28 未改                                                                                                                                              |
| `util/GaitSpec.java`                                                 | 步频/步幅 → 速度、步间隔、单步距离；非法值逐项回退                                                                                                                                                                                         |
| `joystick/JoyStick.java`（实际路径 `com/zcshou/joystick/JoyStick.java`）   | 悬浮窗：档位、摇杆、三态按钮 + 导航按钮、三态状态机、收起/展开、拖动边界钳制；`onNavRequested()` 回调                                                                                                                                                      |
| `joystick/DragFrameLayout.java` / `joystick/RockerView.java`         | 用 touch slop 区分点击与拖动；摇杆 `requestDisallowInterceptTouchEvent` 防父抢事件                                                                                                                                                  |
| `joystick.xml` / `dimens.xml`                                        | 悬浮窗布局与尺寸；`joystick_nav` 导航按钮                                                                                                                                                                                        |
| `widget/BottomNavView.java` / `NavConstants.java` / `NavRouter.java` | 三 Tab 胶囊导航与 Intent 路由                                                                                                                                                                                               |
| `FragmentSettings.java` / `preferences_main.xml` / `strings.xml`     | 设置页绑定、偏好定义、所有文案                                                                                                                                                                                                     |
| `GoApplication.java`                                                 | 启动时从设置页读 AK 传给 `SDKInitializer`                                                                                                                                                                                     |
| `WelcomeActivity.java` / `AndroidManifest.xml`                       | 桌面启动入口、权限声明（已删两个多余权限）                                                                                                                                                                                               |
| `res/drawable/ic_pause.xml` / `ic_resume.xml` / `ic_nav.xml`         | 11-28 新增的悬浮窗暂停/续播图标、导航图标（`bg_sheet.xml` 为配套背景）                                                                                                                                                                      |

其他 AI 生成的历史 PRD / 架构 / QA 说明文档已按用户要求清理；**本文件是当前唯一的项目说明文档**。

---

## 4. 关键机制与数据流

- **坐标系**：百度地图给 BD09；路线内部节点与模拟位置统一用 WGS84。`MapUtils.bd2wgs`（落点→服务）与 `wgs2bd09`（手动输入→地图）是唯一转换口，改坐标相关 bug 先查这里。**`wgs2bd09(lng, lat)` 签名是经度在前**，11-28 修正了 MainActivity 手动输入时传反的 bug。
- **路线链路**：`MainActivity.addRoutePoint` → `RoutePlanner`（WGS84）→ `refreshRouteOverlay` → `RouteMapOverlay` 渲染 + `syncRouteToService` → `ServiceGoBinder.setRoute(nodes, closed, loops)` → `RoutePlaybackController`。
- **导航算路链路**（11-28）：两处「导航」按钮 → `MainActivity.requestWalkRoute()` → 起点判定（模拟中用 Binder `getCurrentPositionWgs84()` 转 BD09 / 未模拟用真实 GPS）→ `WalkRouteFetcher.request(from,to,cb)` → 主线程回调 BD09 点集 → `mPlanner.clear()` + 批量 `addBd09Point()` + `refreshRouteOverlay()` → `setNavRouteOnceStart(true)`；未模拟则 `startGoLocationAt(start)` 拉起服务停在起点。悬浮窗导航按钮走广播 `com.zcshou.gogogo.NAV_REQUEST`（`setPackage` 限定包名）→ MainActivity 注册的 `mNavRequestReceiver` → 同一 `requestWalkRoute()`。`mNavDestination` 在结束模拟时**不清**，服务未绑定时算路成功用 `mNavRouteOncePending` 暂存，`onServiceConnected` 后补发 `setNavRouteOnceStart(true)`；`stopGoLocation()` / `onServiceDisconnected()` / `onDestroy()` 都要清 `mServiceBinder` 和 pending，防止标志打在陈旧 Binder 上静默丢失。
- **标记清理（11-28 根治，11-29 补全）**：`markMap()` **不再** `mBaiduMap.clear()` 清全图，改为只维护**单个针脚**字段 `mMarkOverlay`（static，先 `remove()` 旧的再 `addOverlay` 新的），路线覆盖物完全不碰。**不要照旧思路在 markMap 后补 refreshRouteOverlay**（那会清掉刚加的针脚）。11-29 §12 #5 补全了三个原本 clear 后未重绘的点（搜索提交 / `resetMap` / `showLocation`），统一顺序：`clear()` → `mMarkOverlay=null` → `refreshRouteOverlay()`（内部 redraw 也 clear，故必须先重绘）→ `addOverlay` 落针脚。`showLocation` 是 static，通过 `private static MainActivity sActiveInstance`（onCreate 置位/onDestroy 清空）桥接实例方法；MainActivity 是 `singleInstance`，无多实例冲突。
- **导航防连点 generation（11-28 设计，11-29 重写修 bug）**：`WalkRouteFetcher` 的 `mRequestGeneration` 原实现把代号读在回调时刻、恒等失效（旧结果覆盖新路线）。11-29 改为在 `request()` 里 `final int gen = ++mRequestGeneration` 后 `mSearch.setOnGetRoutePlanResultListener(new WalkResultListener(gen))`，内部类捕获**发起时**代号；成功 `handleWalkingResult(...,gen)` 与失败 `notifyFailure(...,gen)` 都用该代号比对，旧结果被丢弃。百度 SDK 经 javap 反编译确认：`walkingSearch()` 调用瞬间把当前 listener 快照进请求对象，所以按请求绑定 listener 能拿到正确代号。
- **回放**：闭环多圈时在副本末尾补起点保持连续；一圈跑完未达目标圈数则里程归零继续，跑满回调 `onFinished`。
- **悬浮窗起停与三态（11-28）**：悬浮窗走 `JoyStick` 监听器回调链（**不是** Binder；Binder 的 `start/pause/resume/stopPlayback` 仍在但无调用方，不要删）。
  - 三态常量在 `JoyStick`：`PLAY_IDLE=0 / PLAY_RUNNING=1 / PLAY_PAUSED=2`（`public static final`，ServiceGo 跨类引用）；`setPlaybackState(int)` 按状态设按钮 enabled + colorFilter：IDLE(开始可用)、RUNNING(暂停可用)、PAUSED(续播+开始可用)；RUNNING/PAUSED 都关闭手动摇杆门禁。`setPlaybackActive(boolean)` 保留为兼容入口，转调 `setPlaybackState`。
  - **「开始」两步走**：`ServiceGo.startRoutePlayback()` 首次调用（非 armed）→ `mPlayback.start(...)`（内部 `emitFrame(0)` 回起点）→ **紧跟 `mPlayback.pause()` 冻结** → `mArmedAtStart = true` → UI=PAUSED；再点开始（armed 态）→ 走 armed 分支 `resume()` 从起点起步 → UI=RUNNING。**归位用 `start()+pause()`，绝不能用 `stop()`**（stop 会把里程归零，再点开始就不是从起点起步）。`mArmedAtStart` 是 `volatile boolean`，在 pause/resume/stop/onFinished/无路线分支/Binder 三方法中都清 `false` 防残留。已知未处理边界：Binder 的 `startPlayback(nodes,speedMps)` 未清标志（当前无调用方）。
  - 「暂停」= `RoutePlaybackController.pause()`（冻结里程，不归零）；「续播」= `resume()`。`syncPlaybackUi(boolean)` 保留转调 `syncPlaybackState(active ? PLAY_RUNNING : PLAY_IDLE)`，所以回放自然结束/无路线失败等旧调用点自动适配三态。
  - 控件 id：`joystick_start_simulate` / `joystick_stop_simulate` 旧 id 都保留（`stop` 语义改为暂停、换 `ic_pause` 图标），新增 `joystick_resume_playback`、`joystick_nav`。回放算法类 `RoutePlaybackController` / `RouteInterpolator` / `GaitSpec` 未改。
  - **导航「一次就走」标志 `mNavRouteOnceStart`**（`ServiceGo:102`，`volatile`）：算路成功后由 MainActivity 置位；`startRoutePlayback()` 开头若见该标志 → 清标志 + 清 `mArmedAtStart` → `mPlayback.start(nodes, speed, 1)` 单程 + 设步态 → UI=RUNNING **直接起步，不走归位两步走**。
    - **清理时机（踩过坑，别改错）**：只在 `setRoute()` **首行**、`onFinished()`、`onDestroy()`、`stopRoutePlayback()`、Binder `stopPlayback()` 清；**pause/resume 绝不清**（QA 第 2 轮曾发现 pause 清标志导致导航算路后再点开始失效）。`setRoute()` 先清、MainActivity 随后才置位，顺序保证不误清新标志。
    - 普通画线归位两步走（`start()+pause()` → `mArmedAtStart=true` → 再点 `resume()`）是另一条分支，导航标志优先于它。
- **草稿与收藏**：草稿自动恢复；收藏是整条路线（含闭环/圈数）持久化，不是单点。
- **方向箭头跟随回放**（11-27）：`ServiceGoBinder.getPlaybackBearing()` 回放中返回 `mCurBea`、否则 null；`MainActivity.onReceiveLocation` 回放中用该值做 `.direction(...)`，否则继续用传感器 `mCurrentDirection`。链路已实测 bearings 正确。**注意**：高德等第三方地图的蓝点方向走它自己的融合定位/指南针，不读第三方注入的 bearing——从我们 App 端修不了，属高德自身实现，别再往这个方向排查。
- **逆地理编码兜底**（11-27）：`recordCurrentLocation()` 的 onFailure / status!=0 / JSONException 三个失败分支**只记 XLog，不写历史库**；只有 status==0 用 `formatted_address` 写库。之前失败分支把接口 message（如"APP 服务被禁用"）当成位置名写进历史，已修。接口 `api.map.baidu.com/reverse_geocoding/v3/` 返回 240 = AK 未开通 Web 服务「逆地理编码」权限（控制台配置，非代码 bug）。
- **定位高级参数注入**：`ServiceGo.loadMotionParams()` 读 4 项，非法值回退默认；GPS 注入 `setVerticalAccuracyMeters` + `setSpeedAccuracyMetersPerSecond`（API26 守卫）+ Bundle `satellites` 随机；网络注入独立 `mNetworkAccuracy` + 速度精度因子。11-27 已用 dumpsys 全链路验证生效。


##

---

## 12. 11-29 全局代码审查 + 9 项 BugFix（已修复、已装包）

流程：架构师（健壮性/新增逻辑）+ QA（边界/异常路径）两路独立审查 → 合并确认 9 个问题 → 用户拍板"全部修复" → 工程师一次性改 4 个文件 → 编译 → QA 独立回归：**9/9 通过、红线未破、0 新增崩溃/ANR/越界**，21:14 装包 `Success`。

**只改 4 个文件**：`MainActivity.java` / `util/WalkRouteFetcher.java` / `HistoryActivity.java` / `service/ServiceGo.java`。未新增/删除文件、未改任何资源、未新增 Gradle 依赖、未 commit。

| 级别 | # | 问题                                                                 | 文件 / 修法（行号为修复后）                                                                                                                                                                                                                       |
| -- | - | ------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 高  | 1 | 手动坐标输入 `Double.parseDouble` 无 try/catch → 输 `1.2.3` 闪退（§9 #1 同类漏修） | `MainActivity:1326-1335` 包 try/catch(NumberFormatException)，toast `app_error_input` 并 return；坐标转换未动                                                                                                                                   |
| 高  | 2 | 导航防连点 generation 判定失效：旧结果覆盖新路线                                     | `WalkRouteFetcher:71-89/105-141/143-197`，类去掉 implements，改 `new WalkResultListener(gen)` 内部类捕获**发起时**代号；已 javap 反编译百度 SDK 证实 listener 在 `walkingSearch()` 调用瞬间被快照进请求，改法成立（细节 §4）                                                       |
| 中  | 3 | 搜索历史删空后 UI 残留已删项                                                   | `MainActivity:443-463`（展开）/`1862-1876`（删除后）无条件 setAdapter(空)、按 isEmpty 设 INVISIBLE/VISIBLE                                                                                                                                            |
| 中  | 4 | 历史坐标字符串解析越界                                                        | `HistoryActivity:328-364` 校验 `[`/`]` 索引、split 长度，整段 try/catch，异常 toast `history_error_location` 留在列表                                                                                                                                  |
| 中  | 5 | 三处 `mBaiduMap.clear()` 后未重绘路线（标记/折线视觉消失）                           | `MainActivity:490-493`（搜索提交）/`1379-1384`（resetMap）/`1399-1417`（showLocation）clear 后统一 `mMarkOverlay=null` → `refreshRouteOverlay()` → 再落针脚；新增 static `sActiveInstance`（`173` 声明/`240` 置位/`373` 清空）桥接 static showLocation 调实例方法（细节 §4） |
| 中  | 6 | `mNavRouteOncePending` 服务断开竞态残留                                    | `MainActivity:1479-1490` 三分支（binder 有效置位 / 未模拟 pending=true / 模拟中断 pending=false）；`onServiceDisconnected:293` 清 pending                                                                                                               |
| 中  | 7 | 通知栏统计字段跨线程无 volatile                                               | `ServiceGo:99/101/103/104` 四字段加 volatile（`mRunStartElapsedMs` 未动）                                                                                                                                                                     |
| 低  | 8 | `MainActivity.onDestroy` 多处无判空                                     | `MainActivity:361-412` 7 个调用点加 null 守卫，广播注销配对仍在                                                                                                                                                                                       |
| 低  | 9 | 海拔解析接受 "NaN"/"Infinity"                                            | `MainActivity:700-710/1535-1544/1560-1569/1616-1625` 四处加 isNaN/isInfinite → 回退 `RouteNode.DEFAULT_ALT`                                                                                                                                |

**QA 独立验证**：按指定命令编译 `BUILD SUCCESSFUL`；因全量 up-to-date 不足以证明，另跑 `compileDebugJavaWithJavac --rerun-tasks`（16/16 executed，成功）。9 项逐条通过，字符串资源 `app_error_input`（strings.xml:40）/ `history_error_location`（strings.xml:115）均真实存在。红线复核全过。

---

## 9. 11-28 代码体检 + 批量 BugFix（14 项，已全部修复）

流程：架构师 + QA 两路独立审查 → 合并确认 14 个真实问题 → 用户拍板"全部修理" → 工程师批量修 → team-lead 亲自复核 3 个崩溃级源码 → 编译 → QA 独立回归：**14/14 真正修复、0 新增崩溃/ANR/越界**。

| 级别 | #  | 问题                                             | 文件 / 修法                                                                                                                     |
| -- | -- | ---------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------- |
| 高  | 1  | 海拔填非数字崩溃                                       | `MainActivity:1289-1294`/`1335-1340` 加 try/catch 回退 `RouteNode.DEFAULT_ALT`；`FragmentSettings` 入口加 `Double.parseDouble` 真校验 |
| 高  | 2  | 权限框取消时 `grantResults` 空 → 数组越界 + 静态列表累积        | `WelcomeActivity:82-101`：空提前 return、上界改 `Math.min(...)`、申请前 `ReqPermissions.clear()`                                        |
| 高  | 3  | 手动输入 WGS84 坐标经纬度传反                             | `MainActivity:1206` 改 `wgs2bd09(dialog_lng_double, dialog_lat_double)`                                                      |
| 中  | 4  | 历史有效期 key 写错永远不生效                              | `HistoryActivity:185` 改 `setting_history_expiration`                                                                        |
| 中  | 5  | `markMap()` 用 `mBaiduMap.clear()` 清全图 → 路线视觉消失 | `MainActivity` 根治为单 `mMarkOverlay` 针脚（见 §4）                                                                                 |
| 中  | 6  | Service 重建 `intent==null` NPE                  | `ServiceGo:203-205` 开头 `return START_STICKY`                                                                                |
| 中  | 7  | 圆形摇杆推不到边缘（父容器抢事件）                              | `RockerView` ACTION_DOWN `requestDisallowInterceptTouchEvent(true)`，UP/CANCEL 恢复                                            |
| 中  | 8  | 摇杆类型偏好非法值致 SummaryProvider NPE                 | `FragmentSettings:163-166` 去 `requireNonNull`，null 返回空串                                                                     |
| 低  | 9  | 圈数输入 200 实际按 99 回放（显示不一致）                      | `MainActivity:649-666` 回写钳制值、防递归                                                                                            |
| 低  | 10 | 画模式采样阈值文档写 3m、代码 6m                            | `MainActivity:136` 统一为 3.0D                                                                                                 |
| 低  | 11 | `EXTRA_LOAD_ROUTE_ID` 死代码（无生产方）                | `MainActivity` 已删常量/onNewIntent/loadRouteFromIntent                                                                         |
| 低  | 12 | Service `onDestroy` 清理无判空                      | `ServiceGo:223-230` 判空                                                                                                      |
| 低  | 13 | `onResume` 注册传感器未判空                            | `MainActivity:286-293` 判空                                                                                                   |
| 低  | 14 | 定位间隔无上限 + 退出线程无法中断                             | `ServiceGo` 上限 60000ms + `interrupt()`                                                                                      |

### 11-28 三项交互改造时间线

1. **结束模拟清空路线点**（约 1328-1334 行）：在 `stopGoLocation()` **之前**插 `mPlanner.clear(); refreshRouteOverlay();`。顺序硬性要求——`refreshRouteOverlay()` 内部 `syncRouteToService()` → `mServiceBinder.setRoute()`，必须趁服务在世。编译通过后未单独装包。
2. **悬浮窗三按钮**（`joystick.xml` / `JoyStick.java` / `ServiceGo.java` / `strings.xml` + 2 图标）：见 §2.4 / §4。编译通过，02:32 装包。
3. **开始按钮两步走**（只改 `ServiceGo.java`）：见 §4。编译通过，02:40 装包。
4. **搜索目的地步行路线导航**（11-28 下午）：见 §10。两处入口 + 新文件 `WalkRouteFetcher.java` / `ic_nav.xml` / `bg_sheet.xml` + 布局/Binder/广播改动。QA 两轮回归，最终 13:18 装包。

---

## 10. 搜索目的地步行路线导航（11-28 已实现并装包）

> 前身是「新需求评估（未实现）」，用户已拍板「做」，功能已落地。**不要再当未实现处理**。

**需求**：搜索框输入目的地 → 点导航 → App 算一条从当前位置到目的地的步行路线 → 覆盖灌入路线 → 手动点悬浮窗「开始」→ 一次就从 1 号点沿路线走到终点（不要导航语音/转向界面）。路线可收藏。

**实现要点**（用户确认的口径）：

- 两个入口都加：首页路线栏 `btn_route_nav` + 悬浮窗 `joystick_nav`（跨应用经广播回传）。
- 「当前位置」：模拟中用服务当前位置（`getCurrentPositionWgs84()`），未模拟用真实 GPS。
- 抽稀 8 米，保留首尾；算出的路线走单程、忽略闭环多圈。
- **手动点「开始」才走，且按一次就直接走**（不走普通画线的归位两步走）。
- 未在模拟时算路成功自动拉起悬浮窗、停在起点；POI 点击空实现的红线不动。

**改动文件**：`util/WalkRouteFetcher.java`（新增）、`MainActivity.java`（`requestWalkRoute` / `startGoLocationAt` / 广播接收 / 两处按钮 / 生命周期清理）、`ServiceGo.java`（`mNavRouteOnceStart` / 两个 Binder 方法 / 广播发送）、`JoyStick.java`（`onNavRequested` + 导航按钮常亮）、`main_map.xml` / `joystick.xml` / `strings.xml` / `ic_nav.xml` / `bg_sheet.xml`。**未新增 Gradle 依赖**（SDK 7.6.5 jar 已含 `RoutePlanSearch.walkingSearch`）。

**QA 两轮回归 + 修复**：

- 第 1 轮发现暂停会误清 `mNavRouteOnceStart`，导致导航算路后再点开始失效 → 清理时机移到 `setRoute()` 首行，pause/resume 不再清（见 §4）。
- 第 2 轮发现服务未绑定 / 停止后陈旧 Binder 会吞掉标志 → 加 `mNavRouteOncePending` 暂存 + `onServiceConnected` 补发，`stopGoLocation()` / `onServiceDisconnected()` / `onDestroy()` 统一清 `mServiceBinder`。
- 修完后终态复核通过，`BUILD SUCCESSFUL`（18s），13:18 装包 `Success`。


**验证状态**：2026-11-28 13:25 用户反馈真机验证一切正常，含导航算路，AK 的路径规划权限无需再查。未做截图（用户自行测）。日后若算路失败仍走 toast 兜底，届时再查百度控制台权限配置。

---

## 11. 11-28 下午：首页视觉整改 + 编号标记 + 通知栏运行统计（已装包）

> 本节是一次连续的界面整改，全部已编译、已装包到 `64a0d0fc`、**未 git commit**。回滚点：`D:\GoGoGo\_backup\home_layout_20261128_133553`（`layout\` 全量 25 个 xml + `strings.xml`/`dimens.xml`/`colors.xml`/`HANDOFF.md` + `working_tree.patch` 200,386 字节 + `git_status.txt`，共 29 个文件）。

### 11.1 首页布局（`main_content.xml` / `main_map.xml` / `MainActivity.java`）

| # | 改动                             | 关键数值 / 位置                                                                                                                                                                                                                                                                      |
| - | ------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| 1 | 右侧四圆钮改**依赖式链式定位**              | `zoom_out` → `@id/route_info_bar` 上方 16dp；`zoom_in` → `zoom_out`；`cur_position` → `zoom_in`；`input_pos` → `cur_position`；间距统一 10dp，右边缘与路线卡对齐                                                                                                                                   |
| 2 | 边距统一 16dp                      | chips（两组）、圆钮、`route_info_bar`、`top_search_bar` 的 start 全用 16dp                                                                                                                                                                                                                 |
| 3 | 按钮拆两行等宽                        | 行一 导航/撤销/清空（各 weight 1，实测 116/116/116.4dp）；行二 收藏整条路线 / 打开收藏（177.1/177.5dp）；行间距 6dp；按钮高一律 36dp（原「收藏整条路线」被压成 28.7dp、下沉 7dp 的变形已消失）                                                                                                                                               |
| 4 | `faBtnStart` 迁入 `main_map.xml` | 从 `main_content.xml` 移到地图 RelativeLayout，`layout_above="@id/route_info_bar"` + margin 16/16 + 56dp，底边与「缩小」齐平                                                                                                                                                                   |
| 5 | 「去大白边」：地图铺满                    | `main_content.xml` 的 `include main_map` 提到**第一个子节点**并去掉 `layout_marginTop="?attr/actionBarSize"`；`AppBarLayout` / `Toolbar` 背景 `@android:color/transparent`、`app:elevation=0dp`；`route_info_bar` 背景改透明、清掉 4 向 padding。地图从 29dp 铺到 856.7dp，控件白底只留控件自带那层                         |
| 6 | 顶部收成一行                         | `MainActivity.onCreate` 在 `setSupportActionBar` 后加 `getSupportActionBar().setDisplayShowTitleEnabled(false)` + `toolbar.setTitle("")`（标题「影梭」不再显示）；`top_search_bar` margin `start 64dp / top 6dp / end 0dp`（右端从 336.7dp 拉到 392.7dp，实测宽 328.7dp、高 44dp）；chips `marginTop` 124→60 |
| 7 | 隐藏菜单里的搜索图标                     | `onCreateOptionsMenu` 里 `searchItem.setVisible(false)`。原图标是纯白 `#FFFFFFFF` 矢量，在浅色顶栏上本就隐形；隐藏后不再占 48dp，白胶囊可以直接盖到右边。**实测 `expandActionView()` 仍正常**（点白框任意位置都能弹出 SearchView）                                                                                                        |

**搜索态配套（两处新增方法，都在 `MainActivity`）：**

- `setSearchOverlayVisible(boolean)`：搜索展开时一次性 `GONE` 掉 `top_search_bar / route_info_bar / faBtnStart / input_pos / cur_position / zoom_in / zoom_out`，收起时全部恢复。**为什么要一起切**：圆钮和开始按钮是锚在 `route_info_bar` 上的，只 GONE 路线栏会让它们按 RelativeLayout 规则跳到界面顶部。
- `applySearchChrome(boolean)`：展开时把 `toolbar` 背景铺成 `dark_bg`（白）并把 `search_linear / search_history_linear` 的 `topMargin` 从 168dp 收到 **56dp**（原来中间露一截地图，看着像没有底）；收起时 `toolbar` 恢复透明、上边距回 168dp。
- `onMenuItemActionExpand` 依次调 `setSearchOverlayVisible(false)` + `applySearchChrome(true)`；`Collapse` 反向恢复。

### 11.2 地图编号标记（`RouteMapOverlay.java` / `route_marker.xml` / `dimens.xml`）

- 样式：原来的**墨青实心底 + 白字**改为**白底 + 1.5dp 墨青描边 + 墨青字**（`numberIcon()` 里的 `GradientDrawable` 换 `setColor(white)` / `setStroke(1.5dp, dark_accent)`，`route_marker.xml` 的 `textColor` 改 `dark_accent`、`textSize` 13sp→11sp）。
- 尺寸：`dimens.xml` 的 `route_marker_size` **30dp → 22dp**。
- 阈值行为：节点数 `<= MAX_NUMBERED_MARKERS(30)` 照旧全部编号；**超过 30 时不再全部跳过**，改用新增的 `addNumberMarker()` 只画**第一个点和最后一个点**的编号（实例：78 点只显示 1 和 78，80 点只显示 1 和 80），折线始终绘制。

### 11.3 通知栏运行统计（`ServiceGo.java` / `notification_run.xml`(新增) / `strings.xml`）

前台常驻通知从"影梭服务正在运行中"升级为实时运行面板：

- **收起态一行**：`已跑 31 米 · 剩余 583 米 · 4.3 km/h · 00:00:30`
- **展开态**（`setCustomBigContentView(R.layout.notification_run)`）：四栏卡「已跑距离 / 剩余距离 / 当前速度 / 运行时间」，数值 16sp（时长 14sp）、标签 11sp，配色用 `dark_accent` + `dark_surface`。**只用 LinearLayout + TextView**，符合 RemoteViews 限制，未新增 Gradle 依赖。
- **数据口径**：
  - 距离 `mRunDistanceM`：在 `initGoLocation` 的 `handleMessage` 里每帧注入前调 `accumulateRunDistance(mCurLat, mCurLng)`，按相邻注入点球面距离累加；**单帧位移 >30 米视为瞬移（手动跳点 / 回放归位）不计入**。
  - 剩余 `mRunRouteTotalM - mRunDistanceM`（下限 0）；总长在 `setRoute()` 里由 `routeTotalMeters(nodes, closed)` 算出（闭环补末点→首点，再乘圈数）；**没有路线（摇杆自由走）时显示 `—`**。
  - 速度：`mSpeed * 3.6`，单位 km/h。
  - 时长：`SystemClock.elapsedRealtime() - mRunStartElapsedMs`，格式 `时:分:秒`。
- **刷新**：`mRunTicker` 每 1000ms 重建通知并 `notify(SERVICE_GO_NOTE_ID, ...)`；`onCreate` 里 post、`onDestroy` 里 `removeCallbacks`。`setOnlyAlertOnce(true)` + `setOngoing(true)`，不响铃、不可划掉，点击仍回 `MainActivity`。
- **实测**（导航回放 4 点路线，总长 614 米）：已跑 0 → 161 → 224 → 301 → 375 → 459 米，剩余同步递减，速度 13.0 km/h，时长从 00:00:13 走到 00:02:38。

---

## 7. 夜间地图样式（现状）

### 现状（正常工作部分）

- 夜间 chip 在 `RadioGroupMapType` 里统一处理（`initMapButton` 的 OnCheckedChangeListener）：切夜间先 `setMapType(NORMAL)` 再启用样式；切标准/卫星调 `applyNightMapStyle(false)` 关闭样式。
- `MainActivity.applyNightMapStyle(boolean)`：enable 时用 `MapCustomStyleOptions`，**本地文件优先**（`options.localCustomStylePath(path)`），否则在线 ID（`options.customStyleId(styleId)`）；`mMapView.setMapCustomStyle(options, callback)` + `setMapCustomStyleEnable(true)`。加载失败 toast「夜间样式加载失败，将使用标准地图」并保留标准图（不黑屏）。
- 样式 ID / 本地文件路径可在设置页随时更换；`onResume()` 检测当前选中夜间 chip 且 ID 或路径有变则自动重新加载，无需重启 App。
- 本地 .sty 文件：设置页 `setting_night_style_file` 单击选文件（Activity Result API，系统临时授权，无需存储权限），复制到 `getFilesDir()/night_style_local.sty`，路径存 SP；`setting_night_style_file_clear` 单击清除。

---

## 8. 百度 AK / SHA1（配置参考）

- 包名：`com.zcshou.gogogo`
- SHA1（keystore 实测，debug/release 同一份 `D:\GoGoGo\keystore\GoGoGo.jks`）：`32:2F:E6:05:6C:2F:11:6D:CD:ED:AC:FF:23:02:5A:29:68:FD:45:D2`
- 安全码：`SHA1;包名`
- 百度控制台选"支持 Android 地图SDK >= 7.4.1"（当前 SDK 7.6.5）。
- Web 服务逆地理编码接口需单独开通 Web 服务权限（见 §4），与地图 SDK 权限是两回事。

---
