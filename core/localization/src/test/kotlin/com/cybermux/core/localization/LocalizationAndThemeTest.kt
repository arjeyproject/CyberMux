package com.cybermux.core.localization

import com.cybermux.core.model.AppLanguage
import com.cybermux.core.model.AppPreferences
import com.cybermux.core.model.AppThemeMode
import com.cybermux.core.model.DnsPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalizationAndThemeTest {

    @Test
    fun englishDefaultIsLtrAndPersianIsRtlWithCompleteTranslations() {
        val en = CyberStringsRegistry.forLanguage(AppLanguage.ENGLISH)
        val fa = CyberStringsRegistry.forLanguage(AppLanguage.PERSIAN)

        assertFalse(en.language.isRtl)
        assertTrue(fa.language.isRtl)

        // Ensure every critical screen string is populated in both English and Persian
        val enSamples = listOf(
            en.appName, en.navHome, en.navProfiles, en.navSettings, en.navAbout, en.navHelp, en.navCleanIp, en.navCloudflare,
            en.navAether, en.navTor, en.drawerSectionMain, en.drawerSectionEngines, en.drawerSectionTools,
            en.drawerSectionCloudflare, en.drawerSectionApp, en.cfGetTokenBtn, en.cfCreateMyWorkerBtn,
            en.cfConnectExistingBtn, en.cfUpdateWorkerBtn, en.diagRunFullSuiteBtn, en.diagDualStackTitle,
            en.diagDnsLeakTitle, en.diagStabilityTitle, en.helpTitle, en.profilesBackupBtn, en.profilesRestoreBtn,
            en.subscribeToUnlockBtn, en.testPingBtn, en.scanStartBtn, en.scanStopBtn, en.verifiedTrafficBadge,
            en.singboxTitle, en.singboxClipboardBtn, en.singboxImportFileBtn, en.singboxImportQrBtn,
            en.aboutTitle, en.aboutTelegramTitle, en.youtubeTitle, en.scannerTitle, en.cfTitle,
            en.aetherTitle, en.torTitle, en.aiTitle, en.adminTitle, en.settingsTitle,
            en.settingsSectionGeneral, en.settingsSectionEngines, en.settingsSectionAdvanced, en.settingsSectionApplication
        )
        val faSamples = listOf(
            fa.appName, fa.navHome, fa.navProfiles, fa.navSettings, fa.navAbout, fa.navHelp, fa.navCleanIp, fa.navCloudflare,
            fa.navAether, fa.navTor, fa.drawerSectionMain, fa.drawerSectionEngines, fa.drawerSectionTools,
            fa.drawerSectionCloudflare, fa.drawerSectionApp, fa.cfGetTokenBtn, fa.cfCreateMyWorkerBtn,
            fa.cfConnectExistingBtn, fa.cfUpdateWorkerBtn, fa.diagRunFullSuiteBtn, fa.diagDualStackTitle,
            fa.diagDnsLeakTitle, fa.diagStabilityTitle, fa.helpTitle, fa.profilesBackupBtn, fa.profilesRestoreBtn,
            fa.subscribeToUnlockBtn, fa.testPingBtn, fa.scanStartBtn, fa.scanStopBtn, fa.verifiedTrafficBadge,
            fa.singboxTitle, fa.singboxClipboardBtn, fa.singboxImportFileBtn, fa.singboxImportQrBtn,
            fa.aboutTitle, fa.aboutTelegramTitle, fa.youtubeTitle, fa.scannerTitle, fa.cfTitle,
            fa.aetherTitle, fa.torTitle, fa.aiTitle, fa.adminTitle, fa.settingsTitle,
            fa.settingsSectionGeneral, fa.settingsSectionEngines, fa.settingsSectionAdvanced, fa.settingsSectionApplication
        )
        assertTrue(enSamples.all { it.isNotBlank() })
        assertTrue(faSamples.all { it.isNotBlank() })
        assertTrue(fa.navHome != en.navHome)
        assertTrue(fa.navProfiles != en.navProfiles)
        assertTrue(fa.cfGetTokenBtn != en.cfGetTokenBtn)
        assertTrue(fa.cfCreateMyWorkerBtn != en.cfCreateMyWorkerBtn)
        assertTrue(fa.helpTitle != en.helpTitle)
        assertTrue(fa.subscribeToUnlockBtn != en.subscribeToUnlockBtn)
        assertTrue(fa.settingsTitle != en.settingsTitle)
    }

    @Test
    fun ltrIsolateWrapsTechnicalValuesForRtlSafety() {
        val wrapped = AppLocaleManager.ltrIsolate("162.159.192.1:2408")
        assertTrue(wrapped.startsWith("\u2066"))
        assertTrue(wrapped.endsWith("\u2069"))
    }

    @Test
    fun appPreferencesDefaultsAndThemeDnsSwitchingWork() {
        val prefs = AppPreferences()
        assertEquals(AppLanguage.ENGLISH, prefs.language)
        assertEquals(AppThemeMode.DARK, prefs.themeMode)
        assertEquals("1.1.1.1", prefs.activeDnsPrimary)

        val custom = prefs.copy(
            themeMode = AppThemeMode.LIGHT,
            dnsPreset = DnsPreset.CUSTOM,
            customDnsPrimary = "9.9.9.9"
        )
        assertEquals(AppThemeMode.LIGHT, custom.themeMode)
        assertEquals("9.9.9.9", custom.activeDnsPrimary)
    }
}
