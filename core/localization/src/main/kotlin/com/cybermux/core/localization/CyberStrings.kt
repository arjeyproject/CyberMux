package com.cybermux.core.localization

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.os.LocaleListCompat
import com.cybermux.core.model.AppLanguage

object AppLocaleManager {
    fun applyAppLanguage(language: AppLanguage) {
        val locales = LocaleListCompat.forLanguageTags(language.tag)
        AppCompatDelegate.setApplicationLocales(locales)
    }

    /** Wraps technical tokens (IPs, ports, latency, error codes) in Unicode LRI/PDI so they stay LTR inside RTL Persian prose. */
    fun ltrIsolate(value: String): String = "\u2066$value\u2069"
}

@Immutable
interface CyberStrings {
    val language: AppLanguage
    // Brand & Navigation
    val appName: String
    val tagline: String
    val navHome: String
    val navProfiles: String
    val navCleanIp: String
    val navCloudflare: String
    val navAether: String
    val navTor: String
    val navSettings: String
    val navAbout: String
    val navAiCheck: String
    val navAdmin: String
    val navHelp: String
    // Hamburger Drawer Categories & Items
    val drawerMenuDesc: String
    val drawerSectionMain: String
    val drawerSectionEngines: String
    val drawerSectionTools: String
    val drawerSectionCloudflare: String
    val drawerSectionApp: String
    val drawerConnectionProfiles: String
    val drawerPingTest: String
    val drawerIpInfo: String
    val drawerDnsSettings: String
    val drawerDiagnostics: String
    val drawerMyWorker: String
    val drawerCreateWorker: String
    val drawerWorkerStatus: String
    val drawerManageWorker: String
    val drawerAppearance: String
    val drawerLanguage: String
    val drawerHelpGuide: String
    // Connection Status & Health
    val statusDisconnected: String
    val statusConnecting: String
    val statusConnected: String
    val statusReconnecting: String
    val statusError: String
    val tapToConnect: String
    val tapToDisconnect: String
    val connectingLabel: String
    val healthExcellent: String
    val healthGood: String
    val healthDegraded: String
    val verifiedTrafficBadge: String
    // Home Dashboard
    val engineMethodLabel: String
    val publicIpLabel: String
    val countryLabel: String
    val ispLabel: String
    val endpointLabel: String
    val scannedIpCompactLabel: String
    val activeProfileLabel: String
    val latencyLabel: String
    val uploadLabel: String
    val downloadLabel: String
    val durationLabel: String
    val quickEnginesTitle: String
    val connectionInfoTitle: String
    val testPingBtn: String
    val pingTestingLabel: String
    val pingFailedLabel: String
    val pingIdleHint: String
    val refreshIpAction: String
    val openAiDiagnosticsAction: String
    val unknownValue: String
    val notSelectedValue: String
    val networkWifiLabel: String
    val networkCellularLabel: String
    val networkEthernetLabel: String
    val networkOfflineLabel: String
    // Engines
    val engineAutoBest: String
    val engineWarpWireGuard: String
    val engineAetherMasque: String
    val engineSingBox: String
    val engineTor: String
    val engineAutoBestSub: String
    val engineWarpSub: String
    val engineAetherSub: String
    val engineSingBoxSub: String
    val engineTorSub: String
    val engineReadyBadge: String
    val engineNeedsProfileBadge: String
    // First-Launch YouTube Onboarding & Social
    val youtubeTitle: String
    val youtubeSubtitle: String
    val youtubeSubscribeBtn: String
    val youtubeOpenChannelBtn: String
    val youtubeDisclaimer: String
    val subscribeToUnlockBtn: String
    val onboardingWelcomeTitle: String
    val onboardingWelcomeBody: String
    val onboardingConfirmTitle: String
    val onboardingConfirmBody: String
    val onboardingContinueBtn: String
    val onboardingReopenYoutubeBtn: String
    val onboardingVoluntaryNote: String
    // Clean IP Scanner
    val scannerTitle: String
    val scannerSubtitle: String
    val scanStartBtn: String
    val scanQuickBtn: String
    val scanDeepBtn: String
    val scanStopBtn: String
    val tabScanEndpoints: String
    val tabBestEndpoint: String
    val tabRecommendedIsp: String
    val tabAllEndpoints: String
    val tabFavorites: String
    val tabRecentResults: String
    val tabScanHistory: String
    val useAndConnectBtn: String
    val badgeVerified: String
    val badgeDegraded: String
    val badgeUnavailable: String
    val badgeUntested: String
    val ispAwareNotice: String
    val noEndpointsYet: String
    val packetLossLabel: String
    val qualityScoreLabel: String
    val lastScanTimeLabel: String
    val scanTimeoutLabel: String
    val scanConcurrencyLabel: String
    // Cloudflare Self-Service Worker Manager
    val cfTitle: String
    val cfSubtitle: String
    val cfGetTokenBtn: String
    val cfCreateMyWorkerBtn: String
    val cfConnectExistingBtn: String
    val cfUpdateWorkerBtn: String
    val cfRefreshStatusBtn: String
    val cfPasteTokenBtn: String
    val cfTokenGuideTitle: String
    val cfTokenGuideStep1: String
    val cfTokenGuideStep2: String
    val cfTokenGuideStep3: String
    val cfRequiredPermsLabel: String
    val cfActiveWorkerTitle: String
    val cfConnectTokenLabel: String
    val cfVerifyConnectBtn: String
    val cfDisconnectBtn: String
    val cfNoGlobalKeyNotice: String
    val cfInfraLimitationNotice: String
    val cfCreateDeployTitle: String
    val cfWorkerNameLabel: String
    val cfDeployBtn: String
    val cfDeployedWorkersTitle: String
    val cfTestHealthBtn: String
    val cfDeleteBtn: String
    val cfConfirmDeleteHint: String
    val cfErrorDiagnosticsTitle: String
    val cfAnalyzeErrorBtn: String
    // Profiles, Aether & sing-box Importer
    val aetherTitle: String
    val aetherSubtitle: String
    val aetherProtocolLabel: String
    val aetherScanModeLabel: String
    val aetherFragmentLabel: String
    val aetherNat64Label: String
    val aetherExitFilterLabel: String
    val aetherConnectBtn: String
    val aetherImportProfileBtn: String
    val aetherAddProfileTitle: String
    val aetherTestBtn: String
    val aetherProfilesTitle: String
    val aetherEngineLogsTitle: String
    val aetherHonestNotice: String
    val singboxTitle: String
    val singboxSubtitle: String
    val singboxImportHeader: String
    val singboxClipboardBtn: String
    val singboxImportFileBtn: String
    val singboxImportQrBtn: String
    val singboxPasteBtn: String
    val singboxSavedProfilesTitle: String
    val singboxActiveBadge: String
    val singboxPreviewTitle: String
    val singboxNoProfiles: String
    val singboxSetActiveBtn: String
    val profilesBackupBtn: String
    val profilesRestoreBtn: String
    val profilesShareBtn: String
    val profilesFilterAll: String
    val profilesDuplicateWarning: String
    val warpWgTitle: String
    val warpWgSubtitle: String
    val warpMtuLabel: String
    val warpResetKeysBtn: String
    // Tor
    val torTitle: String
    val torSubtitle: String
    val torStartBtn: String
    val torStopBtn: String
    val torNewIdentityBtn: String
    val torCheckExitIpBtn: String
    val torBootstrapLabel: String
    val torModeVpnLabel: String
    val torModeProxyLabel: String
    val torCircuitsTitle: String
    val torLimitationsWarning: String
    // Network Tools & AI Diagnostics
    val aiTitle: String
    val aiSubtitle: String
    val aiRunAllTestsBtn: String
    val aiOpenServiceBtn: String
    val aiHonestDisclaimer: String
    val aiDnsLabel: String
    val aiHttpsLabel: String
    val diagRunFullSuiteBtn: String
    val diagDualStackTitle: String
    val diagDnsLeakTitle: String
    val diagStabilityTitle: String
    val diagIpIntelTitle: String
    val diagAiSectionTitle: String
    // Admin
    val adminTitle: String
    val adminSubtitle: String
    val adminWorkerUrlLabel: String
    val adminAccessCodeLabel: String
    val adminSignInBtn: String
    val adminSignOutBtn: String
    val adminSecurityNotice: String
    val adminMaintenanceMode: String
    val adminFeatureFlags: String
    val adminAuditLogs: String
    val adminProtocolAvailability: String
    // Settings
    val settingsTitle: String
    val settingsSectionGeneral: String
    val settingsSectionEngines: String
    val settingsSectionAdvanced: String
    val settingsSectionApplication: String
    val settingsLanguage: String
    val settingsTheme: String
    val settingsThemeSystem: String
    val settingsThemeDark: String
    val settingsThemeLight: String
    val settingsDynamicColor: String
    val settingsAutoReconnect: String
    val settingsAutoConnectLaunch: String
    val settingsAutoScanNetwork: String
    val settingsConnectionTimeout: String
    val settingsIpv6: String
    val settingsDns: String
    val settingsSplitTunnel: String
    val settingsKillSwitch: String
    val settingsKillSwitchAction: String
    val settingsNotifications: String
    val settingsPrivacyLogs: String
    val settingsClearCache: String
    val settingsResetPreferences: String
    val settingsClearSecrets: String
    val settingsCheckUpdates: String
    val settingsAbout: String
    val settingsLicenses: String
    val settingsVersionTapHint: String
    // Help Center
    val helpTitle: String
    val helpSubtitle: String
    val helpTroubleshootTitle: String
    val helpEnginesTitle: String
    val helpProfilesTitle: String
    val helpCloudflareTitle: String
    val helpFaqTitle: String
    // About & Social
    val aboutTitle: String
    val aboutSubtitle: String
    val aboutDeveloperTitle: String
    val aboutDeveloperBody: String
    val aboutPrivacyTitle: String
    val aboutPrivacyBody: String
    val aboutCommunityTitle: String
    val aboutTelegramTitle: String
    val aboutTelegramSubtitle: String
    val aboutOpenTelegramBtn: String
    // v2.1.0 — Smart Connect Memory, Aether Discovery, Personal Worker, Tor Exit/AI & Multi-Factor Scanner
    val statusDisconnecting: String
    val enginePersonalWorker: String
    val enginePersonalWorkerSub: String
    val homeWorkerShortcutTitle: String
    val homeWorkerCreateAction: String
    val homeWorkerManageAction: String
    val homeSmartMemoryBadge: String
    val homeRediscoverAction: String
    val aetherDiscoverBtn: String
    val aetherDiscoveringLabel: String
    val aetherOpenerLabel: String
    val aetherCapabilitiesTitle: String
    val aetherMemoryTitle: String
    val aetherClearMemoryBtn: String
    val torExitCountryTitle: String
    val torExitCountryNote: String
    val torTestAiBtn: String
    val torProxyWarning: String
    val torSocksReadyBadge: String
    val torActualExitLabel: String
    val cfWsPathLabel: String
    val cfCleanEdgeIpLabel: String
    val cfProxyFallbackLabel: String
    val cfDohUpstreamLabel: String
    val cfTlsFragmentLabel: String
    val cfConnectWorkerBtn: String
    val cfPersonalWorkersTitle: String
    val cfDeploymentHistoryTitle: String
    val cfUseScannedEdgeBtn: String
    val scanModeWarp: String
    val scanModeCfEdge: String
    val scanModeCombined: String
    val useForWorkerBtn: String
    val publicProxiesTab: String
    val publicProxiesWarning: String
    val publicProxiesImportBtn: String
    val publicProxiesTestAllBtn: String
    val publicProxiesPruneBtn: String
    val settingsRememberWinners: String
    val settingsClearConnectionMemory: String
    // Common Actions
    val retryAction: String
    val cancelAction: String
    val saveAction: String
    val editAction: String
    val deleteAction: String
    val closeAction: String
    val copyAction: String
    val connectAction: String
    val loadingLabel: String
    // v2.3.0 — Telegram Proxy Center & Psiphon engine
    val telegramCenterTitle: String
    val telegramCenterSubtitle: String
    val telegramSecurityWarning: String
    val telegramImportHeader: String
    val telegramImportHint: String
    val telegramImportBtn: String
    val telegramProbeAllBtn: String
    val telegramPruneBtn: String
    val telegramEmptyState: String
    val telegramKindMtproto: String
    val telegramKindWeb: String
    val telegramOpenInTelegramBtn: String
    val telegramProbeBtn: String
    val psiphonTitle: String
    val psiphonSubtitle: String
    val psiphonConnectBtn: String
    val psiphonStopBtn: String
    val psiphonSponsorLabel: String
    val psiphonSponsorHint: String
    val psiphonSponsorMissingBadge: String
    val psiphonRegionTitle: String
    val psiphonRegionNote: String
    val psiphonLimitationsWarning: String
    val psiphonStatusPhaseLabel: String
    val enginePsiphon: String
    val enginePsiphonSub: String
    // v2.4.0 — Redesigned Home, Proxy Only mode, Activity Logs, Update Dialog & Telegram polish
    val homeModeVpn: String
    val homeModeProxyOnly: String
    val homeProxyOnlyNote: String
    val homeLinkSpeedLabel: String
    val homeActionTest: String
    val homeActionStop: String
    val homeActionNewScan: String
    val homeSelectedConfigTitle: String
    val homeDisconnectToChange: String
    val homeActivityLogsTitle: String
    val homeActivityEmpty: String
    val updateAvailableTitle: String
    val updateNowBtn: String
    val updateRemindLaterBtn: String
    val updateVerifyNote: String
    val telegramCoexistenceNote: String
    val telegramBestAvailableBadge: String
    // v2.4.0 — Dual Distribution & Independent Updates (Google Play vs Direct GitHub APK)
    val aboutUpdatesTitle: String
    val updateChannelLabel: String
    val updateChannelPlay: String
    val updateChannelDirect: String
    val updateInstalledLabel: String
    val updateLastCheckedLabel: String
    val updateStatusLabel: String
    val updateAvailableVersionLabel: String
    val updateNeverChecked: String
    val updateViaPlayBtn: String
    val updateRestartToInstallBtn: String
    val updateOpenPlayStoreBtn: String
    val updateDownloadVerifyBtn: String
    val updateOpenGithubReleaseBtn: String
    val updateUnknownSourcesBtn: String
    val updateUnknownSourcesHint: String
    val updatePlayIsolationNote: String
    val updateDirectSecurityNote: String
    val updateMigrationNote: String
    // v2.5.0 — MuxVpn Home Redesign, Psiphon, Tor, WARP, sing-box, Worker & Telegram
    val homeNavTelegram: String
    val homeModeVpnExplain: String
    val homeModeProxyExplain: String
    val homeModeInfoTitle: String
    val homeEnginesSectionTitle: String
    val homeConfigureAction: String
    val homeEngineNeedsSetupBadge: String
    val homeLiveLogsTitle: String
    val homeClearLogsBtn: String
    val homeCopyLogsBtn: String
    val homePreviousIpLabel: String
    val psiphonChannelIdLabel: String
    val psiphonTransportLabel: String
    val psiphonImportConfigBtn: String
    val psiphonUpstreamProxyLabel: String
    val psiphonAdvancedTitle: String
    val torUpstreamProxyTitle: String
    val torUpstreamProxyHint: String
    val torUpstreamProxyNote: String
    val torTestProxyBtn: String
    val torRequestedCountryLabel: String
    val torVerifiedExitCountryLabel: String
    val warpTransportModeTitle: String
    val warpExportConfBtn: String
    val warpAmneziaTitle: String
    val warpCustomSectionTitle: String
    val singboxSubUrlBtn: String
    val singboxAutoFastestBtn: String
    val cfQuota24hTitle: String
    val cfProtocolToggleLabel: String
    val cfCustomDomainLabel: String
    val cfExportJsonBtn: String
    val cfImportJsonBtn: String
    val cfCopyTrojanUriBtn: String
    val telegramKindSocks5: String
    val telegramKindHttp: String
    val telegramAutoScanBtn: String
    val telegramSourcesTitle: String
    val telegramCloudflareHonestNote: String
    val scanModeIpv6Warp: String
}

object CyberStringsRegistry {
    val english: CyberStrings = object : CyberStrings {
        override val language = AppLanguage.ENGLISH
        override val appName = "MuxVpn"
        override val tagline = "Simple, Transparent Internet Access"
        override val navHome = "Home"
        override val navProfiles = "Profiles"
        override val navCleanIp = "Clean IP"
        override val navCloudflare = "Worker"
        override val navAether = "Aether"
        override val navTor = "Tor"
        override val navSettings = "Settings"
        override val navAbout = "About"
        override val navAiCheck = "Diagnostics"
        override val navAdmin = "Admin"
        override val navHelp = "Help"
        override val drawerMenuDesc = "Open navigation menu"
        override val drawerSectionMain = "MAIN"
        override val drawerSectionEngines = "VPN ENGINES"
        override val drawerSectionTools = "NETWORK TOOLS"
        override val drawerSectionCloudflare = "CLOUDFLARE"
        override val drawerSectionApp = "APP"
        override val drawerConnectionProfiles = "Connection Profiles"
        override val drawerPingTest = "Ping Test"
        override val drawerIpInfo = "IP Information"
        override val drawerDnsSettings = "DNS Settings"
        override val drawerDiagnostics = "Connection Diagnostics"
        override val drawerMyWorker = "My Cloudflare Worker"
        override val drawerCreateWorker = "Create Worker"
        override val drawerWorkerStatus = "Worker Status"
        override val drawerManageWorker = "Manage Worker"
        override val drawerAppearance = "Appearance"
        override val drawerLanguage = "Language"
        override val drawerHelpGuide = "Help & User Guide"
        override val statusDisconnected = "Disconnected"
        override val statusConnecting = "Connecting…"
        override val statusConnected = "Connected"
        override val statusReconnecting = "Reconnecting…"
        override val statusError = "Connection Failed"
        override val tapToConnect = "Connect"
        override val tapToDisconnect = "Disconnect"
        override val connectingLabel = "Establishing Tunnel"
        override val healthExcellent = "Excellent"
        override val healthGood = "Good"
        override val healthDegraded = "Degraded"
        override val verifiedTrafficBadge = "Traffic Verified"
        override val engineMethodLabel = "Engine"
        override val publicIpLabel = "Public IP"
        override val countryLabel = "Country"
        override val ispLabel = "ISP / ASN"
        override val endpointLabel = "Endpoint"
        override val scannedIpCompactLabel = "Clean Endpoint"
        override val activeProfileLabel = "Active Profile"
        override val latencyLabel = "Ping"
        override val uploadLabel = "Upload"
        override val downloadLabel = "Download"
        override val durationLabel = "Duration"
        override val quickEnginesTitle = "Connection Mode"
        override val connectionInfoTitle = "Connection Info"
        override val testPingBtn = "TEST PING"
        override val pingTestingLabel = "Testing…"
        override val pingFailedLabel = "Unreachable"
        override val pingIdleHint = "Measure real latency to active target"
        override val refreshIpAction = "Refresh IP"
        override val openAiDiagnosticsAction = "Network Tools & Diagnostics"
        override val unknownValue = "Unavailable"
        override val notSelectedValue = "Auto"
        override val networkWifiLabel = "Wi-Fi"
        override val networkCellularLabel = "Mobile Data"
        override val networkEthernetLabel = "Ethernet"
        override val networkOfflineLabel = "Offline"
        override val engineAutoBest = "Smart Auto"
        override val engineWarpWireGuard = "WARP / WireGuard"
        override val engineAetherMasque = "Aether Core"
        override val engineSingBox = "sing-box"
        override val engineTor = "Tor"
        override val engineAutoBestSub = "Auto-selects & remembers fastest verified engine"
        override val engineWarpSub = "Native WireGuard / WARP Pro AmneziaWG"
        override val engineAetherSub = "MASQUE H3 / H2 / Gool / MiM"
        override val engineSingBoxSub = "VLESS, VMess, Trojan, SS, Hy2, TUIC, OVPN"
        override val engineTorSub = "3-hop Onion + MapDNS + Upstream Proxy"
        override val engineReadyBadge = "Ready"
        override val engineNeedsProfileBadge = "Import Config"
        override val youtubeTitle = "MuxVpn on YouTube"
        override val youtubeSubtitle = "@CyberMux • Tutorials, updates & clean-IP guides"
        override val youtubeSubscribeBtn = "Subscribe"
        override val youtubeOpenChannelBtn = "Open Channel"
        override val youtubeDisclaimer = "YouTube subscriptions may be private, so MuxVpn never fakes verification."
        override val subscribeToUnlockBtn = "SUBSCRIBE TO UNLOCK"
        override val onboardingWelcomeTitle = "Welcome to MuxVpn"
        override val onboardingWelcomeBody = "Fast, lightweight, transparent multi-protocol VPN designed to make internet access simple for everyone. Follow our official YouTube channel @CyberMux for tutorials and updates."
        override val onboardingConfirmTitle = "Ready to continue?"
        override val onboardingConfirmBody = "Thanks for visiting @CyberMux on YouTube! Because YouTube keeps private subscriptions hidden from apps, MuxVpn uses an honest voluntary confirmation instead of fake checks."
        override val onboardingContinueBtn = "I've Subscribed — Continue"
        override val onboardingReopenYoutubeBtn = "Open @CyberMux Again"
        override val onboardingVoluntaryNote = "Subscription is voluntary and you can revisit @CyberMux anytime in About."
        override val scannerTitle = "Clean IP Scanner"
        override val scannerSubtitle = "ISP-aware Cloudflare WARP IPv4/IPv6 handshake & Edge TLS probing — never ping-only."
        override val scanStartBtn = "START SCAN"
        override val scanQuickBtn = "Quick Scan"
        override val scanDeepBtn = "Deep Scan"
        override val scanStopBtn = "STOP SCAN"
        override val tabScanEndpoints = "Scan"
        override val tabBestEndpoint = "Best"
        override val tabRecommendedIsp = "For Your ISP"
        override val tabAllEndpoints = "All"
        override val tabFavorites = "Favorites"
        override val tabRecentResults = "Recent"
        override val tabScanHistory = "History"
        override val useAndConnectBtn = "Use & Connect"
        override val badgeVerified = "Verified"
        override val badgeDegraded = "Degraded"
        override val badgeUnavailable = "Unavailable"
        override val badgeUntested = "Untested"
        override val ispAwareNotice = "Wi-Fi and Mobile Data are evaluated separately using real public ASN/ISP detection. IPv4 and IPv6 routing are verified independently."
        override val noEndpointsYet = "No verified endpoints yet. Tap START SCAN to run genuine handshake & Edge TLS checks on your active network."
        override val packetLossLabel = "Loss"
        override val qualityScoreLabel = "Score"
        override val lastScanTimeLabel = "Last scan"
        override val scanTimeoutLabel = "Probe Timeout (ms)"
        override val scanConcurrencyLabel = "Max Concurrency"
        override val cfTitle = "Cloudflare Worker"
        override val cfSubtitle = "Deploy and manage your personal BPB-style Worker in one tap with least-privilege tokens."
        override val cfGetTokenBtn = "GET CLOUDFLARE TOKEN"
        override val cfCreateMyWorkerBtn = "CREATE MY WORKER"
        override val cfConnectExistingBtn = "Connect Existing Worker"
        override val cfUpdateWorkerBtn = "Update Worker"
        override val cfRefreshStatusBtn = "Refresh Status"
        override val cfPasteTokenBtn = "Paste Token"
        override val cfTokenGuideTitle = "3-Step Token Setup"
        override val cfTokenGuideStep1 = "1. Tap GET CLOUDFLARE TOKEN, sign in, and click Create Token."
        override val cfTokenGuideStep2 = "2. Choose 'Edit Cloudflare Workers' template (Account Settings:Read + Workers Scripts:Edit)."
        override val cfTokenGuideStep3 = "3. Copy the scoped token, return here, tap Paste Token, and verify."
        override val cfRequiredPermsLabel = "Minimum scopes: Account Settings:Read • Workers Scripts:Edit (never Global API Key)"
        override val cfActiveWorkerTitle = "Active Connected Worker"
        override val cfConnectTokenLabel = "Scoped API Token (Bearer)"
        override val cfVerifyConnectBtn = "Verify & Connect"
        override val cfDisconnectBtn = "Disconnect Account"
        override val cfNoGlobalKeyNotice = "Never enter a Cloudflare Global API Key. Use a Scoped API Token stored locally in Android Keystore."
        override val cfInfraLimitationNotice = "Technical transparency: MuxVpn Personal Workers use Cloudflare's cloudflare:sockets for real TCP streams and DoH for DNS (port 53) over WebSocket TLS. Arbitrary raw UDP datagrams are not supported by Cloudflare Workers; use WARP or Aether MASQUE for full UDP tunneling."
        override val cfCreateDeployTitle = "Automatic Worker Deployment"
        override val cfWorkerNameLabel = "Worker Name (auto-generated if blank)"
        override val cfDeployBtn = "Deploy / Update Worker"
        override val cfDeployedWorkersTitle = "Your Deployed Workers"
        override val cfTestHealthBtn = "Test Worker"
        override val cfDeleteBtn = "Delete"
        override val cfConfirmDeleteHint = "Type the Worker name to confirm permanent deletion:"
        override val cfErrorDiagnosticsTitle = "Cloudflare Error Diagnostics (1101 / 1102 / 1027 / 1016 / 52x)"
        override val cfAnalyzeErrorBtn = "Analyze Code"
        override val aetherTitle = "Aether Core"
        override val aetherSubtitle = "Official Aether Core v2.5.0 (MASQUE H3/H2, WARP, Gool, MiM)."
        override val aetherProtocolLabel = "Transport Mode"
        override val aetherScanModeLabel = "Edge Scan Mode"
        override val aetherFragmentLabel = "TLS ClientHello Fragmentation (HTTP/2 DPI Bypass)"
        override val aetherNat64Label = "NAT64 Exit Region (Gool)"
        override val aetherExitFilterLabel = "Exit Country Filter (e.g. !IR,RU or DE,NL)"
        override val aetherConnectBtn = "Connect Aether"
        override val aetherImportProfileBtn = "Import"
        override val aetherAddProfileTitle = "Add or Import Profile"
        override val aetherTestBtn = "Test"
        override val aetherProfilesTitle = "Saved Profiles"
        override val aetherEngineLogsTitle = "Engine Diagnostics"
        override val aetherHonestNotice = "Aether Core (GNU AGPLv3) tunnels Cloudflare WARP via MASQUE HTTP/3, HTTP/2 (TCP/443 with TLS fragmentation), WireGuard, Gool, or MiM."
        override val singboxTitle = "Connection Profiles"
        override val singboxSubtitle = "Import single links, subscriptions, OpenVPN, WireGuard, QR, or JSON (sing-box v1.14.11)."
        override val singboxImportHeader = "Import Configuration"
        override val singboxClipboardBtn = "Clipboard"
        override val singboxImportFileBtn = "Import File"
        override val singboxImportQrBtn = "QR Image"
        override val singboxPasteBtn = "Paste Text"
        override val singboxSavedProfilesTitle = "Saved Profiles"
        override val singboxActiveBadge = "Active"
        override val singboxPreviewTitle = "Validated Preview"
        override val singboxNoProfiles = "No saved profiles yet. Import from Clipboard, Subscription URL, JSON/CONF/OVPN File, QR Image, or Paste multiple vless://, vmess://, trojan://, ss://, hysteria2://, tuic:// links."
        override val singboxSetActiveBtn = "Select"
        override val profilesBackupBtn = "Backup"
        override val profilesRestoreBtn = "Restore"
        override val profilesShareBtn = "Share"
        override val profilesFilterAll = "All"
        override val profilesDuplicateWarning = "Identical profile already exists"
        override val warpWgTitle = "WARP & WireGuard"
        override val warpWgSubtitle = "Activated Cloudflare WARP, WARP Pro AmneziaWG, Native WireGuard & custom .conf profiles."
        override val warpMtuLabel = "Tunnel MTU (1200–1480)"
        override val warpResetKeysBtn = "Reset Cached WARP Identity"
        override val torTitle = "Tor Network"
        override val torSubtitle = "Guardian Project tor-android 0.4.9.5 with MapDNS zero-leak routing, GeoIP & upstream proxy."
        override val torStartBtn = "Start Tor"
        override val torStopBtn = "Stop Tor"
        override val torNewIdentityBtn = "New Identity"
        override val torCheckExitIpBtn = "Verify Exit IP"
        override val torBootstrapLabel = "Bootstrap Progress"
        override val torModeVpnLabel = "Full-Device VPN (TCP + MapDNS)"
        override val torModeProxyLabel = "Local SOCKS5 Proxy Only (127.0.0.1)"
        override val torCircuitsTitle = "Active Circuits"
        override val torLimitationsWarning = "Honest Tor disclosure: Tor routes traffic through 3 encrypted relays, so speeds are slower than WARP. Exit IPs rotate dynamically (never fixed), raw UDP is unsupported, and some services or AI platforms may block Tor exits."
        override val aiTitle = "Network Tools & Diagnostics"
        override val aiSubtitle = "IP info, IPv4/IPv6 dual-stack, DNS/DoH leak check, stability, and AI reachability."
        override val aiRunAllTestsBtn = "Test AI & HTTPS Services"
        override val aiOpenServiceBtn = "Open"
        override val aiHonestDisclaimer = "Diagnostics perform real DNS, DoH, TLS, and HTTPS reachability checks without sending user prompts, API keys, or personal data."
        override val aiDnsLabel = "DNS"
        override val aiHttpsLabel = "HTTPS"
        override val diagRunFullSuiteBtn = "Run Full Network Diagnostics"
        override val diagDualStackTitle = "IPv4 / IPv6 Dual-Stack Check"
        override val diagDnsLeakTitle = "DNS & DoH Leak Diagnostics"
        override val diagStabilityTitle = "Connection Stability & Jitter"
        override val diagIpIntelTitle = "Public IP & Reputation Intelligence"
        override val diagAiSectionTitle = "AI & HTTPS Service Reachability"
        override val adminTitle = "Owner Admin Console"
        override val adminSubtitle = "Server-side authenticated via Cloudflare Worker — zero secrets in APK."
        override val adminWorkerUrlLabel = "Admin Worker Base URL"
        override val adminAccessCodeLabel = "Owner Bootstrap / Access Code"
        override val adminSignInBtn = "Authenticate with Server"
        override val adminSignOutBtn = "Sign Out"
        override val adminSecurityNotice = "No admin password is stored inside the APK. Authentication is verified strictly server-side."
        override val adminMaintenanceMode = "Maintenance Mode"
        override val adminFeatureFlags = "Remote Feature Flags"
        override val adminAuditLogs = "Security Audit Logs"
        override val adminProtocolAvailability = "Protocol Availability"
        override val settingsTitle = "Settings"
        override val settingsSectionGeneral = "General"
        override val settingsSectionEngines = "VPN Engines"
        override val settingsSectionAdvanced = "Advanced Network"
        override val settingsSectionApplication = "Application"
        override val settingsLanguage = "Language"
        override val settingsTheme = "Theme"
        override val settingsThemeSystem = "System"
        override val settingsThemeDark = "Dark (Black & Orange)"
        override val settingsThemeLight = "Light (White & Green)"
        override val settingsDynamicColor = "Material You Dynamic Color"
        override val settingsAutoReconnect = "Automatic Reconnect"
        override val settingsAutoConnectLaunch = "Connect Automatically on Launch"
        override val settingsAutoScanNetwork = "Refresh Network on Wi-Fi / Mobile Switch"
        override val settingsConnectionTimeout = "Connection Timeout"
        override val settingsIpv6 = "IPv6 Tunnel Routing"
        override val settingsDns = "DNS Configuration"
        override val settingsSplitTunnel = "Split Tunneling"
        override val settingsKillSwitch = "System Kill Switch (Always-On VPN)"
        override val settingsKillSwitchAction = "Open Android VPN Settings"
        override val settingsNotifications = "Status Notifications"
        override val settingsPrivacyLogs = "Privacy-Safe Minimal Logging"
        override val settingsClearCache = "Clear Scan & Temp Cache"
        override val settingsResetPreferences = "Reset Preferences"
        override val settingsClearSecrets = "Wipe Encrypted Vault"
        override val settingsCheckUpdates = "Check for Updates"
        override val settingsAbout = "About MuxVpn"
        override val settingsLicenses = "Open-Source Licenses"
        override val settingsVersionTapHint = "Version"
        override val helpTitle = "Help & User Guide"
        override val helpSubtitle = "Beginner-friendly setup, troubleshooting, and protocol guides."
        override val helpTroubleshootTitle = "Connection Troubleshooting"
        override val helpEnginesTitle = "Understanding VPN Engines"
        override val helpProfilesTitle = "Importing Profiles (sing-box, OpenVPN & WireGuard)"
        override val helpCloudflareTitle = "Setting Up Your Cloudflare Worker"
        override val helpFaqTitle = "Frequently Asked Questions"
        override val aboutTitle = "About MuxVpn"
        override val aboutSubtitle = "Lightweight, transparent multi-protocol VPN for Android."
        override val aboutDeveloperTitle = "Built by MuxVpn"
        override val aboutDeveloperBody = "Designed to make secure, reliable internet access simple for everyone — without fake metrics, hidden trackers, or bloated interfaces."
        override val aboutPrivacyTitle = "Privacy & Security"
        override val aboutPrivacyBody = "Zero telemetry or analytics. Credentials stay encrypted on-device in Android Keystore, secrets are automatically redacted from logs, and all native engines are SHA-256 verified."
        override val aboutCommunityTitle = "Official Channels & Support"
        override val aboutTelegramTitle = "MuxVpn on Telegram"
        override val aboutTelegramSubtitle = "@Cyber_Mux • Community, configs & release announcements"
        override val aboutOpenTelegramBtn = "Open Telegram"
        override val statusDisconnecting = "Disconnecting…"
        override val enginePersonalWorker = "My Worker"
        override val enginePersonalWorkerSub = "Personal VLESS/Trojan-WS TLS (TCP + DoH)"
        override val homeWorkerShortcutTitle = "Personal Cloudflare Worker"
        override val homeWorkerCreateAction = "Create Worker"
        override val homeWorkerManageAction = "Manage"
        override val homeSmartMemoryBadge = "Remembered Winner"
        override val homeRediscoverAction = "Rediscover"
        override val aetherDiscoverBtn = "Discover & Rank Protocols"
        override val aetherDiscoveringLabel = "Testing protocols…"
        override val aetherOpenerLabel = "UDP Opener Mode"
        override val aetherCapabilitiesTitle = "Aether v2.5.0 Verified Capabilities"
        override val aetherMemoryTitle = "Smart Connect Memory"
        override val aetherClearMemoryBtn = "Clear Memory"
        override val torExitCountryTitle = "Requested Exit Country (Soft)"
        override val torExitCountryNote = "Soft preference via bundled GeoIP (StrictNodes=0). Actual exit IP and country are always verified independently from live tunnel traffic."
        override val torTestAiBtn = "Test AI Services via Tor"
        override val torProxyWarning = "SOCKS5 Proxy Only mode does NOT route other device apps unless you configure them to use 127.0.0.1 or switch to Full-Device VPN mode."
        override val torSocksReadyBadge = "SOCKS5 Ready"
        override val torActualExitLabel = "Verified Tor Exit"
        override val cfWsPathLabel = "WebSocket Path (e.g. /ws)"
        override val cfCleanEdgeIpLabel = "Clean Edge IP (optional override)"
        override val cfProxyFallbackLabel = "ProxyIP Fallback (optional, host:port)"
        override val cfDohUpstreamLabel = "DoH DNS Upstream"
        override val cfTlsFragmentLabel = "TLS ClientHello Fragmentation (DPI Bypass)"
        override val cfConnectWorkerBtn = "Connect Worker"
        override val cfPersonalWorkersTitle = "Your Personal Tunnel Workers"
        override val cfDeploymentHistoryTitle = "Recent Deployment History"
        override val cfUseScannedEdgeBtn = "Use Scanned Edge IP"
        override val scanModeWarp = "WARP IPv4"
        override val scanModeCfEdge = "CF Edge TLS"
        override val scanModeCombined = "Combined"
        override val useForWorkerBtn = "Use for Worker"
        override val publicProxiesTab = "Public Proxies"
        override val publicProxiesWarning = "Security warning: Free public proxies can be unreliable, monitored, or short-lived. Never send passwords, API keys, or sensitive credentials over untrusted proxies."
        override val publicProxiesImportBtn = "Import Proxy List"
        override val publicProxiesTestAllBtn = "Verify All"
        override val publicProxiesPruneBtn = "Remove Dead"
        override val settingsRememberWinners = "Remember Smart Connect Winners"
        override val settingsClearConnectionMemory = "Clear Connection Intelligence"
        override val retryAction = "Retry"
        override val cancelAction = "Cancel"
        override val saveAction = "Save"
        override val editAction = "Edit"
        override val deleteAction = "Delete"
        override val closeAction = "Close"
        override val copyAction = "Copy"
        override val connectAction = "Connect"
        override val loadingLabel = "Loading…"
        override val telegramCenterTitle = "Telegram Proxy Center"
        override val telegramCenterSubtitle = "MTProto, SOCKS5, HTTP/HTTPS & Telegram Web proxies — verified with real protocol probes."
        override val telegramSecurityWarning = "Honest security note: MTProto, SOCKS5, HTTP, and Web proxy operators can see connection metadata (and unencrypted proxies may inspect traffic). Never send passwords, API keys, or private credentials through untrusted proxies."
        override val telegramImportHeader = "Add proxy links"
        override val telegramImportHint = "Paste tg://proxy, t.me/proxy, host:port:secret, tg://socks, socks5://, http://host:port, or Telegram Web URLs (one per line)."
        override val telegramImportBtn = "Import Links"
        override val telegramProbeAllBtn = "Test All"
        override val telegramPruneBtn = "Remove Dead"
        override val telegramEmptyState = "No Telegram proxies saved yet. Paste proxy links above or tap Auto Scan to discover & verify live proxies."
        override val telegramKindMtproto = "MTProto"
        override val telegramKindWeb = "Web"
        override val telegramOpenInTelegramBtn = "Connect in Telegram"
        override val telegramProbeBtn = "Test"
        override val psiphonTitle = "Psiphon Network"
        override val psiphonSubtitle = "Official Psiphon-Labs psiphon-tunnel-core v2.0.44 (GPL-3.0) with CDN Fronting & VpnService."
        override val psiphonConnectBtn = "Connect Psiphon"
        override val psiphonStopBtn = "Stop Psiphon"
        override val psiphonSponsorLabel = "Psiphon Sponsor ID"
        override val psiphonSponsorHint = "psiphon-tunnel-core requires an authorized Sponsor ID and Propagation Channel ID. MuxVpn never fabricates sponsor credentials — enter yours below or import an official psiphon_config.json."
        override val psiphonSponsorMissingBadge = "Needs Setup"
        override val psiphonRegionTitle = "Egress Country (Soft Preference)"
        override val psiphonRegionNote = "Soft preference — actual egress country depends on Psiphon server availability and is always verified from real traffic."
        override val psiphonLimitationsWarning = "Honest Psiphon disclosure: Psiphon routes traffic through its own network, so speeds vary and raw UDP is unsupported via local SOCKS5. CDN Domain Fronting depends on official server availability. MuxVpn is not affiliated with Psiphon Inc."
        override val psiphonStatusPhaseLabel = "Tunnel Status"
        override val enginePsiphon = "Psiphon"
        override val enginePsiphonSub = "Psiphon tunnel-core (Auto / CDN Fronting)"
        override val homeModeVpn = "VPN Mode"
        override val homeModeProxyOnly = "Proxy-only Mode"
        override val homeProxyOnlyNote = "Routes traffic only through apps explicitly configured to use the local SOCKS5 proxy — does NOT automatically protect all device traffic."
        override val homeLinkSpeedLabel = "Link Speed"
        override val homeActionTest = "Test"
        override val homeActionStop = "Stop"
        override val homeActionNewScan = "New Scan"
        override val homeSelectedConfigTitle = "Selected Configuration"
        override val homeDisconnectToChange = "Disconnect to change these options."
        override val homeActivityLogsTitle = "Live Execution Logs"
        override val homeActivityEmpty = "Ready. Tap Connect to start a verified tunnel."
        override val updateAvailableTitle = "Update Available"
        override val updateNowBtn = "Update Now"
        override val updateRemindLaterBtn = "Remind Me Later"
        override val updateVerifyNote = "Opens the official MuxVpn GitHub Release in your browser. Verify the SHA-256 checksum before installing."
        override val telegramCoexistenceNote = "Telegram App vs Telegram Web: MTProto & SOCKS5 links configure the Telegram app directly; HTTP/Web proxies are for browser access only."
        override val telegramBestAvailableBadge = "Best"
        override val aboutUpdatesTitle = "App Updates"
        override val updateChannelLabel = "Distribution Channel"
        override val updateChannelPlay = "Google Play"
        override val updateChannelDirect = "Direct APK (GitHub)"
        override val updateInstalledLabel = "Installed Version"
        override val updateLastCheckedLabel = "Last Checked"
        override val updateStatusLabel = "Status"
        override val updateAvailableVersionLabel = "Available Version"
        override val updateNeverChecked = "Not checked yet"
        override val updateViaPlayBtn = "Update via Google Play"
        override val updateRestartToInstallBtn = "Restart to Complete Update"
        override val updateOpenPlayStoreBtn = "Open in Google Play"
        override val updateDownloadVerifyBtn = "Download & Verify APK"
        override val updateOpenGithubReleaseBtn = "Open Official Release"
        override val updateUnknownSourcesBtn = "Unknown App Sources"
        override val updateUnknownSourcesHint = "Android requires allowing unknown app installs before installing a downloaded APK manually."
        override val updatePlayIsolationNote = "This Google Play edition receives verified updates exclusively through Google Play."
        override val updateDirectSecurityNote = "This Direct edition verifies SHA-256 checksums, package ID, ABI compatibility, and signing certificate before installation."
        override val updateMigrationNote = "Google Play and Direct APK editions use separate package IDs and do not share private data. Back up profiles before switching channels."
        // v2.5.0
        override val homeNavTelegram = "Telegram"
        override val homeModeVpnExplain = "VPN Mode: Routes eligible device traffic through Android VpnService and the selected tunnel engine."
        override val homeModeProxyExplain = "Proxy-only Mode: Routes traffic only through applications or services explicitly configured to use the selected local SOCKS5 proxy. It does NOT automatically protect all device traffic."
        override val homeModeInfoTitle = "VPN Mode vs Proxy-only Mode"
        override val homeEnginesSectionTitle = "VPN Engines"
        override val homeConfigureAction = "Configure"
        override val homeEngineNeedsSetupBadge = "Needs Setup"
        override val homeLiveLogsTitle = "Live Execution Logs"
        override val homeClearLogsBtn = "Clear"
        override val homeCopyLogsBtn = "Copy"
        override val homePreviousIpLabel = "Previous"
        override val psiphonChannelIdLabel = "Propagation Channel ID (default: 0)"
        override val psiphonTransportLabel = "Transport & CDN Strategy"
        override val psiphonImportConfigBtn = "Import psiphon_config.json"
        override val psiphonUpstreamProxyLabel = "Optional Upstream Proxy (http:// or socks5://)"
        override val psiphonAdvancedTitle = "Advanced Settings"
        override val torUpstreamProxyTitle = "Optional Upstream Proxy (SOCKS5 / HTTP)"
        override val torUpstreamProxyHint = "socks5://host:port or http://host:port"
        override val torUpstreamProxyNote = "An upstream proxy helps reach Tor entry guards on restricted networks. It NEVER changes your Tor exit country. If unreachable, Tor falls back to direct connection."
        override val torTestProxyBtn = "Test Proxy"
        override val torRequestedCountryLabel = "Requested Country"
        override val torVerifiedExitCountryLabel = "Verified Actual Exit"
        override val warpTransportModeTitle = "WARP Transport Mode"
        override val warpExportConfBtn = "Export WARP .conf"
        override val warpAmneziaTitle = "WARP Pro (AmneziaWG Junk Packets)"
        override val warpCustomSectionTitle = "Custom WireGuard (.conf) Profiles"
        override val singboxSubUrlBtn = "Subscription URL"
        override val singboxAutoFastestBtn = "Auto Fastest"
        override val cfQuota24hTitle = "Cloudflare Free Tier 24h Usage"
        override val cfProtocolToggleLabel = "Client Protocol (VLESS-WS / Trojan-WS)"
        override val cfCustomDomainLabel = "Custom Domain SNI (optional)"
        override val cfExportJsonBtn = "Export JSON"
        override val cfImportJsonBtn = "Import JSON"
        override val cfCopyTrojanUriBtn = "Copy Trojan URI"
        override val telegramKindSocks5 = "SOCKS5"
        override val telegramKindHttp = "HTTP"
        override val telegramAutoScanBtn = "Auto Scan"
        override val telegramSourcesTitle = "Public Discovery Sources"
        override val telegramCloudflareHonestNote = "Note: Cloudflare Clean Edge IPs are for WARP/Worker tunnels — not MTProto proxies. MuxVpn never turns random Cloudflare IPs into fake Telegram proxies."
        override val scanModeIpv6Warp = "WARP IPv6"
    }

    val persian: CyberStrings = object : CyberStrings {
        override val language = AppLanguage.PERSIAN
        override val appName = "MuxVpn"
        override val tagline = "دسترسی ساده و شفاف به اینترنت آزاد"
        override val navHome = "خانه"
        override val navProfiles = "پروفایل‌ها"
        override val navCleanIp = "آی‌پی تمیز"
        override val navCloudflare = "ورکر"
        override val navAether = "اتر"
        override val navTor = "تور"
        override val navSettings = "تنظیمات"
        override val navAbout = "درباره"
        override val navAiCheck = "عیب‌یابی"
        override val navAdmin = "مدیریت"
        override val navHelp = "راهنما"
        override val drawerMenuDesc = "باز کردن منوی ناوبری"
        override val drawerSectionMain = "اصلی"
        override val drawerSectionEngines = "موتورهای VPN"
        override val drawerSectionTools = "ابزارهای شبکه"
        override val drawerSectionCloudflare = "کلادفلر"
        override val drawerSectionApp = "برنامه"
        override val drawerConnectionProfiles = "پروفایل‌های اتصال"
        override val drawerPingTest = "تست پینگ"
        override val drawerIpInfo = "اطلاعات آی‌پی"
        override val drawerDnsSettings = "تنظیمات DNS"
        override val drawerDiagnostics = "عیب‌یابی اتصال"
        override val drawerMyWorker = "ورکر کلادفلر من"
        override val drawerCreateWorker = "ساخت ورکر"
        override val drawerWorkerStatus = "وضعیت ورکر"
        override val drawerManageWorker = "مدیریت ورکر"
        override val drawerAppearance = "ظاهر و پوسته"
        override val drawerLanguage = "زبان برنامه"
        override val drawerHelpGuide = "راهنما و آموزش"
        override val statusDisconnected = "قطع است"
        override val statusConnecting = "در حال اتصال…"
        override val statusConnected = "متصل شد"
        override val statusReconnecting = "تلاش مجدد…"
        override val statusError = "خطا در اتصال"
        override val tapToConnect = "اتصال"
        override val tapToDisconnect = "قطع اتصال"
        override val connectingLabel = "در حال برقراری تونل"
        override val healthExcellent = "عالی"
        override val healthGood = "خوب"
        override val healthDegraded = "ناپایدار"
        override val verifiedTrafficBadge = "ترافیک تأیید شد"
        override val engineMethodLabel = "موتور فعال"
        override val publicIpLabel = "آی‌پی عمومی"
        override val countryLabel = "کشور"
        override val ispLabel = "اپراتور / ASN"
        override val endpointLabel = "نقطه اتصال"
        override val scannedIpCompactLabel = "آی‌پی تمیز"
        override val activeProfileLabel = "پروفایل فعال"
        override val latencyLabel = "پینگ"
        override val uploadLabel = "آپلود"
        override val downloadLabel = "دانلود"
        override val durationLabel = "مدت اتصال"
        override val quickEnginesTitle = "روش اتصال"
        override val connectionInfoTitle = "اطلاعات اتصال"
        override val testPingBtn = "تست پینگ"
        override val pingTestingLabel = "در حال تست…"
        override val pingFailedLabel = "ناموفق"
        override val pingIdleHint = "اندازه‌گیری واقعی تأخیر نقطه اتصال فعال"
        override val refreshIpAction = "بروزرسانی آی‌پی"
        override val openAiDiagnosticsAction = "ابزارهای شبکه و عیب‌یابی"
        override val unknownValue = "نامشخص"
        override val notSelectedValue = "خودکار"
        override val networkWifiLabel = "وای‌فای"
        override val networkCellularLabel = "داده همراه"
        override val networkEthernetLabel = "اترنت"
        override val networkOfflineLabel = "آفلاین"
        override val engineAutoBest = "اتصال هوشمند"
        override val engineWarpWireGuard = "وارپ / وایرگارد"
        override val engineAetherMasque = "هسته اتر"
        override val engineSingBox = "سینگ‌باکس"
        override val engineTor = "تور"
        override val engineAutoBestSub = "انتخاب خودکار و ذخیره سریع‌ترین موتور تأییدشده"
        override val engineWarpSub = "وایرگارد بومی / WARP Pro AmneziaWG"
        override val engineAetherSub = "MASQUE H3 / H2 / Gool / MiM"
        override val engineSingBoxSub = "VLESS، VMess، Trojan، SS، Hy2، TUIC، OVPN"
        override val engineTorSub = "مسیریابی پیازی + MapDNS + پراکسی بالادستی"
        override val engineReadyBadge = "آماده"
        override val engineNeedsProfileBadge = "افزودن کانفیگ"
        override val youtubeTitle = "کانال یوتیوب MuxVpn"
        override val youtubeSubtitle = "@CyberMux • آموزش‌ها، بروزرسانی‌ها و راهنمای آی‌پی تمیز"
        override val youtubeSubscribeBtn = "سابسکرایب"
        override val youtubeOpenChannelBtn = "باز کردن کانال"
        override val youtubeDisclaimer = "اشتراک یوتیوب ممکن است خصوصی باشد؛ MuxVpn هرگز تأیید جعلی انجام نمی‌دهد."
        override val subscribeToUnlockBtn = "سابسکرایب برای باز کردن"
        override val onboardingWelcomeTitle = "به MuxVpn خوش آمدید"
        override val onboardingWelcomeBody = "یک VPN سبک، سریع و شفاف چندپروتکلی برای دسترسی آسان همه به اینترنت آزاد. برای آموزش‌ها و نسخه‌های جدید کانال رسمی یوتیوب @CyberMux را دنبال کنید."
        override val onboardingConfirmTitle = "آماده ورود هستید؟"
        override val onboardingConfirmBody = "سپاس از همراهی شما با کانال @CyberMux! از آنجا که یوتیوب اشتراک‌های خصوصی را به برنامه‌ها نمایش نمی‌دهد، MuxVpn بدون تأیید جعلی و به صورت داوطلبانه ادامه می‌دهد."
        override val onboardingContinueBtn = "سابسکرایب کردم — ادامه"
        override val onboardingReopenYoutubeBtn = "باز کردن مجدد @CyberMux"
        override val onboardingVoluntaryNote = "حمایت از کانال اختیاری است و هر زمان می‌توانید از بخش درباره به آن دسترسی داشته باشید."
        override val scannerTitle = "اسکنر آی‌پی تمیز"
        override val scannerSubtitle = "تست واقعی هندشیک WARP IPv4/IPv6 و Edge TLS متناسب با اپراتور شما — نه پینگ ساده."
        override val scanStartBtn = "شروع اسکن"
        override val scanQuickBtn = "اسکن سریع"
        override val scanDeepBtn = "اسکن عمیق"
        override val scanStopBtn = "توقف اسکن"
        override val tabScanEndpoints = "اسکن"
        override val tabBestEndpoint = "بهترین"
        override val tabRecommendedIsp = "پیشنهادی اپراتور"
        override val tabAllEndpoints = "همه"
        override val tabFavorites = "علاقه‌مندی"
        override val tabRecentResults = "اخیر"
        override val tabScanHistory = "تاریخچه"
        override val useAndConnectBtn = "انتخاب و اتصال"
        override val badgeVerified = "تأییدشده"
        override val badgeDegraded = "ناپایدار"
        override val badgeUnavailable = "در دسترس نیست"
        override val badgeUntested = "تست‌نشده"
        override val ispAwareNotice = "وای‌فای و داده همراه جداگانه با ASN/ISP واقعی بررسی می‌شوند و مسیریابی IPv4 و IPv6 مستقل تست می‌شود."
        override val noEndpointsYet = "هنوز آی‌پی تأییدشده‌ای ثبت نشده است. برای تست واقعی هندشیک و Edge TLS روی شبکه فعلی، دکمه شروع اسکن را بزنید."
        override val packetLossLabel = "پکت‌لاس"
        override val qualityScoreLabel = "امتیاز"
        override val lastScanTimeLabel = "آخرین اسکن"
        override val scanTimeoutLabel = "مهلت زمانی تست (میلی‌ثانیه)"
        override val scanConcurrencyLabel = "تعداد تست هم‌زمان"
        override val cfTitle = "ورکر کلادفلر"
        override val cfSubtitle = "ساخت و مدیریت ورکر شخصی سبک BPB در یک لمس با توکن محدود."
        override val cfGetTokenBtn = "دریافت توکن کلادفلر"
        override val cfCreateMyWorkerBtn = "ساخت ورکر من"
        override val cfConnectExistingBtn = "اتصال به ورکر موجود"
        override val cfUpdateWorkerBtn = "بروزرسانی ورکر"
        override val cfRefreshStatusBtn = "بروزرسانی وضعیت"
        override val cfPasteTokenBtn = "چسباندن توکن"
        override val cfTokenGuideTitle = "راهنمای ۳ مرحله‌ای دریافت توکن"
        override val cfTokenGuideStep1 = "۱. دکمه دریافت توکن کلادفلر را بزنید، وارد حساب شوید و Create Token را انتخاب کنید."
        override val cfTokenGuideStep2 = "۲. قالب Edit Cloudflare Workers را انتخاب کنید (دسترسی Account Settings:Read و Workers Scripts:Edit)."
        override val cfTokenGuideStep3 = "۳. توکن ساخته‌شده را کپی کنید، به برنامه برگردید و دکمه چسباندن توکن و بررسی را بزنید."
        override val cfRequiredPermsLabel = "حداقل دسترسی: Account Settings:Read • Workers Scripts:Edit (هرگز Global API Key ندهید)"
        override val cfActiveWorkerTitle = "ورکر فعال متصل"
        override val cfConnectTokenLabel = "توکن API محدود (Bearer)"
        override val cfVerifyConnectBtn = "بررسی و اتصال"
        override val cfDisconnectBtn = "قطع حساب کلادفلر"
        override val cfNoGlobalKeyNotice = "هرگز کلید سراسری کلادفلر (Global API Key) وارد نکنید. توکن شما به‌صورت رمزنگاری‌شده در Android Keystore ذخیره می‌شود."
        override val cfInfraLimitationNotice = "شفافیت فنی: ورکر شخصی MuxVpn از cloudflare:sockets برای جریان واقعی TCP و از DoH برای DNS (پورت ۵۳) روی WebSocket TLS استفاده می‌کند. UDP خام توسط ورکر پشتیبانی نمی‌شود؛ برای تونل کامل UDP از وارپ یا هسته اتر استفاده کنید."
        override val cfCreateDeployTitle = "ساخت و انتشار خودکار ورکر"
        override val cfWorkerNameLabel = "نام ورکر (در صورت خالی بودن خودکار ساخته می‌شود)"
        override val cfDeployBtn = "انتشار / بروزرسانی ورکر"
        override val cfDeployedWorkersTitle = "ورکرهای منتشرشده شما"
        override val cfTestHealthBtn = "تست ورکر"
        override val cfDeleteBtn = "حذف"
        override val cfConfirmDeleteHint = "برای تأیید حذف دائمی، نام ورکر را دقیق وارد کنید:"
        override val cfErrorDiagnosticsTitle = "عیب‌یابی خطاهای کلادفلر (1101 / 1102 / 1027 / 1016 / 52x)"
        override val cfAnalyzeErrorBtn = "تحلیل خطا"
        override val aetherTitle = "هسته اتر (Aether Core)"
        override val aetherSubtitle = "نسخه رسمی Aether v2.5.0 (MASQUE H3/H2، WARP، Gool، MiM)."
        override val aetherProtocolLabel = "حالت انتقال"
        override val aetherScanModeLabel = "حالت اسکن لبه"
        override val aetherFragmentLabel = "تکه‌تکه‌سازی TLS ClientHello (مقاوم در برابر فیلترینگ HTTP/2)"
        override val aetherNat64Label = "منطقه خروج NAT64 (حالت Gool)"
        override val aetherExitFilterLabel = "فیلتر کشور خروجی (مثلاً !IR,RU یا DE,NL)"
        override val aetherConnectBtn = "اتصال با اتر"
        override val aetherImportProfileBtn = "افزودن"
        override val aetherAddProfileTitle = "افزودن یا ویرایش پروفایل"
        override val aetherTestBtn = "تست"
        override val aetherProfilesTitle = "پروفایل‌های ذخیره‌شده"
        override val aetherEngineLogsTitle = "گزارش وضعیت موتور"
        override val aetherHonestNotice = "هسته Aether (تحت مجوز AGPL-3.0) ترافیک وارپ را از طریق MASQUE HTTP/3، HTTP/2 (با تکه‌تکه‌سازی TLS)، WireGuard، Gool یا MiM تونل می‌کند."
        override val singboxTitle = "پروفایل‌های اتصال"
        override val singboxSubtitle = "وارد کردن لینک تکی، اشتراک (Subscription)، OpenVPN، WireGuard، QR یا JSON."
        override val singboxImportHeader = "وارد کردن کانفیگ"
        override val singboxClipboardBtn = "کلیپ‌بورد"
        override val singboxImportFileBtn = "فایل کانفیگ"
        override val singboxImportQrBtn = "تصویر QR"
        override val singboxPasteBtn = "چسباندن متن"
        override val singboxSavedProfilesTitle = "پروفایل‌های ذخیره‌شده"
        override val singboxActiveBadge = "فعال"
        override val singboxPreviewTitle = "پیش‌نمایش تأییدشده"
        override val singboxNoProfiles = "هنوز پروفایلی ذخیره نشده است. از کلیپ‌بورد، لینک اشتراک، فایل JSON/CONF/OVPN، تصویر QR یا متن لینک‌های vless://، vmess://، trojan://، ss://، hysteria2://، tuic:// وارد کنید."
        override val singboxSetActiveBtn = "انتخاب"
        override val profilesBackupBtn = "پشتیبان‌گیری"
        override val profilesRestoreBtn = "بازیابی"
        override val profilesShareBtn = "اشتراک"
        override val profilesFilterAll = "همه"
        override val profilesDuplicateWarning = "این پروفایل قبلاً ذخیره شده است"
        override val warpWgTitle = "وارپ و وایرگارد"
        override val warpWgSubtitle = "وارپ فعال‌شده کلادفلر، WARP Pro AmneziaWG، وایرگارد بومی و پروفایل .conf."
        override val warpMtuLabel = "مقدار MTU تونل (۱۲۰۰ تا ۱۴۸۰)"
        override val warpResetKeysBtn = "بازنشانی کلیدهای ذخیره‌شده وارپ"
        override val torTitle = "شبکه تور (Tor)"
        override val torSubtitle = "نسخه رسمی Guardian Project tor-android 0.4.9.5 با MapDNS، GeoIP و پراکسی بالادستی."
        override val torStartBtn = "شروع تور"
        override val torStopBtn = "توقف تور"
        override val torNewIdentityBtn = "هویت جدید"
        override val torCheckExitIpBtn = "بررسی آی‌پی خروجی"
        override val torBootstrapLabel = "پیشرفت راه‌اندازی"
        override val torModeVpnLabel = "حالت VPN کل دستگاه (TCP + MapDNS)"
        override val torModeProxyLabel = "فقط پراکسی محلی SOCKS5"
        override val torCircuitsTitle = "مدارهای فعال"
        override val torLimitationsWarning = "یادآوری شفاف: تور ترافیک را از ۳ گره رمزنگاری‌شده عبور می‌دهد، بنابراین سرعت کمتر از وارپ است. آی‌پی خروجی ثابت نیست و تغییر می‌کند، UDP خام پشتیبانی نمی‌شود و برخی سرویس‌ها ممکن است آی‌پی تور را محدود کنند."
        override val aiTitle = "ابزارهای شبکه و عیب‌یابی"
        override val aiSubtitle = "اطلاعات آی‌پی، بررسی IPv4/IPv6، تست نشت DNS/DoH، پایداری و سرویس‌های هوش مصنوعی."
        override val aiRunAllTestsBtn = "تست سرویس‌های هوش مصنوعی و HTTPS"
        override val aiOpenServiceBtn = "باز کردن"
        override val aiHonestDisclaimer = "این ابزارها فقط تست واقعی DNS، DoH، TLS و دسترس‌پذیری HTTPS را انجام می‌دهند و هیچ پیام یا کلید API ارسال نمی‌کنند."
        override val aiDnsLabel = "دی‌ان‌اس"
        override val aiHttpsLabel = "HTTPS"
        override val diagRunFullSuiteBtn = "اجرای عیب‌یابی کامل شبکه"
        override val diagDualStackTitle = "بررسی هم‌زمان IPv4 / IPv6"
        override val diagDnsLeakTitle = "عیب‌یابی DNS و نشت DoH"
        override val diagStabilityTitle = "تست پایداری و جیتر اتصال"
        override val diagIpIntelTitle = "اطلاعات آی‌پی عمومی و اعتبار"
        override val diagAiSectionTitle = "دسترس‌پذیری سرویس‌های هوش مصنوعی"
        override val adminTitle = "پنل مدیریت مالک"
        override val adminSubtitle = "احراز هویت سمت سرور — بدون هیچ رمز ذخیره‌شده در فایل APK."
        override val adminWorkerUrlLabel = "آدرس ورکر مدیریت"
        override val adminAccessCodeLabel = "کد دسترسی مالک"
        override val adminSignInBtn = "احراز هویت با سرور"
        override val adminSignOutBtn = "خروج از مدیریت"
        override val adminSecurityNotice = "هیچ رمز مدیریتی داخل برنامه ذخیره نشده است و بررسی کاملاً سمت سرور انجام می‌شود."
        override val adminMaintenanceMode = "حالت تعمیر و نگهداری"
        override val adminFeatureFlags = "پرچم‌های قابلیت"
        override val adminAuditLogs = "گزارش‌های امنیتی"
        override val adminProtocolAvailability = "دسترس‌پذیری پروتکل‌ها"
        override val settingsTitle = "تنظیمات"
        override val settingsSectionGeneral = "عمومی"
        override val settingsSectionEngines = "موتورهای VPN"
        override val settingsSectionAdvanced = "شبکه پیشرفته"
        override val settingsSectionApplication = "برنامه"
        override val settingsLanguage = "زبان برنامه"
        override val settingsTheme = "پوسته ظاهری"
        override val settingsThemeSystem = "پیش‌فرض سیستم"
        override val settingsThemeDark = "تیره (مشکی و نارنجی)"
        override val settingsThemeLight = "روشن (سفید و سبز پاستلی)"
        override val settingsDynamicColor = "رنگ پویا (Material You)"
        override val settingsAutoReconnect = "اتصال مجدد خودکار"
        override val settingsAutoConnectLaunch = "اتصال خودکار هنگام باز شدن برنامه"
        override val settingsAutoScanNetwork = "بروزرسانی خودکار با تغییر وای‌فای / داده همراه"
        override val settingsConnectionTimeout = "مهلت زمانی اتصال"
        override val settingsIpv6 = "مسیریابی IPv6"
        override val settingsDns = "تنظیمات DNS"
        override val settingsSplitTunnel = "تونل هوشمند برنامه‌ها"
        override val settingsKillSwitch = "کیل‌سوئیچ سیستمی (Always-On VPN)"
        override val settingsKillSwitchAction = "باز کردن تنظیمات VPN اندروید"
        override val settingsNotifications = "اعلان وضعیت اتصال"
        override val settingsPrivacyLogs = "حداقل ثبت گزارش (حریم خصوصی)"
        override val settingsClearCache = "پاک‌سازی حافظه پنهان اسکن"
        override val settingsResetPreferences = "بازنشانی تنظیمات"
        override val settingsClearSecrets = "پاک‌سازی گاوصندوق رمزنگاری‌شده"
        override val settingsCheckUpdates = "بررسی بروزرسانی"
        override val settingsAbout = "درباره MuxVpn"
        override val settingsLicenses = "مجوزهای متن‌باز"
        override val settingsVersionTapHint = "نسخه"
        override val helpTitle = "راهنما و آموزش کاربری"
        override val helpSubtitle = "راهنمای ساده شروع، عیب‌یابی، موتورها و ساخت ورکر کلادفلر."
        override val helpTroubleshootTitle = "عیب‌یابی مشکلات اتصال"
        override val helpEnginesTitle = "آشنایی با موتورهای VPN"
        override val helpProfilesTitle = "وارد کردن پروفایل (sing-box، OpenVPN و WireGuard)"
        override val helpCloudflareTitle = "راهنمای ساخت ورکر کلادفلر"
        override val helpFaqTitle = "سوالات متداول"
        override val aboutTitle = "درباره MuxVpn"
        override val aboutSubtitle = "پلتفرم سبک، شفاف و چندپروتکلی VPN برای اندروید."
        override val aboutDeveloperTitle = "توسعه‌یافته توسط MuxVpn"
        override val aboutDeveloperBody = "طراحی‌شده برای ساده‌سازی دسترسی ایمن و پایدار به اینترنت آزاد برای همه — بدون آمار جعلی، ردیاب پنهان یا رابط شلوغ."
        override val aboutPrivacyTitle = "حریم خصوصی و امنیت"
        override val aboutPrivacyBody = "بدون هیچ ردیابی یا تله‌متری. کلیدها با Android Keystore روی دستگاه رمزنگاری می‌شوند، اطلاعات حساس از لاگ‌ها حذف می‌شوند و تمام موتورهای بومی با SHA-256 تأیید شده‌اند."
        override val aboutCommunityTitle = "کانال‌های رسمی و پشتیبانی"
        override val aboutTelegramTitle = "کانال تلگرام MuxVpn"
        override val aboutTelegramSubtitle = "@Cyber_Mux • اطلاع‌رسانی نسخه‌ها، کانفیگ‌ها و پشتیبانی"
        override val aboutOpenTelegramBtn = "باز کردن تلگرام"
        override val statusDisconnecting = "در حال قطع اتصال…"
        override val enginePersonalWorker = "ورکر من"
        override val enginePersonalWorkerSub = "تونل شخصی VLESS/Trojan-WS TLS (TCP + DoH)"
        override val homeWorkerShortcutTitle = "ورکر شخصی کلادفلر"
        override val homeWorkerCreateAction = "ساخت ورکر"
        override val homeWorkerManageAction = "مدیریت"
        override val homeSmartMemoryBadge = "برنده ذخیره‌شده"
        override val homeRediscoverAction = "کشف مجدد"
        override val aetherDiscoverBtn = "کشف و رتبه‌بندی پروتکل‌ها"
        override val aetherDiscoveringLabel = "در حال تست پروتکل‌ها…"
        override val aetherOpenerLabel = "حالت بازکننده UDP"
        override val aetherCapabilitiesTitle = "قابلیت‌های تأییدشده Aether v2.5.0"
        override val aetherMemoryTitle = "حافظه اتصال هوشمند"
        override val aetherClearMemoryBtn = "پاک‌سازی حافظه"
        override val torExitCountryTitle = "کشور خروجی درخواستی (نرم)"
        override val torExitCountryNote = "اولویت نرم با فایل GeoIP داخلی (StrictNodes=0). کشور و آی‌پی خروجی واقعی همیشه از ترافیک زنده بررسی می‌شود."
        override val torTestAiBtn = "تست سرویس‌های هوش مصنوعی از طریق تور"
        override val torProxyWarning = "حالت «فقط پراکسی SOCKS5» ترافیک سایر برنامه‌ها را منتقل نمی‌کند، مگر آنکه در آن‌ها 127.0.0.1 را تنظیم کنید یا حالت VPN کل دستگاه را فعال کنید."
        override val torSocksReadyBadge = "SOCKS5 آماده"
        override val torActualExitLabel = "خروجی تأییدشده تور"
        override val cfWsPathLabel = "مسیر WebSocket (مثلاً /ws)"
        override val cfCleanEdgeIpLabel = "آی‌پی لبه تمیز (اختیاری)"
        override val cfProxyFallbackLabel = "پراکسی جایگزین ProxyIP (اختیاری، host:port)"
        override val cfDohUpstreamLabel = "سرور DNS DoH"
        override val cfTlsFragmentLabel = "تکه‌تکه‌سازی TLS ClientHello (عبور از DPI)"
        override val cfConnectWorkerBtn = "اتصال به ورکر"
        override val cfPersonalWorkersTitle = "ورکرهای تونل شخصی شما"
        override val cfDeploymentHistoryTitle = "تاریخچه انتشار اخیر"
        override val cfUseScannedEdgeBtn = "استفاده از آی‌پی لبه اسکن‌شده"
        override val scanModeWarp = "WARP IPv4"
        override val scanModeCfEdge = "CF Edge TLS"
        override val scanModeCombined = "ترکیبی"
        override val useForWorkerBtn = "استفاده برای ورکر"
        override val publicProxiesTab = "پراکسی‌های عمومی"
        override val publicProxiesWarning = "هشدار امنیتی: پراکسی‌های رایگان عمومی ممکن است ناپایدار، رصدشده یا کوتاه‌عمر باشند. هرگز رمز عبور، کلید API یا اطلاعات حساس را از پراکسی‌های نامطمئن ارسال نکنید."
        override val publicProxiesImportBtn = "افزودن لیست پراکسی"
        override val publicProxiesTestAllBtn = "تست همه"
        override val publicProxiesPruneBtn = "حذف غیرفعال‌ها"
        override val settingsRememberWinners = "ذخیره بهترین موتور اتصال هوشمند"
        override val settingsClearConnectionMemory = "پاک‌سازی حافظه هوشمند اتصال"
        override val retryAction = "تلاش مجدد"
        override val cancelAction = "انصراف"
        override val saveAction = "ذخیره"
        override val editAction = "ویرایش"
        override val deleteAction = "حذف"
        override val closeAction = "بستن"
        override val copyAction = "کپی"
        override val connectAction = "اتصال"
        override val loadingLabel = "در حال بارگذاری…"
        override val telegramCenterTitle = "مرکز پراکسی تلگرام"
        override val telegramCenterSubtitle = "پراکسی‌های MTProto، SOCKS5، HTTP/HTTPS و وب تلگرام — با تست واقعی پروتکل."
        override val telegramSecurityWarning = "یادآوری صادقانه امنیتی: اپراتورهای پراکسی MTProto، SOCKS5، HTTP و وب می‌توانند متادیتای اتصال را ببینند. هرگز رمز عبور، کلید API یا اطلاعات حساس را از پراکسی‌های نامطمئن ارسال نکنید."
        override val telegramImportHeader = "افزودن لینک پراکسی"
        override val telegramImportHint = "لینک‌های tg://proxy، t.me/proxy، host:port:secret، tg://socks، socks5://، http://host:port یا آدرس وب تلگرام را بچسبانید."
        override val telegramImportBtn = "وارد کردن لینک‌ها"
        override val telegramProbeAllBtn = "تست همه"
        override val telegramPruneBtn = "حذف غیرفعال‌ها"
        override val telegramEmptyState = "هنوز پراکسی تلگرامی ذخیره نشده است. لینک‌ها را بالا بچسبانید یا اسکن خودکار را بزنید."
        override val telegramKindMtproto = "MTProto"
        override val telegramKindWeb = "وب"
        override val telegramOpenInTelegramBtn = "اتصال در تلگرام"
        override val telegramProbeBtn = "تست"
        override val psiphonTitle = "شبکه پسیفون"
        override val psiphonSubtitle = "موتور رسمی Psiphon-Labs psiphon-tunnel-core v2.0.44 (GPL-3.0) با CDN Fronting."
        override val psiphonConnectBtn = "اتصال پسیفون"
        override val psiphonStopBtn = "توقف پسیفون"
        override val psiphonSponsorLabel = "شناسه حامی (Sponsor ID) پسیفون"
        override val psiphonSponsorHint = "کتابخانه psiphon-tunnel-core به Sponsor ID و Propagation Channel ID معتبر نیاز دارد. MuxVpn هرگز اعتبار جعلی نمی‌سازد — شناسه خود را وارد کنید یا فایل psiphon_config.json را بارگذاری کنید."
        override val psiphonSponsorMissingBadge = "نیاز به تنظیم"
        override val psiphonRegionTitle = "کشور خروجی (اولویت نرم)"
        override val psiphonRegionNote = "اولویت نرم است — کشور خروجی واقعی به دسترس‌پذیری شبکه پسیفون بستگی دارد و همیشه از ترافیک واقعی بررسی می‌شود."
        override val psiphonLimitationsWarning = "یادآوری صادقانه پسیفون: ترافیک از شبکه اختصاصی پسیفون عبور می‌کند، سرعت متغیر است و UDP خام پشتیبانی نمی‌شود. دسترسی به CDN Domain Fronting به سرورهای رسمی وابسته است. MuxVpn وابسته به Psiphon Inc. نیست."
        override val psiphonStatusPhaseLabel = "وضعیت تونل"
        override val enginePsiphon = "پسیفون"
        override val enginePsiphonSub = "هسته پسیفون (خودکار / CDN Fronting)"
        override val homeModeVpn = "حالت VPN"
        override val homeModeProxyOnly = "فقط پراکسی"
        override val homeProxyOnlyNote = "ترافیک را فقط برای برنامه‌هایی که به پراکسی محلی SOCKS5 تنظیم شده‌اند منتقل می‌کند و کل دستگاه را محافظت نمی‌کند."
        override val homeLinkSpeedLabel = "سرعت لینک"
        override val homeActionTest = "تست"
        override val homeActionStop = "توقف"
        override val homeActionNewScan = "اسکن جدید"
        override val homeSelectedConfigTitle = "پیکربندی انتخاب‌شده"
        override val homeDisconnectToChange = "برای تغییر این گزینه‌ها ابتدا اتصال را قطع کنید."
        override val homeActivityLogsTitle = "گزارش زنده اجرا"
        override val homeActivityEmpty = "آماده است. برای شروع اتصال تأییدشده دکمه اتصال را بزنید."
        override val updateAvailableTitle = "نسخه جدید موجود است"
        override val updateNowBtn = "بروزرسانی"
        override val updateRemindLaterBtn = "یادآوری بعدی"
        override val updateVerifyNote = "صفحه رسمی انتشار MuxVpn در گیت‌هاب را در مرورگر باز می‌کند. پیش از نصب مقدار SHA-256 را بررسی کنید."
        override val telegramCoexistenceNote = "تفاوت برنامه تلگرام و تلگرام وب: لینک‌های MTProto و SOCKS5 برنامه تلگرام را تنظیم می‌کنند؛ پراکسی HTTP/وب فقط برای مرورگر است."
        override val telegramBestAvailableBadge = "بهترین"
        override val aboutUpdatesTitle = "بروزرسانی برنامه"
        override val updateChannelLabel = "کانال توزیع"
        override val updateChannelPlay = "گوگل پلی"
        override val updateChannelDirect = "نسخه مستقیم (گیت‌هاب)"
        override val updateInstalledLabel = "نسخه نصب‌شده"
        override val updateLastCheckedLabel = "آخرین بررسی"
        override val updateStatusLabel = "وضعیت"
        override val updateAvailableVersionLabel = "نسخه جدید"
        override val updateNeverChecked = "هنوز بررسی نشده"
        override val updateViaPlayBtn = "بروزرسانی از گوگل پلی"
        override val updateRestartToInstallBtn = "راه‌اندازی مجدد برای تکمیل نصب"
        override val updateOpenPlayStoreBtn = "باز کردن در گوگل پلی"
        override val updateDownloadVerifyBtn = "دانلود و راستی‌آزمایی APK"
        override val updateOpenGithubReleaseBtn = "باز کردن صفحه رسمی انتشار"
        override val updateUnknownSourcesBtn = "مجوز نصب از منابع ناشناس"
        override val updateUnknownSourcesHint = "اندروید پیش از نصب دستی فایل APK دانلودشده به فعال بودن مجوز منابع ناشناس نیاز دارد."
        override val updatePlayIsolationNote = "این نسخه گوگل پلی بروزرسانی‌های تأییدشده را منحصراً از طریق گوگل پلی دریافت می‌کند."
        override val updateDirectSecurityNote = "این نسخه مستقیم پیش از نصب، مقدار SHA-256، شناسه بسته، سازگاری ABI و گواهی امضای دیجیتال را بررسی می‌کند."
        override val updateMigrationNote = "نسخه گوگل پلی و نسخه مستقیم شناسه بسته جداگانه‌ای دارند و داده‌های خصوصی را به اشتراک نمی‌گذارند. پیش از تغییر کانال از پروفایل‌ها نسخه پشتیبان تهیه کنید."
        // v2.5.0
        override val homeNavTelegram = "تلگرام"
        override val homeModeVpnExplain = "حالت VPN: ترافیک مجاز کل دستگاه را از طریق Android VpnService و موتور انتخاب‌شده عبور می‌دهد."
        override val homeModeProxyExplain = "حالت فقط پراکسی: ترافیک را فقط از طریق برنامه‌ها یا سرویس‌هایی که روی پراکسی محلی SOCKS5 تنظیم شده‌اند هدایت می‌کند و کل دستگاه را محافظت نمی‌کند."
        override val homeModeInfoTitle = "تفاوت حالت VPN و فقط پراکسی"
        override val homeEnginesSectionTitle = "موتورهای VPN"
        override val homeConfigureAction = "پیکربندی"
        override val homeEngineNeedsSetupBadge = "نیاز به تنظیم"
        override val homeLiveLogsTitle = "گزارش زنده اجرا"
        override val homeClearLogsBtn = "پاک‌سازی"
        override val homeCopyLogsBtn = "کپی"
        override val homePreviousIpLabel = "قبلی"
        override val psiphonChannelIdLabel = "شناسه کانال انتشار (پیش‌فرض: 0)"
        override val psiphonTransportLabel = "استراتژی انتقال و CDN"
        override val psiphonImportConfigBtn = "وارد کردن psiphon_config.json"
        override val psiphonUpstreamProxyLabel = "پراکسی بالادستی اختیاری (http:// یا socks5://)"
        override val psiphonAdvancedTitle = "تنظیمات پیشرفته"
        override val torUpstreamProxyTitle = "پراکسی بالادستی اختیاری (SOCKS5 / HTTP)"
        override val torUpstreamProxyHint = "socks5://host:port یا http://host:port"
        override val torUpstreamProxyNote = "پراکسی بالادستی فقط به اتصال به گره ورودی تور کمک می‌کند و هرگز کشور خروجی تور را تغییر نمی‌دهد. در صورت خطا، تور خودکار مستقیم متصل می‌شود."
        override val torTestProxyBtn = "تست پراکسی"
        override val torRequestedCountryLabel = "کشور درخواستی"
        override val torVerifiedExitCountryLabel = "خروجی واقعی تأییدشده"
        override val warpTransportModeTitle = "حالت انتقال WARP"
        override val warpExportConfBtn = "خروجی فایل WARP .conf"
        override val warpAmneziaTitle = "WARP Pro (بسته‌های پوششی AmneziaWG)"
        override val warpCustomSectionTitle = "پروفایل‌های اختصاصی WireGuard (.conf)"
        override val singboxSubUrlBtn = "لینک اشتراک"
        override val singboxAutoFastestBtn = "سریع‌ترین خودکار"
        override val cfQuota24hTitle = "سهمیه ۲۴ ساعته پلن رایگان کلادفلر"
        override val cfProtocolToggleLabel = "پروتکل اتصال (VLESS-WS / Trojan-WS)"
        override val cfCustomDomainLabel = "دامنه اختصاصی SNI (اختیاری)"
        override val cfExportJsonBtn = "خروجی JSON"
        override val cfImportJsonBtn = "ورود JSON"
        override val cfCopyTrojanUriBtn = "کپی لینک Trojan"
        override val telegramKindSocks5 = "SOCKS5"
        override val telegramKindHttp = "HTTP"
        override val telegramAutoScanBtn = "اسکن خودکار"
        override val telegramSourcesTitle = "منابع کشف عمومی"
        override val telegramCloudflareHonestNote = "نکته: آی‌پی‌های تمیز کلادفلر برای WARP و ورکر هستند، نه پراکسی MTProto. اپلیکیشن MuxVpn هرگز آی‌پی کلادفلر را به عنوان پراکسی جعلی تلگرام نمایش نمی‌دهد."
        override val scanModeIpv6Warp = "WARP IPv6"
    }

    fun forLanguage(language: AppLanguage): CyberStrings =
        when (language) {
            AppLanguage.ENGLISH -> english
            AppLanguage.PERSIAN -> persian
        }
}

val LocalCyberStrings = staticCompositionLocalOf { CyberStringsRegistry.english }

@Composable
fun ProvideCyberLocalization(
    language: AppLanguage,
    content: @Composable () -> Unit
) {
    val strings = CyberStringsRegistry.forLanguage(language)
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(
        LocalCyberStrings provides strings,
        LocalLayoutDirection provides layoutDirection,
        content = content
    )
}
