package io.github.aeroloc.xposed.ui

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.aeroloc.xposed.data.AeroLocRepository
import io.github.aeroloc.xposed.ui.components.AeroLocBottomBar
import io.github.aeroloc.xposed.ui.components.AeroLocNavigationRail
import io.github.aeroloc.xposed.ui.components.AeroLocTab
import io.github.aeroloc.xposed.ui.screens.AppsScreen
import io.github.aeroloc.xposed.ui.screens.EngineScreen
import io.github.aeroloc.xposed.ui.screens.LocationScreen
import io.github.aeroloc.xposed.ui.screens.RouteScreen
import io.github.aeroloc.xposed.ui.theme.AeroLocTheme

@Composable
fun AeroLocApp() {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val darkModeOverride by AeroLocRepository.darkModeOverride.collectAsState()
    var selectedTab by rememberSaveable { mutableStateOf(AeroLocTab.LOCATION) }
    var navigationVersion by rememberSaveable { mutableStateOf(0) }

    val showMessage: (String) -> Unit = remember(context) {
        { message ->
            if (Looper.myLooper() == Looper.getMainLooper()) {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            } else {
                mainHandler.post { Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
            }
        }
    }

    AeroLocTheme(darkModeOverride = darkModeOverride) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp
            val selectTab: (AeroLocTab) -> Unit = { tab ->
                selectedTab = tab
                navigationVersion++
            }
            Row(modifier = Modifier.fillMaxSize()) {
                if (useRail) {
                    AeroLocNavigationRail(selectedTab, onSelectTab = selectTab)
                }
                val colors = MaterialTheme.colorScheme
                Scaffold(
                    modifier = Modifier.weight(1f),
                    containerColor = colors.background,
                    topBar = {
                TopAppBar(
                                title = {
                                    Text(
                                        when (selectedTab) {
                                            AeroLocTab.LOCATION -> "定位"
                                            AeroLocTab.ROUTE -> "轨迹"
                                            AeroLocTab.APPS -> "应用"
                                            AeroLocTab.ENGINE -> "引擎"
                                        }
                                    )
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = colors.background,
                                    scrolledContainerColor = colors.surfaceContainer
                                )
                )
                    },
                    bottomBar = {
                        if (!useRail) {
                            AeroLocBottomBar(selectedTab, onSelectTab = selectTab)
                        }
                    }
                ) { contentPadding ->
                    key(selectedTab, useRail, navigationVersion) {
                        when (selectedTab) {
                            AeroLocTab.LOCATION -> LocationScreen(contentPadding, showMessage)
                            AeroLocTab.ROUTE -> RouteScreen(contentPadding, showMessage)
                            AeroLocTab.APPS -> AppsScreen(contentPadding, showMessage)
                            AeroLocTab.ENGINE -> EngineScreen(contentPadding, showMessage)
                        }
                    }
                }
            }
        }
    }
}
