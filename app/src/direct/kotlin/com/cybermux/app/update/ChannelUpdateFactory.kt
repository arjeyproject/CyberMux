package com.cybermux.app.update

import android.app.Application
import okhttp3.OkHttpClient

/**
 * Direct APK build factory: compiles ONLY DirectGithubUpdateController.
 * Google Play Core In-App Updates SDK is excluded from Direct builds.
 */
object ChannelUpdateFactory {
    fun create(application: Application, httpClient: OkHttpClient): AppUpdateController =
        DirectGithubUpdateController(application, httpClient)
}
