package io.github.aeroloc.xposed.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog as CouiDialog
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.layout.Group as CouiGroup
import com.itos.coui.layout.Item as CouiItem
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.switch.Switch as CouiSwitch
import com.itos.coui.textfield.UnderlinedTextField
import com.itos.coui.theme.CouiTheme
import io.github.aeroloc.xposed.data.AeroLocRepository
import io.github.aeroloc.xposed.data.AppRoutingState
import io.github.aeroloc.xposed.data.filterAndSortInstalledApps
import io.github.aeroloc.xposed.model.AppOverride
import io.github.aeroloc.xposed.model.CoordValidator
import io.github.aeroloc.xposed.model.InstalledAppInfo
import io.github.aeroloc.xposed.model.PlaceSearchItem
import io.github.aeroloc.xposed.model.PlaceSearchResult
import io.github.aeroloc.xposed.model.PlaceSearcher
import io.github.aeroloc.xposed.ui.theme.TabularCompactStyle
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
    override: AppOverride?,
    cardColor: Color,
    titleColor: Color,
    summaryColor: Color,
    onEditOverride: () -> Unit,
    onCyclePolicy: () -> Unit
) {
    val rowShape = when {
        isFirst && isLast -> RoundedCornerShape(22.dp)
        isFirst -> RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
        isLast -> RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
        else -> RoundedCornerShape(0.dp)
    }
    val policyLabel = when {
        isGmsPassthrough -> "GMS 透传"
        isVirtualTarget -> "虚拟定位"
        else -> "未选择"
    }
    val policyColor = when {
        isGmsPassthrough -> MaterialTheme.colorScheme.primary
        isVirtualTarget -> MaterialTheme.colorScheme.tertiary
        else -> summaryColor
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(rowShape)
            .background(cardColor)
    ) {
        CouiItem(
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
                    CouiButton(
                        style = CouiButtonStyle.Transparent,
                        contentPadding = PaddingValues(0.dp),
                        enabled = !isGmsPassthrough,
                        onClick = onEditOverride
                    ) {
                        Icon(
                            Icons.Filled.EditLocationAlt,
                            contentDescription = "独立坐标覆盖",
                            modifier = Modifier.size(20.dp),
                            tint = if (override != null) MaterialTheme.colorScheme.primary else summaryColor
                        )
                    }
                    CouiButton(
                        style = CouiButtonStyle.Transparent,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        onClick = onCyclePolicy
                    ) {
                        Text(
                            text = policyLabel,
                            color = policyColor,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isGmsPassthrough || isVirtualTarget) {
                                FontWeight.SemiBold
                            } else {
                                FontWeight.Normal
                            }
                        )
                    }
                }
            }
        )
        if (!isLast) CouiDivider()
    }
}

@Composable
@OptIn(FlowPreview::class)
fun AppsScreen(
    contentPadding: PaddingValues,
    onShowMessage: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val isDark = CouiTheme.isDark
    val pageColors = CouiPageDefaults.themeColors()
    val appRouting by AeroLocRepository.appRouting.collectAsState(initial = AppRoutingState())
    val appCatalog by AeroLocRepository.appCatalog.collectAsState()
    val favorites by AeroLocRepository.favorites.collectAsState()
    val tileProvider by AeroLocRepository.tileProvider.collectAsState()
    val defaultSearchProvider by AeroLocRepository.defaultSearchProvider.collectAsState()
    val amapApiKey by AeroLocRepository.amapApiKey.collectAsState()
    val tencentApiKey by AeroLocRepository.tencentApiKey.collectAsState()
    val baiduApiKey by AeroLocRepository.baiduApiKey.collectAsState()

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
    var placeQuery by remember { mutableStateOf("") }
    var placeSearching by remember { mutableStateOf(false) }
    var placeResults by remember { mutableStateOf<List<PlaceSearchItem>>(emptyList()) }
    var placeStatusText by remember { mutableStateOf<String?>(null) }
    var placeStatusIsError by remember { mutableStateOf(false) }
    var selectedFavoriteId by remember { mutableStateOf<String?>(null) }

    val installedApps = appCatalog.apps
    val targetPackages = appRouting.targetPackages
    val gmsPassthroughPackages = appRouting.gmsPassthroughPackages
    val appOverrides = appRouting.appOverrides
    val effectivePackages = remember(targetPackages, gmsPassthroughPackages) {
        targetPackages + gmsPassthroughPackages
    }
    val latestEffectivePackages by rememberUpdatedState(effectivePackages)
    val latestInstalledApps by rememberUpdatedState(installedApps)
    val latestShowMessage by rememberUpdatedState(onShowMessage)

    val activeSearchSource = PlaceSearcher.resolveSource(
        tileProvider,
        defaultSearchProvider,
        amapApiKey,
        tencentApiKey,
        baiduApiKey
    )

    val triggerOverridePlaceSearch: () -> Unit = {
        if (!placeSearching && placeQuery.isNotBlank()) {
            focusManager.clearFocus()
            scope.launch {
                placeSearching = true
                placeStatusText = null
                placeStatusIsError = false
                val source = PlaceSearcher.resolveSource(
                    tileProvider,
                    defaultSearchProvider,
                    amapApiKey,
                    tencentApiKey,
                    baiduApiKey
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
                    baiduKey = baiduApiKey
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

    val windowBackdrop = rememberCouiWindowBackdrop()
    val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiDialogDefaults.material(isDark)
    } else null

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
            .map { routing -> routing.targetPackages + routing.gmsPassthroughPackages }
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
            val isGmsPassthrough = gmsPassthroughPackages.contains(app.packageName)
            val override = appOverrides[app.packageName]
            AppPolicyRow(
                app = app,
                isFirst = idx == 0,
                isLast = idx == apps.lastIndex,
                isVirtualTarget = isVirtualTarget,
                isGmsPassthrough = isGmsPassthrough,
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
                    overrideDialogVisible = true
                },
                onCyclePolicy = {
                    when {
                        isGmsPassthrough -> AeroLocRepository.toggleGmsPassthroughPackage(
                            app.packageName,
                            false
                        )
                        isVirtualTarget -> AeroLocRepository.toggleGmsPassthroughPackage(
                            app.packageName,
                            true
                        )
                        else -> AeroLocRepository.toggleTargetPackage(app.packageName, true)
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
        overscrollEffect = rememberCouiOverscrollEffect(),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // 1. Search, Refresh & System App Toggle
        item(key = "app_filter") {
            CouiGroup(
                title = "应用分流 (${effectivePackages.size} 已生效)",
                colors = pageColors
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UnderlinedTextField(
                        modifier = Modifier.weight(1f),
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "搜索应用名称或包名…",
                        minLines = 1,
                        maxLines = 1
                    )
                    CouiButton(
                        style = CouiButtonStyle.Transparent,
                        contentPadding = PaddingValues(0.dp),
                        onClick = {
                            AeroLocRepository.ensureAppCatalogLoaded(
                                priorityPackages = effectivePackages,
                                force = true,
                                reason = "manual"
                            )
                            onShowMessage("已开始刷新已安装应用列表")
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "刷新应用列表",
                            modifier = Modifier.size(20.dp),
                            tint = pageColors.summary
                        )
                    }
                }
                CouiItem(
                    title = { Text("显示系统应用", color = pageColors.title) },
                    trailing = {
                        CouiSwitch(
                            checked = showSystemApps,
                            onCheckedChange = { showSystemApps = it }
                        )
                    }
                )
            }
            Spacer(Modifier.height(14.dp))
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
                    text = "已安装应用 (${filteredApps.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = pageColors.summary
                )
            }
        }

        if (filteredApps.isEmpty()) {
            item(key = "apps_empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(pageColors.card)
                ) {
                    CouiItem(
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
    CouiDialog(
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
        confirmAction = CouiDialogAction(
            text = "移除作用域",
            onClick = {
                val request = pendingScopeRemoval ?: return@CouiDialogAction
                pendingScopeRemovals = pendingScopeRemovals.drop(1)
                AeroLocRepository.removeAppScope(request.packageName) { result ->
                    latestShowMessage(result.message)
                }
            }
        ),
        dismissAction = CouiDialogAction(
            text = "保留作用域",
            onClick = {
                if (pendingScopeRemoval != null) {
                    pendingScopeRemovals = pendingScopeRemovals.drop(1)
                    latestShowMessage("已保留 ${pendingScopeRemoval.packageName} 的 LSPosed 作用域")
                }
            }
        ),
        material = dialogMaterial,
        backdrop = windowBackdrop
    )

    // Persistent Per-App Coordinate Override Dialog
    CouiDialog(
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
                    .padding(horizontal = CouiDialogDefaults.contentPadding)
            ) {
                // 1. Place Search Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    UnderlinedTextField(
                        modifier = Modifier.weight(1f),
                        value = placeQuery,
                        onValueChange = { placeQuery = it },
                        placeholder = "搜索地点 (${activeSearchSource.label})",
                        minLines = 1,
                        maxLines = 1,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { triggerOverridePlaceSearch() }),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    )
                    CouiButton(
                        style = CouiButtonStyle.Primary,
                        contentPadding = PaddingValues(0.dp),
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
                                }
                                if (rIdx < placeResults.lastIndex) {
                                    CouiDivider()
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
                    UnderlinedTextField(
                        modifier = Modifier.weight(1f),
                        value = latDraft,
                        onValueChange = {
                            latDraft = it
                            selectedFavoriteId = null
                        },
                        title = "纬度 (WGS-84)",
                        minLines = 1,
                        maxLines = 1,
                        contentPadding = PaddingValues(vertical = 8.dp)
                    )
                    UnderlinedTextField(
                        modifier = Modifier.weight(1f),
                        value = lngDraft,
                        onValueChange = {
                            lngDraft = it
                            selectedFavoriteId = null
                        },
                        title = "经度 (WGS-84)",
                        minLines = 1,
                        maxLines = 1,
                        contentPadding = PaddingValues(vertical = 8.dp)
                    )
                }
                UnderlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    value = altDraft,
                    onValueChange = {
                        altDraft = it
                        selectedFavoriteId = null
                    },
                    title = "海拔 (米)",
                    minLines = 1,
                    maxLines = 1,
                    contentPadding = PaddingValues(vertical = 8.dp)
                )
                Spacer(Modifier.height(12.dp))
            }
        },
        confirmAction = CouiDialogAction(
            text = "保存覆盖",
            onClick = {
                // All three blank clears override cleanly
                if (latDraft.isBlank() && lngDraft.isBlank() && altDraft.isBlank()) {
                    AeroLocRepository.removeAppOverride(editingPkg)
                    overrideDialogVisible = false
                    onShowMessage("已清除 $editingAppName 的独立坐标（跟随全局）")
                    return@CouiDialogAction
                }
                val lat = CoordValidator.parseFiniteDouble(latDraft)
                val lng = CoordValidator.parseFiniteDouble(lngDraft)
                val alt = CoordValidator.parseFiniteDouble(altDraft)
                if (lat == null || !CoordValidator.isValidLat(lat)) {
                    onShowMessage("请输入有效的纬度 (-90 ~ 90)")
                    return@CouiDialogAction
                }
                if (lng == null || !CoordValidator.isValidLng(lng)) {
                    onShowMessage("请输入有效的经度 (-180 ~ 180)")
                    return@CouiDialogAction
                }
                if (alt == null || !CoordValidator.isValidAlt(alt)) {
                    onShowMessage("请输入有效的海拔 (-500 ~ 100000 米)")
                    return@CouiDialogAction
                }
                AeroLocRepository.setAppOverride(AppOverride(editingPkg, lat, lng, alt))
                overrideDialogVisible = false
                onShowMessage("已保存 $editingAppName 的独立坐标")
            }
        ),
        dismissAction = CouiDialogAction(
            text = if (appOverrides.containsKey(editingPkg)) "清除覆盖" else "取消",
            onClick = {
                if (appOverrides.containsKey(editingPkg)) {
                    AeroLocRepository.removeAppOverride(editingPkg)
                    onShowMessage("已清除 $editingAppName 的独立坐标")
                }
                overrideDialogVisible = false
            }
        ),
        material = dialogMaterial,
        backdrop = windowBackdrop
    )
}
