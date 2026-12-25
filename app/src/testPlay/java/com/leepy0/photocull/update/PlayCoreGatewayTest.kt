package com.leepy0.photocull.update

import android.app.Activity
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.play.core.appupdate.testing.FakeAppUpdateManager
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 실제 Play 라이브러리와의 연결을 구글이 주는 가짜 AppUpdateManager로 확인한다 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class PlayCoreGatewayTest {
    private val manager = FakeAppUpdateManager(ApplicationProvider.getApplicationContext())
    private val gateway = PlayCoreGateway(manager)
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun query(): PlayUpdateStatus? {
        var out: PlayUpdateStatus? = null
        gateway.query { out = it }
        idle()
        return out
    }

    @Test fun flexibleUpdateFromPromptToInstall() {
        assertThat(query()).isEqualTo(PlayUpdateStatus.None)
        manager.setUpdateAvailable(600)
        assertThat(query()).isEqualTo(PlayUpdateStatus.Available(600))

        val seen = mutableListOf<PlayUpdateStatus>()
        gateway.listen { seen += it }
        gateway.startFlexible(activity) {}
        idle()
        assertThat(manager.isConfirmationDialogVisible).isTrue()
        manager.userAcceptsUpdate()
        manager.downloadStarts()
        idle()
        assertThat(seen.last()).isEqualTo(PlayUpdateStatus.Downloading(600))
        manager.downloadCompletes()
        idle()
        assertThat(seen.last()).isEqualTo(PlayUpdateStatus.Downloaded(600))
        assertThat(query()).isEqualTo(PlayUpdateStatus.Downloaded(600))

        gateway.completeUpdate { error("설치 시작 실패") }
        idle()
        assertThat(manager.isInstallSplashScreenVisible).isTrue()
    }

    @Test fun startWithoutUpdateFails() {
        var result: PlayFlowResult? = null
        gateway.startFlexible(activity) { result = it }
        idle()
        assertThat(result).isEqualTo(PlayFlowResult.FAILED)
    }
}
