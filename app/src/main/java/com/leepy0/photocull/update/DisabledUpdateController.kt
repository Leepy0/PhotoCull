package com.leepy0.photocull.update

import android.content.Intent
import android.provider.Settings
import com.leepy0.photocull.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Google Play 빌드용. 업데이트는 Play가 맡으므로 앱은 확인·받기·설치를 하지 않는다.
 * 상태는 늘 [UpdateState.Idle]이라 홈 배지·업데이트 시트가 뜨지 않는다.
 */
class DisabledUpdateController : UpdateController {
    override val state: StateFlow<UpdateState> = MutableStateFlow<UpdateState>(UpdateState.Idle).asStateFlow()
    override val currentVersionName: String = BuildConfig.VERSION_NAME
    override val currentVersionCode: Int = BuildConfig.VERSION_CODE
    override val channel: String = BuildConfig.BUILD_CHANNEL
    override val justUpdated: StateFlow<String?> = MutableStateFlow<String?>(null).asStateFlow()

    override fun check(userInitiated: Boolean) = Unit
    override fun download() = Unit
    override fun install() = Unit
    override fun dismissError() = Unit
    override fun consumeJustUpdated() = Unit
    override fun canInstallPackages(): Boolean = false
    override fun installPermissionSettingsIntent(): Intent = Intent(Settings.ACTION_SETTINGS)
    override val releasesPageUrl: String = "https://github.com/${BuildConfig.UPDATE_REPO}/releases"
}
