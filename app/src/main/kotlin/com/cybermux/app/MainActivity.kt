package com.cybermux.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.cybermux.core.designsystem.CyberDrawerItem
import com.cybermux.core.designsystem.CyberDrawerSection
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.CyberMuxTheme
import com.cybermux.core.designsystem.CyberNavigationDrawerContent
import com.cybermux.core.designsystem.CyberNavigationRail
import com.cybermux.core.designsystem.FirstLaunchYouTubeScreen
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.NavDestinationItem
import com.cybermux.core.designsystem.WaterDropNavigationBar
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.localization.ProvideCyberLocalization
import com.cybermux.core.model.ProxyProtocol
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import com.cybermux.core.network.CloudflareApiClient
import com.cybermux.feature.admin.AdminScreen
import com.cybermux.feature.aether.AetherScreen
import com.cybermux.feature.aether.SingBoxScreen
import com.cybermux.feature.aether.WarpWireGuardScreen
import com.cybermux.feature.ai.AiConnectivityScreen
import com.cybermux.feature.cleanip.CleanIpScreen
import com.cybermux.feature.cloudflare.CloudflareScreen
import com.cybermux.feature.home.HomeScreen
import com.cybermux.feature.psiphon.PsiphonScreen
import com.cybermux.feature.settings.AboutScreen
import com.cybermux.feature.settings.HelpGuideScreen
import com.cybermux.feature.settings.SettingsScreen
import com.cybermux.feature.telegram.TelegramProxyCenterScreen
import com.cybermux.feature.tor.TorScreen
import com.cybermux.vpn.engines.CyberMuxVpnRuntime
import com.cybermux.vpn.engines.VpnStartRequest
import kotlinx.coroutines.launch

object CyberRoutes {
    // Primary 3 Bottom Navigation Destinations
    const val HOME = "home"
    const val PROFILES = "profiles"
    const val SETTINGS = "settings"

    // Organized Drawer & Settings Subpages
    const val CLEAN_IP = "clean_ip"
    const val SINGBOX = "singbox"
    const val AETHER = "aether"
    const val WARP_WG = "warp_wg"
    const val TOR = "tor"
    const val PSIPHON = "psiphon"
    const val TELEGRAM = "telegram"
    const val CLOUDFLARE = "cloudflare"
    const val AI = "ai"
    const val HELP = "help"
    const val ABOUT = "about"
    const val ADMIN = "admin"
}

class MainActivity : AppCompatActivity() {

    private val viewModel: CyberMuxViewModel by viewModels()

    private val vpnConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            viewModel.pendingVpnRequest?.let { req -> viewModel.startVpnNow(req) }
        } else {
            viewModel.pendingVpnRequest = null
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Notification consent is optional; VPN still operates cleanly */ }

    private val playUpdateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onPlayUpdateActivityResult(result.resultCode)
    }

    override fun onResume() {
        super.onResume()
        viewModel.onHostResume(playUpdateLauncher)
        CyberMuxVpnRuntime.psiphonRunner?.notifyAppResumed()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            val prefsLoaded by viewModel.preferencesLoaded.collectAsStateWithLifecycle()

            ProvideCyberLocalization(language = prefs.language) {
                CyberMuxTheme(
                    themeMode = prefs.themeMode,
                    dynamicColor = prefs.dynamicColor
                ) {
                    val cyber = LocalCyberColors.current
                    val showOnboarding = prefsLoaded && !prefs.onboardingDismissed
                    val useDarkSystemBars = showOnboarding || cyber.isDark
                    val view = LocalView.current

                    SideEffect {
                        val controller = WindowCompat.getInsetsController(window, view)
                        controller.isAppearanceLightStatusBars = !useDarkSystemBars
                        controller.isAppearanceLightNavigationBars = !useDarkSystemBars
                    }

                    if (!prefsLoaded) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                        )
                    } else if (showOnboarding) {
                        FirstLaunchYouTubeScreen(
                            onOpenYouTubeSubscribe = { openExternalUrl(YOUTUBE_SUBSCRIBE_URL) },
                            onCompleteOnboarding = { viewModel.dismissOnboarding() }
                        )
                    } else {
                        CyberMuxAppShell(
                            viewModel = viewModel,
                            onRequestVpnConnect = { req -> launchVpnWithConsent(req) },
                            onStartPrimaryUpdateAction = {
                                viewModel.startPrimaryUpdateAction(this@MainActivity, playUpdateLauncher)
                            },
                            onOpenOfficialChannelPage = {
                                viewModel.openOfficialChannelPage(this@MainActivity)
                            },
                            onOpenUnknownSourcesSettings = {
                                viewModel.openUnknownSourcesSettings(this@MainActivity)
                            },
                            onOpenUrl = { url -> openExternalUrl(url) },
                            onShareText = { text -> shareText(text) },
                            onOpenSystemVpnSettings = { openSystemVpnSettings() },
                            onSensitiveScreenActive = { secure -> setSecureWindowFlag(secure) }
                        )
                    }
                }
            }
        }
    }

    private fun launchVpnWithConsent(request: VpnStartRequest) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (request.proxyOnly) {
            // Proxy Only mode runs a local SOCKS5 proxy without creating a device-wide Android TUN interface
            viewModel.startVpnNow(request)
            return
        }
        val consentIntent = VpnService.prepare(this)
        if (consentIntent != null) {
            viewModel.pendingVpnRequest = request
            vpnConsentLauncher.launch(consentIntent)
        } else {
            viewModel.startVpnNow(request)
        }
    }

    private fun openExternalUrl(url: String) {
        val launched = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            startActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched && url.startsWith("tg://", ignoreCase = true)) {
            val fallback = when {
                url.startsWith("tg://proxy?", ignoreCase = true) ->
                    "https://t.me/proxy?" + url.substringAfter("tg://proxy?")
                url.startsWith("tg://socks?", ignoreCase = true) ->
                    "https://t.me/socks?" + url.substringAfter("tg://socks?")
                else -> null
            }
            if (fallback != null) {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallback))) }
            }
        }
    }

    private fun shareText(text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            startActivity(Intent.createChooser(intent, null))
        }
    }

    private fun openSystemVpnSettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
        }
    }

    private fun setSecureWindowFlag(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    companion object {
        const val YOUTUBE_CHANNEL_URL = "https://youtube.com/@CyberMux"
        const val YOUTUBE_SUBSCRIBE_URL = "https://youtube.com/@CyberMux?sub_confirmation=1"
        const val TELEGRAM_CHANNEL_URL = "https://t.me/Cyber_Mux"
    }
}

@Composable
private fun CyberMuxAppShell(
    viewModel: CyberMuxViewModel,
    onRequestVpnConnect: (VpnStartRequest) -> Unit,
    onStartPrimaryUpdateAction: () -> Unit,
    onOpenOfficialChannelPage: () -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onShareText: (String) -> Unit,
    onOpenSystemVpnSettings: () -> Unit,
    onSensitiveScreenActive: (Boolean) -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: CyberRoutes.HOME

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    // Android Back button closes drawer first before navigating back
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    // Protect Cloudflare API token, Telegram proxy secrets & Owner Admin Console screens against screenshots
    val isSensitive = currentRoute == CyberRoutes.ADMIN ||
        currentRoute == CyberRoutes.CLOUDFLARE ||
        currentRoute == CyberRoutes.TELEGRAM
    DisposableEffect(isSensitive) {
        onSensitiveScreenActive(isSensitive)
        onDispose { onSensitiveScreenActive(false) }
    }

    val tunnelState by viewModel.tunnelState.collectAsStateWithLifecycle()
    val discoveryState by viewModel.discoveryState.collectAsStateWithLifecycle()
    val connectionMemory by viewModel.connectionMemory.collectAsStateWithLifecycle()
    val rememberedWinnerLabel by viewModel.rememberedWinnerLabel.collectAsStateWithLifecycle()
    val personalWorkers by viewModel.personalWorkers.collectAsStateWithLifecycle()
    val publicProxies by viewModel.publicProxies.collectAsStateWithLifecycle()
    val verifyingProxies by viewModel.isVerifyingProxies.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val ipIntel by viewModel.ipIntelligence.collectAsStateWithLifecycle()
    val networkEnv by viewModel.networkEnvironment.collectAsStateWithLifecycle()
    val refreshingIp by viewModel.isRefreshingIp.collectAsStateWithLifecycle()
    val pingResult by viewModel.pingResult.collectAsStateWithLifecycle()
    val diagnosticsReport by viewModel.diagnosticsReport.collectAsStateWithLifecycle()
    val activeIspFp by viewModel.activeIspFingerprint.collectAsStateWithLifecycle()
    val scanProgress by viewModel.scanProgress.collectAsStateWithLifecycle()
    val allEndpoints by viewModel.allEndpoints.collectAsStateWithLifecycle()
    val recommendedForIsp by viewModel.recommendedForIsp.collectAsStateWithLifecycle()
    val favorites by viewModel.favoriteEndpoints.collectAsStateWithLifecycle()
    val scanHistory by viewModel.scanHistory.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val engineLogs by viewModel.engineLogs.collectAsStateWithLifecycle()
    val profileFeedback by viewModel.profileFeedback.collectAsStateWithLifecycle()
    val settingsFeedback by viewModel.settingsFeedback.collectAsStateWithLifecycle()
    val updateStatus by viewModel.updateStatus.collectAsStateWithLifecycle()
    val checkingUpdates by viewModel.isCheckingUpdates.collectAsStateWithLifecycle()
    val updateSnapshot by viewModel.channelUpdateSnapshot.collectAsStateWithLifecycle()
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsStateWithLifecycle()
    val warpDiagnostics by viewModel.warpDiagnostics.collectAsStateWithLifecycle()
    val isRunningWarpDiagnostics by viewModel.isRunningWarpDiagnostics.collectAsStateWithLifecycle()
    val isImportingSub by viewModel.isImportingSub.collectAsStateWithLifecycle()
    val torUpstreamFeedback by viewModel.torUpstreamFeedback.collectAsStateWithLifecycle()
    val torStatus by viewModel.torStatus.collectAsStateWithLifecycle()
    val psiphonStatus by viewModel.psiphonStatus.collectAsStateWithLifecycle()
    val telegramProxies by viewModel.telegramProxies.collectAsStateWithLifecycle()
    val isProbingTelegram by viewModel.isProbingTelegram.collectAsStateWithLifecycle()
    val torAiResults by viewModel.torAiResults.collectAsStateWithLifecycle()
    val testingTorAi by viewModel.isTestingTorAi.collectAsStateWithLifecycle()
    val cfState by viewModel.cloudflareState.collectAsStateWithLifecycle()
    val aiResults by viewModel.aiResults.collectAsStateWithLifecycle()
    val testingAllAi by viewModel.isTestingAllAi.collectAsStateWithLifecycle()
    val adminState by viewModel.adminState.collectAsStateWithLifecycle()
    val engineDescriptors by viewModel.engineDescriptors.collectAsStateWithLifecycle()
    val psiphonConfigSource by viewModel.psiphonConfigSource.collectAsStateWithLifecycle()
    val wireGuardScanReport by viewModel.wireGuardScanReport.collectAsStateWithLifecycle()

    if (showUpdateDialog && (updateSnapshot.isUpdateAvailable ||
            updateSnapshot.phase == com.cybermux.core.model.UpdateInstallPhase.READY_TO_INSTALL ||
            updateSnapshot.phase == com.cybermux.core.model.UpdateInstallPhase.DOWNLOADING ||
            updateSnapshot.phase == com.cybermux.core.model.UpdateInstallPhase.VERIFYING)
    ) {
        AppUpdateDialog(
            snapshot = updateSnapshot,
            onPrimaryAction = onStartPrimaryUpdateAction,
            onCompleteFlexibleUpdate = { viewModel.completeFlexibleUpdate() },
            onOpenOfficialChannelPage = onOpenOfficialChannelPage,
            onOpenUnknownSourcesSettings = onOpenUnknownSourcesSettings,
            onCancelDownload = { viewModel.cancelActiveUpdateDownload() },
            onRemindLater = { viewModel.remindMeLaterForUpdate() },
            onDismiss = { viewModel.dismissUpdateDialog() }
        )
    }

    var autoConnectTriggered by remember { mutableStateOf(false) }
    LaunchedEffect(preferences.autoConnectOnLaunch) {
        if (preferences.autoConnectOnLaunch && !autoConnectTriggered && tunnelState is TunnelState.Disconnected) {
            autoConnectTriggered = true
            onRequestVpnConnect(viewModel.buildStartRequest())
        }
    }

    val singBoxProfiles = remember(profiles) { profiles.filter { it.engineType == VpnEngineType.SING_BOX } }
    val wireGuardProfiles = remember(profiles) { profiles.filter { it.protocol == ProxyProtocol.WIREGUARD } }
    val activeSingBoxProfile = remember(singBoxProfiles, preferences.activeSingBoxProfileId) {
        singBoxProfiles.firstOrNull { it.id == preferences.activeSingBoxProfileId } ?: singBoxProfiles.firstOrNull()
    }

    // Simplified 3-tab bottom navigation: Home, Profiles, Settings
    val mainDestinations = listOf(
        NavDestinationItem(CyberRoutes.HOME, strings.navHome, Icons.Rounded.Home),
        NavDestinationItem(CyberRoutes.PROFILES, strings.navProfiles, CyberIcons.Profiles),
        NavDestinationItem(CyberRoutes.SETTINGS, strings.navSettings, Icons.Rounded.Settings)
    )
    val selectedTabIndex = mainDestinations.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    val showMainNavigation = mainDestinations.any { it.route == currentRoute }

    fun openDrawer() {
        scope.launch { drawerState.open() }
    }

    fun navigateTop(route: String) {
        scope.launch { drawerState.close() }
        if (currentRoute == route) return
        navController.navigate(route) {
            popUpTo(CyberRoutes.HOME) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun navigateSubpage(route: String) {
        scope.launch { drawerState.close() }
        if (currentRoute == route) return
        navController.navigate(route) {
            launchSingleTop = true
        }
    }

    // Categorized Hamburger Navigation Drawer (zero broken links, zero confusing duplicates)
    val drawerSections = listOf(
        CyberDrawerSection(
            title = strings.drawerSectionMain,
            items = listOf(
                CyberDrawerItem(
                    id = "home",
                    label = strings.navHome,
                    icon = Icons.Rounded.Home,
                    selected = currentRoute == CyberRoutes.HOME,
                    onClick = { navigateTop(CyberRoutes.HOME) }
                ),
                CyberDrawerItem(
                    id = "profiles",
                    label = strings.drawerConnectionProfiles,
                    icon = CyberIcons.Profiles,
                    badge = if (profiles.isNotEmpty()) "${profiles.size}" else null,
                    selected = currentRoute == CyberRoutes.PROFILES,
                    onClick = { navigateTop(CyberRoutes.PROFILES) }
                ),
                CyberDrawerItem(
                    id = "clean_ip",
                    label = strings.scannerTitle,
                    icon = CyberIcons.Radar,
                    selected = currentRoute == CyberRoutes.CLEAN_IP,
                    onClick = { navigateSubpage(CyberRoutes.CLEAN_IP) }
                )
            )
        ),
        CyberDrawerSection(
            title = strings.drawerSectionEngines,
            items = listOf(
                CyberDrawerItem(
                    id = "singbox",
                    label = strings.engineSingBox,
                    icon = CyberIcons.Layers,
                    badge = if (singBoxProfiles.isNotEmpty()) "${singBoxProfiles.size}" else null,
                    selected = currentRoute == CyberRoutes.SINGBOX,
                    onClick = { navigateSubpage(CyberRoutes.SINGBOX) }
                ),
                CyberDrawerItem(
                    id = "aether",
                    label = strings.engineAetherMasque,
                    icon = CyberIcons.Hub,
                    badge = "v2.5.0",
                    selected = currentRoute == CyberRoutes.AETHER,
                    onClick = { navigateSubpage(CyberRoutes.AETHER) }
                ),
                CyberDrawerItem(
                    id = "warp_wg",
                    label = strings.warpWgTitle,
                    icon = CyberIcons.Shield,
                    selected = currentRoute == CyberRoutes.WARP_WG,
                    onClick = { navigateSubpage(CyberRoutes.WARP_WG) }
                ),
                CyberDrawerItem(
                    id = "tor",
                    label = strings.engineTor,
                    icon = CyberIcons.Globe,
                    badge = if (torStatus.isRunning) "ON" else null,
                    selected = currentRoute == CyberRoutes.TOR,
                    onClick = { navigateSubpage(CyberRoutes.TOR) }
                ),
                CyberDrawerItem(
                    id = "psiphon",
                    label = strings.enginePsiphon,
                    icon = CyberIcons.Shield,
                    badge = if ((tunnelState as? TunnelState.Connected)?.engine == VpnEngineType.PSIPHON) "ON" else null,
                    selected = currentRoute == CyberRoutes.PSIPHON,
                    onClick = { navigateSubpage(CyberRoutes.PSIPHON) }
                )
            )
        ),
        CyberDrawerSection(
            title = strings.drawerSectionTools,
            items = listOf(
                CyberDrawerItem(
                    id = "ping",
                    label = strings.drawerPingTest,
                    icon = CyberIcons.Speed,
                    badge = pingResult.latencyMs?.let { "${it}ms" },
                    onClick = {
                        navigateTop(CyberRoutes.HOME)
                        viewModel.testHomePing()
                    }
                ),
                CyberDrawerItem(
                    id = "diagnostics",
                    label = strings.drawerDiagnostics,
                    icon = CyberIcons.HeartPulse,
                    selected = currentRoute == CyberRoutes.AI,
                    onClick = { navigateSubpage(CyberRoutes.AI) }
                ),
                CyberDrawerItem(
                    id = "telegram_proxies",
                    label = strings.telegramCenterTitle,
                    icon = Icons.AutoMirrored.Rounded.Send,
                    badge = telegramProxies.count { it.verifiedReachable }.takeIf { it > 0 }?.toString(),
                    selected = currentRoute == CyberRoutes.TELEGRAM,
                    onClick = { navigateSubpage(CyberRoutes.TELEGRAM) }
                ),
                CyberDrawerItem(
                    id = "dns",
                    label = strings.drawerDnsSettings,
                    icon = CyberIcons.Dns,
                    badge = preferences.dnsPreset.displayName.substringBefore(' '),
                    onClick = { navigateTop(CyberRoutes.SETTINGS) }
                )
            )
        ),
        CyberDrawerSection(
            title = strings.drawerSectionCloudflare,
            items = listOf(
                CyberDrawerItem(
                    id = "cloudflare_worker",
                    label = strings.drawerMyWorker,
                    icon = CyberIcons.Cloud,
                    badge = when {
                        personalWorkers.any { it.isTunnelCapable } -> "${personalWorkers.count { it.isTunnelCapable }} LIVE"
                        cfState.activeWorkerUrl.isNotBlank() -> "LIVE"
                        else -> null
                    },
                    selected = currentRoute == CyberRoutes.CLOUDFLARE,
                    onClick = { navigateSubpage(CyberRoutes.CLOUDFLARE) }
                )
            )
        ),
        CyberDrawerSection(
            title = strings.drawerSectionApp,
            items = listOf(
                CyberDrawerItem(
                    id = "settings",
                    label = strings.navSettings,
                    icon = Icons.Rounded.Settings,
                    selected = currentRoute == CyberRoutes.SETTINGS,
                    onClick = { navigateTop(CyberRoutes.SETTINGS) }
                ),
                CyberDrawerItem(
                    id = "help",
                    label = strings.drawerHelpGuide,
                    icon = CyberIcons.Help,
                    selected = currentRoute == CyberRoutes.HELP,
                    onClick = { navigateSubpage(CyberRoutes.HELP) }
                ),
                CyberDrawerItem(
                    id = "about",
                    label = strings.settingsAbout,
                    icon = CyberIcons.Info,
                    selected = currentRoute == CyberRoutes.ABOUT,
                    onClick = { navigateSubpage(CyberRoutes.ABOUT) }
                )
            )
        )
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = showMainNavigation || drawerState.isOpen,
        drawerContent = {
            CyberNavigationDrawerContent(
                tunnelState = tunnelState,
                versionLabel = "v${BuildConfig.VERSION_NAME}",
                sections = drawerSections
            )
        }
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(cyber.heroGlowStart, cyber.heroGlowEnd, MaterialTheme.colorScheme.background)
                    )
                )
        ) {
            val useRail = maxWidth >= 600.dp

            Row(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                if (useRail && showMainNavigation) {
                    CyberNavigationRail(
                        items = mainDestinations,
                        selectedIndex = selectedTabIndex,
                        onSelect = { idx -> navigateTop(mainDestinations[idx].route) },
                        onOpenDrawer = { openDrawer() }
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = CyberRoutes.HOME,
                        enterTransition = { fadeIn(tween(180)) },
                        exitTransition = { fadeOut(tween(140)) },
                        popEnterTransition = { fadeIn(tween(180)) },
                        popExitTransition = { fadeOut(tween(140)) },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // 1. HOME (Single horizontal top nav row — zero duplicate bottom bar on Home)
                        composable(CyberRoutes.HOME) {
                            HomeScreen(
                                tunnelState = tunnelState,
                                preferences = preferences,
                                ipIntelligence = ipIntel,
                                networkEnv = networkEnv,
                                isRefreshingIp = refreshingIp,
                                pingResult = pingResult,
                                activeSingBoxProfile = activeSingBoxProfile,
                                singBoxProfileCount = singBoxProfiles.size,
                                personalWorkers = personalWorkers,
                                discoveryState = discoveryState,
                                rememberedWinnerLabel = rememberedWinnerLabel,
                                engineLogs = engineLogs,
                                onOpenDrawer = { openDrawer() },
                                onToggleConnect = {
                                    when (tunnelState) {
                                        TunnelState.Disconnecting -> Unit
                                        is TunnelState.Connected,
                                        is TunnelState.Connecting,
                                        is TunnelState.Reconnecting -> viewModel.disconnectVpn()
                                        else -> onRequestVpnConnect(viewModel.buildStartRequest())
                                    }
                                },
                                onStopAction = { viewModel.stopTunnelOrScan() },
                                onSelectConnectionMode = { viewModel.setConnectionMode(it) },
                                onSelectEngine = { viewModel.setSelectedEngine(it) },
                                onSelectAetherMode = { viewModel.setSelectedAetherMode(it) },
                                onSelectPsiphonRegion = { viewModel.setPsiphonEgressRegion(it) },
                                onSelectTorCountry = { viewModel.setTorExitCountry(it) },
                                onRefreshIp = { viewModel.refreshIpIntelligence() },
                                onTestPing = { viewModel.testHomePing() },
                                onNewScan = { navigateSubpage(CyberRoutes.CLEAN_IP) },
                                onClearLogs = { viewModel.clearEngineLogs() },
                                onNavigateCleanIp = { navigateSubpage(CyberRoutes.CLEAN_IP) },
                                onNavigateProfiles = { navigateTop(CyberRoutes.PROFILES) },
                                onNavigateSettings = { navigateTop(CyberRoutes.SETTINGS) },
                                onNavigateCloudflare = { navigateSubpage(CyberRoutes.CLOUDFLARE) },
                                onNavigateAether = { navigateSubpage(CyberRoutes.AETHER) },
                                onNavigatePsiphon = { navigateSubpage(CyberRoutes.PSIPHON) },
                                onNavigateTor = { navigateSubpage(CyberRoutes.TOR) },
                                onNavigateTelegram = { navigateSubpage(CyberRoutes.TELEGRAM) },
                                onNavigateAbout = { navigateSubpage(CyberRoutes.ABOUT) },
                                onNavigateWarp = { navigateSubpage(CyberRoutes.WARP_WG) },
                                onConnectPersonalWorker = { workerId ->
                                    viewModel.setActivePersonalWorkerId(workerId)
                                    viewModel.setSelectedEngine(VpnEngineType.PERSONAL_WORKER)
                                    onRequestVpnConnect(
                                        viewModel.buildStartRequest(
                                            engineOverride = VpnEngineType.PERSONAL_WORKER,
                                            personalWorkerIdOverride = workerId
                                        )
                                    )
                                },
                                onRediscover = {
                                    viewModel.setSelectedEngine(VpnEngineType.AUTO_BEST)
                                    onRequestVpnConnect(
                                        viewModel.buildStartRequest(
                                            engineOverride = VpnEngineType.AUTO_BEST,
                                            forceRediscover = true
                                        )
                                    )
                                },
                                engineDescriptors = engineDescriptors,
                                onToggleChainMode = { viewModel.setChainEnabled(it) },
                                onSelectChainPair = { hop1, hop2 -> viewModel.setChainHops(hop1, hop2) },
                                onSelectWarpTransportMode = { viewModel.setWarpTransportMode(it) }
                            )
                        }

                        // 2. PROFILES (Unified sing-box, WireGuard, OpenVPN & Public Proxies Manager)
                        composable(CyberRoutes.PROFILES) {
                            SingBoxScreen(
                                profiles = profiles,
                                activeProfileId = preferences.activeSingBoxProfileId,
                                feedback = profileFeedback,
                                onSaveValidatedProfile = { viewModel.saveValidatedProfile(it) },
                                onUpdateProfile = { p, name, raw -> viewModel.updateProfile(p, name, raw) },
                                onSelectActiveProfile = { viewModel.setActiveSingBoxProfile(it) },
                                onDeleteProfile = { viewModel.deleteProfile(it) },
                                onConnectProfile = { profile ->
                                    val targetEngine = if (profile.protocol == ProxyProtocol.WIREGUARD) {
                                        VpnEngineType.WARP_WIREGUARD
                                    } else {
                                        VpnEngineType.SING_BOX
                                    }
                                    viewModel.setSelectedEngine(targetEngine)
                                    onRequestVpnConnect(viewModel.buildStartRequest(engineOverride = targetEngine, profile = profile))
                                    navigateTop(CyberRoutes.HOME)
                                },
                                onTestProfile = { viewModel.testProfileLatency(it) },
                                onExportBackupJson = { viewModel.exportProfilesBackupJson() },
                                onRestoreBackupJson = { viewModel.restoreProfilesFromBackupJson(it) },
                                publicProxies = publicProxies,
                                isVerifyingProxies = verifyingProxies,
                                onImportPublicProxies = { raw, src -> viewModel.importPublicProxies(raw, src) },
                                onVerifyPublicProxies = { viewModel.verifyAllPublicProxies() },
                                onPruneDeadPublicProxies = { viewModel.pruneDeadPublicProxies() },
                                onDeletePublicProxy = { viewModel.deletePublicProxy(it) },
                                onConnectPublicProxy = { ep ->
                                    val tempProfile = viewModel.buildProfileForPublicProxy(ep)
                                    viewModel.setSelectedEngine(VpnEngineType.SING_BOX)
                                    onRequestVpnConnect(
                                        viewModel.buildStartRequest(
                                            engineOverride = VpnEngineType.SING_BOX,
                                            profile = tempProfile
                                        )
                                    )
                                    navigateTop(CyberRoutes.HOME)
                                },
                                onImportSubscriptionUrl = { viewModel.importSubscriptionUrl(it) },
                                onSaveBatchProfiles = { viewModel.saveBatchProfiles(it) },
                                onSelectFastestProfile = { viewModel.selectFastestProfile() },
                                isBusyImportingSub = isImportingSub,
                                onBack = { navigateTop(CyberRoutes.HOME) },
                                onOpenDrawer = { openDrawer() }
                            )
                        }

                        // 3. SETTINGS
                        composable(CyberRoutes.SETTINGS) {
                            SettingsScreen(
                                preferences = preferences,
                                appVersionName = BuildConfig.VERSION_NAME,
                                distributionChannel = viewModel.distributionChannel,
                                singBoxProfileCount = singBoxProfiles.size,
                                wireGuardProfileCount = wireGuardProfiles.size,
                                psiphonSponsorConfigured = psiphonConfigSource != com.cybermux.core.model.PsiphonConfigSource.UNCONFIGURED,
                                telegramProxyCount = telegramProxies.count { it.verifiedReachable },
                                updateStatusMessage = updateStatus,
                                updateAvailableTag = if (updateSnapshot.isUpdateAvailable) {
                                    updateSnapshot.releaseTag.ifBlank { updateSnapshot.availableVersionName }
                                } else null,
                                updateReadyToInstall = updateSnapshot.phase == com.cybermux.core.model.UpdateInstallPhase.READY_TO_INSTALL,
                                isCheckingUpdates = checkingUpdates,
                                settingsFeedback = settingsFeedback,
                                onOpenDrawer = { openDrawer() },
                                onSelectLanguage = { viewModel.setLanguage(it) },
                                onSelectTheme = { viewModel.setThemeMode(it) },
                                onToggleDynamicColor = { viewModel.setDynamicColor(it) },
                                onToggleNotifications = { viewModel.setNotificationsEnabled(it) },
                                onToggleAutoConnectLaunch = { viewModel.setAutoConnectOnLaunch(it) },
                                onToggleAutoScanNetwork = { viewModel.setAutoScanOnNetworkChange(it) },
                                onToggleAutoReconnect = { viewModel.setAutoReconnect(it) },
                                onToggleRememberWinners = { viewModel.setSmartConnectRememberWinners(it) },
                                onSelectConnectionTimeoutSec = { viewModel.setConnectionTimeoutSec(it) },
                                onToggleIpv6 = { viewModel.setEnableIpv6(it) },
                                onSelectDnsPreset = { viewModel.setDnsPreset(it) },
                                onSaveCustomDns = { p, s -> viewModel.setCustomDns(p, s) },
                                onSelectSplitTunnelMode = { viewModel.setSplitTunnelMode(it) },
                                onSaveScannerConfig = { t, c, pr -> viewModel.setScannerConfig(t, c, pr) },
                                onToggleMinimalLogs = { viewModel.setPrivacyMinimalLogs(it) },
                                onOpenSystemVpnSettings = onOpenSystemVpnSettings,
                                onOpenAetherSettings = { navigateSubpage(CyberRoutes.AETHER) },
                                onOpenSingBoxImporter = { navigateSubpage(CyberRoutes.SINGBOX) },
                                onOpenWarpWgSettings = { navigateSubpage(CyberRoutes.WARP_WG) },
                                onOpenTorSettings = { navigateSubpage(CyberRoutes.TOR) },
                                onOpenPsiphonSettings = { navigateSubpage(CyberRoutes.PSIPHON) },
                                onOpenTelegramProxyCenter = { navigateSubpage(CyberRoutes.TELEGRAM) },
                                onOpenCleanIpScanner = { navigateSubpage(CyberRoutes.CLEAN_IP) },
                                onOpenDiagnostics = { navigateSubpage(CyberRoutes.AI) },
                                onOpenCloudflareManager = { navigateSubpage(CyberRoutes.CLOUDFLARE) },
                                onOpenHelp = { navigateSubpage(CyberRoutes.HELP) },
                                onOpenAbout = { navigateSubpage(CyberRoutes.ABOUT) },
                                onClearCache = { viewModel.clearCache() },
                                onClearConnectionMemory = { viewModel.clearConnectionMemory() },
                                onResetPreferences = { viewModel.resetPreferences() },
                                onClearVaultSecrets = { viewModel.clearEncryptedVault() },
                                onCheckForUpdates = { viewModel.checkForUpdates(userInitiated = true) },
                                onOpenUpdateDialog = { viewModel.openUpdateDialog() }
                            )
                        }

                        // SUBPAGE: CLEAN IP SCANNER
                        composable(CyberRoutes.CLEAN_IP) {
                            CleanIpScreen(
                                scanProgress = scanProgress,
                                ipIntelligence = ipIntel,
                                networkEnv = networkEnv,
                                activeIspFingerprint = activeIspFp,
                                allEndpoints = allEndpoints,
                                recommendedForIsp = recommendedForIsp,
                                favorites = favorites,
                                scanHistory = scanHistory,
                                selectedEndpointAddress = preferences.selectedEndpointAddress,
                                onStartQuickScan = { mode -> viewModel.startEndpointScan(mode = mode, deep = false) },
                                onStartDeepScan = { mode -> viewModel.startEndpointScan(mode = mode, deep = true) },
                                onStopScan = { viewModel.stopEndpointScan() },
                                onToggleFavorite = { viewModel.toggleEndpointFavorite(it) },
                                onPingEndpoint = { viewModel.pingScannedEndpoint(it) },
                                onUseAndConnect = { ep ->
                                    viewModel.selectEndpointAddress(ep.address)
                                    viewModel.setSelectedEngine(VpnEngineType.WARP_WIREGUARD)
                                    onRequestVpnConnect(
                                        viewModel.buildStartRequest(
                                            engineOverride = VpnEngineType.WARP_WIREGUARD,
                                            endpointOverride = ep.address
                                        )
                                    )
                                    navigateTop(CyberRoutes.HOME)
                                },
                                onUseForPersonalWorker = { ep ->
                                    val applied = viewModel.applyScannedEdgeIpToActiveWorker(ep)
                                    if (applied) {
                                        val activeId = preferences.activePersonalWorkerId
                                            .ifBlank { personalWorkers.firstOrNull { it.isTunnelCapable }?.id.orEmpty() }
                                        if (activeId.isNotBlank()) {
                                            viewModel.setSelectedEngine(VpnEngineType.PERSONAL_WORKER)
                                            onRequestVpnConnect(
                                                viewModel.buildStartRequest(
                                                    engineOverride = VpnEngineType.PERSONAL_WORKER,
                                                    personalWorkerIdOverride = activeId
                                                )
                                            )
                                            navigateTop(CyberRoutes.HOME)
                                        }
                                    } else {
                                        navigateSubpage(CyberRoutes.CLOUDFLARE)
                                    }
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        // SUBPAGE: SING-BOX IMPORTER (when entered from Drawer > VPN Engines or Settings)
                        composable(CyberRoutes.SINGBOX) {
                            SingBoxScreen(
                                profiles = profiles,
                                activeProfileId = preferences.activeSingBoxProfileId,
                                feedback = profileFeedback,
                                onSaveValidatedProfile = { viewModel.saveValidatedProfile(it) },
                                onUpdateProfile = { p, name, raw -> viewModel.updateProfile(p, name, raw) },
                                onSelectActiveProfile = { viewModel.setActiveSingBoxProfile(it) },
                                onDeleteProfile = { viewModel.deleteProfile(it) },
                                onConnectProfile = { profile ->
                                    val targetEngine = if (profile.protocol == ProxyProtocol.WIREGUARD) {
                                        VpnEngineType.WARP_WIREGUARD
                                    } else {
                                        VpnEngineType.SING_BOX
                                    }
                                    viewModel.setSelectedEngine(targetEngine)
                                    onRequestVpnConnect(viewModel.buildStartRequest(engineOverride = targetEngine, profile = profile))
                                    navigateTop(CyberRoutes.HOME)
                                },
                                onTestProfile = { viewModel.testProfileLatency(it) },
                                onExportBackupJson = { viewModel.exportProfilesBackupJson() },
                                onRestoreBackupJson = { viewModel.restoreProfilesFromBackupJson(it) },
                                publicProxies = publicProxies,
                                isVerifyingProxies = verifyingProxies,
                                onImportPublicProxies = { raw, src -> viewModel.importPublicProxies(raw, src) },
                                onVerifyPublicProxies = { viewModel.verifyAllPublicProxies() },
                                onPruneDeadPublicProxies = { viewModel.pruneDeadPublicProxies() },
                                onDeletePublicProxy = { viewModel.deletePublicProxy(it) },
                                onConnectPublicProxy = { ep ->
                                    val tempProfile = viewModel.buildProfileForPublicProxy(ep)
                                    viewModel.setSelectedEngine(VpnEngineType.SING_BOX)
                                    onRequestVpnConnect(
                                        viewModel.buildStartRequest(
                                            engineOverride = VpnEngineType.SING_BOX,
                                            profile = tempProfile
                                        )
                                    )
                                    navigateTop(CyberRoutes.HOME)
                                },
                                onImportSubscriptionUrl = { viewModel.importSubscriptionUrl(it) },
                                onSaveBatchProfiles = { viewModel.saveBatchProfiles(it) },
                                onSelectFastestProfile = { viewModel.selectFastestProfile() },
                                isBusyImportingSub = isImportingSub,
                                onBack = { navController.popBackStack() },
                                onOpenDrawer = null
                            )
                        }

                        // SUBPAGE: AETHER CORE v2.5.0
                        composable(CyberRoutes.AETHER) {
                            AetherScreen(
                                tunnelState = tunnelState,
                                selectedAetherMode = preferences.selectedAetherMode,
                                selectedScanMode = preferences.aetherScanMode,
                                selectedOpener = preferences.aetherOpener,
                                fragmentH2Enabled = preferences.aetherFragmentH2,
                                discoveryState = discoveryState,
                                connectionMemory = connectionMemory,
                                engineLogs = engineLogs,
                                onSelectAetherMode = { viewModel.setSelectedAetherMode(it) },
                                onSelectScanMode = { viewModel.setAetherScanMode(it) },
                                onSelectOpener = { viewModel.setAetherOpener(it) },
                                onToggleFragmentH2 = { viewModel.setAetherFragmentH2(it) },
                                onRunProtocolDiscovery = { viewModel.discoverAetherProtocols() },
                                onClearConnectionMemory = { viewModel.clearConnectionMemory() },
                                onConnectAether = { mode, nat64, exitFilter ->
                                    viewModel.setSelectedAetherMode(mode)
                                    viewModel.setSelectedEngine(VpnEngineType.AETHER_MASQUE)
                                    onRequestVpnConnect(
                                        viewModel.buildStartRequest(
                                            engineOverride = VpnEngineType.AETHER_MASQUE,
                                            aetherModeOverride = mode,
                                            nat64Country = nat64,
                                            exitLocationFilter = exitFilter
                                        )
                                    )
                                },
                                onDisconnect = { viewModel.disconnectVpn() },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        // SUBPAGE: WARP & WIREGUARD
                        composable(CyberRoutes.WARP_WG) {
                            WarpWireGuardScreen(
                                mtu = preferences.mtu,
                                selectedEndpoint = preferences.selectedEndpointAddress,
                                wireGuardProfiles = wireGuardProfiles,
                                feedback = profileFeedback,
                                diagnosticsReport = warpDiagnostics,
                                isRunningDiagnostics = isRunningWarpDiagnostics,
                                onRunDiagnostics = { viewModel.runWarpDiagnostics() },
                                onSelectMtu = { viewModel.setMtu(it) },
                                onResetWarpIdentity = { viewModel.resetWarpIdentity() },
                                onOpenCleanIpScanner = { navigateSubpage(CyberRoutes.CLEAN_IP) },
                                onImportWireGuardConf = { name, raw -> viewModel.importProfile(name, raw) },
                                onConnectWireGuardProfile = { profile ->
                                    viewModel.setSelectedEngine(VpnEngineType.WARP_WIREGUARD)
                                    onRequestVpnConnect(viewModel.buildStartRequest(profile = profile))
                                    navigateTop(CyberRoutes.HOME)
                                },
                                onTestProfile = { viewModel.testProfileLatency(it) },
                                onDeleteProfile = { viewModel.deleteProfile(it) },
                                onBack = { navController.popBackStack() },
                                warpTransportMode = preferences.warpTransportMode,
                                amneziaJc = preferences.warpAmneziaJc,
                                amneziaJmin = preferences.warpAmneziaJmin,
                                amneziaJmax = preferences.warpAmneziaJmax,
                                onSelectWarpTransportMode = { viewModel.setWarpTransportMode(it) },
                                onUpdateAmneziaParams = { jc, jmin, jmax -> viewModel.setWarpAmneziaParams(jc, jmin, jmax) },
                                onExportWarpConf = { onReady -> viewModel.exportWarpConf(onReady) },
                                wireGuardScanReport = wireGuardScanReport,
                                onSmartScanWireGuardProfile = { profile, altRaw ->
                                    viewModel.smartScanWireGuardProfile(profile, altRaw)
                                },
                                onApplyVerifiedWireGuardEndpoint = { profile, result ->
                                    viewModel.applyVerifiedWireGuardEndpoint(profile, result)
                                }
                            )
                        }

                        // SUBPAGE: TOR NETWORK
                        composable(CyberRoutes.TOR) {
                            TorScreen(
                                torStatus = torStatus,
                                vpnModeEnabled = preferences.torVpnMode,
                                autoRetryEnabled = preferences.torAutoRetry,
                                selectedExitCountry = preferences.torExitCountryCode,
                                torAiResults = torAiResults,
                                isTestingTorAi = testingTorAi,
                                onToggleVpnMode = { viewModel.setTorVpnMode(it) },
                                onToggleAutoRetry = { viewModel.setTorAutoRetry(it) },
                                onSelectExitCountry = { viewModel.setTorExitCountry(it) },
                                onStartTor = {
                                    if (preferences.torVpnMode) {
                                        viewModel.setSelectedEngine(VpnEngineType.TOR)
                                        onRequestVpnConnect(viewModel.buildStartRequest(engineOverride = VpnEngineType.TOR))
                                    } else {
                                        viewModel.startTorProxyOnly()
                                    }
                                },
                                onStopTor = { viewModel.stopTor() },
                                onNewIdentity = { viewModel.requestTorNewIdentity() },
                                onVerifyExitIp = { viewModel.verifyTorExitIp() },
                                onTestAiViaTor = { viewModel.testAiServicesViaTor() },
                                onBack = { navController.popBackStack() },
                                upstreamProxyUrl = preferences.torUpstreamProxy,
                                upstreamProxyEnabled = preferences.torUpstreamProxyEnabled,
                                upstreamFallbackToDirect = preferences.torUpstreamFallbackToDirect,
                                upstreamProxyFeedback = torUpstreamFeedback,
                                onSaveUpstreamProxy = { viewModel.setTorUpstreamProxy(it) },
                                onToggleUpstreamProxyEnabled = { viewModel.setTorUpstreamProxyEnabled(it) },
                                onToggleUpstreamFallback = { viewModel.setTorUpstreamFallbackToDirect(it) },
                                onTestUpstreamProxy = { viewModel.testTorUpstreamProxy(it) }
                            )
                        }

                        // SUBPAGE: PSIPHON NETWORK (psiphon-tunnel-core v2.0.44 — zero manual Sponsor ID inputs)
                        composable(CyberRoutes.PSIPHON) {
                            PsiphonScreen(
                                psiphonStatus = psiphonStatus,
                                egressRegion = preferences.psiphonEgressRegion,
                                tunnelState = tunnelState,
                                onSelectEgressRegion = { viewModel.setPsiphonEgressRegion(it) },
                                onConnectPsiphon = {
                                    viewModel.setSelectedEngine(VpnEngineType.PSIPHON)
                                    onRequestVpnConnect(viewModel.buildStartRequest(engineOverride = VpnEngineType.PSIPHON))
                                },
                                onDisconnect = { viewModel.disconnectVpn() },
                                onBack = { navController.popBackStack() },
                                configSource = psiphonConfigSource,
                                hasAuthorizedPartnerConfig = psiphonConfigSource != com.cybermux.core.model.PsiphonConfigSource.UNCONFIGURED,
                                transportStrategy = preferences.psiphonTransportStrategy,
                                upstreamProxyUrl = preferences.psiphonUpstreamProxy,
                                recentLogs = engineLogs,
                                onSelectTransportStrategy = { viewModel.setPsiphonTransportStrategy(it) },
                                onUpstreamProxyChange = { viewModel.setPsiphonUpstreamProxy(it) },
                                onImportOfficialConfigJson = { viewModel.importPsiphonConfigJson(it) },
                                onClearImportedConfig = { viewModel.clearImportedPsiphonConfig() }
                            )
                        }

                        // SUBPAGE: TELEGRAM PROXY — AUTOMATIC DISCOVERY ONLY (MTProto + SOCKS5)
                        composable(CyberRoutes.TELEGRAM) {
                            TelegramProxyCenterScreen(
                                proxies = telegramProxies,
                                isProbing = isProbingTelegram,
                                feedback = profileFeedback,
                                onProbeAll = { viewModel.probeAllTelegramProxies() },
                                onProbeSingle = { viewModel.probeTelegramProxy(it) },
                                onToggleFavorite = { viewModel.toggleTelegramProxyFavorite(it) },
                                onDelete = { viewModel.deleteTelegramProxy(it.id) },
                                onPruneDead = { viewModel.pruneDeadTelegramProxies() },
                                onOpenInTelegram = { link -> onOpenUrl(link) },
                                onShareLink = { link -> onShareText(link) },
                                onBack = { navController.popBackStack() },
                                onAutoScanPublicSources = { viewModel.autoScanTelegramProxies() }
                            )
                        }

                        // SUBPAGE: SELF-SERVICE PERSONAL CLOUDFLARE WORKER MANAGER
                        composable(CyberRoutes.CLOUDFLARE) {
                            CloudflareScreen(
                                state = cfState,
                                onOpenTokenPage = { onOpenUrl(CloudflareApiClient.CLOUDFLARE_API_TOKENS_URL) },
                                onConnectToken = { viewModel.connectCloudflareToken(it) },
                                onDisconnectToken = { viewModel.disconnectCloudflareToken() },
                                onRefreshWorkers = { viewModel.refreshCloudflareWorkers() },
                                onCreateMyWorker = { name, tpl, wsPath, cleanEdge, proxyFb, doh, frag ->
                                    viewModel.createMyCloudflareWorker(
                                        customName = name,
                                        template = tpl,
                                        wsPath = wsPath,
                                        cleanEdgeIp = cleanEdge,
                                        proxyFallback = proxyFb,
                                        dohUpstream = doh,
                                        enableTlsFragment = frag
                                    )
                                },
                                onUpdateWorker = { worker, tpl -> viewModel.updateCloudflareWorker(worker, tpl) },
                                onConnectExistingWorker = { name, url -> viewModel.connectExistingWorker(name, url) },
                                onDeleteWorker = { viewModel.deleteCloudflareWorker(it) },
                                onTestWorkerHealth = { viewModel.testCloudflareWorkerHealth(it) },
                                onConnectPersonalWorker = { workerId ->
                                    viewModel.setActivePersonalWorkerId(workerId)
                                    viewModel.setSelectedEngine(VpnEngineType.PERSONAL_WORKER)
                                    onRequestVpnConnect(
                                        viewModel.buildStartRequest(
                                            engineOverride = VpnEngineType.PERSONAL_WORKER,
                                            personalWorkerIdOverride = workerId
                                        )
                                    )
                                    navigateTop(CyberRoutes.HOME)
                                },
                                onTestPersonalWorkerHealth = { viewModel.testPersonalWorkerHealth(it) },
                                onRedeployPersonalWorker = { viewModel.redeployPersonalWorker(it) },
                                onDeletePersonalWorker = { viewModel.deletePersonalWorker(it) },
                                onUpdatePersonalWorkerCleanEdgeIp = { id, ip ->
                                    viewModel.setPersonalWorkerCleanEdgeIp(id, ip)
                                },
                                onAnalyzeErrorCode = { viewModel.analyzeCloudflareErrorCode(it) },
                                onBack = { navController.popBackStack() },
                                onTogglePersonalWorkerTrojan = { id, useTrojan ->
                                    viewModel.togglePersonalWorkerTrojan(id, useTrojan)
                                },
                                onUpdatePersonalWorkerCustomDomain = { id, domain ->
                                    viewModel.updatePersonalWorkerCustomDomain(id, domain)
                                },
                                onCopyPersonalWorkerUri = { pw, useTrojan ->
                                    viewModel.copyPersonalWorkerUri(pw, useTrojan)
                                },
                                onExportPersonalWorkerJson = { pw ->
                                    viewModel.exportPersonalWorkerJson(pw)
                                },
                                onImportPersonalWorkerToSingBox = { pw, useTrojan ->
                                    viewModel.importPersonalWorkerToSingBox(pw, useTrojan)
                                },
                                onRegeneratePersonalWorkerCredentials = { pw ->
                                    viewModel.regeneratePersonalWorkerCredentials(pw)
                                },
                                onOpenWorkerDashboard = { scriptName, workerUrl, wsPath, cleanEdgeIp ->
                                    viewModel.openCloudflareWorkerDashboard(scriptName, workerUrl, wsPath, cleanEdgeIp)
                                },
                                onSetWorkerPlainTextVar = { scriptName, key, value ->
                                    viewModel.setCloudflareWorkerPlainTextVar(scriptName, key, value)
                                },
                                onSetWorkerSecret = { scriptName, key, value ->
                                    viewModel.setCloudflareWorkerSecret(scriptName, key, value)
                                },
                                onDeleteWorkerSecret = { scriptName, key ->
                                    viewModel.deleteCloudflareWorkerSecret(scriptName, key)
                                },
                                onAttachWorkerDomain = { scriptName, zoneId, hostname ->
                                    viewModel.attachCloudflareWorkerDomain(scriptName, zoneId, hostname)
                                },
                                onDeleteWorkerDomain = { scriptName, domainId ->
                                    viewModel.deleteCloudflareWorkerDomain(scriptName, domainId)
                                },
                                onLoadZoneRoutes = { zoneId ->
                                    viewModel.loadCloudflareZoneRoutes(zoneId)
                                },
                                onCreateZoneRoute = { zoneId, pattern, scriptName ->
                                    viewModel.createCloudflareZoneRoute(zoneId, pattern, scriptName)
                                },
                                onDeleteZoneRoute = { zoneId, routeId ->
                                    viewModel.deleteCloudflareZoneRoute(zoneId, routeId)
                                },
                                onStartWorkerTail = { scriptName ->
                                    viewModel.startCloudflareWorkerTail(scriptName)
                                },
                                onFetchWorkerDiagnostics = { workerUrl ->
                                    viewModel.fetchCloudflareWorkerDiagnostics(workerUrl)
                                },
                                onTestWorkerWebSocket101 = { dialHost, sniHost, wsPath ->
                                    viewModel.testCloudflareWorkerWebSocket101(dialHost, sniHost, wsPath)
                                }
                            )
                        }

                        // SUBPAGE: NETWORK TOOLS & DIAGNOSTICS (IP Intel, Dual-Stack, DNS/DoH, Stability, AI)
                        composable(CyberRoutes.AI) {
                            AiConnectivityScreen(
                                ipIntelligence = ipIntel,
                                diagnosticsReport = diagnosticsReport,
                                results = aiResults,
                                isTestingAll = testingAllAi,
                                observedPublicIp = (tunnelState as? TunnelState.Connected)?.exitIp ?: ipIntel.ip,
                                onRefreshIp = { viewModel.refreshIpIntelligence() },
                                onRunFullDiagnostics = { viewModel.runFullNetworkDiagnostics() },
                                onRunAllTests = { viewModel.runAllAiConnectivityTests() },
                                onTestSingle = { viewModel.runSingleAiConnectivityTest(it) },
                                onOpenService = onOpenUrl,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        // SUBPAGE: HELP & USER GUIDE
                        composable(CyberRoutes.HELP) {
                            HelpGuideScreen(
                                onOpenYouTubeChannel = { onOpenUrl(MainActivity.YOUTUBE_CHANNEL_URL) },
                                onOpenTelegramChannel = { onOpenUrl(MainActivity.TELEGRAM_CHANNEL_URL) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        // SUBPAGE: ABOUT MUXVPN (includes About > Updates)
                        composable(CyberRoutes.ABOUT) {
                            AboutScreen(
                                appVersionName = BuildConfig.VERSION_NAME,
                                updateSnapshot = updateSnapshot,
                                onCheckForUpdates = { viewModel.checkForUpdates(userInitiated = true) },
                                onStartPrimaryUpdateAction = onStartPrimaryUpdateAction,
                                onCompleteFlexibleUpdate = { viewModel.completeFlexibleUpdate() },
                                onOpenOfficialChannelPage = onOpenOfficialChannelPage,
                                onOpenUnknownSourcesSettings = onOpenUnknownSourcesSettings,
                                onCancelUpdateDownload = { viewModel.cancelActiveUpdateDownload() },
                                onOpenYouTubeSubscribe = { onOpenUrl(MainActivity.YOUTUBE_SUBSCRIBE_URL) },
                                onOpenYouTubeChannel = { onOpenUrl(MainActivity.YOUTUBE_CHANNEL_URL) },
                                onOpenTelegramChannel = { onOpenUrl(MainActivity.TELEGRAM_CHANNEL_URL) },
                                onOpenAdminConsole = { navigateSubpage(CyberRoutes.ADMIN) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        // SUBPAGE: HIDDEN OWNER ADMIN CONSOLE
                        composable(CyberRoutes.ADMIN) {
                            AdminScreen(
                                state = adminState,
                                defaultWorkerUrl = preferences.adminWorkerUrl,
                                onAuthenticate = { url, code -> viewModel.authenticateAdmin(url, code) },
                                onRefreshDashboard = { viewModel.refreshAdminDashboard() },
                                onUpdateRemoteConfig = { maint, scanner, flags, protos ->
                                    viewModel.updateAdminRemoteConfig(maint, scanner, flags, protos)
                                },
                                onSignOut = { viewModel.signOutAdmin() },
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }

                    // Show compact bottom bar only on secondary main tabs; Home uses the single horizontal top nav row
                    if (!useRail && showMainNavigation && currentRoute != CyberRoutes.HOME) {
                        WaterDropNavigationBar(
                            items = mainDestinations,
                            selectedIndex = selectedTabIndex,
                            onSelect = { idx -> navigateTop(mainDestinations[idx].route) },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }
            }
        }
    }
}
