package io.github.aeroloc.xposed.ui.screens

import io.github.aeroloc.xposed.ui.components.*

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.aeroloc.xposed.BuildConfig
import io.github.aeroloc.xposed.data.AeroLocRepository
import io.github.aeroloc.xposed.hook.HookConfigSnapshot
import io.github.aeroloc.xposed.model.SearchProvider
import io.github.aeroloc.xposed.ui.components.M3Card
import io.github.aeroloc.xposed.ui.components.SelectionDropdown
import io.github.aeroloc.xposed.ui.theme.AtmosphericTokens
import io.github.aeroloc.xposed.ui.theme.LocalAeroLocDarkTheme
import io.github.aeroloc.xposed.ui.theme.TabularCompactStyle

private const val PHONE_SERVICE_PACKAGE = "com.android.phone"

private data class PixelCameraVersionInfo(
    val versionName: String?,
    val versionCode: Long?
) {
    val isKnownVersion: Boolean
        get() = versionCode == HookConfigSnapshot.PIXEL_CAMERA_VERSION_CODE
}

@Suppress("DEPRECATION")
private fun readPixelCameraVersion(context: Context): PixelCameraVersionInfo {
    return runCatching {
        val packageInfo = context.packageManager.getPackageInfo(HookConfigSnapshot.PIXEL_CAMERA_PACKAGE, 0)
        PixelCameraVersionInfo(packageInfo.versionName, packageInfo.longVersionCode)
    }.getOrDefault(PixelCameraVersionInfo(versionName = null, versionCode = null))
}

@Composable
fun EngineScreen(
    contentPadding: PaddingValues,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val isDark = LocalAeroLocDarkTheme.current
    val pageColors = m3PageColors()
    val config by AeroLocRepository.config.collectAsState()
    val status by AeroLocRepository.engineStatus.collectAsState()
    val darkModeOverride by AeroLocRepository.darkModeOverride.collectAsState()
    val defaultSearchProvider by AeroLocRepository.defaultSearchProvider.collectAsState()
    val amapApiKey by AeroLocRepository.amapApiKey.collectAsState()
    val tencentApiKey by AeroLocRepository.tencentApiKey.collectAsState()
    val baiduApiKey by AeroLocRepository.baiduApiKey.collectAsState()
    val googleMapsApiKey by AeroLocRepository.googleMapsApiKey.collectAsState()
    val googlePlacesApiKey by AeroLocRepository.googlePlacesApiKey.collectAsState()
    val googleSharedKeyMode by AeroLocRepository.googleSharedKeyMode.collectAsState()
    val pixelCameraVersion = remember(context, config.pixelCameraRealGps) {
        if (config.pixelCameraRealGps) readPixelCameraVersion(context) else null
    }

    var amapKeyDraft by remember { mutableStateOf(amapApiKey) }
    var tencentKeyDraft by remember { mutableStateOf(tencentApiKey) }
    var baiduKeyDraft by remember { mutableStateOf(baiduApiKey) }
    var googleMapsKeyDraft by remember { mutableStateOf(googleMapsApiKey) }
    var googlePlacesKeyDraft by remember { mutableStateOf(googlePlacesApiKey) }
    var showWifiConsent by rememberSaveable { mutableStateOf(false) }
    var mapTab by rememberSaveable { mutableStateOf(0) }
    var expandedDomesticProvider by rememberSaveable {
        mutableStateOf<String?>(defaultSearchProvider.takeUnless { it == SearchProvider.GOOGLE }?.id ?: "amap")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .m3VerticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
// 1. Live XposedService API 102 Engine Hero Card
        M3Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            elevated = true,
            contentPadding = 18.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                M3StatusChip(
                    text = if (status.connected) "XposedService API ${status.apiVersion}" else "模块未激活",
                    dotColor = when {
                        !status.connected -> AtmosphericTokens.statusError(isDark)
                        status.systemWarning != null || !status.syncHealthy -> AtmosphericTokens.statusWarning(isDark)
                        else -> AtmosphericTokens.statusSuccess(isDark)
                    }
                )
                Text(
                    text = "SELinux ${status.selinuxStatus}",
                    style = TabularCompactStyle,
                    color = if (status.selinuxStatus.startsWith("Enforcing")) {
                        AtmosphericTokens.statusSuccess(isDark)
                    } else {
                        AtmosphericTokens.statusWarning(isDark)
                    }
                )
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = if (status.connected) {
                    "${status.frameworkName} ${status.frameworkVersion} (${status.frameworkVersionCode})"
                } else {
                    "请在 LSPosed 管理器中启用 AegisLoc 并勾选系统框架 (system)"
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · 远程配置 " +
                    if (status.connected && status.hasRemoteCap && status.syncHealthy) "就绪" else "未就绪",
                style = TabularCompactStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            status.systemWarning?.let { warning ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = warning,
                    style = MaterialTheme.typography.bodySmall,
                    color = AtmosphericTokens.statusWarning(isDark)
                )
            }
            status.lastHotReloadMessage?.let { msg ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "最近热重载: $msg",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (!status.syncHealthy || status.lastSyncError != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "配置同步异常: ${status.lastSyncError ?: "远程通道不可用"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = AtmosphericTokens.statusError(isDark)
                )
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!status.connected) {
                    M3Button(
                        modifier = Modifier.weight(1f),
                        style = M3ButtonStyle.Primary,
                        onClick = {
                            AeroLocRepository.retryServiceRegistration()
                            onShowMessage("已重试连接 XposedService")
                        }
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("重试连接服务", maxLines = 1)
                    }
                } else {
                    M3Button(
                        modifier = Modifier.weight(1f),
                        style = M3ButtonStyle.Primary,
                        enabled = status.runningTargets.isNotEmpty(),
                        onClick = {
                            AeroLocRepository.triggerHotReloadAll { msg ->
                                onShowMessage(msg)
                            }
                        }
                    ) {
                        Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("全部热重载", maxLines = 1)
                    }
                }

                IconButton(
                    onClick = {
                        if (!status.connected) {
                            AeroLocRepository.retryServiceRegistration()
                        } else {
                            AeroLocRepository.refreshEngineStatus()
                        }
                        onShowMessage("已刷新引擎与进程状态")
                    }
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新", modifier = Modifier.size(18.dp))
                }
            }
        }

        // 2. Live Hooked Targets (getRunningTargets)
        M3SectionHeading(
            title = "运行目标",
            supportingText = "先确认框架进程在线，再执行热重载"
        )
        M3Group(
            title = "已挂载进程 (${status.runningTargets.size})",
            colors = pageColors
        ) {
            if (status.runningTargets.isEmpty()) {
                M3Item(
                    title = { Text("暂无活跃的框架进程", color = pageColors.summary) },
                    summary = {
                        Text(
                            "定位需要系统框架进程，电话服务 com.android.phone 仅用于基站功能。",
                            color = pageColors.summary
                        )
                    }
                )
            } else {
                status.runningTargets.forEachIndexed { idx, target ->
                    M3Item(
                        leading = { Icon(Icons.Filled.Memory, contentDescription = null) },
                leadingCenterVertically = true,
                        title = {
                            Text(
                                text = target.processName,
                                color = pageColors.title,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        },
                        summary = {
                            Text(
                                text = "${target.stateName} · v${target.loadedVersionCode} · PID ${target.pid}",
                                color = pageColors.summary,
                                style = TabularCompactStyle
                            )
                        },
                        trailing = {
                            M3Button(
                                style = M3ButtonStyle.Secondary,
                                onClick = {
                                    AeroLocRepository.triggerHotReload(target) { msg ->
                                        onShowMessage(msg)
                                    }
                                }
                            ) {
                                Text("热重载", maxLines = 1)
                            }
                        }
                    )
                    if (idx < status.runningTargets.lastIndex) M3Divider()
                }
            }
        }

        // 3. System-Level Anti-Correction Switches
        M3SectionHeading(
            title = "系统能力",
            supportingText = "按需开启反纠偏能力，保持默认设置也能正常运行"
        )
        M3Group(
            title = "反纠偏策略",
            footer = "仅在系统层按调用方包名过滤，不注入目标应用。",
            colors = pageColors
        ) {
            M3Item(
                leading = { Icon(Icons.Filled.CellTower, contentDescription = null) },
                leadingCenterVertically = true,
                title = { Text("基站定位反纠偏", color = pageColors.title) },
                summary = {
                    Text(
                        "拦截基站广播。需要在 LSPosed 中勾选 Phone Service",
                        color = pageColors.summary
                    )
                },
                trailing = {
                    M3Switch(
                        checked = config.blockCellInfo,
                        onCheckedChange = { checked ->
                            AeroLocRepository.updateConfig { it.copy(blockCellInfo = checked) }
                            if (checked) {
                                onShowMessage("正在请求 LSPosed 激活 Phone Service 的作用域")
                                AeroLocRepository.requestAppScope(PHONE_SERVICE_PACKAGE) { result ->
                                    onShowMessage(result.message)
                                }
                            } else {
                                onShowMessage("正在请求 LSPosed 移除 Phone Service 的作用域")
                                AeroLocRepository.removeAppScope(PHONE_SERVICE_PACKAGE) { result ->
                                    onShowMessage(result.message)
                                }
                            }
                        }
                    )
                }
            )
            M3Divider()
            M3Item(
                leading = { Icon(Icons.Filled.Wifi, contentDescription = null) },
                leadingCenterVertically = true,
                title = { Text("Wi-Fi 扫描与连接过滤", color = pageColors.title) },
                summary = {
                    Text(
                        "隐藏真实 BSSID/SSID，同时保持扫描结果和已连接状态，避免打卡应用判定网络不可用",
                        color = pageColors.summary
                    )
                },
                trailing = {
                    M3Switch(
                        checked = config.blockWifiScan,
                        onCheckedChange = { checked ->
                            AeroLocRepository.updateConfig { it.copy(blockWifiScan = checked) }
                        }
                    )
                }
            )
            M3Divider()
            M3Item(
                leading = { Icon(Icons.Filled.SatelliteAlt, contentDescription = null) },
                leadingCenterVertically = true,
                title = { Text("GNSS / NMEA 过滤", color = pageColors.title) },
                summary = {
                    Text(
                        "过滤含坐标的 NMEA 与原始测量值，保留卫星状态以免定位被判定为无信号",
                        color = pageColors.summary
                    )
                },
                trailing = {
                    M3Switch(
                        checked = config.blockNmea,
                        onCheckedChange = { checked ->
                            AeroLocRepository.updateConfig { it.copy(blockNmea = checked) }
                        }
                    )
                }
            )
            M3Divider()
            M3Item(
                leading = { Icon(Icons.Filled.GpsFixed, contentDescription = null) },
                leadingCenterVertically = true,
                title = { Text("拟真 GNSS 微扰动", color = pageColors.title) },
                summary = {
                    Text(
                        "叠加 ±1.5m 自然漂移，避免坐标完全静止触发风控",
                        color = pageColors.summary
                    )
                },
                trailing = {
                    M3Switch(
                        checked = config.jitterEnabled,
                        onCheckedChange = { checked ->
                            AeroLocRepository.updateConfig { it.copy(jitterEnabled = checked) }
                        }
                    )
                }
            )
            M3Divider()
            M3Item(
                leading = { Icon(Icons.Filled.Public, contentDescription = null) },
                leadingCenterVertically = true,
                title = { Text("融合定位穿透 (GMS / 系统 NLP)", color = pageColors.title) },
                summary = {
                    Text(
                        "同步伪装 GMS 与系统网络定位数据",
                        color = pageColors.summary
                    )
                },
                trailing = {
                    M3Switch(
                        checked = config.spoofSystemNlp,
                        onCheckedChange = { checked ->
                            AeroLocRepository.updateConfig { it.copy(spoofSystemNlp = checked) }
                        }
                    )
                }
            )
            M3Divider()
            M3Item(
                leading = { Icon(Icons.Filled.PhotoCamera, contentDescription = null) },
                leadingCenterVertically = true,
                title = { Text("Pixel 相机使用真实定位", color = pageColors.title) },
                summary = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "需要在 LSPosed 中勾选 Pixel 相机",
                            color = pageColors.summary
                        )
                        if (config.pixelCameraRealGps) {
                            val versionColor = if (pixelCameraVersion?.isKnownVersion == true) {
                                AtmosphericTokens.statusSuccess(isDark)
                            } else {
                                AtmosphericTokens.statusWarning(isDark)
                            }
                            val versionSummary = when {
                                pixelCameraVersion == null -> "未检测到 Pixel Camera [兼容性未知]"
                                pixelCameraVersion.isKnownVersion -> {
                                    "${pixelCameraVersion.versionName ?: "版本号未知"}（versionCode ${pixelCameraVersion.versionCode}）"
                                }
                                pixelCameraVersion.versionName.isNullOrBlank() -> {
                                    "版本号未知 [兼容性未知]"
                                }
                                else -> {
                                    "${pixelCameraVersion.versionName}（versionCode ${pixelCameraVersion.versionCode ?: "未知"}）[兼容性未知]"
                                }
                            }
                            Text(
                                "当前版本 $versionSummary",
                                color = versionColor,
                                style = TabularCompactStyle
                            )
                        }
                    }
                },
                trailing = {
                    M3Switch(
                        checked = config.pixelCameraRealGps,
                        onCheckedChange = { checked ->
                            AeroLocRepository.updateConfig { it.copy(pixelCameraRealGps = checked) }
                        }
                    )
                }
            )
            if (config.pixelCameraRealGps) {
                M3Divider()
                M3Item(
                    leading = { Icon(Icons.Filled.Wifi, contentDescription = null) },
                    leadingCenterVertically = true,
                    title = { Text("Wi-Fi 辅助定位", color = pageColors.title) },
                    summary = {
                        Text(
                            "在室内和室外查询 BeaconDB。误差半径在 100 米以内的 Wi-Fi 估算可用于照片。",
                            color = pageColors.summary
                        )
                    },
                    trailing = {
                        M3Switch(
                            checked = config.pixelCameraWifiAssist,
                            onCheckedChange = { checked ->
                                if (checked) {
                                    showWifiConsent = true
                                } else {
                                    AeroLocRepository.updateConfig { it.copy(pixelCameraWifiAssist = false) }
                                }
                            }
                        )
                    }
                )
            }
        }

        // 4. Map and search providers. The tabs and expandable rows keep the
        // common setup visible while moving credentials out of the main flow.
        val googleConfigured = googleMapsApiKey.isNotBlank() || googlePlacesApiKey.isNotBlank()
        val configuredMapProviderCount = listOf(
            amapApiKey,
            tencentApiKey,
            baiduApiKey,
            if (googleConfigured) "configured" else ""
        ).count { it.isNotBlank() }
        val mapsReady = if (googleSharedKeyMode) {
            googleMapsApiKey.isNotBlank() || googlePlacesApiKey.isNotBlank()
        } else {
            googleMapsApiKey.isNotBlank()
        }
        val placesReady = if (googleSharedKeyMode) mapsReady else googlePlacesApiKey.isNotBlank()

        M3SectionHeading(
            title = "地图与搜索",
            supportingText = "选择默认搜索源，按需展开对应服务的 Key 配置"
        )
        M3Group(
            title = "服务配置",
            footer = "Key 仅保存在本机。未配置的服务会自动回退到其他可用搜索源。",
            colors = pageColors
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SelectionDropdown(
                    modifier = Modifier.fillMaxWidth(),
                    title = "默认地点搜索",
                    options = SearchProvider.entries.toList(),
                    selected = defaultSearchProvider,
                    optionLabel = { it.label },
                    onSelect = { AeroLocRepository.setDefaultSearchProvider(it) }
                )
                Text(
                    text = "已配置 $configuredMapProviderCount / 4 个地点服务",
                    style = MaterialTheme.typography.labelMedium,
                    color = pageColors.summary
                )
            }
            M3Divider()
            M3SegmentedControl(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                labels = listOf("国内服务", "Google 服务"),
                selectedIndex = mapTab,
                onSelected = { mapTab = it }
            )
            M3Divider()

            if (mapTab == 0) {
                MapProviderRow(
                    title = "高德地图",
                    summary = if (amapApiKey.isBlank()) "未配置" else "已配置",
                    expanded = expandedDomesticProvider == "amap",
                    onClick = {
                        expandedDomesticProvider = if (expandedDomesticProvider == "amap") null else "amap"
                    }
                ) {
                    M3TextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = amapKeyDraft,
                        onValueChange = { value ->
                            amapKeyDraft = value
                            AeroLocRepository.setAmapApiKey(value)
                        },
                        title = "高德地图 Key",
                        placeholder = "高德 WebService Key",
                        maxLines = 1
                    )
                }
                M3Divider()
                MapProviderRow(
                    title = "腾讯地图",
                    summary = if (tencentApiKey.isBlank()) "未配置" else "已配置",
                    expanded = expandedDomesticProvider == "tencent",
                    onClick = {
                        expandedDomesticProvider = if (expandedDomesticProvider == "tencent") null else "tencent"
                    }
                ) {
                    M3TextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = tencentKeyDraft,
                        onValueChange = { value ->
                            tencentKeyDraft = value
                            AeroLocRepository.setTencentApiKey(value)
                        },
                        title = "腾讯地图 Key",
                        placeholder = "腾讯位置服务 WebService Key",
                        maxLines = 1
                    )
                }
                M3Divider()
                MapProviderRow(
                    title = "百度地图",
                    summary = if (baiduApiKey.isBlank()) "未配置" else "已配置",
                    expanded = expandedDomesticProvider == "baidu",
                    onClick = {
                        expandedDomesticProvider = if (expandedDomesticProvider == "baidu") null else "baidu"
                    }
                ) {
                    M3TextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = baiduKeyDraft,
                        onValueChange = { value ->
                            baiduKeyDraft = value
                            AeroLocRepository.setBaiduApiKey(value)
                        },
                        title = "百度地图 Key",
                        placeholder = "百度地图服务端 WebService AK",
                        maxLines = 1
                    )
                }
            } else {
                MapProviderRow(
                    title = "Google Maps / Places",
                    summary = when {
                        mapsReady && placesReady -> "Maps 与 Places 均已配置"
                        googleConfigured -> "部分配置 · 点击展开"
                        else -> "未配置 · 点击展开"
                    },
                    expanded = expandedDomesticProvider == "google",
                    onClick = {
                        expandedDomesticProvider = if (expandedDomesticProvider == "google") null else "google"
                    }
                ) {
                    M3Item(
                        title = { Text("共用同一个 Google Key", color = pageColors.title) },
                        summary = {
                            Text(
                                "开启后 Google Places 使用 Google Maps Key",
                                color = pageColors.summary
                            )
                        },
                        trailing = {
                            M3Switch(
                                checked = googleSharedKeyMode,
                                onCheckedChange = { enabled ->
                                    AeroLocRepository.setGoogleSharedKeyMode(enabled)
                                }
                            )
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    M3TextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = googleMapsKeyDraft,
                        onValueChange = { value -> googleMapsKeyDraft = value },
                        title = "Google Maps Key",
                        placeholder = "用于 Google Map Tiles",
                        maxLines = 1
                    )
                    Spacer(Modifier.height(8.dp))
                    M3TextField(
                        modifier = Modifier.fillMaxWidth(),
                        value = if (googleSharedKeyMode) {
                            googleMapsKeyDraft.ifBlank { googlePlacesKeyDraft }
                        } else {
                            googlePlacesKeyDraft
                        },
                        onValueChange = { value ->
                            if (googleSharedKeyMode) {
                                googleMapsKeyDraft = value
                            } else {
                                googlePlacesKeyDraft = value
                            }
                        },
                        title = "Google Places Key",
                        placeholder = "用于 Places Text Search",
                        maxLines = 1,
                        enabled = !googleSharedKeyMode
                    )
                    if (googleSharedKeyMode) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "共用模式下两个服务都使用上面的 Google Maps Key",
                            style = MaterialTheme.typography.bodySmall,
                            color = pageColors.summary
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        M3Button(
                            modifier = Modifier.weight(1f),
                            style = M3ButtonStyle.Primary,
                            onClick = {
                                AeroLocRepository.setGoogleMapsApiKey(googleMapsKeyDraft)
                                AeroLocRepository.setGooglePlacesApiKey(googlePlacesKeyDraft)
                                onShowMessage("Google Maps / Places Key 已保存")
                            }
                        ) {
                            Text("保存")
                        }
                        M3Button(
                            modifier = Modifier.weight(1f),
                            style = M3ButtonStyle.Secondary,
                            onClick = {
                                googleMapsKeyDraft = ""
                                googlePlacesKeyDraft = ""
                                AeroLocRepository.setGoogleMapsApiKey("")
                                AeroLocRepository.setGooglePlacesApiKey("")
                                onShowMessage("Google Maps / Places Key 已清除")
                            }
                        ) {
                            Text("清除")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Google Maps: ${if (mapsReady) "已配置" else "未配置"} · Google Places: ${if (placesReady) "已配置" else "未配置"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = pageColors.summary
                    )
                }
            }
        }

        // 6. Appearance Theme Override
        M3Group(
            title = "界面外观",
            colors = pageColors
        ) {
            val selectedIdx = when (darkModeOverride) {
                0 -> 1
                1 -> 2
                else -> 0
            }
            M3SegmentedControl(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                labels = listOf("跟随系统", "浅色", "深色"),
                selectedIndex = selectedIdx,
                onSelected = { idx ->
                    val mode = when (idx) {
                        1 -> 0
                        2 -> 1
                        else -> -1
                    }
                    AeroLocRepository.setDarkModeOverride(mode)
                }
            )
        }

        // 7. Active Scope Only
        M3Group(
            title = "生效作用域",
            colors = pageColors
        ) {
            M3Item(
                title = { Text("当前生效作用域", color = pageColors.title) },
                summary = {
                    Text(
                        text = if (status.scope.isEmpty()) "未获取到作用域" else status.scope.joinToString(", "),
                        style = TabularCompactStyle,
                        color = pageColors.summary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }

    M3Dialog(
        visible = showWifiConsent,
        onDismissRequest = { showWifiConsent = false },
        title = "启用 Wi-Fi 辅助定位",
        message = "相机在前台且开启保存位置信息时，AegisLoc 会将附近 Wi-Fi 接入点的标识和信号强度发送给 BeaconDB，以估算室内或室外的位置。",
        confirmAction = M3DialogAction(
            text = "同意并启用",
            onClick = {
                AeroLocRepository.updateConfig { it.copy(pixelCameraWifiAssist = it.pixelCameraRealGps) }
                showWifiConsent = false
            }
        ),
        dismissAction = M3DialogAction(text = "取消", onClick = { showWifiConsent = false })
    )
}

@Composable
private fun MapProviderRow(
    title: String,
    summary: String,
    expanded: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    M3Item(
        title = {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )
        },
        summary = {
            Text(
                text = summary,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailing = {
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "收起" else "展开",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        onClick = onClick
    )
    if (expanded) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            content()
        }
    }
}
