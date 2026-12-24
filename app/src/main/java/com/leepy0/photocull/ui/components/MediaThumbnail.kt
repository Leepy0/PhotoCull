package com.leepy0.photocull.ui.components

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.leepy0.photocull.R
import com.leepy0.photocull.ui.theme.LocalFillColors
import com.leepy0.photocull.ui.theme.Spacing
import com.leepy0.photocull.ui.theme.ViewerColors
import java.io.File

/** 파일 경로의 사진/영상 썸네일. 영상은 첫 프레임 + 재생 아이콘. */
@Composable
fun MediaThumbnail(
    path: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    isVideo: Boolean = false,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    val request = remember(path) { ImageRequest.Builder(context).data(File(path)).build() }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize(),
        )
        if (isVideo) {
            Icon(
                Icons.Filled.PlayCircle,
                contentDescription = null,
                tint = ViewerColors.onScrim,
                modifier = Modifier.align(Alignment.Center).size(Spacing.iconLarge),
            )
        }
    }
}

/**
 * 선택 가능한 그리드 칸. 사진을 누르면 [onOpen](상세 보기), 오른쪽 위 체크 영역(48dp)을 누르면 [onToggle].
 * 삭제 대상으로 선택되면 오류 색 테두리 + 체크 아이콘으로 표시한다(색만으로 구분하지 않음).
 * 체크 영역은 '[itemName] 삭제 대상' 체크박스로 읽히고 선택 여부를 상태로 알려 준다.
 * [selectable] = false면 체크 영역을 두지 않는다(예: 그룹의 베스트는 지울 수 없음).
 */
@Composable
fun SelectableThumbnail(
    path: String,
    selected: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    contentDescription: String,
    /** 체크 영역을 읽어 줄 때 쓰는 이름(파일명). 화면 읽기로 어느 사진의 체크인지 구분한다 */
    itemName: String,
    modifier: Modifier = Modifier,
    isVideo: Boolean = false,
    /** 왼쪽 아래 작은 라벨(예: "선명도 12", "0:03") */
    label: String? = null,
    /** 왼쪽 위 배지(예: 베스트) */
    badge: (@Composable () -> Unit)? = null,
    selectable: Boolean = true,
    /** 지금 크게 보고 있는 칸(테두리로 보이는 상태를 화면 읽기에도 알린다) */
    viewing: Boolean = false,
) {
    val shape = MaterialTheme.shapes.extraSmall
    val selectedColor = LocalFillColors.current.error
    val openLabel = stringResource(R.string.thumb_open)
    val markLabel = stringResource(R.string.thumb_mark, itemName)
    val viewingState = stringResource(R.string.thumb_viewing)
    Box(
        modifier
            .aspectRatio(1f)
            .clip(shape)
            .then(if (selected) Modifier.border(Spacing.xxs, selectedColor, shape) else Modifier),
    ) {
        MediaThumbnail(
            path = path,
            contentDescription = contentDescription,
            isVideo = isVideo,
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClickLabel = openLabel, role = Role.Image, onClick = onOpen)
                .semantics { if (viewing) stateDescription = viewingState },
        )
        if (badge != null) {
            Box(Modifier.align(Alignment.TopStart).padding(Spacing.xxs)) { badge() }
        }
        if (label != null) {
            Surface(
                color = ViewerColors.scrim,
                contentColor = ViewerColors.onScrim,
                shape = shape,
                modifier = Modifier.align(Alignment.BottomStart).padding(Spacing.xxs),
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = Spacing.xxs),
                )
            }
        }
        if (!selectable) return@Box
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(Spacing.touchTarget)
                .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics { this.contentDescription = markLabel },
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = selectedColor,
                    modifier = Modifier.size(Spacing.iconMedium).background(LocalFillColors.current.onFill, CircleShape),
                )
            } else {
                Icon(
                    Icons.Outlined.Circle,
                    contentDescription = null,
                    tint = ViewerColors.onScrim,
                    modifier = Modifier.size(Spacing.iconMedium).background(ViewerColors.scrim, CircleShape),
                )
            }
        }
    }
}
