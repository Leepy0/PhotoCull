package com.leepy0.photocull.update

import android.content.Context
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.leepy0.photocull.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope

/** play 빌드: Google Play 인앱 업데이트(선택형) */
internal fun createUpdateController(context: Context, scope: CoroutineScope, settings: SettingsRepository): UpdateController =
    PlayUpdateController(PlayCoreGateway(AppUpdateManagerFactory.create(context)), scope, settings)
