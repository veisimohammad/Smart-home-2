package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.domain.model.AppLanguage
import com.example.ui.i18n.EnglishStrings
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.PersianStrings
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.LogsScreen
import com.example.ui.screens.RelaysControlScreen
import com.example.ui.screens.ScenesScreen
import com.example.ui.screens.SecurityScreen
import com.example.ui.screens.SensorsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.UsersScreen
import com.example.ui.theme.LocalSmartHomeColors
import com.example.ui.theme.SmartHomeTheme
import com.example.ui.viewmodel.SmartHomeViewModel

object Routes {
    const val HOME = "home"
    const val CONTROLS = "controls"
    const val SCENES = "scenes"
    const val SECURITY = "security"
    const val SETTINGS = "settings"
    const val SENSORS = "sensors"
    const val USERS = "users"
    const val LOGS = "logs"
}

private data class BottomNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val tag: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartHomeApp(
    viewModel: SmartHomeViewModel = viewModel(),
) {
    val authSession by viewModel.authSession.collectAsStateWithLifecycle()
    val relays by viewModel.relays.collectAsStateWithLifecycle()
    val scenes by viewModel.scenes.collectAsStateWithLifecycle()
    val securityStatus by viewModel.securityStatus.collectAsStateWithLifecycle()
    val sensors by viewModel.sensors.collectAsStateWithLifecycle()
    val powerTelemetry by viewModel.powerTelemetry.collectAsStateWithLifecycle()
    val hardwareStatus by viewModel.hardwareStatus.collectAsStateWithLifecycle()
    val users by viewModel.users.collectAsStateWithLifecycle()
    val eventLogs by viewModel.eventLogs.collectAsStateWithLifecycle()
    val sceneProgress by viewModel.sceneProgress.collectAsStateWithLifecycle()
    val relaySchedules by viewModel.relaySchedules.collectAsStateWithLifecycle()
    val connectionStatus by viewModel.connectionStatus.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.operationBannerMessage.collectAsStateWithLifecycle()

    LaunchedEffect(preferences.serverConfig) {
        viewModel.connectToServerOnStartup(preferences.serverConfig)
    }

    val strings = if (preferences.language == AppLanguage.PERSIAN) PersianStrings else EnglishStrings
    val layoutDirection = if (strings.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {},
    )
    LaunchedEffect(authSession.isLoggedIn) {
        if (authSession.isLoggedIn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    SmartHomeTheme(darkTheme = preferences.darkTheme) {
        CompositionLocalProvider(
            LocalAppStrings provides strings,
            LocalLayoutDirection provides layoutDirection,
        ) {
            val smartColors = LocalSmartHomeColors.current
            if (!authSession.isLoggedIn) {
                LoginScreen(
                    authSession = authSession,
                    connectionStatus = connectionStatus,
                    lastUsername = preferences.lastUsername,
                    onLogin = viewModel::login,
                    onEnterOfflinePreview = viewModel::enterOfflinePreview,
                )
            } else {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route ?: Routes.HOME
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(bannerMessage) {
                    val msg = bannerMessage
                    if (!msg.isNullOrBlank()) {
                        snackbarHostState.showSnackbar(msg)
                        viewModel.clearBannerMessage()
                    }
                }

                val mainTabs = listOf(
                    BottomNavTab(Routes.HOME, strings.navHome, Icons.Rounded.Home, "nav_home"),
                    BottomNavTab(Routes.CONTROLS, strings.navControls, Icons.Rounded.ToggleOn, "nav_controls"),
                    BottomNavTab(Routes.SCENES, strings.navScenes, Icons.Rounded.AutoAwesome, "nav_scenes"),
                    BottomNavTab(Routes.SECURITY, strings.navSecurity, Icons.Rounded.Security, "nav_security"),
                    BottomNavTab(Routes.SETTINGS, strings.navSettings, Icons.Rounded.Settings, "nav_settings"),
                )
                val isSecondaryScreen = currentRoute in setOf(Routes.SENSORS, Routes.USERS, Routes.LOGS)

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 720.dp

                    Scaffold(
                        containerColor = smartColors.primaryBg,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                        topBar = {
                            if (isSecondaryScreen) {
                                val title = when (currentRoute) {
                                    Routes.SENSORS -> strings.sensorsTitle
                                    Routes.USERS -> strings.usersTitle
                                    Routes.LOGS -> strings.logsTitle
                                    else -> strings.appName
                                }
                                TopAppBar(
                                    title = { Text(title) },
                                    navigationIcon = {
                                        IconButton(onClick = { navController.popBackStack() }) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                                contentDescription = stringResource(R.string.cd_back),
                                            )
                                        }
                                    },
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = smartColors.primaryBg,
                                        titleContentColor = smartColors.textPrimary,
                                        navigationIconContentColor = smartColors.primaryAccent,
                                    ),
                                )
                            }
                        },
                        bottomBar = {
                            if (!useRail && !isSecondaryScreen) {
                                NavigationBar(
                                    containerColor = smartColors.secondaryBg,
                                    contentColor = smartColors.textPrimary,
                                    tonalElevation = 0.dp,
                                ) {
                                    mainTabs.forEach { tab ->
                                        val selected = currentRoute == tab.route
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = {
                                                navController.navigate(tab.route) {
                                                    popUpTo(navController.graph.findStartDestination().id) {
                                                        saveState = true
                                                    }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            },
                                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                                            label = { Text(tab.label) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = smartColors.primaryAccent,
                                                selectedTextColor = smartColors.primaryAccent,
                                                indicatorColor = smartColors.primaryAccent.copy(alpha = 0.18f),
                                                unselectedIconColor = smartColors.textSecondary,
                                                unselectedTextColor = smartColors.textSecondary,
                                            ),
                                            modifier = Modifier.testTag(tab.tag),
                                        )
                                    }
                                }
                            }
                        },
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(smartColors.primaryBg, smartColors.secondaryBg)
                                    )
                                )
                                .padding(innerPadding)
                        ) {
                            if (useRail && !isSecondaryScreen) {
                                NavigationRail(
                                    containerColor = smartColors.secondaryBg,
                                    modifier = Modifier.fillMaxHeight(),
                                ) {
                                    mainTabs.forEach { tab ->
                                        val selected = currentRoute == tab.route
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = {
                                                navController.navigate(tab.route) {
                                                    popUpTo(navController.graph.findStartDestination().id) {
                                                        saveState = true
                                                    }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            },
                                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                                            label = { Text(tab.label) },
                                            modifier = Modifier.testTag(tab.tag),
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                NavHost(
                                    navController = navController,
                                    startDestination = Routes.HOME,
                                ) {
                                    composable(Routes.HOME) {
                                        DashboardScreen(
                                            authSession = authSession,
                                            buildingName = preferences.serverConfig.buildingName,
                                            languageCode = preferences.language.code,
                                            connectionStatus = connectionStatus,
                                            relays = relays,
                                            securityStatus = securityStatus,
                                            sensors = sensors,
                                            powerTelemetry = powerTelemetry,
                                            hardwareStatus = hardwareStatus,
                                            onRefresh = viewModel::requestFullRefresh,
                                            onLogout = viewModel::logout,
                                            onNavigateToRelays = { navController.navigate(Routes.CONTROLS) },
                                            onNavigateToScenes = { navController.navigate(Routes.SCENES) },
                                            onNavigateToSecurity = { navController.navigate(Routes.SECURITY) },
                                            onNavigateToSensors = { navController.navigate(Routes.SENSORS) },
                                            onNavigateToLogs = { navController.navigate(Routes.LOGS) },
                                            onNavigateToUsers = { navController.navigate(Routes.USERS) },
                                        )
                                    }
                                    composable(Routes.CONTROLS) {
                                        RelaysControlScreen(
                                            authSession = authSession,
                                            connectionStatus = connectionStatus,
                                            relays = relays,
                                            relaySchedules = relaySchedules,
                                            languageCode = preferences.language.code,
                                            onRefreshSchedules = viewModel::refreshRelaySchedules,
                                            onNavigateHome = { navController.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = false }; launchSingleTop = true } },
                                            onSaveSchedule = viewModel::saveRelaySchedule,
                                            onDeleteSchedule = viewModel::deleteRelaySchedule,
                                            onToggleRelay = viewModel::toggleRelay,
                                            onMasterControl = viewModel::setAllRelays,
                                            onUpdateRelayMetadata = viewModel::updateRelayMetadata,
                                        )
                                    }
                                    composable(Routes.SCENES) {
                                        ScenesScreen(
                                            authSession = authSession,
                                            connectionStatus = connectionStatus,
                                            scenes = scenes,
                                            relays = relays,
                                            sceneProgress = sceneProgress,
                                            onExecuteScene = viewModel::executeScene,
                                            onSaveScene = viewModel::saveScene,
                                            onDeleteScene = viewModel::deleteScene,
                                            onClearProgress = viewModel::clearSceneProgress,
                                        )
                                    }
                                    composable(Routes.SECURITY) {
                                        SecurityScreen(
                                            authSession = authSession,
                                            securityStatus = securityStatus,
                                            sensors = sensors,
                                            languageCode = preferences.language.code,
                                            onSecurityAction = { action, sensorIds -> viewModel.sendSecurityAction(action, sensorIds) },
                                        )
                                    }
                                    composable(Routes.SETTINGS) {
                                        SettingsScreen(
                                            authSession = authSession,
                                            preferences = preferences,
                                            onSaveServerConfig = { config, reconnect -> viewModel.updateServerConfig(config, reconnect) },
                                            onLanguageChange = viewModel::updateLanguage,
                                            onThemeChange = viewModel::updateDarkTheme,
                                            onNotificationPrefsChange = viewModel::updateNotificationPrefs,
                                            onActiveRelayCountChange = viewModel::updateActiveRelayCount,
                                            onChangePassword = { current, new -> viewModel.changeOwnPassword(current, new) },
                                            onLogout = viewModel::logout,
                                        )
                                    }
                                    composable(Routes.SENSORS) {
                                        SensorsScreen(
                                            sensors = sensors,
                                            languageCode = preferences.language.code,
                                        )
                                    }
                                    composable(Routes.USERS) {
                                        UsersScreen(
                                            authSession = authSession,
                                            users = users,
                                            onRefreshUsers = viewModel::refreshUsers,
                                            onCreateUser = viewModel::createUser,
                                            onUpdateUser = viewModel::updateUser,
                                            onDeleteUser = viewModel::deleteUser,
                                        )
                                    }
                                    composable(Routes.LOGS) {
                                        if (authSession.role.key == "admin") {
                                            LogsScreen(
                                                logs = eventLogs,
                                                languageCode = preferences.language.code,
                                                onClearHistory = viewModel::clearEventHistory,
                                            )
                                        } else {
                                            LaunchedEffect(authSession.role.key) {
                                                navController.navigate(Routes.HOME) {
                                                    popUpTo(Routes.HOME) { inclusive = false }
                                                    launchSingleTop = true
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
