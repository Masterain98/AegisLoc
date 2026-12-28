package io.github.aeroloc.xposed.ui.screens

import io.github.aeroloc.xposed.ui.components.*

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.aeroloc.xposed.data.AeroLocRepository
import io.github.aeroloc.xposed.engine.JoystickOverlayService
import io.github.aeroloc.xposed.model.CoordSystem
import io.github.aeroloc.xposed.model.CoordTransform
import io.github.aeroloc.xposed.model.CoordValidator
import io.github.aeroloc.xposed.model.FavoriteLocation
import io.github.aeroloc.xposed.model.LatLng
import io.github.aeroloc.xposed.model.RealLocationFetcher
import io.github.aeroloc.xposed.model.PlaceSearchItem
import io.github.aeroloc.xposed.model.PlaceSearchResult
import io.github.aeroloc.xposed.model.PlaceSearcher
import io.github.aeroloc.xposed.model.SearchSource
import io.github.aeroloc.xposed.model.TileProvider
import io.github.aeroloc.xposed.ui.components.M3Card
import io.github.aeroloc.xposed.ui.components.MapPickerWebView
import io.github.aeroloc.xposed.ui.components.MapZoomController
import io.github.aeroloc.xposed.ui.components.SelectionDropdown
import io.github.aeroloc.xposed.ui.theme.AtmosphericTokens
import io.github.aeroloc.xposed.ui.theme.LocalAeroLocDarkTheme
import io.github.aeroloc.xposed.ui.theme.TabularCompactStyle
import io.github.aeroloc.xposed.ui.theme.TabularDisplayStyle
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

private fun hasLocationPermission(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
}

private fun formatCardinalCoordinates(lat: Double, lng: Double): String {
    val latHem = if (lat >= 0.0) "N" else "S"
    val lngHem = if (lng >= 0.0) "E" else "W"
    return String.format(Locale.US, "%.6f° %s, %.6f° %s", abs(lat), latHem, abs(lng), lngHem)
}

private data class PendingLocationPreview(
    val label: String,
    val latitudeWgs84: Double,
    val longitudeWgs84: Double,
    val altitude: Double? = null,
    val isRealLocation: Boolean = false
)

@Composable
fun LocationScreen(
    contentPadding: PaddingValues,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val isDark = LocalAeroLocDarkTheme.current
    val pageColors = m3PageColors()

    val config by AeroLocRepository.config.collectAsState()
    val coordSystem by AeroLocRepository.coordSystem.collectAsState()
    val tileProvider by AeroLocRepository.tileProvider.collectAsState()
    val defaultSearchProvider by AeroLocRepository.defaultSearchProvider.collectAsState()
    val amapApiKey by AeroLocRepository.amapApiKey.collectAsState()
    val tencentApiKey by AeroLocRepository.tencentApiKey.collectAsState()
    val baiduApiKey by AeroLocRepository.baiduApiKey.collectAsState()
    val configuredGoogleMapsApiKey by AeroLocRepository.googleMapsApiKey.collectAsState()
    val configuredGooglePlacesApiKey by AeroLocRepository.googlePlacesApiKey.collectAsState()
    val googleSharedKeyMode by AeroLocRepository.googleSharedKeyMode.collectAsState()
    // Shared-key mode is persisted separately from the two input values. Keep the
    // screen reactive so switching the mode immediately affects both map and search.
    val googleMapsApiKey = if (googleSharedKeyMode) {
        configuredGoogleMapsApiKey.ifBlank { configuredGooglePlacesApiKey }
    } else {
        configuredGoogleMapsApiKey
    }
    val googlePlacesApiKey = if (googleSharedKeyMode) {
        configuredGoogleMapsApiKey.ifBlank { configuredGooglePlacesApiKey }
    } else {
        configuredGooglePlacesApiKey
    }
    val favorites by AeroLocRepository.favorites.collectAsState()
    val joystickRunning by JoystickOverlayService.isRunning.collectAsState()
    val joystickError by JoystickOverlayService.serviceError.collectAsState()

    // Reconcile overlay service running state safely on resume
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                JoystickOverlayService.reconcileRunningState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(joystickError) {
        joystickError?.let { err ->
            onShowMessage(err)
            JoystickOverlayService.clearError()
        }
    }

    val startJoystickService: (Boolean) -> Unit = { notificationDenied ->
        val result = JoystickOverlayService.start(context)
        result.onSuccess {
            if (notificationDenied) {
                onShowMessage("未授予通知权限，悬浮摇杆已启动（状态栏通知可能不可见）")
            } else {
                onShowMessage("悬浮摇杆已启动")
            }
        }.onFailure { err ->
            onShowMessage("悬浮摇杆启动失败: ${err.message ?: "未知错误"}")
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        startJoystickService(!granted)
    }

    val mapZoomController = remember { MapZoomController() }
    var locatingReal by remember { mutableStateOf(false) }
    var locationSearchError by remember { mutableStateOf<String?>(null) }
    var coordinateError by remember { mutableStateOf<String?>(null) }
    var pendingPreview by remember { mutableStateOf<PendingLocationPreview?>(null) }

    val performRealLocate: () -> Unit = {
        if (!locatingReal) {
            locatingReal = true
            scope.launch {
                val snapshotBefore = AeroLocRepository.config.value
                val avoidCoords = AeroLocRepository.recentMockCoordinatesSnapshot()
                val spoofingActive = (snapshotBefore.enabled && snapshotBefore.targetPackages.isNotEmpty()) ||
                    AeroLocRepository.wasSpoofingRecentlyActive()
                val result = AeroLocRepository.withSystemNlpTemporarilyBypassed {
                    RealLocationFetcher.getCurrentLocation(
                        context = context,
                        avoidMockCoords = avoidCoords,
                        spoofingActive = spoofingActive
                    )
                }
                locatingReal = false
                result.onSuccess { fix ->
                    // Preview real location on map without overwriting the active mock location
                    // until the user explicitly clicks "应用坐标".
                    pendingPreview = PendingLocationPreview(
                        label = "真实位置",
                        latitudeWgs84 = fix.latitude,
                        longitudeWgs84 = fix.longitude,
                        altitude = fix.altitude?.takeIf { CoordValidator.isValidAlt(it) },
                        isRealLocation = true
                    )
                    focusManager.clearFocus()
                    mapZoomController.centerOn(fix.latitude, fix.longitude)
                    val msgPt = if (AeroLocRepository.coordSystem.value == CoordSystem.GCJ02) {
                        CoordTransform.wgs84ToGcj02(fix.latitude, fix.longitude)
                    } else {
                        LatLng(fix.latitude, fix.longitude)
                    }
                    onShowMessage(
                        String.format(
                            Locale.US,
                            "已预览真实位置: %.5f, %.5f（未切换虚拟定位）",
                            msgPt.lat,
                            msgPt.lng
                        )
                    )
                }.onFailure { err ->
                    onShowMessage("获取真实位置失败: ${err.message ?: "未知错误"}")
                }
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            hasLocationPermission(context)
        if (granted) {
            performRealLocate()
        } else {
            onShowMessage("未授予定位权限，无法获取真实位置")
        }
    }

    // Display coordinates converted to user's selected CoordSystem
    val displayPt = remember(config.latitude, config.longitude, coordSystem) {
        if (coordSystem == CoordSystem.GCJ02) {
            CoordTransform.wgs84ToGcj02(config.latitude, config.longitude)
        } else {
            LatLng(config.latitude, config.longitude)
        }
    }

    val pendingDisplayPt = remember(pendingPreview, coordSystem) {
        pendingPreview?.let { preview ->
            if (coordSystem == CoordSystem.GCJ02) {
                CoordTransform.wgs84ToGcj02(preview.latitudeWgs84, preview.longitudeWgs84)
            } else {
                LatLng(preview.latitudeWgs84, preview.longitudeWgs84)
            }
        }
    }
    val effectiveInputPt = pendingDisplayPt ?: displayPt
    val effectiveInputAlt = pendingPreview?.altitude ?: config.altitude

    var latInput by remember { mutableStateOf(String.format(Locale.US, "%.6f", effectiveInputPt.lat)) }
    var lngInput by remember { mutableStateOf(String.format(Locale.US, "%.6f", effectiveInputPt.lng)) }
    var altInput by remember { mutableStateOf(String.format(Locale.US, "%.1f", effectiveInputAlt)) }

    var latFocused by remember { mutableStateOf(false) }
    var lngFocused by remember { mutableStateOf(false) }
    var altFocused by remember { mutableStateOf(false) }
    val isEditingCoords = latFocused || lngFocused || altFocused

    // Protect manual coordinate drafts from 500ms live tick overwrites while user is editing
    LaunchedEffect(effectiveInputPt.lat, effectiveInputPt.lng, effectiveInputAlt, isEditingCoords) {
        if (!isEditingCoords) {
            latInput = String.format(Locale.US, "%.6f", effectiveInputPt.lat)
            lngInput = String.format(Locale.US, "%.6f", effectiveInputPt.lng)
            altInput = String.format(Locale.US, "%.1f", effectiveInputAlt)
        }
    }

    // Place search state
    var searchQuery by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<PlaceSearchItem>>(emptyList()) }
    var searchResultSource by remember { mutableStateOf<SearchSource?>(null) }
    val activeSearchSource = PlaceSearcher.resolveSource(
        tileProvider = tileProvider,
        defaultProvider = defaultSearchProvider,
        amapKey = amapApiKey,
        tencentKey = tencentApiKey,
        baiduKey = baiduApiKey,
        googlePlacesKey = googlePlacesApiKey
    )

    // Persistent Add Favorite Dialog state
    var showFavDialog by rememberSaveable { mutableStateOf(false) }
    var favNameDraft by remember { mutableStateOf("") }

    // Long-press editing state for an existing favorite.
    var editingFavoriteId by rememberSaveable { mutableStateOf<String?>(null) }
    var editFavNameDraft by remember { mutableStateOf("") }
    var editFavLatDraft by remember { mutableStateOf("") }
    var editFavLngDraft by remember { mutableStateOf("") }
    var editFavAltDraft by remember { mutableStateOf("") }
    var editFavoriteError by remember { mutableStateOf<String?>(null) }

    val openFavoriteEditor: (FavoriteLocation) -> Unit = { favorite ->
        val displayFavoritePt = if (coordSystem == CoordSystem.GCJ02) {
            CoordTransform.wgs84ToGcj02(favorite.latitude, favorite.longitude)
        } else {
            LatLng(favorite.latitude, favorite.longitude)
        }
        editingFavoriteId = favorite.id
        editFavNameDraft = favorite.name
        editFavLatDraft = String.format(Locale.US, "%.6f", displayFavoritePt.lat)
        editFavLngDraft = String.format(Locale.US, "%.6f", displayFavoritePt.lng)
        editFavAltDraft = String.format(Locale.US, "%.1f", favorite.altitude)
        editFavoriteError = null
    }

    fun saveEditedFavorite() {
        val favoriteId = editingFavoriteId ?: return
        val parsedLat = CoordValidator.parseFiniteDouble(editFavLatDraft)
        val parsedLng = CoordValidator.parseFiniteDouble(editFavLngDraft)
        val parsedAlt = CoordValidator.parseFiniteDouble(editFavAltDraft)
        if (parsedLat == null || !CoordValidator.isValidLat(parsedLat)) {
            editFavoriteError = "请输入有效的纬度 (-90 ~ 90)"
            return
        }
        if (parsedLng == null || !CoordValidator.isValidLng(parsedLng)) {
            editFavoriteError = "请输入有效的经度 (-180 ~ 180)"
            return
        }
        if (parsedAlt == null || !CoordValidator.isValidAlt(parsedAlt)) {
            editFavoriteError = "请输入有效的海拔 (-500 ~ 100000 米)"
            return
        }
        val wgs = if (coordSystem == CoordSystem.GCJ02) {
            CoordTransform.gcj02ToWgs84(parsedLat, parsedLng)
        } else {
            LatLng(parsedLat, parsedLng)
        }
        if (!CoordValidator.isValidLat(wgs.lat) || !CoordValidator.isValidLng(wgs.lng)) {
            editFavoriteError = "请输入有效的坐标"
            return
        }
        if (!AeroLocRepository.updateFavorite(
                id = favoriteId,
                name = editFavNameDraft,
                lat = wgs.lat,
                lng = wgs.lng,
                alt = parsedAlt
            )
        ) {
            editFavoriteError = "收藏地点已不存在，请重新打开编辑"
            return
        }
        editingFavoriteId = null
        editFavoriteError = null
        onShowMessage("已更新收藏地点")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .m3VerticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
// 1. Live Telemetry & Master Control Card
        M3Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            elevated = true,
            contentPadding = 18.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "虚拟定位",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            config.enabled -> "作用域内应用正在接收当前坐标"
                            config.targetPackages.isEmpty() -> "先去应用页选择至少一个目标应用"
                            else -> "准备好后打开总开关"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                M3Switch(
                    checked = config.enabled,
                    onCheckedChange = { enabled ->
                        if (enabled && config.targetPackages.isEmpty()) {
                            onShowMessage("请先在“应用”页选择至少一个目标应用")
                        } else {
                            AeroLocRepository.updateConfig { it.copy(enabled = enabled) }
                            onShowMessage(if (enabled) "虚拟定位总开关已开启" else "虚拟定位总开关已关闭")
                        }
                    }
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                M3StatusChip(
                    text = if (config.enabled) "虚拟定位运行中" else "待机",
                    dotColor = if (config.enabled) {
                        AtmosphericTokens.statusSuccess(isDark)
                    } else {
                        AtmosphericTokens.statusNeutral(isDark)
                    }
                )
                Text(
                    text = "${config.targetPackages.size} 个目标应用",
                    style = TabularCompactStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = formatCardinalCoordinates(displayPt.lat, displayPt.lng),
                style = TabularDisplayStyle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Clip
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = String.format(
                    Locale.US,
                    "海拔 %.1fm · 精度 %.1fm · %s",
                    config.altitude,
                    config.accuracy,
                    coordSystem.label
                ),
                style = TabularCompactStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                M3Button(
                    modifier = Modifier.weight(1f),
                    style = if (joystickRunning) M3ButtonStyle.Secondary else M3ButtonStyle.Primary,
                    onClick = {
                        if (joystickRunning) {
                            JoystickOverlayService.stop(context)
                            onShowMessage("悬浮摇杆已关闭")
                        } else if (!Settings.canDrawOverlays(context)) {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                            onShowMessage("请先授予“显示在其他应用上层”权限")
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            startJoystickService(false)
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Filled.Gamepad,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (joystickRunning) "关闭悬浮摇杆" else "悬浮摇杆", maxLines = 1)
                }

                M3Button(
                    style = M3ButtonStyle.Secondary,
                    onClick = {
                        favNameDraft = ""
                        showFavDialog = true
                    }
                ) {
                    Icon(
                        imageVector = Icons.Filled.BookmarkAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("收藏当前点", maxLines = 1)
                }
            }
        }

        // 2. Interactive Map Card (Search + Tile Dropdown + 1:1 Native Tile Map)
        M3SectionHeading(
            title = "选择位置",
            supportingText = "搜索地点或直接点击地图，确认预览后再应用"
        )
        M3Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentPadding = 14.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                M3TextField(
                    modifier = Modifier.weight(1f),
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    title = "搜索地点",
                    placeholder = "搜索地点 (${activeSearchSource.label})",
                    minLines = 1,
                    maxLines = 1,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)
                )
                IconButton(
                    enabled = !searching && searchQuery.isNotBlank(),
                    onClick = {
                        scope.launch {
                            searching = true
                            locationSearchError = null
                            val source = PlaceSearcher.resolveSource(
                                tileProvider = tileProvider,
                                defaultProvider = defaultSearchProvider,
                                amapKey = amapApiKey,
                                tencentKey = tencentApiKey,
                                baiduKey = baiduApiKey,
                                googlePlacesKey = googlePlacesApiKey
                            )
                            val result = PlaceSearcher.search(
                                query = searchQuery,
                                source = source,
                                amapKey = amapApiKey,
                                tencentKey = tencentApiKey,
                                nearLat = pendingPreview?.latitudeWgs84 ?: config.latitude,
                                nearLng = pendingPreview?.longitudeWgs84 ?: config.longitude,
                                baiduKey = baiduApiKey,
                                googlePlacesKey = googlePlacesApiKey,
                                placesContext = context.applicationContext
                            )
                            searching = false
                            when (result) {
                                is PlaceSearchResult.Success -> {
                                    searchResults = result.items
                                    searchResultSource = source
                                    if (result.items.isEmpty()) {
                                        locationSearchError = "未找到匹配地点，请尝试更具体的名称"
                                    }
                                }
                                is PlaceSearchResult.Error -> {
                                    searchResults = emptyList()
                                    searchResultSource = null
                                    locationSearchError = result.message
                                }
                            }
                        }
                    }
                ) {
                    if (searching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Filled.Search, contentDescription = "搜索", modifier = Modifier.size(18.dp))
                    }
                }
            }

            locationSearchError?.let { error ->
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
                )
            }

            if (searchResults.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    searchResults.take(4).forEach { result ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    pendingPreview = PendingLocationPreview(
                                        label = result.displayName,
                                        latitudeWgs84 = result.lat,
                                        longitudeWgs84 = result.lng
                                    )
                                    searchResults = emptyList()
                                    focusManager.clearFocus()
                                    mapZoomController.centerOn(result.lat, result.lng)
                                    onShowMessage("已预览: ${result.displayName.take(24)}，点击下方“应用坐标”切换")
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.MyLocation,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = result.displayName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            val googleAttributions = if (searchResultSource == SearchSource.GOOGLE) {
                searchResults
                    .flatMap { it.attributions }
                    .distinct()
                    .joinToString(" · ")
            } else {
                ""
            }
            if (googleAttributions.isNotBlank()) {
                Text(
                    text = "Google 提供 · $googleAttributions",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp)
                )
            }

            Spacer(Modifier.height(6.dp))
            SelectionDropdown(
                modifier = Modifier.fillMaxWidth(),
                title = "地图图源",
                options = TileProvider.entries,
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
                previewLatitudeWgs84 = pendingPreview?.latitudeWgs84,
                previewLongitudeWgs84 = pendingPreview?.longitudeWgs84,
                previewIsRealLocation = pendingPreview?.isRealLocation == true,
                onMapTapWgs84 = { wgsLat, wgsLng ->
                    pendingPreview = PendingLocationPreview(
                        label = "地图选点",
                        latitudeWgs84 = wgsLat,
                        longitudeWgs84 = wgsLng
                    )
                    focusManager.clearFocus()
                    onShowMessage("已选点预览，点击下方“应用坐标”切换")
                },
                onCycleTileProvider = {
                    val entries = TileProvider.entries
                    val next = entries[(entries.indexOf(tileProvider) + 1) % entries.size]
                    AeroLocRepository.setTileProvider(next)
                    onShowMessage("已切换图源: ${next.label}")
                },
                zoomController = mapZoomController,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .aspectRatio(1f)
            )

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { mapZoomController.zoomOut() }
                ) {
                    Icon(
                        imageVector = Icons.Filled.Remove,
                        contentDescription = "缩小地图",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { mapZoomController.zoomIn() }
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "放大地图",
                        modifier = Modifier.size(18.dp)
                    )
                }
                M3Button(
                    modifier = Modifier.weight(1.8f),
                    style = M3ButtonStyle.Primary,
                    enabled = !locatingReal,
                    onClick = {
                        if (hasLocationPermission(context)) {
                            performRealLocate()
                        } else {
                            locationPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Filled.MyLocation,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (locatingReal) "定位中…" else "真实位置", maxLines = 1)
                }
            }

            val pending = pendingPreview
            val pendingPt = pendingDisplayPt
            if (pending != null && pendingPt != null) {
                val previewBg = if (isDark) {
                    Color.White.copy(alpha = 0.06f)
                } else {
                    Color.Black.copy(alpha = 0.035f)
                }
                val previewAccent = if (pending.isRealLocation) {
                    AtmosphericTokens.statusSuccess(isDark)
                } else {
                    AtmosphericTokens.statusWarning(isDark)
                }
                val previewBorder = previewAccent.copy(alpha = if (isDark) 0.48f else 0.42f)
                Spacer(Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = previewBg,
                    border = BorderStroke(0.75.dp, previewBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (pending.isRealLocation) {
                                    "预览真实位置（未切换虚拟定位）"
                                } else {
                                    "待应用位置 · ${pending.label}"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (pending.altitude != null) {
                                    String.format(
                                        Locale.US,
                                        "%.6f, %.6f · 海拔 %.1fm (%s)",
                                        pendingPt.lat,
                                        pendingPt.lng,
                                        pending.altitude,
                                        coordSystem.label
                                    )
                                } else {
                                    String.format(
                                        Locale.US,
                                        "%.6f, %.6f (%s)",
                                        pendingPt.lat,
                                        pendingPt.lng,
                                        coordSystem.label
                                    )
                                },
                                style = TabularCompactStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            M3Button(
                                modifier = Modifier.weight(0.9f),
                                style = M3ButtonStyle.Secondary,
                                onClick = {
                                    pendingPreview = null
                                    mapZoomController.centerOn(config.latitude, config.longitude)
                                    onShowMessage("已取消预览，保持当前虚拟定位")
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("取消", maxLines = 1)
                            }
                            M3Button(
                                modifier = Modifier.weight(1.4f),
                                style = M3ButtonStyle.Primary,
                                onClick = {
                                    focusManager.clearFocus()
                                    val currentAlt = AeroLocRepository.config.value.altitude
                                    AeroLocRepository.updateLiveCoordinates(
                                        pending.latitudeWgs84,
                                        pending.longitudeWgs84,
                                        altitude = pending.altitude ?: currentAlt,
                                        forceLocalFlush = true,
                                        recordAsMock = !pending.isRealLocation
                                    )
                                    mapZoomController.centerOn(pending.latitudeWgs84, pending.longitudeWgs84)
                                    pendingPreview = null
                                    onShowMessage("已切换定位至: ${pending.label.take(24)}")
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("应用坐标", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // 3. Manual Coordinate Input + WGS-84 / GCJ-02 Toggle (2+1 layout)
        M3SectionHeading(
            title = "精确输入",
            supportingText = "适合需要复现固定坐标的场景"
        )
        M3Group(
            title = "坐标字段",
            footer = "系统底层始终以 WGS-84 注入；选择 GCJ-02 模式时界面自动完成火星坐标互转。",
            colors = pageColors
        ) {
            M3SegmentedControl(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                labels = CoordSystem.entries.map { it.label },
                selectedIndex = coordSystem.ordinal,
                onSelected = { idx ->
                    CoordSystem.entries.getOrNull(idx)?.let { AeroLocRepository.setCoordSystem(it) }
                }
            )
            M3Divider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                M3TextField(
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { latFocused = it.isFocused },
                    value = latInput,
                    onValueChange = { latInput = it; coordinateError = null },
                    title = "纬度",
                    placeholder = "39.904200",
                    minLines = 1,
                    maxLines = 1,
                    contentPadding = PaddingValues(top = 10.dp, bottom = 11.dp)
                )
                M3TextField(
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { lngFocused = it.isFocused },
                    value = lngInput,
                    onValueChange = { lngInput = it; coordinateError = null },
                    title = "经度",
                    placeholder = "116.407400",
                    minLines = 1,
                    maxLines = 1,
                    contentPadding = PaddingValues(top = 10.dp, bottom = 11.dp)
                )
            }
            M3TextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .onFocusChanged { altFocused = it.isFocused },
                value = altInput,
                onValueChange = { altInput = it; coordinateError = null },
                title = "海拔 (米)",
                placeholder = "43.5",
                minLines = 1,
                maxLines = 1
            )
            coordinateError?.let { error ->
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.End
            ) {
                M3Button(
                    modifier = Modifier.fillMaxWidth(),
                    style = M3ButtonStyle.Primary,
                    onClick = {
                        val parsedLat = CoordValidator.parseFiniteDouble(latInput)
                        val parsedLng = CoordValidator.parseFiniteDouble(lngInput)
                        val parsedAlt = CoordValidator.parseFiniteDouble(altInput)
                        if (parsedLat == null || !CoordValidator.isValidLat(parsedLat)) {
                            coordinateError = "请输入有效的纬度 (-90 ~ 90)"
                            return@M3Button
                        }
                        if (parsedLng == null || !CoordValidator.isValidLng(parsedLng)) {
                            coordinateError = "请输入有效的经度 (-180 ~ 180)"
                            return@M3Button
                        }
                        if (parsedAlt == null || !CoordValidator.isValidAlt(parsedAlt)) {
                            coordinateError = "请输入有效的海拔 (-500 ~ 100000 米)"
                            return@M3Button
                        }
                        coordinateError = null
                        val wgs = if (coordSystem == CoordSystem.GCJ02) {
                            CoordTransform.gcj02ToWgs84(parsedLat, parsedLng)
                        } else {
                            LatLng(parsedLat, parsedLng)
                        }
                        val applyingRealPreview = pendingPreview?.let { preview ->
                            preview.isRealLocation &&
                                CoordTransform.haversineMeters(
                                    wgs.lat,
                                    wgs.lng,
                                    preview.latitudeWgs84,
                                    preview.longitudeWgs84
                                ) < 5.0
                        } == true
                        focusManager.clearFocus()
                        pendingPreview = null
                        AeroLocRepository.updateLiveCoordinates(
                            wgs.lat,
                            wgs.lng,
                            parsedAlt,
                            forceLocalFlush = true,
                            recordAsMock = !applyingRealPreview
                        )
                        mapZoomController.centerOn(wgs.lat, wgs.lng)
                        onShowMessage("已更新目标坐标")
                    }
                ) {
                    Text("应用坐标", maxLines = 1)
                }
            }
        }

        // 4. Favorite Locations List
        M3SectionHeading(
            title = "收藏地点",
            supportingText = "点击切换位置，长按编辑记录"
        )
        M3Group(
            title = null,
            colors = pageColors
        ) {
            if (favorites.isEmpty()) {
                M3Item(
                    title = { Text("暂无收藏地点", color = pageColors.summary) },
                    summary = { Text("点击上方“收藏当前点”按钮保存地点", color = pageColors.summary) }
                )
            } else {
                favorites.forEachIndexed { idx, fav ->
                    val favDisplayPt = if (coordSystem == CoordSystem.GCJ02) {
                        CoordTransform.wgs84ToGcj02(fav.latitude, fav.longitude)
                    } else {
                        LatLng(fav.latitude, fav.longitude)
                    }
                    M3Item(
                        onClick = {
                            pendingPreview = null
                            AeroLocRepository.updateLiveCoordinates(
                                fav.latitude,
                                fav.longitude,
                                fav.altitude,
                                forceLocalFlush = true
                            )
                            mapZoomController.centerOn(fav.latitude, fav.longitude)
                            onShowMessage("已切换至 ${fav.name}")
                        },
                        onLongClick = { openFavoriteEditor(fav) },
                        title = { Text(fav.name, color = pageColors.title, fontWeight = FontWeight.Medium) },
                        summary = {
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "%.5f, %.5f · %.0fm (%s)",
                                    favDisplayPt.lat,
                                    favDisplayPt.lng,
                                    fav.altitude,
                                    coordSystem.label
                                ),
                                style = TabularCompactStyle,
                                color = pageColors.summary
                            )
                        },
                        trailing = {
                            IconButton(
                                onClick = { AeroLocRepository.removeFavorite(fav.id) }
                            ) {
                                Icon(
                                    Icons.Filled.DeleteOutline,
                                    contentDescription = "删除收藏",
                                    modifier = Modifier.size(20.dp),
                                    tint = pageColors.summary
                                )
                            }
                        }
                    )
                    if (idx < favorites.lastIndex) M3Divider()
                }
            }
        }
    }

    // Persistent Material dialog for adding favorite
    M3Dialog(
        visible = showFavDialog,
        onDismissRequest = { showFavDialog = false },
        title = "收藏当前坐标",
        message = String.format(Locale.US, "%s: %.6f, %.6f", coordSystem.label, displayPt.lat, displayPt.lng),
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = M3DialogDefaults.contentPadding)
            ) {
                M3TextField(
                    modifier = Modifier.fillMaxWidth(),
                    value = favNameDraft,
                    onValueChange = { favNameDraft = it },
                    placeholder = "输入地点名称，例如 公司 / 东京塔",
                    minLines = 1,
                    maxLines = 1,
                    contentPadding = PaddingValues(vertical = 10.dp)
                )
                Spacer(Modifier.height(14.dp))
            }
        },
        confirmAction = M3DialogAction(
            text = "保存",
            onClick = {
                AeroLocRepository.addFavorite(
                    name = favNameDraft.ifBlank { "收藏点" },
                    lat = config.latitude,
                    lng = config.longitude,
                    alt = config.altitude
                )
                showFavDialog = false
                onShowMessage("已添加到收藏列表")
            }
        ),
        dismissAction = M3DialogAction(
            text = "取消",
            onClick = { showFavDialog = false }
        ),
    )

    M3Dialog(
        visible = editingFavoriteId != null,
        onDismissRequest = {
            editingFavoriteId = null
            editFavoriteError = null
        },
        title = "编辑收藏地点",
        message = "坐标按 ${coordSystem.label} 输入",
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = M3DialogDefaults.contentPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                M3TextField(
                    modifier = Modifier.fillMaxWidth(),
                    value = editFavNameDraft,
                    onValueChange = { editFavNameDraft = it },
                    title = "名称",
                    placeholder = "收藏点",
                    minLines = 1,
                    maxLines = 1
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    M3TextField(
                        modifier = Modifier.weight(1f),
                        value = editFavLatDraft,
                        onValueChange = { editFavLatDraft = it; editFavoriteError = null },
                        title = "纬度",
                        minLines = 1,
                        maxLines = 1
                    )
                    M3TextField(
                        modifier = Modifier.weight(1f),
                        value = editFavLngDraft,
                        onValueChange = { editFavLngDraft = it; editFavoriteError = null },
                        title = "经度",
                        minLines = 1,
                        maxLines = 1
                    )
                }
                M3TextField(
                    modifier = Modifier.fillMaxWidth(),
                    value = editFavAltDraft,
                    onValueChange = { editFavAltDraft = it; editFavoriteError = null },
                    title = "海拔 (米)",
                    minLines = 1,
                    maxLines = 1
                )
                editFavoriteError?.let { error ->
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmAction = M3DialogAction(
            text = "保存",
            onClick = { saveEditedFavorite() }
        ),
        dismissAction = M3DialogAction(
            text = "取消",
            onClick = {
                editingFavoriteId = null
                editFavoriteError = null
            }
        )
    )
}
