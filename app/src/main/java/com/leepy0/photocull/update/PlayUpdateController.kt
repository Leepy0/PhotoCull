package com.leepy0.photocull.update

import android.app.Activity
import com.leepy0.photocull.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Play 스토어가 알려 준 이 앱의 업데이트 상태 */
sealed interface PlayUpdateStatus {
    data object None : PlayUpdateStatus
    data class Available(val versionCode: Int) : PlayUpdateStatus
    data class Downloading(val versionCode: Int) : PlayUpdateStatus
    /** 다 받았고 재시작만 남음 */
    data class Downloaded(val versionCode: Int) : PlayUpdateStatus
    data class Installing(val versionCode: Int) : PlayUpdateStatus
}

/** Play 안내 창의 결과 */
enum class PlayFlowResult { ACCEPTED, DECLINED, FAILED }

/** Play 스토어와 이야기하는 창구. 실제 구현은 play 빌드에만 있다(src/play의 PlayCoreGateway). 콜백은 메인 스레드에서 온다. */
interface PlayUpdateGateway {
    /** 받기·설치 상태가 바뀔 때마다 [onStatus] */
    fun listen(onStatus: (PlayUpdateStatus) -> Unit)

    /** 지금 상태를 한 번 조회. 조회하지 못하면 부르지 않는다 */
    fun query(onStatus: (PlayUpdateStatus) -> Unit)

    /** 선택형 업데이트 안내 창을 띄운다. 수락하면 Play가 뒤에서 받는다 */
    fun startFlexible(activity: Activity, onResult: (PlayFlowResult) -> Unit)

    /** 받아 둔 업데이트를 설치하고 앱을 다시 시작한다 */
    fun completeUpdate(onFailure: () -> Unit)
}

/**
 * Google Play 인앱 업데이트(선택형). 앱을 켜거나 돌아올 때 [refresh]로 새 버전을 확인하고,
 * 안내 창·받기·설치는 Play가 한다. 상태는 [UpdateState]로 바꿔 홈의 업데이트 칩이 그대로 쓴다.
 */
class PlayUpdateController(
    private val gateway: PlayUpdateGateway,
    private val scope: CoroutineScope,
    private val settings: SettingsRepository,
    private val now: () -> Long = System::currentTimeMillis,
) : UpdateController by DisabledUpdateController() {

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    override val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** 이번 실행에서 저절로 안내한 버전(설정 저장이 끝나기 전에 또 띄우지 않게) */
    private var promptedNow = 0

    init {
        gateway.listen(::apply)
    }

    fun refresh() = gateway.query(::apply)

    /** [versionCode] 안내를 저절로 띄울 때인가: 같은 버전은 하루에 한 번만 묻는다 */
    suspend fun shouldPrompt(versionCode: Int): Boolean {
        if (promptedNow == versionCode) return false
        val s = settings.current()
        val elapsed = now() - s.playPromptAt
        // 시계가 뒤로 가 음수면 다시 묻는다
        return s.playPromptVersionCode != versionCode || elapsed !in 0 until PROMPT_INTERVAL_MS
    }

    /** Play 안내 창을 띄운다. 저절로 띄웠든 직접 눌렀든 오늘은 다시 저절로 띄우지 않는다. */
    fun start(activity: Activity, versionCode: Int, onResult: (PlayFlowResult) -> Unit) {
        promptedNow = versionCode
        scope.launch { runCatching { settings.setPlayPrompted(versionCode, now()) } }
        gateway.startFlexible(activity) { result ->
            refresh()
            onResult(result)
        }
    }

    fun restart(onFailure: () -> Unit) = gateway.completeUpdate {
        refresh()
        onFailure()
    }

    private fun apply(status: PlayUpdateStatus) {
        _state.value = when (status) {
            PlayUpdateStatus.None -> UpdateState.Idle
            is PlayUpdateStatus.Available -> UpdateState.Available(info(status.versionCode))
            is PlayUpdateStatus.Downloading -> UpdateState.Downloading(info(status.versionCode), progress = -1f)
            is PlayUpdateStatus.Downloaded -> UpdateState.ReadyToInstall(info(status.versionCode))
            is PlayUpdateStatus.Installing -> UpdateState.Installing(info(status.versionCode))
        }
    }

    /** Play는 버전 번호만 알려 준다. 받을 주소·변경 내용은 쓰지 않는다. */
    private fun info(versionCode: Int) = UpdateInfo(
        versionName = versionNameOf(versionCode),
        versionCode = versionCode,
        apkUrl = "",
        sha256 = null,
        sizeBytes = null,
        notes = "",
        pageUrl = releasesPageUrl,
        publishedAt = null,
    )

    companion object {
        const val PROMPT_INTERVAL_MS = 24 * 60 * 60 * 1000L

        /** 10203 → "1.2.3" (app/build.gradle.kts의 versionCode 계산을 거꾸로) */
        fun versionNameOf(versionCode: Int): String =
            "${versionCode / 10_000}.${versionCode / 100 % 100}.${versionCode % 100}"
    }
}
