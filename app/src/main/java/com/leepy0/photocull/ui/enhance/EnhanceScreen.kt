package com.leepy0.photocull.ui.enhance

import android.content.Intent
import android.widget.Toast
import androidx.compose.material3.SnackbarResult
import androidx.core.content.ContextCompat
import com.leepy0.photocull.enhance.SavedPhoto
import com.leepy0.photocull.ui.viewer.ViewerOutlinedButton
import java.io.File
import androidx.compose.foundation.layout.widthIn
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.window.core.layout.WindowSizeClass
import com.leepy0.photocull.R
import com.leepy0.photocull.enhance.EnhanceFailure
import com.leepy0.photocull.enhance.EnhancePhoto
import com.leepy0.photocull.enhance.PhotoEnhancerImpl
import com.leepy0.photocull.enhance.PhotoPreset
import com.leepy0.photocull.ui.LocalAppContainer
import com.leepy0.photocull.ui.components.BottomActionBar
import com.leepy0.photocull.ui.components.EmptyState
import com.leepy0.photocull.ui.components.ErrorState
import com.leepy0.photocull.ui.components.IosTopBar
import com.leepy0.photocull.ui.components.LoadingState
import com.leepy0.photocull.ui.components.PrimaryActionButton
import com.leepy0.photocull.ui.theme.LocalFillColors
import com.leepy0.photocull.ui.theme.Spacing
import com.leepy0.photocull.ui.theme.ViewerColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** 사진 보정 화면이 부르는 동작(스크린샷 테스트에서는 기본값 = 아무것도 안 함) */
@Immutable
data class EnhanceActions(
    val onBack: () -> Unit = {},
    val onPick: () -> Unit = {},
    val onSelectPreset: (PhotoPreset) -> Unit = {},
    val onStrength: (Int) -> Unit = {},
    val onShowOriginal: (Boolean) -> Unit = {},
    val onSave: () -> Unit = {},
)

/** 사진 보정. 무엇을 하는 화면인지 먼저 보여주고, [사진 고르기]를 눌러 선택기를 연다. [initialPath]가 있으면 그 사진을 바로 연다. */
@Composable
fun EnhanceScreen(onBack: () -> Unit, initialPath: String? = null) {
    val container = LocalAppContainer.current
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val vm: EnhanceViewModel = viewModel {
        val app = context.applicationContext
        EnhanceViewModel(container) { message ->
            ContextCompat.getMainExecutor(app).execute { Toast.makeText(app, message.text(app), Toast.LENGTH_LONG).show() }
        }.also { created -> if (initialPath != null) created.open(Uri.fromFile(File(initialPath))) }
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) vm.open(uri) }
    val pick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.SingleMimeType("image/jpeg"))) }

    LaunchedEffect(vm) {
        vm.messages.collect { message ->
            snackbar.currentSnackbarData?.dismiss()
            launch {
                val saved = (message as? EnhanceMessage.Saved)?.photo
                val result = snackbar.showSnackbar(
                    message = message.text(context),
                    actionLabel = saved?.let { context.getString(R.string.enhance_view_saved) },
                    duration = SnackbarDuration.Long,
                )
                if (saved != null && result == SnackbarResult.ActionPerformed && !context.viewPhoto(saved)) {
                    snackbar.showSnackbar(context.getString(R.string.enhance_view_failed))
                }
            }
        }
    }

    EnhanceContent(
        state = state,
        actions = EnhanceActions(
            onBack = onBack,
            onPick = pick,
            onSelectPreset = vm::selectPreset,
            onStrength = vm::setStrength,
            onShowOriginal = vm::setShowOriginal,
            onSave = vm::save,
        ),
        snackbarHostState = snackbar,
    )
}

@Composable
fun EnhanceContent(
    state: EnhanceUiState,
    actions: EnhanceActions,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        topBar = {
            IosTopBar(
                title = { Text(stringResource(R.string.enhance_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (state.phase is EnhancePhase.Ready) {
                        TextButton(onClick = actions.onPick, enabled = !state.saving) { Text(stringResource(R.string.enhance_pick_other)) }
                    }
                },
            )
        },
        bottomBar = {
            if (state.phase is EnhancePhase.Ready) {
                BottomActionBar {
                    PrimaryActionButton(
                        stringResource(if (state.saving) R.string.enhance_saving else R.string.enhance_save),
                        onClick = actions.onSave,
                        enabled = state.canSave,
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (val phase = state.phase) {
                EnhancePhase.Empty -> EmptyState(
                    icon = Icons.Outlined.AddPhotoAlternate,
                    title = stringResource(R.string.enhance_empty_title),
                    body = stringResource(R.string.enhance_empty_body),
                    actionLabel = stringResource(R.string.enhance_pick),
                    onAction = actions.onPick,
                )
                EnhancePhase.Loading -> LoadingState(stringResource(R.string.enhance_loading))
                is EnhancePhase.Failed -> {
                    val (title, cause) = phase.failure.openTexts()
                    ErrorState(
                        title = stringResource(title),
                        cause = stringResource(cause),
                        fix = stringResource(R.string.enhance_error_fix),
                        onRetry = actions.onPick,
                        retryLabel = stringResource(R.string.enhance_pick),
                    )
                }
                is EnhancePhase.Ready -> Editor(phase.photo, state, actions)
            }
        }
    }
}

@Composable
private fun Editor(photo: EnhancePhoto, state: EnhanceUiState, actions: EnhanceActions) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND.dp) {
            // 펼친 화면: 왼쪽 사진, 오른쪽 조절
            Row(Modifier.fillMaxSize()) {
                Preview(photo, state, actions, Modifier.weight(1f).fillMaxHeight())
                Column(
                    Modifier.width(Spacing.gridCellMin * 3).fillMaxHeight().verticalScroll(rememberScrollState()).padding(Spacing.m),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterVertically),
                ) { Controls(photo, state, actions) }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Preview(photo, state, actions, Modifier.weight(1f).fillMaxWidth())
                Column(Modifier.padding(horizontal = Spacing.m, vertical = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Controls(photo, state, actions)
                }
            }
        }
    }
}

/** 원본 위에 보정본을 강도만큼 비치게 겹친다(저장 결과와 같은 계산). 두 손가락·두 번 누르기로 확대해 자세히 본다. */
@Composable
private fun Preview(photo: EnhancePhoto, state: EnhanceUiState, actions: EnhanceActions, modifier: Modifier = Modifier) {
    val zoom = remember(photo) { PreviewZoom() }
    val description = if (state.showOriginal) {
        stringResource(R.string.enhance_preview_original)
    } else {
        stringResource(R.string.enhance_preview_desc, stringResource(state.preset.labelRes), state.strength)
    }
    Box(modifier.background(ViewerColors.background), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().previewZoom(zoom)) {
            Photo(photo.preview, Modifier.fillMaxSize().semantics { contentDescription = description })
            if (!state.showOriginal && state.edited != null) {
                Photo(state.edited, Modifier.fillMaxSize(), alpha = state.strength / 100f)
            }
        }
        when {
            state.showOriginal || state.edited != null -> Unit
            state.previewFailed -> PreviewFailed(onRetry = { actions.onSelectPreset(state.preset) })
            else -> CircularProgressIndicator(color = ViewerColors.onScrim)
        }
    }
}

/** 미리보기를 만들지 못했을 때 그 자리에서 알리고 다시 시도하게 한다(뒤에는 원본이 보인다) */
@Composable
private fun PreviewFailed(onRetry: () -> Unit) {
    Column(
        Modifier.padding(Spacing.m).background(ViewerColors.scrim, MaterialTheme.shapes.medium).padding(Spacing.m),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Text(
            stringResource(R.string.enhance_preview_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = ViewerColors.onScrim,
            textAlign = TextAlign.Center,
        )
        ViewerOutlinedButton(text = stringResource(R.string.action_retry), icon = null, onClick = onRetry)
    }
}

@Composable
private fun Photo(bitmap: Bitmap, modifier: Modifier, contentScale: ContentScale = ContentScale.Fit, alpha: Float = 1f) {
    Image(remember(bitmap) { bitmap.asImageBitmap() }, contentDescription = null, modifier = modifier, contentScale = contentScale, alpha = alpha)
}

@Composable
private fun Controls(photo: EnhancePhoto, state: EnhanceUiState, actions: EnhanceActions) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
        Text(
            photo.fileName,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        FilterChip(
            selected = state.showOriginal,
            onClick = { actions.onShowOriginal(!state.showOriginal) },
            label = { Text(stringResource(R.string.enhance_compare)) },
            leadingIcon = {
                Icon(
                    if (state.showOriginal) Icons.Outlined.Check else Icons.Outlined.Compare,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            },
        )
    }
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        PhotoPreset.entries.forEach { preset ->
            PresetOption(
                preset = preset,
                thumbnail = photo.thumbnails[preset],
                selected = preset == state.preset,
                enabled = !state.saving,
                onClick = { actions.onSelectPreset(preset) },
                modifier = Modifier.weight(1f),
            )
        }
    }
    val strengthLabel = stringResource(R.string.enhance_strength)
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
        Text(strengthLabel, style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = state.strength.toFloat(),
            onValueChange = { actions.onStrength(it.roundToInt()) },
            valueRange = 0f..100f,
            enabled = !state.saving,
            modifier = Modifier.weight(1f).semantics { contentDescription = strengthLabel },
        )
        Text(
            stringResource(R.string.enhance_strength_value, state.strength),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = Spacing.xxl),
        )
    }
}

/** 프리셋을 입힌 작은 사진 + 이름. 고른 것은 강조 색 테두리 + 체크 아이콘 */
@Composable
private fun PresetOption(
    preset: PhotoPreset,
    thumbnail: Bitmap?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = MaterialTheme.shapes.small
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier
            .clip(shape)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = Spacing.touchTarget),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            if (thumbnail != null) Photo(thumbnail, Modifier.fillMaxSize(), ContentScale.Crop)
            if (selected) {
                Box(Modifier.fillMaxSize().border(Spacing.xxs, accent, shape))
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = LocalFillColors.current.primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(Spacing.xs)
                        .size(Spacing.iconMedium)
                        .background(LocalFillColors.current.onFill, CircleShape),
                )
            }
        }
        Text(
            stringResource(preset.labelRes),
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

private val PhotoPreset.labelRes: Int
    get() = when (this) {
        PhotoPreset.AUTO -> R.string.enhance_preset_auto
        PhotoPreset.PRO -> R.string.enhance_preset_pro
        PhotoPreset.CLEAR_FILM -> R.string.enhance_preset_clear_film
        PhotoPreset.VINTAGE_FILM -> R.string.enhance_preset_vintage_film
    }

/** 제목 · 이유 */
private fun EnhanceFailure.openTexts(): Pair<Int, Int> = when (this) {
    EnhanceFailure.NOT_JPEG -> R.string.enhance_error_not_jpeg_title to R.string.enhance_error_not_jpeg_cause
    EnhanceFailure.TOO_LARGE -> R.string.enhance_error_too_large_title to R.string.enhance_error_too_large_cause
    EnhanceFailure.UNREADABLE, EnhanceFailure.NOT_SAVED ->
        R.string.enhance_error_unreadable_title to R.string.enhance_error_unreadable_cause
}

private fun EnhanceMessage.text(context: Context): String = when (this) {
    is EnhanceMessage.Saved -> context.getString(R.string.enhance_saved, PhotoEnhancerImpl.SAVE_FOLDER, photo.fileName)
    is EnhanceMessage.SaveFailed -> context.getString(
        when (failure) {
            EnhanceFailure.TOO_LARGE -> R.string.enhance_save_too_large
            EnhanceFailure.UNREADABLE, EnhanceFailure.NOT_JPEG -> R.string.enhance_save_missing
            EnhanceFailure.NOT_SAVED -> R.string.enhance_save_failed
        },
    )
}

/** 갤러리 앱으로 저장한 사진을 연다. 열 앱이 없으면 false */
private fun Context.viewPhoto(photo: SavedPhoto): Boolean = runCatching {
    startActivity(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(photo.uri, "image/jpeg")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
    )
}.isSuccess
