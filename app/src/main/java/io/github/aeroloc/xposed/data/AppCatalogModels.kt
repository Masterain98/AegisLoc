package io.github.aeroloc.xposed.data

import io.github.aeroloc.xposed.model.InstalledAppInfo
import io.github.aeroloc.xposed.model.AppOverride

data class AppCatalogState(
    val apps: List<InstalledAppInfo> = emptyList(),
    val isRefreshing: Boolean = false,
    val isComplete: Boolean = false,
    val lastError: String? = null,
    val lastRefreshReason: String? = null,
    val refreshCount: Int = 0
)

data class ScopeOperationResult(
    val success: Boolean,
    val message: String
)

data class AppRoutingState(
    val targetPackages: Set<String> = emptySet(),
    val gmsPassthroughPackages: Set<String> = emptySet(),
    val appOverrides: Map<String, AppOverride> = emptyMap()
)
