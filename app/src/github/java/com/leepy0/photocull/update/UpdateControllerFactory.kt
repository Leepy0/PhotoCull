package com.leepy0.photocull.update

import android.content.Context
import com.leepy0.photocull.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope

/** github 빌드: GitHub Releases에서 APK를 받아 설치한다 */
internal fun createUpdateController(context: Context, scope: CoroutineScope, settings: SettingsRepository): UpdateController =
    UpdateControllerImpl(context, scope, settings)
