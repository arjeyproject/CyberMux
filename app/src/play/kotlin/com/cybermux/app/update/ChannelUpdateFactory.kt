package com.cybermux.app.update

import android.app.Application
import okhttp3.OkHttpClient

/**
 * Google Play build factory: compiles ONLY PlayStoreUpdateController.
 * Direct APK updater classes are excluded from the Play build source set.
 */
object ChannelUpdateFactory {
    fun create(application: Application, httpClient: OkHttpClient): AppUpdateController =
        PlayStoreUpdateController(application)
}
