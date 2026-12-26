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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.cybermux.core.designsystem.CyberMuxTheme
import com.cybermux.core.designsystem.CyberNavigationRail
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.NavDestinationItem
import com.cybermux.core.designsystem.WaterDropNavigationBar
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.localization.ProvideCyberLocalization
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import com.cybermux.feature.admin.AdminScreen
import com.cybermux.feature.aether.AetherScreen
import com.cybermux.feature.ai.AiConnectivityScreen
import com.cybermux.feature.cleanip.CleanIpScreen
import com.cybermux.feature.cloudflare.CloudflareScreen
import com.cybermux.feature.home.HomeScreen
import com.cybermux.feature.settings.SettingsScreen
import com.cybermux.feature.tor.TorScreen
import com.cybermux.vpn.engines.VpnStartRequest

object CyberRoutes {
    const val HOME = "home"
    const val CLEAN_IP = "clean_ip"
    const val CLOUDFLARE = "cloudflare"
    const val AETHER = "aether"
    const val TOR = "tor"
    const val SETTINGS = "settings"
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
            ProvideCyberLocalization(language = prefs.language) {
                CyberMuxTheme(
                    themeMode = prefs.themeMode,
                    dynamicColor = prefs.dynamicColor
                ) {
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
    val refreshingIp by viewModel.isRefreshingIp.collectAsStateWithLifecycle()
    val activeIspFp by viewModel.activeIspFingerprint.collectAsStateWithLifecycle()
    val scanProgress by viewModel.scanProgress.collectAsStateWithLifecycle()
    val allEndpoints by viewModel.allEndpoints.collectAsStateWithLifecycle()
    val recommendedForIsp by viewModel.recommendedForIsp.collectAsStateWithLifecycle()
    val favorites by viewModel.favoriteEndpoints.collectAsStateWithLifecycle()
    val scanHistory by viewModel.scanHistory.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val engineLogs by viewModel.engineLogs.collectAsStateWithLifecycle()
    val profileFeedback by viewModel.profileFeedback.collectAsStateWithLifecycle()
    val torStatus by viewModel.torStatus.collectAsStateWithLifecycle()
    val cfState by viewModel.cloudflareState.collectAsStateWithLifecycle()
    val aiResults by viewModel.aiResults.collectAsStateWithLifecycle()
    val testingAllAi by viewModel.isTestingAllAi.collectAsStateWithLifecycle()
    val adminState by viewModel.adminState.collectAsStateWithLifecycle()

    val mainDestinations = listOf(
        NavDestinationItem(CyberRoutes.HOME, strings.navHome, Icons.Rounded.Home),
        NavDestinationItem(CyberRoutes.CLEAN_IP, strings.navCleanIp, Icons.Rounded.Radar),
        NavDestinationItem(CyberRoutes.CLOUDFLARE, strings.navCloudflare, Icons.Rounded.Cloud),
        NavDestinationItem(CyberRoutes.AETHER, strings.navAether, Icons.Rounded.Hub),
        NavDestinationItem(CyberRoutes.TOR, strings.navTor, Icons.Rounded.Public),
        NavDestinationItem(CyberRoutes.SETTINGS, strings.navSettings, Icons.Rounded.Settings)
    )
    val selectedTabIndex = mainDestinations.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    val showMainNavigation = mainDestinations.any { it.route == currentRoute }

    fun navigateTop(route: String) {
        navController.navigate(route) {
            popUpTo(CyberRoutes.HOME) { saveState = true }
            launchSingleTop = true
            restoreState = true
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
                    modifier = Modifier.fillMaxSize()
                ) {
                    composable(CyberRoutes.HOME) {
                        HomeScreen(
                            tunnelState = tunnelState,
                            preferences = preferences,
                            ipIntelligence = ipIntel,
                            isRefreshingIp = refreshingIp,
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
                            onOpenAiDiagnostics = { navController.navigate(CyberRoutes.AI) },
                            onNavigateCleanIp = { navigateTop(CyberRoutes.CLEAN_IP) },
                            onOpenYouTubeSubscribe = { onOpenUrl(MainActivity.YOUTUBE_SUBSCRIBE_URL) },
                            onOpenYouTubeChannel = { onOpenUrl(MainActivity.YOUTUBE_CHANNEL_URL) },
                            onDismissOnboarding = { viewModel.dismissOnboarding() }
                        )
                    }

                    composable(CyberRoutes.CLEAN_IP) {
                        CleanIpScreen(
                            scanProgress = scanProgress,
                            ipIntelligence = ipIntel,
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
                            }
                        )
                    }

                    composable(CyberRoutes.CLOUDFLARE) {
                        CloudflareScreen(
                            state = cfState,
                            onConnectToken = { viewModel.connectCloudflareToken(it) },
                            onDisconnectToken = { viewModel.disconnectCloudflareToken() },
                            onRefreshWorkers = { viewModel.refreshCloudflareWorkers() },
                            onDeployWorker = { name, tpl -> viewModel.deployCloudflareWorker(name, tpl) },
                            onDeleteWorker = { viewModel.deleteCloudflareWorker(it) },
                            onTestWorkerHealth = { viewModel.testCloudflareWorkerHealth(it) },
                            onAnalyzeErrorCode = { viewModel.analyzeCloudflareErrorCode(it) }
                        )
                    }

                    composable(CyberRoutes.AETHER) {
                        AetherScreen(
                            tunnelState = tunnelState,
                            selectedAetherMode = preferences.selectedAetherMode,
                            profiles = profiles,
                            engineLogs = engineLogs,
                            importFeedback = profileFeedback,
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
                            onImportProfile = { name, raw -> viewModel.importProfile(name, raw) },
                            onUpdateProfile = { p, name, raw -> viewModel.updateProfile(p, name, raw) },
                            onDeleteProfile = { viewModel.deleteProfile(it) },
                            onConnectProfile = { profile ->
                                viewModel.setSelectedEngine(profile.engineType)
                                onRequestVpnConnect(viewModel.buildStartRequest(profile = profile))
                            },
                            onTestProfile = { viewModel.testProfileLatency(it) }
                        )
                    }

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
                            onVerifyExitIp = { viewModel.verifyTorExitIp() }
                        )
                    }

                    composable(CyberRoutes.SETTINGS) {
                        SettingsScreen(
                            preferences = preferences,
                            appVersionName = BuildConfig.VERSION_NAME,
                            onSelectLanguage = { viewModel.setLanguage(it) },
                            onSelectTheme = { viewModel.setThemeMode(it) },
                            onToggleDynamicColor = { viewModel.setDynamicColor(it) },
                            onToggleAutoReconnect = { viewModel.setAutoReconnect(it) },
                            onToggleIpv6 = { viewModel.setEnableIpv6(it) },
                            onSelectDnsPreset = { viewModel.setDnsPreset(it) },
                            onSaveCustomDns = { p, s -> viewModel.setCustomDns(p, s) },
                            onSelectSplitTunnelMode = { viewModel.setSplitTunnelMode(it) },
                            onToggleNotifications = { viewModel.setNotificationsEnabled(it) },
                            onToggleMinimalLogs = { viewModel.setPrivacyMinimalLogs(it) },
                            onOpenSystemVpnSettings = onOpenSystemVpnSettings,
                            onClearVaultSecrets = { viewModel.clearEncryptedVault() },
                            onOpenYouTubeSubscribe = { onOpenUrl(MainActivity.YOUTUBE_SUBSCRIBE_URL) },
                            onOpenYouTubeChannel = { onOpenUrl(MainActivity.YOUTUBE_CHANNEL_URL) },
                            onOpenAdminConsole = { navController.navigate(CyberRoutes.ADMIN) }
                        )
                    }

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
