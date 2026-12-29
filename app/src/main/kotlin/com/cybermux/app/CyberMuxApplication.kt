package com.cybermux.app

import android.app.Application
import com.cybermux.core.database.CyberMuxDatabase
import com.cybermux.core.database.PreferencesRepository
import com.cybermux.app.update.AppUpdateController
import com.cybermux.app.update.ChannelUpdateFactory
import com.cybermux.core.network.AdminApiClient
import com.cybermux.core.network.AiConnectivityTester
import com.cybermux.core.network.CloudflareApiClient
import com.cybermux.core.network.CyberHttpFactory
import com.cybermux.core.network.EndpointPingTester
import com.cybermux.core.network.NetworkDiagnosticsRunner
import com.cybermux.core.network.NetworkTransportInspector
import com.cybermux.core.network.PublicIpDetector
import com.cybermux.core.network.PublicProxyValidator
import com.cybermux.core.network.SubscriptionFetcher
import com.cybermux.core.network.TelegramProxyProber
import com.cybermux.core.security.KeystoreSecureVault
import com.cybermux.core.security.SecureVault
import com.cybermux.vpn.engines.CyberMuxVpnRuntime
import com.cybermux.vpn.engines.PsiphonEngineRunner
import com.cybermux.vpn.engines.TorEngineRunner
import com.cybermux.vpn.engines.WarpDiagnosticsRunner
import com.cybermux.vpn.engines.WarpEnrollmentClient
import com.cybermux.vpn.scanner.CleanEndpointScanner
import okhttp3.OkHttpClient

class CyberMuxContainer(app: Application) {
    val database: CyberMuxDatabase = CyberMuxDatabase.build(app)
    val preferences: PreferencesRepository = PreferencesRepository(app)
    val vault: SecureVault = KeystoreSecureVault(app)
    val httpClient: OkHttpClient = CyberHttpFactory.createBaseClient()
    val ipDetector: PublicIpDetector = PublicIpDetector(httpClient)
    val subscriptionFetcher: SubscriptionFetcher = SubscriptionFetcher(httpClient)
    val publicProxyValidator: PublicProxyValidator = PublicProxyValidator(httpClient)
    val telegramProxyProber: TelegramProxyProber = TelegramProxyProber()
    val pingTester: EndpointPingTester = EndpointPingTester(httpClient)
    val diagnosticsRunner: NetworkDiagnosticsRunner = NetworkDiagnosticsRunner(httpClient, pingTester)
    val transportInspector: NetworkTransportInspector = NetworkTransportInspector(app)
    val aiTester: AiConnectivityTester = AiConnectivityTester(httpClient, ipDetector)
    val cloudflareApi: CloudflareApiClient = CloudflareApiClient(httpClient)
    val adminApi: AdminApiClient = AdminApiClient(httpClient)
    val updateController: AppUpdateController = ChannelUpdateFactory.create(app, httpClient)
    val scanner: CleanEndpointScanner = CleanEndpointScanner()
    val wireGuardScanner: com.cybermux.vpn.scanner.WireGuardEndpointScanner = com.cybermux.vpn.scanner.WireGuardEndpointScanner()
    val warpEnrollment: WarpEnrollmentClient = WarpEnrollmentClient(httpClient, vault)
    val warpDiagnosticsRunner: WarpDiagnosticsRunner = WarpDiagnosticsRunner(warpEnrollment, httpClient)
    val torRunner: TorEngineRunner = CyberMuxVpnRuntime.ensureTorRunner(app)
    val psiphonRunner: PsiphonEngineRunner = CyberMuxVpnRuntime.ensurePsiphonRunner(app)
}

class CyberMuxApplication : Application() {
    lateinit var container: CyberMuxContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = CyberMuxContainer(this)
    }
}
