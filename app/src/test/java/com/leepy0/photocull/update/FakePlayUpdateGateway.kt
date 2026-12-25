package com.leepy0.photocull.update

import android.app.Activity

/** 상태를 손으로 바꾸는 가짜 Play. [flowResult]는 안내 창을 띄웠을 때의 답 */
class FakePlayUpdateGateway(
    var status: PlayUpdateStatus = PlayUpdateStatus.None,
    var flowResult: PlayFlowResult = PlayFlowResult.DECLINED,
) : PlayUpdateGateway {
    var flows = 0
    var completes = 0
    var completeFails = false
    private var listener: (PlayUpdateStatus) -> Unit = {}

    fun emit(s: PlayUpdateStatus) {
        status = s
        listener(s)
    }

    override fun listen(onStatus: (PlayUpdateStatus) -> Unit) { listener = onStatus }
    override fun query(onStatus: (PlayUpdateStatus) -> Unit) = onStatus(status)
    override fun startFlexible(activity: Activity, onResult: (PlayFlowResult) -> Unit) { flows++; onResult(flowResult) }
    override fun completeUpdate(onFailure: () -> Unit) { completes++; if (completeFails) onFailure() }
}
