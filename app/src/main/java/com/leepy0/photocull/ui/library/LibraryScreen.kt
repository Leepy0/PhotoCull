package com.leepy0.photocull.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.leepy0.photocull.R
import com.leepy0.photocull.data.db.MediaType
import com.leepy0.photocull.ui.LocalAppContainer
import com.leepy0.photocull.ui.components.BottomActionBar
import com.leepy0.photocull.ui.components.EmptyState
import com.leepy0.photocull.ui.components.ErrorState
import com.leepy0.photocull.ui.components.IosTopBar
import com.leepy0.photocull.ui.components.LoadingState
import com.leepy0.photocull.ui.components.PrimaryActionButton
import com.leepy0.photocull.ui.review.AdaptiveActionRow
import com.leepy0.photocull.ui.review.LoadPhase
import com.leepy0.photocull.ui.review.MarkForDeletionToggle
import com.leepy0.photocull.ui.review.PhotoCell
import com.leepy0.photocull.ui.review.ReviewMessagesEffect
import com.leepy0.photocull.ui.review.deleteLabel
import com.leepy0.photocull.ui.review.rememberReviewEvents
import com.leepy0.photocull.ui.theme.Spacing
import com.leepy0.photocull.ui.viewer.PhotoViewer
import com.leepy0.photocull.util.Format

/** 전체 사진 화면이 부르는 동작(스크린샷 테스트에서는 기본값 = 아무것도 안 함) */
@Immutable
data class LibraryActions(
    val onBack: () -> Unit = {},
    val onToggle: (Long) -> Unit = {},
    val onClearSelection: () -> Unit = {},
    val onDelete: () -> Unit = {},
    /** 보던 사진을 보정 화면으로(파일 경로) */
    val onEnhance: (String) -> Unit = {},
    val onRetry: () -> Unit = {},
)

/** 가져온 사진 전체(흐름 화면). 촬영 날짜별로 보여주고, 크게 보다가 보정하거나 골라서 휴지통으로 보낸다. */
@Composable
fun LibraryScreen(onBack: () -> Unit, onEnhance: (String) -> Unit) {
    val container = LocalAppContainer.current
    val events = rememberReviewEvents()
    val vm: LibraryViewModel = viewModel { LibraryViewModel(container, events) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    ReviewMessagesEffect(events, snackbar, onUndo = vm::undo)

    LibraryContent(
        state = state,
        snackbarHostState = snackbar,
        actions = LibraryActions(
            onBack = onBack,
            onToggle = vm::toggle,
            onClearSelection = vm::clearSelection,
            onDelete = vm::deleteSelected,
            onEnhance = onEnhance,
            onRetry = vm::retry,
        ),
    )
}

@Composable
fun LibraryContent(
    state: LibraryUiState,
    actions: LibraryActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    // 보정하고 돌아와도, 회전해도 보던 사진에서 이어진다
    var viewerId by rememberSaveable { mutableStateOf<Long?>(null) }
    val ready = state.phase == LoadPhase.READY
    BackHandler(enabled = ready && state.selection.isNotEmpty() && viewerId == null) { actions.onClearSelection() }

    Scaffold(
        modifier = modifier,
        topBar = {
            IosTopBar(
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                title = { Text(stringResource(R.string.library_title)) },
                actions = {
                    if (state.selection.isNotEmpty()) {
                        TextButton(onClick = actions.onClearSelection) { Text(stringResource(R.string.review_clear_selection)) }
                    }
                },
            )
        },
        bottomBar = {
            if (ready && state.selection.isNotEmpty()) {
                BottomActionBar {
                    AdaptiveActionRow(hint = stringResource(R.string.review_hint_delete), showHintWhenNarrow = true) {
                        PrimaryActionButton(
                            text = if (state.busy) {
                                stringResource(R.string.review_working)
                            } else {
                                deleteLabel(state.selection.size, state.selectedBytes, state.selectedUnit)
                            },
                            onClick = actions.onDelete,
                            enabled = !state.busy,
                            destructive = true,
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (state.phase) {
                LoadPhase.LOADING -> LoadingState()
                LoadPhase.ERROR -> ErrorState(
                    title = stringResource(R.string.review_error_title),
                    cause = stringResource(R.string.review_error_cause),
                    fix = stringResource(R.string.review_error_fix),
                    onRetry = actions.onRetry,
                )
                LoadPhase.READY -> if (state.items.isEmpty()) {
                    EmptyState(
                        icon = Icons.Outlined.PhotoLibrary,
                        title = stringResource(R.string.review_nothing_imported_title),
                        body = stringResource(R.string.review_nothing_imported_body),
                        actionLabel = stringResource(R.string.action_back),
                        onAction = actions.onBack,
                    )
                } else {
                    LibraryGrid(state, actions, onOpen = { viewerId = it })
                }
            }
        }
    }

    val openId = viewerId
    if (openId != null && ready) {
        PhotoViewer(
            items = state.items,
            initialIndex = state.items.indexOfFirst { it.id == openId }.coerceAtLeast(0),
            onDismiss = { viewerId = null },
            onPageChanged = { viewerId = it.id },
            onEnhance = { actions.onEnhance(it.path) },
            bottomBar = { card ->
                MarkForDeletionToggle(marked = card.id in state.selection, onToggle = { actions.onToggle(card.id) })
            },
        )
    }
}

@Composable
private fun LibraryGrid(state: LibraryUiState, actions: LibraryActions, onOpen: (Long) -> Unit) {
    val days = remember(state.items) { state.items.groupBy { Format.date(it.capturedAt) } }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(Spacing.gridCellMin),
        contentPadding = PaddingValues(start = Spacing.m, end = Spacing.m, bottom = Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(Spacing.gridGap),
        verticalArrangement = Arrangement.spacedBy(Spacing.gridGap),
        modifier = Modifier.fillMaxSize(),
    ) {
        days.forEach { (day, cards) ->
            item(key = day, span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.library_day, day, cards.size),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Spacing.xl)
                        .padding(top = Spacing.s, bottom = Spacing.xxs)
                        .semantics { heading() },
                )
            }
            items(cards, key = { it.id }) { card ->
                PhotoCell(
                    card = card,
                    selected = card.id in state.selection,
                    previewing = false,
                    label = card.durationMs?.let { Format.duration(it) },
                    onToggle = { actions.onToggle(card.id) },
                    onOpen = { onOpen(card.id) },
                    isVideo = card.type == MediaType.VIDEO,
                )
            }
        }
    }
}
