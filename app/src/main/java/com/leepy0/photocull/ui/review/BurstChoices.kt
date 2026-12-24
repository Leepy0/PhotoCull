package com.leepy0.photocull.ui.review

import androidx.lifecycle.SavedStateHandle
import com.leepy0.photocull.data.review.GroupCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 연사 그룹에서 사용자가 직접 바꾼 선택(사진 id → 삭제 대상인지). 그룹 화면을 나가도 남아, 다시 열거나
 * 목록에서 한꺼번에 정리할 때도 그대로 지킨다. 분석이 그룹을 다시 묶으면 그룹 id가 바뀔 수 있어 사진 id로 기억한다.
 */
class BurstChoices(private val savedState: SavedStateHandle = SavedStateHandle()) {
    private val _marks = MutableStateFlow(
        savedState.get<LongArray>(KEY_DELETE).orEmpty(true) + savedState.get<LongArray>(KEY_KEEP).orEmpty(false),
    )
    val marks: StateFlow<Map<Long, Boolean>> = _marks.asStateFlow()

    /** [group]에서 지울 사진을 [selection]으로 정했다 */
    fun set(group: GroupCard, selection: Set<Long>) {
        val next = _marks.value + group.members.associate { it.id to (it.id in selection) }
        _marks.value = next
        savedState[KEY_DELETE] = next.filterValues { it }.keys.toLongArray()
        savedState[KEY_KEEP] = next.filterValues { !it }.keys.toLongArray()
    }

    private companion object {
        const val KEY_DELETE = "burst.delete"
        const val KEY_KEEP = "burst.keep"

        fun LongArray?.orEmpty(marked: Boolean): Map<Long, Boolean> = this?.associate { it to marked } ?: emptyMap()
    }
}

/** 사용자가 이 그룹의 선택을 직접 바꿨는지 */
fun GroupCard.isCustomized(marks: Map<Long, Boolean>): Boolean = members.any { it.id in marks }

/**
 * 지울 사진. 손대지 않은 그룹은 [GroupCard.defaultSelection](베스트와 이미 유지한 사진을 뺀 나머지),
 * 손댄 그룹은 직접 고른 것만(나중에 그룹에 들어온 사진은 고르지 않은 것으로). 지금 베스트는 언제나 뺀다.
 */
fun GroupCard.selectionWith(marks: Map<Long, Boolean>): Set<Long> =
    if (!isCustomized(marks)) defaultSelection()
    else members.filter { it.id != bestId && marks[it.id] == true }.mapTo(LinkedHashSet()) { it.id }
