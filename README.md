# AeroLoc

<p align="center">
<b>基于 libxposed API 102 的系统级虚拟定位模块</b><br/>
零注入目标应用 · 不修改 SELinux · 原生 Material 3 Expressive 界面
</p>

<p align="center">
<img src="https://img.shields.io/badge/Android-12%20--%2017%20(API%2031--37)-3DDC84?logo=android&logoColor=white" alt="Android"/>
<img src="https://img.shields.io/badge/libxposed-API%20102-007AFF" alt="libxposed API 102"/>
<img src="https://img.shields.io/badge/SELinux-Enforcing-007AFF" alt="SELinux Enforcing"/>
<img src="https://img.shields.io/badge/Kotlin-2.4.20-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin"/>
<img src="https://img.shields.io/badge/UI-Material%203%20Expressive-6750A4" alt="Material 3 Expressive"/>
</p>

**AeroLoc** 是一款专为现代 **libxposed API 102** 打造的 Android 框架层虚拟定位模块。常规定位拦截与反纠偏在 `system_server` 与 `com.android.phone` 中完成，支持按应用分流、独立坐标覆盖、悬浮摇杆、轨迹模拟和热重载。最重要的是承诺免费，无任何付费选项😋😋
我们可能会删库跑路，但是绝对不会变质😋

## 核心特性

* **系统框架层分应用定位**

  * 常规虚拟定位使用 `system`（系统框架 `system_server`）与 `com.android.phone`（电话服务）作用域。

  * 基于 `CallerIdentity` 与 `Binder.getCallingUid()` 在系统服务侧实现精细的 **Per-App 分应用伪装** 与 **单应用独立坐标覆盖**。
 

* **全链路系统级定位拦截**

  * 覆盖 `LocationProviderManager` / `LocationManagerService` 的 `getLastLocation`、`getCurrentLocation`、`onReportLocation`、`acceptLocationChange` 以及最终出站总闸 `LocationTransport.deliverOnLocationChanged`。

  * 内置 `FixPusher` 主动推帧机制，支持注册后首帧秒推与持续 1 Hz 补偿推送，解决室内无真实 GPS 信号或原地静止被系统过滤器丢弃的问题。

* **多维度反纠偏与融合定位穿透**

  * **基站反纠偏**：拦截基站位置权限校验。

  * **Wi-Fi 防定位**：动态追踪 Android 11+ APEX 独立 ClassLoader 下的 `WifiServiceImpl`，拦截并抹除真实 BSSID/SSID。

  * **GNSS 原始数据过滤**：过滤目标应用的回调，避免真实星历与伪造坐标冲突。

  * **融合定位穿透（GMS / 系统 NLP）**：可选同步伪装 GMS 与 OEM 系统网络定位服务（如 `com.google.android.gms`、`com.oplus.location`、`com.amap.android.location` 等），在不 Hook 目标应用的前提下阻断融合定位旁路。

* **实时移动模拟与自由选点**

  * **免费交互式地图**：纯 Jetpack Compose 原生 GPU `Canvas` 瓦片渲染引擎（支持跨页共享缓存、离线网格兜底、1:1 地图与下拉图源切换：高德 GCJ-02 / 腾讯 GCJ-02 / 百度 BD-09 / OpenStreetMap）、WGS-84 与 GCJ-02 / BD-09 自动纠偏转换；搜索支持高德、腾讯、百度 WebService（在「引擎」页填写自定义 Key 后启用）及免费的 OpenStreetMap Nominatim（未填写任何 Key 时自动回退，客户端自动限速 ≤1 req/s）。

  * **Google Maps Platform（可选）**：选择 Google Roadmap 图源时使用 Map Tiles API，地点搜索使用 Places SDK for Android（New）的 Text Search。Google 返回的坐标按 WGS-84 使用，不经过国内坐标系转换。Google 瓦片只保留在内存中，并显示 Google 要求的 Logo 与动态归因信息。

  * **悬浮摇杆**：支持透明度与尺寸调节、折叠胶囊态，实时调节移动方向、速度与朝向。

  * **轨迹模拟**：支持多航点规划、步行/跑步/骑行/驾车速度预设，以及单次、循环、往返三种模式，与摇杆共享移动仲裁器避免并发写冲突。

  * **支持自定义地图提供商**

## 环境要求

* **系统版本**：Android 12 – Android 17（`minSdk 31`, `targetSdk 37`）

* **框架要求**：支持 **libxposed API 102** 的现代 Xposed 框架（如支持 API 102 的 LSPosed / Vector 等）

* **SELinux**：保持默认 `Enforcing` 即可

## 安装与使用

1. 下载并安装最新 Release APK。

2. 打开 Xposed 管理器，启用 **AeroLoc**。

3. **配置作用域**：

   * 勾选 **系统框架 (`system`)** 

   * 「引擎」页开启「基站定位反纠偏」时，AeroLoc 会请求 LSPosed 添加 **电话服务 (`com.android.phone`)** 作用域；关闭开关时会请求移除该作用域。也可以在 LSPosed 中手动勾选或移除。

   * 如需让 Pixel 相机保存真实位置，额外勾选 **Pixel 相机 (`com.google.android.GoogleCamera`)**。在 AeroLoc 的「引擎」页开启「Pixel 相机使用真实定位」，再强行停止并重新打开相机。开关启用后，页面会显示当前 Camera 版本和兼容性状态，未匹配版本也会尝试使用定向修复。
   * 可在同一页开启「Wi-Fi 辅助定位」。相机在前台且开启「保存位置信息」时，AeroLoc 会在室内和室外向 BeaconDB 查询附近 Wi-Fi 接入点的标识和信号强度。仅采用误差半径在 100 米以内的 Wi-Fi 结果。有卫星坐标时，只有两种位置相符且 Wi-Fi 的误差半径至少小 20% 才会切换到 Wi-Fi。两种来源都不可用时照片留空。 [BeaconDB 隐私说明](https://beacondb.net/privacy/)

4. 首次启用后**重启设备**（后续升级可热重载，无需重启）。

5. 打开 AeroLoc：

   * 在 **定位** 页点选或输入目标坐标并开启总开关；

   * 在 **应用** 页勾选需要伪装的目标应用（可点击设置独立坐标）；

   * 在 **轨迹** 页规划路线，在 **引擎** 页查看实时进程状态、执行热重载、开关基站 / Wi-Fi / GNSS / 融合定位穿透等系统级反纠偏开关，并设置默认搜索源与高德 / 腾讯 / 百度地图 Key（Key 仅保存在本机）。

   * 如需使用 Google Maps Platform，在 Google Cloud 项目中启用 **Map Tiles API** 和 **Places API（New）**，并在「引擎」页填写 Google 地图 Key 与 Google Places Key。两个字段可以分别填写，也可以启用共用 Key。请求需要 Google Cloud 结算账号，Key 不随 APK 打包，AeroLoc 不会将其上传或写入配置导出。

   * 建议为 Map Tiles API Key 限制到 Map Tiles API，并为 Places Key 使用 Android 应用限制（包名 `io.github.tomorisuki2333.fakelocation` 与签名证书 SHA-1）。Google 图源必须保留 SDK 返回的动态归因和 Google Maps Logo，Google 瓦片不用于离线下载或长期缓存。设备需要可用的 Google Play services 才能使用 Places SDK。


## 从源码构建

项目内置 Gradle Wrapper，仓库中不包含任何签名密钥。

### 调试版与单元测试

```
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

### 正式版签名构建

通过环境变量传入签名信息（推荐用于本地与 CI）：

```
export AEROLOC_KEYSTORE_PATH=/path/to/release.jks
export AEROLOC_KEYSTORE_PASSWORD='your-store-password'
export AEROLOC_KEY_ALIAS='your-key-alias'
export AEROLOC_KEY_PASSWORD='your-key-password'

./gradlew :app:assembleRelease
```

或在项目根目录创建本地 `keystore.properties`（已被 `.gitignore` 忽略）：

```
storeFile=/path/to/release.jks
storePassword=your-store-password
keyAlias=your-key-alias
keyPassword=your-key-password
```

## 权限说明

* `QUERY_ALL_PACKAGES`：仅在本地「应用」页列出已安装应用以便选择目标包名与独立坐标，不会上传任何应用列表或位置数据。

* `SYSTEM_ALERT_WINDOW` / `FOREGROUND_SERVICE_SPECIAL_USE` / `POST_NOTIFICATIONS`：仅在手动开启悬浮摇杆时使用。

* `INTERNET` / `ACCESS_NETWORK_STATE`：仅用于地图选点器加载高德 / 腾讯 / 百度 / OpenStreetMap / Google Roadmap 瓦片及高德 / 腾讯 / 百度 / Nominatim / Google Places 地点搜索。Google Places 还需要设备上的 Google Play services。

* `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`：仅在手动点击地图下方「真实位置」按钮时单次读取本机真实位置，不上传个人信息

## 致谢与合规声明

* [libxposed/api](https://github.com/libxposed/api) & [libxposed/service](https://github.com/libxposed/service) — 现代 Xposed API 102 与热重载基础设施


* [Google Maps Platform](https://developers.google.com/maps) — 可选的 Map Tiles API Roadmap 图源与 Places SDK for Android（New）地点搜索。Google 服务按其服务条款、归因要求和计费规则使用。


* OpenStreetMap / 高德地图瓦片 / 腾讯地图瓦片 / 百度地图瓦片 / Nominatim / 高德、腾讯与百度 WebService 搜索

> **免责声明**：本项目仅供学习研究 Android 系统定位架构、LSPosed/libxposed API 102 开发与地理信息应用测试使用，请遵守当地法律法规及服务条款，切勿用于任何违规用途。
