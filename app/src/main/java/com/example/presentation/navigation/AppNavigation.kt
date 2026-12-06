package com.example.presentation.navigation

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import com.example.ui.theme.AppIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.presentation.contacts.ContactsScreen
import com.example.presentation.contacts.ContactsViewModel
import com.example.presentation.dialer.DialerScreen
import com.example.presentation.dialer.DialerViewModel
import com.example.presentation.messages.ChatThreadScreen
import com.example.presentation.messages.MessagesScreen
import com.example.presentation.messages.MessagesViewModel
import com.example.presentation.settings.SettingsScreen
import com.example.presentation.settings.SettingsViewModel
import com.example.presentation.vault.VaultScreen
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.appStrings
import kotlinx.serialization.Serializable

@Serializable object DialerRoute
@Serializable object ContactsRoute
@Serializable object MessagesRoute
@Serializable data class ChatThreadRoute(val address: String)
@Serializable object VaultRoute
@Serializable object SettingsRoute

private data class TopTab(
    val label: String,
    val route: Any,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

private val topTabs = listOf(
    TopTab("Dialer", DialerRoute, AppIcons.Dialpad, AppIcons.Dialpad, "nav_dialer"),
    TopTab("Contacts", ContactsRoute, AppIcons.Contacts, AppIcons.Contacts, "nav_contacts"),
    TopTab("Messages", MessagesRoute, AppIcons.Forum, AppIcons.Forum, "nav_messages"),
    TopTab("Vault", VaultRoute, Icons.Filled.Lock, Icons.Outlined.Lock, "nav_vault"),
    TopTab("SIP & Set", SettingsRoute, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
)

@Composable
fun NihadCallerRoot(
    widthSizeClass: WindowWidthSizeClass,
    initialDialNumber: String? = null,
    initialSmsTarget: String? = null,
    onConsumedDialNumber: () -> Unit = {},
    onConsumedSmsTarget: () -> Unit = {},
    onRequestRoleIntent: (String) -> Intent?
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val isCompact = widthSizeClass == WindowWidthSizeClass.Compact
    val showTopChrome = currentDest?.hasRoute<ChatThreadRoute>() != true

    val dialerVm: DialerViewModel = hiltViewModel()
    val settingsVm: SettingsViewModel = hiltViewModel()
    val settingsState by settingsVm.uiState.collectAsStateWithLifecycle()
    var syncTick by remember { mutableIntStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        dialerVm.refreshDeviceData()
        syncTick++
    }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        dialerVm.refreshDeviceData()
        settingsVm.refreshRoles()
        syncTick++
    }

    val launchContext = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                dialerVm.refreshDeviceData()
                settingsVm.refreshRoles()
                syncTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        // Only request non-restricted core permissions at launch.
        // Restricted permissions (SMS & Call Log) are blocked by Android 13–15+ Restricted Settings
        // for sideloaded APKs when requested at startup, and are cleanly granted via Default
        // Dialer/SMS RoleManager or inside the Messages screen.
        val corePerms = buildList {
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.filter { perm ->
            ContextCompat.checkSelfPermission(launchContext, perm) != PackageManager.PERMISSION_GRANTED
        }
        if (corePerms.isNotEmpty()) {
            permissionLauncher.launch(corePerms.toTypedArray())
        }
    }

    LaunchedEffect(initialDialNumber) {
        if (!initialDialNumber.isNullOrBlank()) {
            dialerVm.setNumber(initialDialNumber)
            onConsumedDialNumber()
        }
    }

    LaunchedEffect(initialSmsTarget) {
        if (!initialSmsTarget.isNullOrBlank()) {
            navController.navigate(ChatThreadRoute(initialSmsTarget))
            onConsumedSmsTarget()
        }
    }

    val requestRole: (String) -> Unit = { role ->
        onRequestRoleIntent(role)?.let { roleLauncher.launch(it) }
    }

    val navigateTab: (Any) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    CompositionLocalProvider(LocalAppLanguage provides settingsState.settings.appLanguage) {
    val strings = appStrings()

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        bottomBar = {
            if (isCompact && showTopChrome) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f),
                    tonalElevation = 6.dp
                ) {
                    topTabs.forEach { tab ->
                        val tabLabel = when (tab.route) {
                            DialerRoute -> strings.navDialer
                            ContactsRoute -> strings.navContacts
                            MessagesRoute -> strings.navMessages
                            VaultRoute -> strings.navVault
                            else -> strings.navSettings
                        }
                        val selected = currentDest?.hasRoute(tab.route::class) == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateTab(tab.route) },
                            colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                                selectedIconColor = com.example.ui.theme.TealPulse,
                                selectedTextColor = com.example.ui.theme.TealPulse,
                                indicatorColor = com.example.ui.theme.TealPulse.copy(alpha = 0.16f),
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tabLabel
                                )
                            },
                            label = { Text(tabLabel, maxLines = 1) },
                            modifier = Modifier.testTag(tab.tag)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!isCompact && showTopChrome) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    topTabs.forEach { tab ->
                        val tabLabel = when (tab.route) {
                            DialerRoute -> strings.navDialer
                            ContactsRoute -> strings.navContacts
                            MessagesRoute -> strings.navMessages
                            VaultRoute -> strings.navVault
                            else -> strings.navSettings
                        }
                        val selected = currentDest?.hasRoute(tab.route::class) == true
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTab(tab.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tabLabel
                                )
                            },
                            label = { Text(tabLabel) },
                            modifier = Modifier.testTag(tab.tag)
                        )
                    }
                }
            }

            val activeCall by dialerVm.activeCall.collectAsStateWithLifecycle()

            Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                AnimatedVisibility(visible = activeCall != null) {
                    activeCall?.let { call ->
                        val timerLabel = when (call.stage) {
                            com.example.domain.model.ActiveCallStage.DIALING -> strings.callingStatus
                            com.example.domain.model.ActiveCallStage.RINGING_INCOMING -> strings.incomingCallStatus
                            com.example.domain.model.ActiveCallStage.HOLDING -> "${strings.onHoldStatus} · %02d:%02d".format(call.elapsedSeconds / 60, call.elapsedSeconds % 60)
                            com.example.domain.model.ActiveCallStage.ACTIVE -> "%02d:%02d".format(call.elapsedSeconds / 60, call.elapsedSeconds % 60)
                            com.example.domain.model.ActiveCallStage.ENDED,
                            com.example.domain.model.ActiveCallStage.IDLE -> strings.connectingStatus
                        }
                        Surface(
                            color = com.example.ui.theme.EmeraldRegistered.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, com.example.ui.theme.EmeraldRegistered),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .clickable { dialerVm.openActiveCallScreen() }
                                .testTag("active_call_return_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(com.example.ui.theme.EmeraldRegistered, CircleShape)
                                    ) {
                                        Icon(
                                            Icons.Default.Call,
                                            contentDescription = "Active Call",
                                            tint = androidx.compose.ui.graphics.Color.Black,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        val bannerName = call.contactName?.trim()?.takeIf { it.isNotBlank() }
                                            ?: call.callerIdProfile
                                                ?.takeIf { it.isFromContacts || it.isVerified || it.isSpam }
                                                ?.name
                                                ?.trim()
                                                ?.takeIf {
                                                    it.isNotBlank() &&
                                                        !it.startsWith("Unknown", ignoreCase = true) &&
                                                        !it.equals(call.callerIdProfile.operatorOrRegion.trim(), ignoreCase = true)
                                                }
                                        val bannerTitle = bannerName ?: call.number.ifBlank { "Unknown Number" }
                                        Text(
                                            text = bannerTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                if (bannerName != null && bannerName != call.number) {
                                                    append(call.number)
                                                    append(" · ")
                                                }
                                                append("${call.routeLabel} · $timerLabel · ${strings.tapToOpenCall}")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = com.example.ui.theme.EmeraldRegistered,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { dialerVm.toggleActiveCallMute() },
                                        modifier = Modifier.size(36.dp).testTag("banner_call_mute_btn")
                                    ) {
                                        Icon(
                                            if (call.isMuted) AppIcons.MicOff else AppIcons.Mic,
                                            contentDescription = "Mute",
                                            tint = if (call.isMuted) com.example.ui.theme.AmberSim2 else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    IconButton(
                                        onClick = { dialerVm.hangupActiveCall() },
                                        modifier = Modifier.size(36.dp).testTag("banner_call_hangup_btn")
                                    ) {
                                        Icon(
                                            AppIcons.CallEnd,
                                            contentDescription = "End Call",
                                            tint = com.example.ui.theme.CrimsonRecord
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    NavHost(
                    navController = navController,
                    startDestination = DialerRoute,
                    enterTransition = { fadeIn(animationSpec = tween(120)) },
                    exitTransition = { fadeOut(animationSpec = tween(100)) },
                    popEnterTransition = { fadeIn(animationSpec = tween(120)) },
                    popExitTransition = { fadeOut(animationSpec = tween(100)) }
                ) {
                    composable<DialerRoute> {
                        DialerScreen(
                            onRequestDefaultDialer = requestRole,
                            onOpenChat = { addr -> navController.navigate(ChatThreadRoute(addr)) },
                            viewModel = dialerVm
                        )
                    }
                    composable<ContactsRoute> {
                        ContactsScreen(
                            onOpenChat = { addr -> navController.navigate(ChatThreadRoute(addr)) }
                        )
                    }
                    composable<MessagesRoute> {
                        MessagesScreen(
                            onOpenThread = { addr -> navController.navigate(ChatThreadRoute(addr)) },
                            onRequestDefaultSms = requestRole,
                            refreshTrigger = syncTick
                        )
                    }
                    composable<ChatThreadRoute>(
                        enterTransition = {
                            slideIntoContainer(
                                AnimatedContentTransitionScope.SlideDirection.Start,
                                tween(150)
                            ) + fadeIn(tween(120))
                        },
                        exitTransition = { fadeOut(tween(100)) },
                        popEnterTransition = { fadeIn(tween(120)) },
                        popExitTransition = {
                            slideOutOfContainer(
                                AnimatedContentTransitionScope.SlideDirection.End,
                                tween(140)
                            ) + fadeOut(tween(100))
                        }
                    ) { entry ->
                        val route = entry.toRoute<ChatThreadRoute>()
                        ChatThreadScreen(
                            address = route.address,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable<VaultRoute> {
                        VaultScreen()
                    }
                    composable<SettingsRoute> {
                        SettingsScreen(
                            onRequestRole = requestRole,
                            viewModel = settingsVm
                        )
                    }
                }
                }
            }
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as? android.app.Activity
    if (currentDest?.hasRoute<SettingsRoute>() != true) {
        when (val upd = settingsState.updateState) {
            is com.example.domain.model.UpdateCheckState.RemoteUpdateAvailable -> {
                val m = upd.manifest
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { settingsVm.dismissUpdateState() },
                    title = { Text("New Update Available: v${m.versionName}") },
                    text = {
                        androidx.compose.foundation.layout.Column(
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)
                        ) {
                            Text(m.releaseNotes)
                        }
                    },
                    confirmButton = {
                        androidx.compose.material3.Button(
                            onClick = { activity?.let { settingsVm.downloadAndInstallRemoteUpdate(it, m) } }
                        ) {
                            Text("Download & Install")
                        }
                    },
                    dismissButton = {
                        if (!m.mandatory) {
                            androidx.compose.material3.TextButton(
                                onClick = { settingsVm.dismissUpdateState() }
                            ) { Text("Later") }
                        }
                    }
                )
            }
            is com.example.domain.model.UpdateCheckState.Downloading -> {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = {},
                    title = { Text("Downloading ${upd.title}") },
                    text = {
                        androidx.compose.foundation.layout.Column(
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
                        ) {
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = { upd.progressPercent / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text("${upd.progressPercent}%")
                        }
                    },
                    confirmButton = {}
                )
            }
            is com.example.domain.model.UpdateCheckState.ReadyToInstall -> {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { settingsVm.dismissUpdateState() },
                    title = { Text("Update Ready to Install") },
                    text = { Text("${upd.fileName} downloaded successfully.") },
                    confirmButton = {
                        androidx.compose.material3.Button(
                            onClick = { activity?.let { settingsVm.installPendingApk(it) } }
                        ) { Text("Install APK") }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(
                            onClick = { settingsVm.dismissUpdateState() }
                        ) { Text("Close") }
                    }
                )
            }
            else -> Unit
        }
    }
    }
}
