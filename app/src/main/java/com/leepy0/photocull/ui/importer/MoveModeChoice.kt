package com.leepy0.photocull.ui.importer

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.leepy0.photocull.importer.ImportError
import com.leepy0.photocull.importer.ImportState
import com.leepy0.photocull.storage.CardState
import com.leepy0.photocull.ui.LocalAppContainer
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * 가져오기 화면에서 바꾼 카드 원본 처리(true = 옮긴 뒤 삭제). 액티비티 범위라 가져오기 화면을 나갔다 와도 남는다
 * (남기려던 원본을 기본값으로 지우지 않게). 카드를 뽑거나 다른 카드를 꽂으면 설정 기본값으로 돌아간다.
 * 가져오는 중 카드가 빠졌으면 같은 카드를 다시 꽂아 이어서 가져올 때까지 유지한다.
 */
class MoveModeChoice(
    private val source: ImportFlowSource,
    private val savedState: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    val moveMode: StateFlow<Boolean?> = savedState.getStateFlow<Boolean?>(KEY_MOVE_MODE, null)

    init {
        viewModelScope.launch {
            // 프로세스가 다시 뜬 직후에는 카드를 아직 찾기 전이라 '연결 안 됨'이다. 카드를 한 번 본 뒤의 분리만 믿는다
            var cardSeen = false
            source.cardState.collect { card ->
                when (card) {
                    is CardState.Ready -> {
                        cardSeen = true
                        if (savedState.get<String>(KEY_VOLUME) != card.volume.id) clear()
                    }
                    CardState.NotConnected -> if (cardSeen && !importInterrupted()) clear()
                    else -> Unit
                }
            }
        }
    }

    fun set(move: Boolean) {
        savedState[KEY_VOLUME] = (source.cardState.value as? CardState.Ready)?.volume?.id
        savedState[KEY_MOVE_MODE] = move
    }

    private fun clear() {
        savedState[KEY_MOVE_MODE] = null
    }

    private fun importInterrupted(): Boolean = when (val import = source.importState.value) {
        is ImportState.Running -> true
        is ImportState.Failed -> import.error is ImportError.CardRemoved
        else -> false
    }

    private companion object {
        const val KEY_MOVE_MODE = "import_move_mode"
        const val KEY_VOLUME = "import_move_mode_volume"
    }
}

@Composable
internal fun rememberMoveModeChoice(): MoveModeChoice {
    val container = LocalAppContainer.current
    val owner: ViewModelStoreOwner = (LocalActivity.current as? ViewModelStoreOwner)
        ?: checkNotNull(LocalViewModelStoreOwner.current) { "No ViewModelStoreOwner" }
    return viewModel(viewModelStoreOwner = owner) { MoveModeChoice(ContainerImportFlowSource(container), createSavedStateHandle()) }
}
