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
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.cybermux.core.designsystem.CyberMuxTheme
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
import com.cybermux.feature.admin.AdminScreen
import com.cybermux.feature.aether.AetherScreen
import com.cybermux.feature.aether.SingBoxScreen
import com.cybermux.feature.aether.WarpWireGuardScreen
import com.cybermux.feature.ai.AiConnectivityScreen
import com.cybermux.feature.cleanip.CleanIpScreen
import com.cybermux.feature.cloudflare.CloudflareScreen
import com.cybermux.feature.home.HomeScreen
import com.cybermux.feature.settings.AboutScreen
import com.cybermux.feature.settings.SettingsScreen
import com.cybermux.feature.tor.TorScreen
import com.cybermux.vpn.engines.VpnStartRequest

object CyberRoutes {
    // Primary 3 Bottom Navigation Destinations
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val ABOUT = "about"

    // Organized Subpages (Settings > VPN Engines / Advanced Network / Home shortcuts)
    const val CLEAN_IP = "clean_ip"
    const val SINGBOX = "singbox"
    const val AETHER = "aether"
    const val WARP_WG = "warp_wg"
    const val TOR = "tor"
    const val CLOUDFLARE = "cloudflare"
    const val AI = "ai"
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

                    // Synchronize Android status bar & navigation bar icon contrast with active theme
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
                            onOpenUrl = { url -> openExternalUrl(url) },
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
        val consentIntent = VpnService.prepare(this)
        if (consentIntent != null) {
            viewModel.pendingVpnRequest = request
            vpnConsentLauncher.launch(consentIntent)
        } else {
            viewModel.startVpnNow(request)
        }
    }

    private fun openExternalUrl(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            startActivity(intent)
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
    onOpenUrl: (String) -> Unit,
    onOpenSystemVpnSettings: () -> Unit,
    onSensitiveScreenActive: (Boolean) -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: CyberRoutes.HOME

    // Protect Cloudflare API token & Owner Admin Console screens against screenshots
    val isSensitive = currentRoute == CyberRoutes.ADMIN || currentRoute == CyberRoutes.CLOUDFLARE
    DisposableEffect(isSensitive) {
        onSensitiveScreenActive(isSensitive)
        onDispose { onSensitiveScreenActive(false) }
    }

    val tunnelState by viewModel.tunnelState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val ipIntel by viewModel.ipIntelligence.collectAsStateWithLifecycle()
    val networkEnv by viewModel.networkEnvironment.collectAsStateWithLifecycle()
    val refreshingIp by viewModel.isRefreshingIp.collectAsStateWithLifecycle()
    val pingResult by viewModel.pingResult.collectAsStateWithLifecycle()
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
    val torStatus by viewModel.torStatus.collectAsStateWithLifecycle()
    val cfState by viewModel.cloudflareState.collectAsStateWithLifecycle()
    val aiResults by viewModel.aiResults.collectAsStateWithLifecycle()
    val testingAllAi by viewModel.isTestingAllAi.collectAsStateWithLifecycle()
    val adminState by viewModel.adminState.collectAsStateWithLifecycle()

    // Optional startup auto-connect once per app session when user enabled it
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

    // Simplified 3-tab bottom navigation: Home, Settings, About
    val mainDestinations = listOf(
        NavDestinationItem(CyberRoutes.HOME, strings.navHome, Icons.Rounded.Home),
        NavDestinationItem(CyberRoutes.SETTINGS, strings.navSettings, Icons.Rounded.Settings),
        NavDestinationItem(CyberRoutes.ABOUT, strings.navAbout, Icons.Rounded.Info)
    )
    val selectedTabIndex = mainDestinations.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    val showMainNavigation = mainDestinations.any { it.route == currentRoute }

    fun navigateTop(route: String) {
        if (currentRoute == route) return
        navController.navigate(route) {
            popUpTo(CyberRoutes.HOME) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun navigateSubpage(route: String) {
        if (currentRoute == route) return
        navController.navigate(route) {
            launchSingleTop = true
        }
    }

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
                    onSelect = { idx -> navigateTop(mainDestinations[idx].route) }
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
                    // 1. HOME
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
                            onToggleConnect = {
                                if (tunnelState is TunnelState.Connected ||
                                    tunnelState is TunnelState.Connecting ||
                                    tunnelState is TunnelState.Reconnecting
                                ) {
                                    viewModel.disconnectVpn()
                                } else {
                                    onRequestVpnConnect(viewModel.buildStartRequest())
                                }
                            },
                            onSelectEngine = { viewModel.setSelectedEngine(it) },
                            onRefreshIp = { viewModel.refreshIpIntelligence() },
                            onTestPing = { viewModel.testHomePing() },
                            onNavigateCleanIp = { navigateSubpage(CyberRoutes.CLEAN_IP) },
                            onNavigateSingBox = { navigateSubpage(CyberRoutes.SINGBOX) }
                        )
                    }

                    // 2. SETTINGS
                    composable(CyberRoutes.SETTINGS) {
                        SettingsScreen(
                            preferences = preferences,
                            appVersionName = BuildConfig.VERSION_NAME,
                            singBoxProfileCount = singBoxProfiles.size,
                            wireGuardProfileCount = wireGuardProfiles.size,
                            updateStatusMessage = updateStatus,
                            isCheckingUpdates = checkingUpdates,
                            settingsFeedback = settingsFeedback,
                            onSelectLanguage = { viewModel.setLanguage(it) },
                            onSelectTheme = { viewModel.setThemeMode(it) },
                            onToggleDynamicColor = { viewModel.setDynamicColor(it) },
                            onToggleNotifications = { viewModel.setNotificationsEnabled(it) },
                            onToggleAutoConnectLaunch = { viewModel.setAutoConnectOnLaunch(it) },
                            onToggleAutoScanNetwork = { viewModel.setAutoScanOnNetworkChange(it) },
                            onToggleAutoReconnect = { viewModel.setAutoReconnect(it) },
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
                            onOpenCleanIpScanner = { navigateSubpage(CyberRoutes.CLEAN_IP) },
                            onOpenDiagnostics = { navigateSubpage(CyberRoutes.AI) },
                            onOpenCloudflareManager = { navigateSubpage(CyberRoutes.CLOUDFLARE) },
                            onClearCache = { viewModel.clearCache() },
                            onResetPreferences = { viewModel.resetPreferences() },
                            onClearVaultSecrets = { viewModel.clearEncryptedVault() },
                            onCheckForUpdates = { viewModel.checkForUpdates() }
                        )
                    }

                    // 3. ABOUT
                    composable(CyberRoutes.ABOUT) {
                        AboutScreen(
                            appVersionName = BuildConfig.VERSION_NAME,
                            onOpenYouTubeSubscribe = { onOpenUrl(MainActivity.YOUTUBE_SUBSCRIBE_URL) },
                            onOpenYouTubeChannel = { onOpenUrl(MainActivity.YOUTUBE_CHANNEL_URL) },
                            onOpenTelegramChannel = { onOpenUrl(MainActivity.TELEGRAM_CHANNEL_URL) },
                            onOpenAdminConsole = { navigateSubpage(CyberRoutes.ADMIN) }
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
                            onStartQuickScan = { viewModel.startEndpointScan(deep = false) },
                            onStartDeepScan = { viewModel.startEndpointScan(deep = true) },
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
                            onBack = { navController.popBackStack() }
                        )
                    }

                    // SUBPAGE: SING-BOX IMPORTER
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
                                viewModel.setSelectedEngine(VpnEngineType.SING_BOX)
                                onRequestVpnConnect(viewModel.buildStartRequest(profile = profile))
                                navigateTop(CyberRoutes.HOME)
                            },
                            onTestProfile = { viewModel.testProfileLatency(it) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    // SUBPAGE: AETHER CORE
                    composable(CyberRoutes.AETHER) {
                        AetherScreen(
                            tunnelState = tunnelState,
                            selectedAetherMode = preferences.selectedAetherMode,
                            engineLogs = engineLogs,
                            onSelectAetherMode = { viewModel.setSelectedAetherMode(it) },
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
                            onBack = { navController.popBackStack() }
                        )
                    }

                    // SUBPAGE: TOR NETWORK
                    composable(CyberRoutes.TOR) {
                        TorScreen(
                            torStatus = torStatus,
                            vpnModeEnabled = preferences.torVpnMode,
                            autoRetryEnabled = preferences.torAutoRetry,
                            onToggleVpnMode = { viewModel.setTorVpnMode(it) },
                            onToggleAutoRetry = { viewModel.setTorAutoRetry(it) },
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
                            onBack = { navController.popBackStack() }
                        )
                    }

                    // SUBPAGE: CLOUDFLARE WORKER MANAGER
                    composable(CyberRoutes.CLOUDFLARE) {
                        CloudflareScreen(
                            state = cfState,
                            onConnectToken = { viewModel.connectCloudflareToken(it) },
                            onDisconnectToken = { viewModel.disconnectCloudflareToken() },
                            onRefreshWorkers = { viewModel.refreshCloudflareWorkers() },
                            onDeployWorker = { name, tpl -> viewModel.deployCloudflareWorker(name, tpl) },
                            onDeleteWorker = { viewModel.deleteCloudflareWorker(it) },
                            onTestWorkerHealth = { viewModel.testCloudflareWorkerHealth(it) },
                            onAnalyzeErrorCode = { viewModel.analyzeCloudflareErrorCode(it) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    // SUBPAGE: CONNECTION & AI DIAGNOSTICS
                    composable(CyberRoutes.AI) {
                        AiConnectivityScreen(
                            results = aiResults,
                            isTestingAll = testingAllAi,
                            observedPublicIp = (tunnelState as? TunnelState.Connected)?.exitIp ?: ipIntel.ip,
                            onRunAllTests = { viewModel.runAllAiConnectivityTests() },
                            onTestSingle = { viewModel.runSingleAiConnectivityTest(it) },
                            onOpenService = onOpenUrl,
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

                if (!useRail && showMainNavigation) {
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
