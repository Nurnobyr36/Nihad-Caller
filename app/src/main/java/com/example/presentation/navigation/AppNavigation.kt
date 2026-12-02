package com.example.presentation.navigation

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.presentation.contacts.ContactsScreen
import com.example.presentation.dialer.DialerScreen
import com.example.presentation.dialer.DialerViewModel
import com.example.presentation.messages.ChatThreadScreen
import com.example.presentation.messages.MessagesScreen
import com.example.presentation.settings.SettingsScreen
import com.example.presentation.settings.SettingsViewModel
import com.example.presentation.vault.VaultScreen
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
    TopTab("Dialer", DialerRoute, Icons.Filled.Dialpad, Icons.Outlined.Dialpad, "nav_dialer"),
    TopTab("Contacts", ContactsRoute, Icons.Filled.Contacts, Icons.Outlined.Contacts, "nav_contacts"),
    TopTab("Messages", MessagesRoute, Icons.Filled.Forum, Icons.Outlined.Forum, "nav_messages"),
    TopTab("Vault", VaultRoute, Icons.Filled.Lock, Icons.Outlined.Lock, "nav_vault"),
    TopTab("SIP & Set", SettingsRoute, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
)

@Composable
fun NihadCallerRoot(
    widthSizeClass: WindowWidthSizeClass,
    initialDialNumber: String? = null,
    initialSmsTarget: String? = null,
    onRequestRoleIntent: (String) -> Intent?
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val isCompact = widthSizeClass == WindowWidthSizeClass.Compact
    val showTopChrome = currentDest?.hasRoute<ChatThreadRoute>() != true

    val dialerVm: DialerViewModel = hiltViewModel()
    val settingsVm: SettingsViewModel = hiltViewModel()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        dialerVm.refreshDeviceData()
    }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        dialerVm.refreshDeviceData()
        settingsVm.refreshRoles()
    }

    LaunchedEffect(Unit) {
        val perms = buildList {
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.READ_CALL_LOG)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.SEND_SMS)
            add(Manifest.permission.RECEIVE_SMS)
            add(Manifest.permission.READ_SMS)
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    LaunchedEffect(initialDialNumber) {
        if (!initialDialNumber.isNullOrBlank()) {
            dialerVm.setNumber(initialDialNumber)
        }
    }

    LaunchedEffect(initialSmsTarget) {
        if (!initialSmsTarget.isNullOrBlank()) {
            navController.navigate(ChatThreadRoute(initialSmsTarget))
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

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (isCompact && showTopChrome) {
                NavigationBar {
                    topTabs.forEach { tab ->
                        val selected = currentDest?.hasRoute(tab.route::class) == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateTab(tab.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label
                                )
                            },
                            label = { Text(tab.label, maxLines = 1) },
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
                NavigationRail {
                    topTabs.forEach { tab ->
                        val selected = currentDest?.hasRoute(tab.route::class) == true
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTab(tab.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label
                                )
                            },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag(tab.tag)
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                NavHost(
                    navController = navController,
                    startDestination = DialerRoute
                ) {
                    composable<DialerRoute> {
                        DialerScreen(
                            onRequestDefaultDialer = requestRole,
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
                            onRequestDefaultSms = requestRole
                        )
                    }
                    composable<ChatThreadRoute> { entry ->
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
