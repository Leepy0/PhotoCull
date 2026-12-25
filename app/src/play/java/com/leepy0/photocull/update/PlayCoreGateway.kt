package com.leepy0.photocull.update

import android.app.Activity
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability

/** Play 인앱 업데이트 라이브러리 연결. Play에서 설치하지 않았거나 Play 스토어가 없으면 조회가 실패하고, 조용히 넘어간다. */
internal class PlayCoreGateway(private val manager: AppUpdateManager) : PlayUpdateGateway {

    override fun listen(onStatus: (PlayUpdateStatus) -> Unit) {
        // 앱이 살아 있는 동안 계속 듣는다(앱 전역 객체라 해제하지 않는다).
        // 진행 상태에는 버전 번호가 없어 바뀔 때마다 다시 조회한다. 받는 중 진행률은 쓰지 않는다.
        var last = InstallStatus.UNKNOWN
        manager.registerListener { state ->
            val status = state.installStatus()
            if (status != last) {
                last = status
                query(onStatus)
            }
        }
    }

    override fun query(onStatus: (PlayUpdateStatus) -> Unit) {
        manager.appUpdateInfo.addOnSuccessListener { onStatus(it.toStatus()) }
    }

    override fun startFlexible(activity: Activity, onResult: (PlayFlowResult) -> Unit) {
        // AppUpdateInfo는 한 번만 쓸 수 있어 시작할 때마다 새로 받는다
        manager.appUpdateInfo
            .addOnSuccessListener { info ->
                if (activity.isFinishing || activity.isDestroyed) return@addOnSuccessListener onResult(PlayFlowResult.DECLINED)
                manager.startUpdateFlow(info, activity, AppUpdateOptions.defaultOptions(AppUpdateType.FLEXIBLE))
                    .addOnSuccessListener { code ->
                        onResult(
                            when (code) {
                                Activity.RESULT_OK -> PlayFlowResult.ACCEPTED
                                Activity.RESULT_CANCELED -> PlayFlowResult.DECLINED
                                else -> PlayFlowResult.FAILED
                            },
                        )
                    }
                    .addOnFailureListener { onResult(PlayFlowResult.FAILED) }
            }
            .addOnFailureListener { onResult(PlayFlowResult.FAILED) }
    }

    override fun completeUpdate(onFailure: () -> Unit) {
        manager.completeUpdate().addOnFailureListener { onFailure() }
    }

    private fun AppUpdateInfo.toStatus(): PlayUpdateStatus {
        val code = availableVersionCode()
        return when (installStatus()) {
            InstallStatus.DOWNLOADED -> PlayUpdateStatus.Downloaded(code)
            InstallStatus.PENDING, InstallStatus.DOWNLOADING -> PlayUpdateStatus.Downloading(code)
            InstallStatus.INSTALLING -> PlayUpdateStatus.Installing(code)
            else ->
                if (updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)) {
                    PlayUpdateStatus.Available(code)
                } else {
                    PlayUpdateStatus.None
                }
        }
    }
}
