package io.github.aeroloc.xposed

import io.github.aeroloc.xposed.data.filterAndSortInstalledApps
import io.github.aeroloc.xposed.model.InstalledAppInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCatalogProcessingTest {
    private val apps = listOf(
        InstalledAppInfo("com.example.zeta", "Zeta", false),
        InstalledAppInfo("com.example.alpha", "Alpha", false),
        InstalledAppInfo("com.android.systemui", "System UI", true),
        InstalledAppInfo("com.example.camera", "Camera", false)
    )

    @Test
    fun effectiveAppsArePinnedBeforeOtherApps() {
        val result = filterAndSortInstalledApps(
            apps = apps,
            query = "",
            showSystemApps = false,
            effectivePackages = setOf("com.example.zeta", "com.example.camera")
        )

        assertEquals(
            listOf("com.example.camera", "com.example.zeta", "com.example.alpha"),
            result.map { it.packageName }
        )
    }

    @Test
    fun systemAppsAreHiddenUnlessSelectedOrExplicitlyShown() {
        val hidden = filterAndSortInstalledApps(apps, "", false, emptySet())
        assertTrue(hidden.none { it.packageName == "com.android.systemui" })

        val selected = filterAndSortInstalledApps(apps, "", false, setOf("com.android.systemui"))
        assertTrue(selected.any { it.packageName == "com.android.systemui" })

        val shown = filterAndSortInstalledApps(apps, "", true, emptySet())
        assertTrue(shown.any { it.packageName == "com.android.systemui" })
    }

    @Test
    fun searchUsesPrecomputedNameAndPackageText() {
        val result = filterAndSortInstalledApps(apps, "EXAMPLE.CAMERA", false, emptySet())
        assertEquals(listOf("com.example.camera"), result.map { it.packageName })
    }
}
