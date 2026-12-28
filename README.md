<p align="center">
  <img src="app/src/main/res/drawable-nodpi/ic_launcher_photo.webp" alt="AegisLoc Logo" width="180"/>
</p>

<h1 align="center">AegisLoc</h1>

<p align="center">
  让 GMS 被虚拟定位后，依赖它的应用仍然能够拿到一致的位置
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-12--17-3DDC84?logo=android&logoColor=white" alt="Android 12--17"/>
  <img src="https://img.shields.io/badge/libxposed-API%20102-007AFF" alt="libxposed API 102"/>
  <img src="https://img.shields.io/badge/license-GPL--3.0-2F5D50" alt="GPL-3.0 license"/>
</p>

<p align="center">
  <a href="https://github.com/Masterain98/AegisLoc/releases">下载</a> ·
  <a href="https://github.com/Masterain98/AegisLoc/issues">反馈问题</a> ·
  <a href="https://github.com/Tomorisuki2333/AeroLoc">上游项目</a>
</p>

AegisLoc 是一个基于 [AeroLoc](https://github.com/Tomorisuki2333/AeroLoc) 修改而来，运行在 Android 框架层的虚拟定位模块，面向支持 libxposed API 102 的 Xposed 框架。它不需要修改目标应用 APK，SELinux 也可以保持 Enforcing。

固定位置、应用分流、地图选点、悬浮摇杆和路线模拟构成了 AegisLoc 的基础能力。项目重点放在 GMS 透传上，也就是在 `com.google.android.gms` 已经使用虚拟位置的情况下，让依赖 GMS 定位服务的应用继续获得有效、连续、与当前虚拟位置一致的结果。

## 功能

- **GMS 透传**。将 `com.google.android.gms` 设为虚拟定位目标后，依赖 Fused Location Provider 的应用仍然可以通过自己的调用方式拿到虚拟位置。应用本身不需要修改，也不需要额外接入 AegisLoc 的接口。

- **按应用分流**。可以给多个应用使用同一个基础位置，也可以给某个应用设置独立坐标。需要保留 GMS 定位链路的应用，可以单独启用「GMS 透传」。

- **系统级定位过滤**。按需过滤基站、Wi-Fi 扫描、GNSS / NMEA 和系统网络定位，减少真实位置回写。基站过滤使用 `com.android.phone` 作用域。

- **固定位置和移动模拟**。支持地图点选、精确输入、收藏地点、悬浮摇杆和路线模拟。路线可以设置多个航点，使用步行、跑步、骑行或驾车速度，并选择单次、循环或往返模式。

- **地图和搜索**。地图选点支持高德 GCJ-02、腾讯 GCJ-02、百度 BD-09、OpenStreetMap 和 Google Maps Roadmap。搜索支持高德、腾讯、百度 WebService、OpenStreetMap Nominatim 和 Google Places SDK（New）。

- **Pixel 相机真实位置**。可以让 Pixel 相机继续使用真实 GPS，避免照片元数据写入虚拟坐标。开启 Wi-Fi 辅助定位后，还可以向 [BeaconDB](https://beacondb.net/) 查询附近 Wi-Fi 接入点的位置估算。

## 开始使用

1. 从 [Releases](https://github.com/Masterain98/AegisLoc/releases) 下载并安装 APK。
2. 在支持 libxposed API 102 的管理器中启用 AegisLoc，并勾选系统框架作用域。常见名称是 `system`、`system_server` 或 `android`。
3. 首次启用后重启设备。打开 AegisLoc，在「定位」页选择一个位置并开启虚拟定位。
4. 在「应用」页把 `com.google.android.gms` 设为「虚拟定位」。需要依赖 GMS 定位的应用设为「GMS 透传」，然后强行停止并重新打开应用。
5. 修改作用域或配置后，可以在「引擎」页热重载已经加载的进程。

应用需要单独的位置时，可以直接编辑应用卡片中的独立坐标。电话服务、GMS、目标应用和 Pixel 相机都是可选作用域，支持动态作用域的框架会在设置时请求授权。

## Google Maps Platform

Google 图源和地点搜索是可选功能。使用 Google Maps Roadmap 时，在 Google Cloud 项目中启用 **Map Tiles API**。使用地点搜索时，再启用 **Places API（New）**，然后在 AegisLoc「引擎」页填写 Google Maps Key 和 Google Places Key。

Google Key 由用户在运行时输入，不会打包进 APK，也不会写入导出的模块配置。Google 瓦片只保留在内存中，页面会显示 Google 要求的 Logo 和动态归因。Android 应用限制使用的包名是 `dev.masterain.aegisloc`。

## 兼容性

- Android 12 至 Android 17，API 31 至 API 37
- 支持 libxposed API 102 的现代 Xposed 框架
- 系统框架作用域
- SELinux Enforcing

地图搜索和在线图源需要网络连接。开启基站过滤时，还需要 `com.android.phone` 作用域。

如果 GMS 依赖应用没有位置，先确认 `com.google.android.gms` 已设为「虚拟定位」，目标应用已设为「GMS 透传」，再强行停止应用并重新打开。基站过滤没有生效时，请检查 `com.android.phone` 作用域。

## 从源码构建

项目内置 Gradle Wrapper。调试版和单元测试可以这样运行。

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

Windows PowerShell：

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

正式版签名构建可以通过环境变量传入签名信息。构建脚本继续使用原有的 `AEROLOC_*` 变量名，以兼容已有的本地和 CI 配置。

```bash
export AEROLOC_KEYSTORE_PATH=/path/to/release.jks
export AEROLOC_KEYSTORE_PASSWORD='your-store-password'
export AEROLOC_KEY_ALIAS='your-key-alias'
export AEROLOC_KEY_PASSWORD='your-key-password'

./gradlew :app:assembleRelease
```

## 从 AeroLoc 迁移

AegisLoc 使用新的 Android `applicationId` `dev.masterain.aegisloc`。旧版 `io.github.tomorisuki2333.fakelocation` 的安装无法直接覆盖升级，Android 会把它们视为两个应用。

## 上游与许可证

AegisLoc 起源于 [Tomorisuki2333/AeroLoc](https://github.com/Tomorisuki2333/AeroLoc)，保留适用的上游版权和许可证要求。当前仓库独立维护功能、版本、问题列表和发布节奏。

AegisLoc 使用 GNU General Public License v3.0，详见 [LICENSE](LICENSE)。第三方组件和服务说明见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。配置、收藏地点和轨迹保存在设备本地，地图、地点搜索和可选 BeaconDB 查询会按照用户启用的服务向对应网络服务发起请求。
