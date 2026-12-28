package io.github.aeroloc.xposed.ui.screens

import io.github.aeroloc.xposed.ui.components.*

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.aeroloc.xposed.data.AeroLocRepository
import io.github.aeroloc.xposed.data.AppRoutingState
import io.github.aeroloc.xposed.data.ConfigKeys
import io.github.aeroloc.xposed.data.filterAndSortInstalledApps
import io.github.aeroloc.xposed.model.AppOverride
import io.github.aeroloc.xposed.model.CoordValidator
import io.github.aeroloc.xposed.model.InstalledAppInfo
import io.github.aeroloc.xposed.model.PlaceSearchItem
import io.github.aeroloc.xposed.model.PlaceSearchResult
import io.github.aeroloc.xposed.model.PlaceSearcher
import io.github.aeroloc.xposed.model.SearchSource
import io.github.aeroloc.xposed.ui.theme.TabularCompactStyle
import io.github.aeroloc.xposed.ui.theme.LocalAeroLocDarkTheme
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.FlowPreview
import java.util.Locale

private const val APP_SCOPE_CHANGE_DEBOUNCE_MS = 800L

private data class ScopeRemovalRequest(
    val packageName: String,
    val appName: String
)

private enum class AppPolicy { NONE, VIRTUAL, GMS }

@Composable
private fun InstalledAppIcon(packageName: String, appName: String) {
    val context = LocalContext.current
    val drawable = remember(packageName) {
        runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            info.loadIcon(context.packageManager)
        }.getOrNull()
    }
    if (drawable != null) {
        AndroidView(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp)),
            factory = { android.widget.ImageView(it).apply { scaleType = android.widget.ImageView.ScaleType.FIT_CENTER } },
            update = { it.setImageDrawable(drawable) }
        )
    } else {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = appName.trim().firstOrNull()?.uppercase() ?: "?",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun AppCatalogLoadingCard(
    cardColor: Color,
    placeholderColor: Color
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(22.dp),
        color = cardColor
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "正在读取已安装应用",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            repeat(3) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.72f)
                            .height(16.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(placeholderColor)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.48f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(placeholderColor)
                    )
                }
            }
        }
    }
}

@Composable
private fun AppSectionHeader(
    title: String,
    count: Int,
    titleColor: Color,
    summaryColor: Color,
    topPadding: androidx.compose.ui.unit.Dp = 8.dp
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 28.dp, end = 28.dp, top = topPadding, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = titleColor,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = summaryColor
        )
    }
}

@Composable
private fun AppPolicyRow(
    app: InstalledAppInfo,
    isFirst: Boolean,
    isLast: Boolean,
    isVirtualTarget: Boolean,
    isGmsPassthrough: Boolean,
    gmsVirtualTargetEnabled: Boolean,
    override: AppOverride?,
    cardColor: Color,
    titleColor: Color,
    summaryColor: Color,
    onEditOverride: () -> Unit,
    onSelectPolicy: (AppPolicy) -> Unit
) {
    var policyMenuExpanded by remember { mutableStateOf(false) }
    val rowShape = when {
        isFirst && isLast -> RoundedCornerShape(22.dp)
        isFirst -> RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
        isLast -> RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
        else -> RoundedCornerShape(0.dp)
    }
    val policyLabel = when {
        isGmsPassthrough -> if (gmsVirtualTargetEnabled) "GMS 透传" else "GMS 透传（暂停）"
        isVirtualTarget -> "虚拟定位"
        else -> "未选择"
    }
    val policyColor = when {
        isGmsPassthrough && gmsVirtualTargetEnabled -> MaterialTheme.colorScheme.primary
        isGmsPassthrough -> summaryColor
        isVirtualTarget -> MaterialTheme.colorScheme.tertiary
        else -> summaryColor
    }
    val canSelectGmsPassthrough = gmsVirtualTargetEnabled && app.packageName != ConfigKeys.GMS_PACKAGE

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(rowShape)
            .background(cardColor)
    ) {
        M3Item(
            leading = {
                InstalledAppIcon(app.packageName, app.appName)
            },
            leadingCenterVertically = true,
            title = {
                Text(
                    text = app.appName,
                    color = titleColor,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            summary = {
                Column {
                    Text(
                        text = app.packageName,
                        color = summaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (override != null) {
                        Text(
                            text = String.format(
                                Locale.US,
                                "独立坐标 %.5f, %.5f",
                                override.latitude,
                                override.longitude
                            ),
                            style = TabularCompactStyle,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    M3Button(
                        style = M3ButtonStyle.Transparent,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        onClick = { policyMenuExpanded = true }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = policyLabel,
                                color = policyColor,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isGmsPassthrough || isVirtualTarget) FontWeight.SemiBold else FontWeight.Normal
                            )
                            Icon(Icons.Filled.UnfoldMore, contentDescription = "切换作用域", modifier = Modifier.size(18.dp), tint = policyColor)
                        }
                    }
                    DropdownMenu(
                        expanded = policyMenuExpanded,
                        onDismissRequest = { policyMenuExpanded = false }
                    ) {
                        listOf(
                            AppPolicy.NONE to "未选择",
                            AppPolicy.VIRTUAL to "虚拟定位",
                            AppPolicy.GMS to "GMS 透传"
                        ).forEach { (policy, label) ->
                            DropdownMenuItem(
                                leadingIcon = when (policy) {
                                    AppPolicy.NONE -> null
                                    AppPolicy.VIRTUAL -> ({ Icon(Icons.Filled.LocationOn, contentDescription = null) })
                                    AppPolicy.GMS -> ({ Icon(Icons.Filled.CloudSync, contentDescription = null) })
                                },
                                text = {
                                    Text(
                                        if (policy == AppPolicy.GMS && !canSelectGmsPassthrough) {
                                            "GMS 透传（先启用 GMS 虚拟定位）"
                                        } else {
                                            label
                                        }
                                    )
                                },
                                onClick = {
                                    policyMenuExpanded = false
                                    onSelectPolicy(policy)
                                },
                                enabled = policy != AppPolicy.GMS || canSelectGmsPassthrough
                            )
                        }
                        androidx.compose.material3.HorizontalDivider()
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            text = { Text("编辑独立坐标") },
                            onClick = {
                                policyMenuExpanded = false
                                if (!isGmsPassthrough) onEditOverride()
                            },
                            enabled = !isGmsPassthrough
                        )
                    }
                }
            }
        )
        if (!isLast) M3Divider()
    }
}

@Composable
@OptIn(FlowPreview::class, ExperimentalMaterial3Api::class)
fun AppsScreen(
    contentPadding: PaddingValues,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val isDark = LocalAeroLocDarkTheme.current
    val pageColors = m3PageColors()
    val appRouting by AeroLocRepository.appRouting.collectAsState(initial = AppRoutingState())
    val appCatalog by AeroLocRepository.appCatalog.collectAsState()
    val favorites by AeroLocRepository.favorites.collectAsState()
    val tileProvider by AeroLocRepository.tileProvider.collectAsState()
    val defaultSearchProvider by AeroLocRepository.defaultSearchProvider.collectAsState()
    val amapApiKey by AeroLocRepository.amapApiKey.collectAsState()
    val tencentApiKey by AeroLocRepository.tencentApiKey.collectAsState()
    val baiduApiKey by AeroLocRepository.baiduApiKey.collectAsState()
    val googleMapsApiKey by AeroLocRepository.googleMapsApiKey.collectAsState()
    val googlePlacesApiKey by AeroLocRepository.googlePlacesApiKey.collectAsState()
    val googleSharedKeyMode by AeroLocRepository.googleSharedKeyMode.collectAsState()
    val effectiveGooglePlacesKey = if (googleSharedKeyMode) {
        googleMapsApiKey.ifBlank { googlePlacesApiKey }
    } else {
        googlePlacesApiKey
    }

    var pendingScopeRemovals by remember { mutableStateOf<List<ScopeRemovalRequest>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var showSystemApps by rememberSaveable { mutableStateOf(false) }

    // Persistent per-app coordinate override Dialog state
    var overrideDialogVisible by rememberSaveable { mutableStateOf(false) }
    var editingPkg by rememberSaveable { mutableStateOf("") }
    var editingAppName by rememberSaveable { mutableStateOf("") }
    var latDraft by remember { mutableStateOf("") }
    var lngDraft by remember { mutableStateOf("") }
    var altDraft by remember { mutableStateOf("") }
    var overrideError by remember { mutableStateOf<String?>(null) }
    var placeQuery by remember { mutableStateOf("") }
    var placeSearching by remember { mutableStateOf(false) }
    var placeResults by remember { mutableStateOf<List<PlaceSearchItem>>(emptyList()) }
    var placeStatusText by remember { mutableStateOf<String?>(null) }
    var placeStatusIsError by remember { mutableStateOf(false) }
    var selectedFavoriteId by remember { mutableStateOf<String?>(null) }

    val installedApps = appCatalog.apps
    val targetPackages = appRouting.targetPackages
    val gmsPassthroughPackages = appRouting.gmsPassthroughPackages
    val gmsVirtualTargetEnabled = targetPackages.contains(ConfigKeys.GMS_PACKAGE)
    val appOverrides = appRouting.appOverrides
    val effectivePackages = remember(targetPackages, gmsPassthroughPackages) {
        targetPackages + if (gmsVirtualTargetEnabled) gmsPassthroughPackages else emptySet()
    }
    val latestEffectivePackages by rememberUpdatedState(effectivePackages)
    val latestInstalledApps by rememberUpdatedState(installedApps)
    val latestShowMessage by rememberUpdatedState(onShowMessage)

    val activeSearchSource = PlaceSearcher.resolveSource(
        tileProvider = tileProvider,
        defaultProvider = defaultSearchProvider,
        amapKey = amapApiKey,
        tencentKey = tencentApiKey,
        baiduKey = baiduApiKey,
        googlePlacesKey = effectiveGooglePlacesKey
    )

    val triggerOverridePlaceSearch: () -> Unit = {
        if (!placeSearching && placeQuery.isNotBlank()) {
            focusManager.clearFocus()
            scope.launch {
                placeSearching = true
                placeStatusText = null
                placeStatusIsError = false
                val source = PlaceSearcher.resolveSource(
                    tileProvider = tileProvider,
                    defaultProvider = defaultSearchProvider,
                    amapKey = amapApiKey,
                    tencentKey = tencentApiKey,
                    baiduKey = baiduApiKey,
                    googlePlacesKey = effectiveGooglePlacesKey
                )
                val nearLat = CoordValidator.parseFiniteDouble(latDraft)
                    ?.takeIf { CoordValidator.isValidLat(it) } ?: AeroLocRepository.config.value.latitude
                val nearLng = CoordValidator.parseFiniteDouble(lngDraft)
                    ?.takeIf { CoordValidator.isValidLng(it) } ?: AeroLocRepository.config.value.longitude
                val result = PlaceSearcher.search(
                    query = placeQuery,
                    source = source,
                    amapKey = amapApiKey,
                    tencentKey = tencentApiKey,
                    nearLat = nearLat,
                    nearLng = nearLng,
                    baiduKey = baiduApiKey,
                    googlePlacesKey = effectiveGooglePlacesKey,
                    placesContext = context.applicationContext
                )
                placeSearching = false
                when (result) {
                    is PlaceSearchResult.Success -> {
                        placeResults = result.items
                        if (result.items.isEmpty()) {
                            placeStatusText = "未找到匹配地点"
                            placeStatusIsError = true
                        }
                    }
                    is PlaceSearchResult.Error -> {
                        placeResults = emptyList()
                        placeStatusText = result.message
                        placeStatusIsError = true
                    }
                }
            }
        }
    }

    // The repository retains the catalog when this tab leaves composition.
    LaunchedEffect(Unit) {
        AeroLocRepository.ensureAppCatalogLoaded(
            priorityPackages = effectivePackages,
            reason = "page"
        )
    }

    // A package broadcast marks the catalog dirty. Resume only starts work when the
    // repository has a new invalidation version, so returning to the tab is cheap.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                AeroLocRepository.ensureAppCatalogLoaded(
                    priorityPackages = latestEffectivePackages,
                    reason = "resume"
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        var lastStableEffectivePackages: Set<String>? = null
        AeroLocRepository.appRouting
            .map { routing ->
                routing.targetPackages + if (routing.targetPackages.contains(ConfigKeys.GMS_PACKAGE)) {
                    routing.gmsPassthroughPackages
                } else {
                    emptySet()
                }
            }
            .distinctUntilChanged()
            .debounce(APP_SCOPE_CHANGE_DEBOUNCE_MS)
            .collect { activePackages ->
                val previous = lastStableEffectivePackages
                lastStableEffectivePackages = activePackages
                pendingScopeRemovals = pendingScopeRemovals.filterNot { it.packageName in activePackages }
                if (previous == null) return@collect

                val added = activePackages - previous
                val removed = previous - activePackages

                added.forEach { packageName ->
                    if (!AeroLocRepository.isPackageInScope(packageName)) {
                        val appName = latestInstalledApps
                            .firstOrNull { it.packageName == packageName }
                            ?.appName
                            ?.takeIf { it.isNotBlank() }
                            ?: packageName
                        latestShowMessage("正在请求 LSPosed 激活 $appName 的作用域")
                        AeroLocRepository.requestAppScope(packageName) { result ->
                            latestShowMessage(result.message)
                        }
                    }
                }

                removed.forEach { packageName ->
                    if (AeroLocRepository.isPackageInScope(packageName)) {
                        val appName = latestInstalledApps
                            .firstOrNull { it.packageName == packageName }
                            ?.appName
                            ?.takeIf { it.isNotBlank() }
                            ?: packageName
                        val request = ScopeRemovalRequest(packageName, appName)
                        if (pendingScopeRemovals.none { it.packageName == packageName }) {
                            pendingScopeRemovals = pendingScopeRemovals + request
                        }
                    }
                }
            }
    }

    val filteredApps = remember(
        installedApps,
        searchQuery,
        showSystemApps,
        targetPackages,
        gmsPassthroughPackages
    ) {
        filterAndSortInstalledApps(
            apps = installedApps,
            query = searchQuery,
            showSystemApps = showSystemApps,
            effectivePackages = effectivePackages
        )
    }
    val enabledApps = remember(filteredApps, effectivePackages) {
        filteredApps.filter { effectivePackages.contains(it.packageName) }
    }
    val disabledApps = remember(filteredApps, effectivePackages) {
        filteredApps.filterNot { effectivePackages.contains(it.packageName) }
    }
    val catalogError = appCatalog.lastError
    val catalogLoading = installedApps.isEmpty() && !appCatalog.isComplete && catalogError == null

    fun LazyListScope.renderAppRows(
        apps: List<InstalledAppInfo>,
        sectionKey: String
    ) {
        itemsIndexed(
            items = apps,
            key = { _, app -> "$sectionKey:${app.packageName}" },
            contentType = { _, _ -> "installed_app" }
        ) { idx, app ->
            val isVirtualTarget = targetPackages.contains(app.packageName)
            val isGmsPassthrough = app.packageName != ConfigKeys.GMS_PACKAGE &&
                gmsPassthroughPackages.contains(app.packageName)
            val override = appOverrides[app.packageName]
            AppPolicyRow(
                app = app,
                isFirst = idx == 0,
                isLast = idx == apps.lastIndex,
                isVirtualTarget = isVirtualTarget,
                isGmsPassthrough = isGmsPassthrough,
                gmsVirtualTargetEnabled = gmsVirtualTargetEnabled,
                override = override,
                cardColor = pageColors.card,
                titleColor = pageColors.title,
                summaryColor = pageColors.summary,
                onEditOverride = {
                    editingPkg = app.packageName
                    editingAppName = app.appName
                    val currentConfig = AeroLocRepository.config.value
                    latDraft = String.format(
                        Locale.US,
                        "%.6f",
                        override?.latitude ?: currentConfig.latitude
                    )
                    lngDraft = String.format(
                        Locale.US,
                        "%.6f",
                        override?.longitude ?: currentConfig.longitude
                    )
                    altDraft = String.format(
                        Locale.US,
                        "%.1f",
                        override?.altitude ?: currentConfig.altitude
                    )
                    placeQuery = ""
                    placeResults = emptyList()
                    placeStatusText = null
                    placeStatusIsError = false
                    selectedFavoriteId = null
                    overrideError = null
                    overrideDialogVisible = true
                },
                onSelectPolicy = { policy ->
                    when (policy) {
                        AppPolicy.NONE -> {
                            AeroLocRepository.toggleTargetPackage(app.packageName, false)
                            AeroLocRepository.toggleGmsPassthroughPackage(app.packageName, false)
                        }
                        AppPolicy.VIRTUAL -> AeroLocRepository.toggleTargetPackage(app.packageName, true)
                        AppPolicy.GMS -> AeroLocRepository.toggleGmsPassthroughPackage(app.packageName, true)
                    }
                }
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // 1. Search, Refresh & System App Toggle
        item(key = "app_filter") {
            M3Group(
                title = "应用分流 (${effectivePackages.size} 已生效)",
                colors = pageColors
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SearchBarDefaults.InputField(
                        modifier = Modifier.weight(1f),
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onSearch = { focusManager.clearFocus() },
                        expanded = false,
                        onExpandedChange = {},
                        placeholder = { Text("搜索应用名称或包名") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            IconButton(
                                enabled = !appCatalog.isRefreshing,
                                onClick = {
                                    AeroLocRepository.ensureAppCatalogLoaded(
                                        priorityPackages = effectivePackages,
                                        force = true,
                                        reason = "manual"
                                    )
                                    onShowMessage("已开始刷新已安装应用列表")
                                }
                            ) {
                                if (appCatalog.isRefreshing) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Filled.Refresh, contentDescription = "刷新应用列表")
                                }
                            }
                        },
                        colors = SearchBarDefaults.inputFieldColors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "显示系统应用",
                        color = pageColors.title,
                        modifier = Modifier.weight(1f)
                    )
                    M3Switch(
                        checked = showSystemApps,
                        onCheckedChange = { showSystemApps = it }
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        if (!catalogLoading && catalogError != null) {
            item(key = "app_catalog_error") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.24f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "应用列表刷新失败",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = catalogError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        M3Button(
                            style = M3ButtonStyle.Secondary,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            onClick = {
                                AeroLocRepository.ensureAppCatalogLoaded(
                                    priorityPackages = effectivePackages,
                                    force = true,
                                    reason = "error-retry"
                                )
                            }
                        ) {
                            Text("重试", maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        } else if (appCatalog.isRefreshing && installedApps.isNotEmpty()) {
            item(key = "app_catalog_refreshing") {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer
                )
                Spacer(Modifier.height(8.dp))
            }
        }

        // 2. Installed Apps List Header
        item(key = "apps_list_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = when {
                        catalogLoading -> "应用列表"
                        catalogError != null && installedApps.isEmpty() -> "应用列表暂不可用"
                        else -> "已安装应用 (${filteredApps.size})"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = pageColors.summary
                )
            }
        }

        if (catalogLoading) {
            item(key = "apps_loading") {
                AppCatalogLoadingCard(
                    cardColor = pageColors.card,
                    placeholderColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            }
        } else if (filteredApps.isEmpty() && !(catalogError != null && installedApps.isEmpty())) {
            item(key = "apps_empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(pageColors.card)
                ) {
                    M3Item(
                        title = { Text("没有匹配的应用", color = pageColors.summary) }
                    )
                }
            }
        } else {
            if (enabledApps.isNotEmpty()) {
                item(key = "enabled_apps_header") {
                    AppSectionHeader(
                        title = "已启用",
                        count = enabledApps.size,
                        titleColor = MaterialTheme.colorScheme.primary,
                        summaryColor = pageColors.summary,
                        topPadding = 4.dp
                    )
                }
                renderAppRows(enabledApps, "enabled")
            }
            if (disabledApps.isNotEmpty()) {
                item(key = "disabled_apps_header") {
                    AppSectionHeader(
                        title = "未启用",
                        count = disabledApps.size,
                        titleColor = pageColors.summary,
                        summaryColor = pageColors.summary,
                        topPadding = 18.dp
                    )
                }
                renderAppRows(disabledApps, "disabled")
            }
        }
    }

    val pendingScopeRemoval = pendingScopeRemovals.firstOrNull()
    M3Dialog(
        visible = pendingScopeRemoval != null,
        onDismissRequest = {
            if (pendingScopeRemoval != null) {
                pendingScopeRemovals = pendingScopeRemovals.drop(1)
            }
        },
        title = "移除 LSPosed 作用域？",
        message = pendingScopeRemoval?.let {
            "${it.appName} 已取消生效。是否同时从 LSPosed 作用域中移除 ${it.packageName}？"
        } ?: "",
        confirmAction = M3DialogAction(
            text = "移除作用域",
            onClick = {
                val request = pendingScopeRemoval ?: return@M3DialogAction
                pendingScopeRemovals = pendingScopeRemovals.drop(1)
                AeroLocRepository.removeAppScope(request.packageName) { result ->
                    latestShowMessage(result.message)
                }
            }
        ),
        dismissAction = M3DialogAction(
            text = "保留作用域",
            onClick = {
                if (pendingScopeRemoval != null) {
                    pendingScopeRemovals = pendingScopeRemovals.drop(1)
                    latestShowMessage("已保留 ${pendingScopeRemoval.packageName} 的 LSPosed 作用域")
                }
            }
        ),
    )

    // Persistent Per-App Coordinate Override Dialog
    M3Dialog(
        visible = overrideDialogVisible,
        onDismissRequest = { overrideDialogVisible = false },
        title = "独立坐标 · $editingAppName",
        message = "为 $editingPkg 设定专属 WGS-84 坐标（支持搜索地点、从收藏快捷填入或手动输入，全部留空则跟随全局）。",
        content = {
            val subCardColor = if (isDark) {
                Color.White.copy(alpha = 0.06f)
            } else {
                Color.Black.copy(alpha = 0.04f)
            }
            val subBorderColor = if (isDark) {
                Color.White.copy(alpha = 0.12f)
            } else {
                Color.Black.copy(alpha = 0.08f)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = M3DialogDefaults.contentPadding)
            ) {
                // 1. Place Search Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    M3TextField(
                        modifier = Modifier.weight(1f),
                        value = placeQuery,
                        onValueChange = { placeQuery = it },
                        title = "搜索地点",
                        placeholder = "搜索地点 (${activeSearchSource.label})",
                        minLines = 1,
                        maxLines = 1,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { triggerOverridePlaceSearch() }),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    )
                    IconButton(
                        enabled = !placeSearching && placeQuery.isNotBlank(),
                        onClick = triggerOverridePlaceSearch
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "搜索地点",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                placeStatusText?.let { statusMsg ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = statusMsg,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (placeStatusIsError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (placeResults.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = subCardColor,
                        border = BorderStroke(0.75.dp, subBorderColor)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            placeResults.forEachIndexed { rIdx, result ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            latDraft = String.format(Locale.US, "%.6f", result.lat)
                                            lngDraft = String.format(Locale.US, "%.6f", result.lng)
                                            selectedFavoriteId = null
                                            placeResults = emptyList()
                                            placeStatusText = "已填入：${result.displayName}"
                                            placeStatusIsError = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.MyLocation,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = result.displayName,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = pageColors.title
                                    )
                                    if (activeSearchSource == SearchSource.GOOGLE) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Google 提供",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (rIdx < placeResults.lastIndex) {
                                    M3Divider()
                                }
                            }
                        }
                    }
                }

                // 2. Quick Pick from Favorites
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "从收藏地点快捷填入",
                    style = MaterialTheme.typography.labelMedium,
                    color = pageColors.summary
                )
                Spacer(Modifier.height(6.dp))
                if (favorites.isEmpty()) {
                    Text(
                        text = "暂无收藏地点，可在「定位」页收藏常用位置",
                        style = MaterialTheme.typography.bodySmall,
                        color = pageColors.summary
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        favorites.forEach { fav ->
                            val isSelectedFav = selectedFavoriteId == fav.id
                            val chipBg = if (isSelectedFav) {
                                MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.24f else 0.14f)
                            } else {
                                subCardColor
                            }
                            val chipBorder = if (isSelectedFav) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                            } else {
                                subBorderColor
                            }
                            val chipContentColor = if (isSelectedFav) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                pageColors.title
                            }
                            Surface(
                                shape = CircleShape,
                                color = chipBg,
                                border = BorderStroke(0.75.dp, chipBorder),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        latDraft = String.format(Locale.US, "%.6f", fav.latitude)
                                        lngDraft = String.format(Locale.US, "%.6f", fav.longitude)
                                        altDraft = String.format(Locale.US, "%.1f", fav.altitude)
                                        selectedFavoriteId = fav.id
                                        placeResults = emptyList()
                                        placeStatusText = "已填入收藏：${fav.name}"
                                        placeStatusIsError = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Bookmark,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = chipContentColor
                                    )
                                    Text(
                                        text = fav.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = chipContentColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Manual Coordinate Inputs (Aligned 2+1 layout)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    M3TextField(
                        modifier = Modifier.weight(1f),
                        value = latDraft,
                        onValueChange = {
                            latDraft = it
                            overrideError = null
                            selectedFavoriteId = null
                        },
                        title = "纬度 (WGS-84)",
                        minLines = 1,
                        maxLines = 1,
                        contentPadding = PaddingValues(vertical = 8.dp)
                    )
                    M3TextField(
                        modifier = Modifier.weight(1f),
                        value = lngDraft,
                        onValueChange = {
                            lngDraft = it
                            overrideError = null
                            selectedFavoriteId = null
                        },
                        title = "经度 (WGS-84)",
                        minLines = 1,
                        maxLines = 1,
                        contentPadding = PaddingValues(vertical = 8.dp)
                    )
                }
                M3TextField(
                    modifier = Modifier.fillMaxWidth(),
                    value = altDraft,
                    onValueChange = {
                        altDraft = it
                        overrideError = null
                        selectedFavoriteId = null
                    },
                    title = "海拔 (米)",
                    minLines = 1,
                    maxLines = 1,
                    contentPadding = PaddingValues(vertical = 8.dp)
                )
                overrideError?.let { error ->
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
        },
        confirmAction = M3DialogAction(
            text = "保存覆盖",
            onClick = {
                // All three blank clears override cleanly
                if (latDraft.isBlank() && lngDraft.isBlank() && altDraft.isBlank()) {
                    AeroLocRepository.removeAppOverride(editingPkg)
                    overrideDialogVisible = false
                    onShowMessage("已清除 $editingAppName 的独立坐标（跟随全局）")
                    return@M3DialogAction
                }
                val lat = CoordValidator.parseFiniteDouble(latDraft)
                val lng = CoordValidator.parseFiniteDouble(lngDraft)
                val alt = CoordValidator.parseFiniteDouble(altDraft)
                if (lat == null || !CoordValidator.isValidLat(lat)) {
                    overrideError = "请输入有效的纬度 (-90 ~ 90)"
                    return@M3DialogAction
                }
                if (lng == null || !CoordValidator.isValidLng(lng)) {
                    overrideError = "请输入有效的经度 (-180 ~ 180)"
                    return@M3DialogAction
                }
                if (alt == null || !CoordValidator.isValidAlt(alt)) {
                    overrideError = "请输入有效的海拔 (-500 ~ 100000 米)"
                    return@M3DialogAction
                }
                AeroLocRepository.setAppOverride(AppOverride(editingPkg, lat, lng, alt))
                overrideDialogVisible = false
                onShowMessage("已保存 $editingAppName 的独立坐标")
            }
        ),
        dismissAction = M3DialogAction(
            text = if (appOverrides.containsKey(editingPkg)) "清除覆盖" else "取消",
            onClick = {
                if (appOverrides.containsKey(editingPkg)) {
                    AeroLocRepository.removeAppOverride(editingPkg)
                    onShowMessage("已清除 $editingAppName 的独立坐标")
                }
                overrideDialogVisible = false
            }
        ),
    )
}
