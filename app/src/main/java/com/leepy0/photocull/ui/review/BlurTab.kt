package com.leepy0.photocull.ui.review

import com.leepy0.photocull.ui.components.SegmentedChoice
import com.leepy0.photocull.ui.components.isLargeFont
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.leepy0.photocull.R
import com.leepy0.photocull.data.review.MediaCard
import com.leepy0.photocull.data.settings.BlurSensitivity
import com.leepy0.photocull.ui.components.SelectableThumbnail
import com.leepy0.photocull.ui.nav.ReviewTab
import com.leepy0.photocull.ui.theme.Spacing
import com.leepy0.photocull.ui.viewer.PhotoPreviewPane
import kotlin.math.roundToInt

/**
 * 흐림 탭: 민감도(즉시 반영) + 모두 선택/해제 + 흐린 순 그리드.
 * 펼친 화면([twoPane])에서는 오른쪽에 고른 사진을 100%로 보여준다(오버레이 대신).
 * 미리보기에서 [삭제 대상으로 표시]를 누르면 다음 사진으로 넘어간다([onPreview]).
 * [gridState]는 바깥에서 받아 1단 ↔ 2단(폴드 접기·펴기)에도 스크롤 위치가 유지된다.
 */
@Composable
internal fun BlurTab(
    state: ReviewUiState,
    twoPane: Boolean,
    previewId: Long?,
    actions: ReviewActions,
    onOpen: (MediaCard) -> Unit,
    empty: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    onPreview: (MediaCard) -> Unit = onOpen,
    /** true: 조절 줄을 고정하지 않고 목록 첫 칸으로 넣어 함께 스크롤(높이가 낮은 화면) */
    headerInGrid: Boolean = false,
) {
    val headerPadding = if (headerInGrid && state.blur.isNotEmpty()) Spacing.zero else Spacing.m // 목록 안에서는 목록 여백을 쓴다
    val header: @Composable () -> Unit = {
        BlurHeader(
            modifier = Modifier.padding(start = headerPadding, end = headerPadding, top = Spacing.xs),
            sensitivity = state.sensitivity,
            itemCount = state.blur.size,
            selectedCount = state.blurSelection.size,
            onSensitivity = actions.onSensitivity,
            onToggleAll = { actions.onToggleAll(ReviewTab.BLUR) },
        )
    }
    if (!twoPane || state.blur.isEmpty()) {
        Column(modifier.fillMaxSize()) {
            if (!headerInGrid || state.blur.isEmpty()) header()
            if (state.blur.isEmpty()) {
                empty()
            } else {
                BlurGrid(
                    items = state.blur,
                    selection = state.blurSelection,
                    previewId = null,
                    gridState = gridState,
                    onToggle = { actions.onToggle(ReviewTab.BLUR, it) },
                    onOpen = onOpen,
                    modifier = Modifier.fillMaxSize(),
                    header = header.takeIf { headerInGrid },
                )
            }
        }
        return
    }
    // 펼친 화면: 왼쪽(민감도 + 그리드) · 오른쪽(고른 사진 100% 미리보기)
    val preview = state.blur.firstOrNull { it.id == previewId } ?: state.blur.first()
    val index = state.blur.indexOf(preview)
    val previous = state.blur.getOrNull(index - 1)
    val next = state.blur.getOrNull(index + 1)
    // 미리보기를 [이전]/[다음]으로 옮기면 왼쪽 목록도 그 칸이 보이게(처음 그릴 때·회전 뒤에는 보던 스크롤 유지)
    var scrolledFor by rememberSaveable { mutableStateOf(preview.id) }
    LaunchedEffect(preview.id) {
        if (scrolledFor == preview.id) return@LaunchedEffect
        scrolledFor = preview.id
        if (gridState.layoutInfo.visibleItemsInfo.none { it.index == index }) gridState.animateScrollToItem(index)
    }
    Row(
        modifier.fillMaxSize().padding(end = Spacing.m, bottom = Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Column(Modifier.weight(GRID_WEIGHT).fillMaxHeight()) {
            header()
            BlurGrid(
                items = state.blur,
                selection = state.blurSelection,
                previewId = preview.id,
                gridState = gridState,
                onToggle = { actions.onToggle(ReviewTab.BLUR, it) },
                onOpen = onOpen,
                modifier = Modifier.fillMaxSize(),
            )
        }
        val marked = preview.id in state.blurSelection
        PhotoPreviewPane(
            card = preview,
            position = index + 1,
            total = state.blur.size,
            modifier = Modifier.weight(PREVIEW_WEIGHT).fillMaxHeight().padding(top = Spacing.s),
            onPrevious = previous?.let { { onPreview(it) } },
            onNext = next?.let { { onPreview(it) } },
            bottomBar = { card ->
                MarkForDeletionToggle(
                    marked = marked,
                    compact = true,
                    onToggle = {
                        actions.onSetMarked(ReviewTab.BLUR, card.id, !marked)
                        // 표시했으면 바로 다음 사진으로
                        if (!marked && next != null) onPreview(next)
                    },
                )
            },
        )
    }
}

/** 민감도 + [모두 선택] 한 줄, 그 아래 이 민감도가 무엇을 찾는지 작은 설명. 글자를 크게 쓰면 민감도가 한 줄을 다 쓴다. */
@Composable
private fun BlurHeader(
    sensitivity: BlurSensitivity,
    itemCount: Int,
    selectedCount: Int,
    onSensitivity: (BlurSensitivity) -> Unit,
    onToggleAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val largeFont = isLargeFont()
    val choice: @Composable (Modifier) -> Unit = { choiceModifier ->
        SegmentedChoice(
            options = BlurSensitivity.entries,
            selected = sensitivity,
            label = { sensitivityLabel(it) },
            onSelect = onSensitivity,
            modifier = choiceModifier,
            showCheck = false,
        )
    }
    val toggleAll: @Composable () -> Unit = {
        if (itemCount > 0) {
            val allSelected = selectedCount == itemCount
            TextButton(onClick = onToggleAll) {
                Text(stringResource(if (allSelected) R.string.review_clear_selection else R.string.review_select_all))
            }
        }
    }
    Column(modifier.fillMaxWidth().padding(bottom = Spacing.xs)) {
        if (largeFont) {
            choice(Modifier.fillMaxWidth())
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                choice(Modifier.weight(1f))
                toggleAll()
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val caption = buildString {
                append(stringResource(sensitivityDescription(sensitivity)))
                if (selectedCount > 0) {
                    append(" · ")
                    append(stringResource(R.string.review_selected_count, selectedCount))
                }
            }
            Text(
                caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (largeFont) toggleAll()
        }
    }
}

/** 설정 화면의 민감도 설명과 같은 문구 */
private fun sensitivityDescription(value: BlurSensitivity): Int = when (value) {
    BlurSensitivity.LOW -> R.string.settings_blur_low_desc
    BlurSensitivity.NORMAL -> R.string.settings_blur_normal_desc
    BlurSensitivity.HIGH -> R.string.settings_blur_high_desc
}

@Composable
private fun sensitivityLabel(value: BlurSensitivity): String = stringResource(
    when (value) {
        BlurSensitivity.LOW -> R.string.review_sensitivity_low
        BlurSensitivity.NORMAL -> R.string.review_sensitivity_normal
        BlurSensitivity.HIGH -> R.string.review_sensitivity_high
    },
)

@Composable
private fun BlurGrid(
    items: List<MediaCard>,
    selection: Set<Long>,
    previewId: Long?,
    gridState: LazyGridState,
    onToggle: (Long) -> Unit,
    onOpen: (MediaCard) -> Unit,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(Spacing.gridCellMin),
        state = gridState,
        contentPadding = PaddingValues(start = Spacing.m, end = if (previewId != null) Spacing.zero else Spacing.m, bottom = Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(Spacing.gridGap),
        verticalArrangement = Arrangement.spacedBy(Spacing.gridGap),
        modifier = modifier,
    ) {
        if (header != null) item(key = HEADER_KEY, span = { GridItemSpan(maxLineSpan) }) { header() }
        items(items, key = { it.id }) { card ->
            PhotoCell(
                card = card,
                selected = card.id in selection,
                previewing = card.id == previewId,
                label = card.sharpness?.let { stringResource(R.string.review_sharpness, it.roundToInt()) },
                onToggle = { onToggle(card.id) },
                onOpen = { onOpen(card) },
            )
        }
    }
}

/** 그리드 칸 1개: 선택 체크(48dp) + 라벨 + RAW 배지. [previewing]이면 강조 테두리(펼친 화면에서 지금 보는 사진). */
@Composable
internal fun PhotoCell(
    card: MediaCard,
    selected: Boolean,
    previewing: Boolean,
    label: String?,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    isVideo: Boolean = false,
) {
    val shape = MaterialTheme.shapes.small
    Box(
        if (previewing) {
            Modifier.border(Spacing.xxs, MaterialTheme.colorScheme.primary, shape).padding(Spacing.xxs)
        } else {
            Modifier
        },
    ) {
        SelectableThumbnail(
            path = card.path,
            selected = selected,
            onToggle = onToggle,
            onOpen = onOpen,
            contentDescription = stringResource(R.string.review_open_photo, card.fileName),
            itemName = card.fileName,
            viewing = previewing,
            isVideo = isVideo,
            label = label,
            badge = if (card.hasRaw) {
                { StatusBadge(stringResource(R.string.review_raw_badge), BadgeKind.NEUTRAL) }
            } else {
                null
            },
        )
    }
}

private const val HEADER_KEY = "header"
private const val GRID_WEIGHT = 0.42f
private const val PREVIEW_WEIGHT = 0.58f
