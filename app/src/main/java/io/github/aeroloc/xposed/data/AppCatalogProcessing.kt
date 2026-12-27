package io.github.aeroloc.xposed.data

import io.github.aeroloc.xposed.model.InstalledAppInfo
import java.util.Locale

internal fun filterAndSortInstalledApps(
    apps: List<InstalledAppInfo>,
    query: String,
    showSystemApps: Boolean,
    effectivePackages: Set<String>
): List<InstalledAppInfo> {
    val normalizedQuery = query.trim().lowercase(Locale.ROOT)
    return apps.asSequence()
        .filter { app ->
            (showSystemApps || !app.isSystem || effectivePackages.contains(app.packageName)) &&
                (normalizedQuery.isEmpty() || app.normalizedSearch.contains(normalizedQuery))
        }
        .sortedWith(
            compareByDescending<InstalledAppInfo> { effectivePackages.contains(it.packageName) }
                .thenBy { it.normalizedName }
                .thenBy { it.packageName }
        )
        .toList()
}
