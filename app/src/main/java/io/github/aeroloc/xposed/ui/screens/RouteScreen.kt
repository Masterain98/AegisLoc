package io.github.aeroloc.xposed.ui.screens

import io.github.aeroloc.xposed.ui.components.*

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.aeroloc.xposed.data.AeroLocRepository
import io.github.aeroloc.xposed.engine.RouteSimulator
import io.github.aeroloc.xposed.model.LoopMode
import io.github.aeroloc.xposed.model.SpeedPreset
import io.github.aeroloc.xposed.model.TileProvider
import io.github.aeroloc.xposed.ui.components.M3Card
import io.github.aeroloc.xposed.ui.components.MapPickerWebView
import io.github.aeroloc.xposed.ui.components.SelectionDropdown
import io.github.aeroloc.xposed.ui.theme.AtmosphericTokens
import io.github.aeroloc.xposed.ui.theme.LocalAeroLocDarkTheme
import io.github.aeroloc.xposed.ui.theme.TabularCompactStyle
import io.github.aeroloc.xposed.ui.theme.TabularDisplayStyle
import io.github.aeroloc.xposed.ui.theme.TabularMonoStyle
import java.util.Locale

@Composable
fun RouteScreen(
    contentPadding: PaddingValues,
    onShowMessage: (String) -> Unit
) {
    val isDark = LocalAeroLocDarkTheme.current
    val pageColors = m3PageColors()

    val config by AeroLocRepository.config.collectAsState()
    val tileProvider by AeroLocRepository.tileProvider.collectAsState()
    val configuredGoogleMapsApiKey by AeroLocRepository.googleMapsApiKey.collectAsState()
    val configuredGooglePlacesApiKey by AeroLocRepository.googlePlacesApiKey.collectAsState()
    val googleSharedKeyMode by AeroLocRepository.googleSharedKeyMode.collectAsState()
    // Collect all key inputs so shared-mode changes immediately update the map.
    val googleMapsApiKey = remember(
        configuredGoogleMapsApiKey,
        configuredGooglePlacesApiKey,
        googleSharedKeyMode
    ) { AeroLocRepository.googleMapsKey() }
    val waypoints by AeroLocRepository.waypoints.collectAsState()
    val routeSpeed by AeroLocRepository.routeSpeedMps.collectAsState()
    val loopMode by AeroLocRepository.loopMode.collectAsState()
    val routeState by RouteSimulator.state.collectAsState()
    val joystickOpacity by AeroLocRepository.joystickOpacity.collectAsState()
    val joystickSize by AeroLocRepository.joystickSizeDp.collectAsState()

    val isWaypointsLocked = routeState.isRunning

    var speedDraft by remember { mutableFloatStateOf(routeSpeed) }
    LaunchedEffect(routeSpeed) { speedDraft = routeSpeed }

    var opacityDraft by remember { mutableFloatStateOf(joystickOpacity) }
    LaunchedEffect(joystickOpacity) { opacityDraft = joystickOpacity }

    var sizeDraft by remember { mutableFloatStateOf(joystickSize) }
    LaunchedEffect(joystickSize) { sizeDraft = joystickSize }

    val totalMeters = RouteSimulator.computeTotalDistance(waypoints.map { it.latitude to it.longitude })
    val activePresetIndex = SpeedPreset.entries.indexOfFirst { kotlin.math.abs(it.speedMps - speedDraft) < 0.3f }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .m3VerticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
// 1. Route Telemetry Hero Card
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
                    text = when {
                        routeState.isRunning && !routeState.isPaused -> "轨迹模拟中"
                        routeState.isRunning && routeState.isPaused -> "已暂停"
                        else -> "就绪 · ${waypoints.size} 个航点"
                    },
                    dotColor = when {
                        routeState.isRunning && !routeState.isPaused -> AtmosphericTokens.statusSuccess(isDark)
                        routeState.isRunning -> AtmosphericTokens.statusWarning(isDark)
                        else -> AtmosphericTokens.statusNeutral(isDark)
                    }
                )
                Text(
                    text = String.format(Locale.US, "总长 %.0f m", totalMeters),
                    style = TabularCompactStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = String.format(Locale.US, "%.1f m/s", speedDraft),
                        style = TabularDisplayStyle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f km/h · %s", speedDraft * 3.6f, loopMode.label),
                        style = TabularCompactStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "${(routeState.progress * 100).toInt()}%",
                    style = TabularMonoStyle,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(Modifier.height(10.dp))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                M3ProgressBar(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .semantics { contentDescription = "轨迹进度" },
                    progress = routeState.progress,
                    playing = routeState.isRunning && !routeState.isPaused
                )
            } else {
                LinearProgressIndicator(
                    progress = { routeState.progress },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (isWaypointsLocked) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "轨迹运行中，停止后可编辑航点",
                    style = MaterialTheme.typography.labelMedium,
                    color = AtmosphericTokens.statusWarning(isDark)
                )
            } else if (waypoints.size < 2) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "再添加 ${2 - waypoints.size} 个航点后即可开始模拟",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                M3Button(
                    modifier = Modifier.weight(1f),
                    style = M3ButtonStyle.Primary,
                    enabled = waypoints.size >= 2,
                    onClick = {
                        val wasRunning = routeState.isRunning
                        val wasPaused = routeState.isPaused
                        RouteSimulator.togglePause()
                        onShowMessage(
                            when {
                                wasRunning && !wasPaused -> "已暂停轨迹模拟"
                                wasRunning && wasPaused -> "继续轨迹模拟"
                                else -> "开始轨迹模拟"
                            }
                        )
                    }
                ) {
                    Icon(
                        imageVector = if (routeState.isRunning && !routeState.isPaused) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            routeState.isRunning && !routeState.isPaused -> "暂停"
                            routeState.isRunning -> "继续"
                            else -> "开始模拟"
                        },
                        maxLines = 1
                    )
                }

                IconButton(
                    enabled = routeState.isRunning,
                    onClick = {
                        RouteSimulator.stop()
                        onShowMessage("已停止轨迹模拟")
                    }
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = "停止", modifier = Modifier.size(18.dp))
                }

                IconButton(
                    enabled = !isWaypointsLocked,
                    onClick = {
                        AeroLocRepository.addWaypoint(config.latitude, config.longitude)
                        onShowMessage("已将当前坐标加入航点")
                    }
                ) {
                    Icon(Icons.Filled.AddLocationAlt, contentDescription = "加入当前点", modifier = Modifier.size(18.dp))
                }
            }
        }

        // 2. Map Route Preview Card
        M3SectionHeading(
            title = "编辑路线",
            supportingText = "点击地图添加航点，按列表顺序模拟移动"
        )
        M3Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentPadding = 12.dp
        ) {
            SelectionDropdown(
                modifier = Modifier.fillMaxWidth(),
                title = "地图图源",
                options = TileProvider.entries.toList(),
                selected = tileProvider,
                optionLabel = { it.label },
                onSelect = { AeroLocRepository.setTileProvider(it) },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
                clipRounded = true
            )
            if (tileProvider == TileProvider.GOOGLE_ROADMAP && googleMapsApiKey.isBlank()) {
                Text(
                    text = "Google Roadmap 需要 Google Maps Tiles API Key，请先在“引擎”页配置。",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            MapPickerWebView(
                latitudeWgs84 = config.latitude,
                longitudeWgs84 = config.longitude,
                tileProvider = tileProvider,
                googleMapsApiKey = googleMapsApiKey,
                isDark = isDark,
                waypoints = waypoints,
                routeMode = true,
                onMapTapWgs84 = { lat, lng ->
                    if (isWaypointsLocked) {
                        onShowMessage("轨迹运行中，停止后可编辑航点")
                    } else {
                        AeroLocRepository.addWaypoint(lat, lng)
                        onShowMessage("已添加航点 #${AeroLocRepository.waypoints.value.size}")
                    }
                },
                onCycleTileProvider = {
                    val entries = TileProvider.entries
                    val next = entries[(entries.indexOf(tileProvider) + 1) % entries.size]
                    AeroLocRepository.setTileProvider(next)
                    onShowMessage("已切换图源: ${next.label}")
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .aspectRatio(1f)
            )
        }

        // 3. Speed & Loop Mode Controls
        M3SectionHeading(
            title = "模拟节奏",
            supportingText = "先选速度，再决定路线如何结束"
        )
        M3Group(
            title = "速度与循环策略",
            colors = pageColors
        ) {
            M3SegmentedControl(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                labels = SpeedPreset.entries.map { it.label },
                selectedIndex = activePresetIndex.coerceAtLeast(0),
                onSelected = { idx ->
                    SpeedPreset.entries.getOrNull(idx)?.let {
                        speedDraft = it.speedMps
                        AeroLocRepository.setRouteSpeedMps(it.speedMps)
                    }
                }
            )
            M3Divider()
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("自定义速度", color = pageColors.title, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = String.format(Locale.US, "%.1f m/s (%.1f km/h)", speedDraft, speedDraft * 3.6f),
                        style = TabularCompactStyle,
                        color = pageColors.summary
                    )
                }
                M3Slider(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "自定义速度滑块" },
                    value = speedDraft,
                    onValueChange = { speedDraft = it },
                    onValueChangeFinished = { AeroLocRepository.setRouteSpeedMps(speedDraft) },
                    valueRange = 0.5f..30f
                )
            }
            M3Divider()
            M3SegmentedControl(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                labels = LoopMode.entries.map { it.label },
                selectedIndex = loopMode.ordinal,
                onSelected = { idx ->
                    LoopMode.entries.getOrNull(idx)?.let { AeroLocRepository.setLoopMode(it) }
                }
            )
        }

        // 4. Waypoints List
        M3Group(
            title = "航点列表 (${waypoints.size})",
            footer = if (isWaypointsLocked) {
                "轨迹运行中，停止后可编辑航点。"
            } else {
                "在上方地图直接点击即可依次追加航点，至少 2 个航点后可启动插值模拟。"
            },
            colors = pageColors
        ) {
            if (waypoints.isEmpty()) {
                M3Item(
                    title = { Text("尚未添加航点", color = pageColors.summary) },
                    summary = { Text("点击上方地图，或添加当前坐标作为第一个航点", color = pageColors.summary) },
                    trailing = {
                        M3Button(
                            style = M3ButtonStyle.Primary,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            onClick = {
                                AeroLocRepository.addWaypoint(config.latitude, config.longitude)
                                onShowMessage("已将当前坐标加入航点")
                            }
                        ) {
                            Icon(Icons.Filled.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("添加当前坐标")
                        }
                    }
                )
            } else {
                waypoints.forEachIndexed { idx, wp ->
                    M3Item(
                        title = {
                            Text(
                                "#${idx + 1} ${wp.label}",
                                color = pageColors.title,
                                fontWeight = FontWeight.Medium
                            )
                        },
                        summary = {
                            Text(
                                String.format(Locale.US, "%.6f, %.6f", wp.latitude, wp.longitude),
                                style = TabularCompactStyle,
                                color = pageColors.summary
                            )
                        },
                        trailing = {
                            IconButton(
                                enabled = !isWaypointsLocked,
                                onClick = { AeroLocRepository.removeWaypoint(wp.id) }
                            ) {
                                Icon(
                                    Icons.Filled.DeleteOutline,
                                    contentDescription = "删除航点",
                                    modifier = Modifier.size(20.dp),
                                    tint = if (isWaypointsLocked) pageColors.summary.copy(alpha = 0.35f) else pageColors.summary
                                )
                            }
                        }
                    )
                    if (idx < waypoints.lastIndex) M3Divider()
                }
                M3Divider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    M3Button(
                        style = M3ButtonStyle.Secondary,
                        enabled = !isWaypointsLocked,
                        onClick = {
                            AeroLocRepository.clearWaypoints()
                            onShowMessage("已清空全部航点")
                        }
                    ) {
                        Text("清空全部航点", maxLines = 1)
                    }
                }
            }
        }

        // 5. Floating Joystick Preferences
        M3Group(
            title = "悬浮摇杆外观",
            colors = pageColors
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("悬浮窗不透明度", color = pageColors.title, style = MaterialTheme.typography.bodyMedium)
                    Text("${(opacityDraft * 100).toInt()}%", style = TabularCompactStyle, color = pageColors.summary)
                }
                M3Slider(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "悬浮窗不透明度" },
                    value = opacityDraft,
                    onValueChange = { opacityDraft = it },
                    onValueChangeFinished = { AeroLocRepository.setJoystickOpacity(opacityDraft) },
                    valueRange = 0.35f..1.0f
                )
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("摇杆盘尺寸", color = pageColors.title, style = MaterialTheme.typography.bodyMedium)
                    Text("${sizeDraft.toInt()} dp", style = TabularCompactStyle, color = pageColors.summary)
                }
                M3Slider(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "摇杆盘尺寸" },
                    value = sizeDraft,
                    onValueChange = { sizeDraft = it },
                    onValueChangeFinished = { AeroLocRepository.setJoystickSizeDp(sizeDraft) },
                    valueRange = 112f..200f
                )
            }
        }
    }
}
