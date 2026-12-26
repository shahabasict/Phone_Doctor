package com.example.phonedoctor.ui.navigation

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.phonedoctor.domain.checks.CheckModule
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.charging.ChargingScreen
import com.example.phonedoctor.ui.charging.SessionDetailScreen
import com.example.phonedoctor.ui.checks.ChecksScreen
import com.example.phonedoctor.ui.checks.audio.AudioCheckScreen
import com.example.phonedoctor.ui.checks.drain.DrainCheckScreen
import com.example.phonedoctor.ui.checks.input.InputCheckScreen
import com.example.phonedoctor.ui.checks.network.NetworkCheckScreen
import com.example.phonedoctor.ui.checks.screen.ScreenCheckScreen
import com.example.phonedoctor.ui.checks.system.SystemCheckScreen
import com.example.phonedoctor.ui.history.CheckHistoryScreen
import com.example.phonedoctor.ui.history.HistoryScreen
import com.example.phonedoctor.ui.home.HomeScreen
import com.example.phonedoctor.ui.settings.SettingsScreen
import com.example.phonedoctor.ui.theme.PdColors

data class DeepLink(val sessionId: Long, val openTag: Boolean)

private enum class TopLevel(val label: String, val icon: ImageVector, val route: Any) {
    HOME("Home", Icons.Rounded.SpaceDashboard, HomeRoute),
    CHARGING("Charging", Icons.Rounded.Bolt, ChargingRoute),
    CHECKS("Checks", Icons.Rounded.TaskAlt, ChecksRoute),
    HISTORY("History", Icons.Rounded.History, HistoryRoute),
}

private fun NavDestination?.isOn(route: Any): Boolean = this?.hierarchy?.any { it.hasRoute(route::class) } == true

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PhoneDoctorRoot(deepLink: DeepLink?, onDeepLinkConsumed: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val dest = entry?.destination
    val showBar = TopLevel.entries.any { dest.isOn(it.route) }

    LaunchedEffect(deepLink) {
        if (deepLink != null) {
            nav.navigate(SessionDetailRoute(deepLink.sessionId, deepLink.openTag))
            onDeepLinkConsumed()
        }
    }

    Scaffold(
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        containerColor = PdColors.Background,
        contentWindowInsets = WindowInsets(0),
        bottomBar = { if (showBar) BottomBar(nav, dest) },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = HomeRoute,
            modifier = Modifier
                .padding(padding)
                .then(if (showBar) Modifier else Modifier.navigationBarsPadding()),
        ) {
            composable<HomeRoute> {
                HomeScreen(
                    onOpenSettings = { nav.navigate(SettingsRoute) },
                    onOpenSession = { nav.navigate(SessionDetailRoute(it)) },
                    onOpenModule = { nav.navigate(CheckModuleRoute(it.name)) },
                    onOpenCharging = { nav.switchTab(ChargingRoute) },
                )
            }
            composable<ChargingRoute> {
                ChargingScreen(onOpenSession = { nav.navigate(SessionDetailRoute(it)) })
            }
            composable<ChecksRoute> {
                ChecksScreen(
                    onOpenModule = { nav.navigate(CheckModuleRoute(it.name)) },
                    onOpenCharging = { nav.switchTab(ChargingRoute) },
                )
            }
            composable<HistoryRoute> {
                HistoryScreen(onOpenType = { nav.navigate(CheckHistoryRoute(it.name)) })
            }
            composable<SettingsRoute> { SettingsScreen(onBack = { nav.popBackStack() }) }
            composable<SessionDetailRoute> { SessionDetailScreen(onBack = { nav.popBackStack() }) }
            composable<CheckHistoryRoute> { CheckHistoryScreen(onBack = { nav.popBackStack() }) }
            composable<CheckModuleRoute> { backStack ->
                val module = CheckModule.valueOf(backStack.toRoute<CheckModuleRoute>().module)
                val back = { nav.popBackStack(); Unit }
                val history = { t: CheckType -> nav.navigate(CheckHistoryRoute(t.name)) }
                when (module) {
                    CheckModule.DRAIN -> DrainCheckScreen(onBack = back, onHistory = history)
                    CheckModule.AUDIO -> AudioCheckScreen(onBack = back, onHistory = history)
                    CheckModule.INPUT -> InputCheckScreen(onBack = back, onHistory = history)
                    CheckModule.SYSTEM -> SystemCheckScreen(onBack = back, onHistory = history)
                    CheckModule.NETWORK -> NetworkCheckScreen(onBack = back, onHistory = history)
                    CheckModule.SCREEN -> ScreenCheckScreen(onBack = back, onHistory = history)
                }
            }
        }
    }
}

private fun NavHostController.switchTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun BottomBar(nav: NavHostController, dest: NavDestination?) {
    NavigationBar(
        containerColor = PdColors.Surface,
        tonalElevation = androidx.compose.ui.unit.Dp(0f),
        modifier = Modifier.border(width = androidx.compose.ui.unit.Dp(1f), color = PdColors.OutlineSoft),
    ) {
        TopLevel.entries.forEach { item ->
            val selected = dest.isOn(item.route)
            NavigationBarItem(
                selected = selected,
                onClick = { nav.switchTab(item.route) },
                icon = { Icon(item.icon, contentDescription = item.label) },
                label = { Text(item.label, style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier.testTag("nav_${item.name.lowercase()}"),
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = PdColors.Accent,
                    selectedTextColor = PdColors.TextPrimary,
                    indicatorColor = PdColors.AccentDim,
                    unselectedIconColor = PdColors.TextTertiary,
                    unselectedTextColor = PdColors.TextTertiary,
                ),
            )
        }
    }
}
