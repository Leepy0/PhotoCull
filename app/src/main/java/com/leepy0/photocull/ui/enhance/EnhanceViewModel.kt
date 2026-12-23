package com.leepy0.photocull.ui.enhance

import com.leepy0.photocull.enhance.SavedPhoto
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leepy0.photocull.AppContainer
import com.leepy0.photocull.enhance.EnhanceException
import com.leepy0.photocull.enhance.EnhanceFailure
import com.leepy0.photocull.enhance.EnhancePhoto
import com.leepy0.photocull.enhance.PhotoEnhancer
import com.leepy0.photocull.enhance.PhotoPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface EnhancePhase {
    data object Empty : EnhancePhase
    data object Loading : EnhancePhase
    data class Failed(val failure: EnhanceFailure) : EnhancePhase
    data class Ready(val photo: EnhancePhoto) : EnhancePhase
}

data class EnhanceUiState(
    val phase: EnhancePhase = EnhancePhase.Empty,
    val preset: PhotoPreset = PhotoPreset.AUTO,
    /** 보정 강도(%) */
    val strength: Int = 100,
    val showOriginal: Boolean = false,
    /** [preset]을 100%로 입힌 미리보기. 만드는 중이면 null */
    val edited: Bitmap? = null,
    /** [preset] 미리보기를 만들지 못함(미리보기 자리에 [다시 시도]) */
    val previewFailed: Boolean = false,
    val saving: Boolean = false,
) {
    val canSave: Boolean get() = phase is EnhancePhase.Ready && !saving && strength > 0
}

sealed interface EnhanceMessage {
    data class Saved(val photo: SavedPhoto) : EnhanceMessage
    data class SaveFailed(val failure: EnhanceFailure) : EnhanceMessage
}

/** 사진 한 장을 열어 프리셋을 고르고 새 파일로 저장한다. 저장은 [workScope]에서 돌아 화면을 떠나도 끝까지 간다. */
class EnhanceViewModel(
    private val enhancer: PhotoEnhancer,
    private val workScope: CoroutineScope,
    /** 저장이 끝나기 전에 화면을 떠났을 때 결과를 알리는 통로(스낵바를 보여줄 화면이 없다) */
    private val onFinishedAway: (EnhanceMessage) -> Unit = {},
) : ViewModel() {

    constructor(container: AppContainer, onFinishedAway: (EnhanceMessage) -> Unit) :
        this(container.enhancer, container.appScope, onFinishedAway)

    @Volatile private var cleared = false

    private val _state = MutableStateFlow(EnhanceUiState())
    val state: StateFlow<EnhanceUiState> = _state.asStateFlow()

    private val _messages = Channel<EnhanceMessage>(Channel.BUFFERED)

    /** 스낵바로 보여줄 결과(한 번씩 소비) */
    val messages: Flow<EnhanceMessage> = _messages.receiveAsFlow()

    /** 지금 사진의 프리셋별 미리보기 */
    private val previews = mutableMapOf<PhotoPreset, Bitmap>()
    private var openJob: Job? = null
    private var previewJob: Job? = null

    fun open(uri: Uri) {
        openJob?.cancel()
        previewJob?.cancel()
        previews.clear()
        _state.update { it.copy(phase = EnhancePhase.Loading, edited = null, previewFailed = false, showOriginal = false) }
        openJob = viewModelScope.launch {
            try {
                val photo = enhancer.open(uri)
                _state.update { it.copy(phase = EnhancePhase.Ready(photo)) }
                loadPreview()
            } catch (e: EnhanceException) {
                _state.update { it.copy(phase = EnhancePhase.Failed(e.failure)) }
            }
        }
    }

    /** 이미 고른 프리셋을 다시 누르면 실패했던 미리보기를 다시 만든다 */
    fun selectPreset(preset: PhotoPreset) {
        _state.update { it.copy(preset = preset, showOriginal = false) }
        loadPreview()
    }

    fun setStrength(percent: Int) {
        _state.update { it.copy(strength = percent.coerceIn(0, 100), showOriginal = false) }
    }

    fun setShowOriginal(show: Boolean) {
        _state.update { it.copy(showOriginal = show) }
    }

    fun save() {
        val s = _state.value
        val photo = (s.phase as? EnhancePhase.Ready)?.photo ?: return
        if (!s.canSave) return
        _state.update { it.copy(saving = true) }
        workScope.launch {
            val message = try {
                EnhanceMessage.Saved(enhancer.save(photo, s.preset, s.strength / 100f))
            } catch (e: EnhanceException) {
                EnhanceMessage.SaveFailed(e.failure)
            }
            _state.update { it.copy(saving = false) }
            if (cleared) onFinishedAway(message) else _messages.trySend(message)
        }
    }

    override fun onCleared() {
        cleared = true
    }

    private fun loadPreview() {
        previewJob?.cancel()
        val s = _state.value
        val photo = (s.phase as? EnhancePhase.Ready)?.photo ?: return
        val ready = previews[s.preset]
        _state.update { it.copy(edited = ready, previewFailed = false) }
        if (ready != null) return
        previewJob = viewModelScope.launch {
            try {
                val edited = enhancer.preview(photo, s.preset)
                previews[s.preset] = edited
                _state.update { it.copy(edited = edited) }
            } catch (e: EnhanceException) {
                _state.update { it.copy(previewFailed = true) }
            }
        }
    }
}
