package com.leepy0.photocull.ui.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leepy0.photocull.AppContainer
import com.leepy0.photocull.data.db.MediaType
import com.leepy0.photocull.data.review.MediaCard
import com.leepy0.photocull.ui.review.ContainerReviewDataSource
import com.leepy0.photocull.ui.review.CountUnit
import com.leepy0.photocull.ui.review.LoadPhase
import com.leepy0.photocull.ui.review.ReviewDataSource
import com.leepy0.photocull.ui.review.ReviewMessage
import com.leepy0.photocull.ui.review.ReviewMessageSink
import com.leepy0.photocull.ui.review.undo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class LibraryUiState(
    val phase: LoadPhase = LoadPhase.LOADING,
    /** 최근에 찍은 순 */
    val items: List<MediaCard> = emptyList(),
    val selection: Set<Long> = emptySet(),
    val busy: Boolean = false,
) {
    val selectedItems: List<MediaCard> get() = items.filter { it.id in selection }
    val selectedBytes: Long get() = selectedItems.sumOf { it.bytes }

    /** 영상만 골랐으면 "개", 아니면 "장" */
    val selectedUnit: CountUnit
        get() = if (selectedItems.all { it.type == MediaType.VIDEO }) CountUnit.VIDEO else CountUnit.PHOTO
}

/** 가져온 사진 전체 보기. 흐리지도 연사도 아니어서 검토 목록에 없는 사진까지 보고, 지우거나 보정한다. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val source: ReviewDataSource,
    private val sink: ReviewMessageSink = ReviewMessageSink {},
) : ViewModel() {

    constructor(container: AppContainer, sink: ReviewMessageSink) : this(ContainerReviewDataSource(container), sink)

    private val selection = MutableStateFlow<Set<Long>>(emptySet())
    private val busy = MutableStateFlow(false)
    private val reload = MutableStateFlow(0)

    private val items: Flow<Result<List<MediaCard>>> = reload.flatMapLatest {
        source.library().map { Result.success(it) }.catch { e ->
            if (e is CancellationException) throw e
            emit(Result.failure(e))
        }
    }

    val state: StateFlow<LibraryUiState> = combine(items, selection, busy) { result, selected, working ->
        val list = result.getOrNull() ?: return@combine LibraryUiState(phase = LoadPhase.ERROR)
        val ids = list.mapTo(HashSet()) { it.id }
        LibraryUiState(LoadPhase.READY, list, selected.filterTo(LinkedHashSet()) { it in ids }, working)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LibraryUiState())

    fun retry() {
        reload.update { it + 1 }
    }

    fun toggle(id: Long) {
        selection.update { if (id in it) it - id else it + id }
    }

    fun clearSelection() {
        selection.value = emptySet()
    }

    /** 선택한 항목을 휴지통으로(확인 없이, 실행 취소 가능) */
    fun deleteSelected() {
        val s = state.value
        val ids = s.selection.toList()
        if (ids.isEmpty()) return
        val unit = s.selectedUnit
        runWork(onError = ReviewMessage.ActionFailed) {
            val message = ReviewMessage.fromTrash(source.moveToTrash(ids, emptyList()), unit, null)
            if (message is ReviewMessage.Trashed) selection.update { it - message.batch.trashedIds.toSet() }
            sink.post(message)
        }
    }

    /** 스낵바 [실행 취소]. 다른 작업 중이면 결과를 다시 띄워 나중에 누를 수 있게 한다. */
    fun undo(message: ReviewMessage) {
        if (!message.undoable) return
        if (!runWork(onError = ReviewMessage.UndoFailed) { source.undo(message) }) sink.post(message)
    }

    /** 화면을 떠나도 끝까지 가도록 앱 범위에서 돌린다. 다른 작업 중이면 시작하지 않고 false */
    private fun runWork(onError: ReviewMessage, block: suspend () -> Unit): Boolean {
        if (!busy.compareAndSet(expect = false, update = true)) return false
        source.workScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sink.post(onError)
            } finally {
                busy.value = false
            }
        }
        return true
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
