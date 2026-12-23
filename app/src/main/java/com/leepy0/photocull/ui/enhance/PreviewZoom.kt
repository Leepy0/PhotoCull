package com.leepy0.photocull.ui.enhance

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.toSize

/** 보정 미리보기의 확대 상태. [offset]은 가운데 기준 이동량(px) */
@Stable
class PreviewZoom {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    /** [centroid] 아래의 그림이 손가락을 따라가게 확대·이동한다. 그림이 화면 밖으로 밀려나지 않게 막는다. */
    fun transform(centroid: Offset, pan: Offset, zoom: Float, size: Size) {
        val next = (scale * zoom).coerceIn(1f, MAX_SCALE)
        val anchor = centroid - size.center
        val moved = anchor - (anchor - offset) * (next / scale) + pan
        val limitX = size.width * (next - 1f) / 2f
        val limitY = size.height * (next - 1f) / 2f
        scale = next
        offset = Offset(moved.x.coerceIn(-limitX, limitX), moved.y.coerceIn(-limitY, limitY))
    }

    /** 두 번 누르기: 확대 ↔ 전체 보기 */
    fun toggle(position: Offset, size: Size) {
        if (scale > 1f) {
            scale = 1f
            offset = Offset.Zero
        } else {
            transform(position, Offset.Zero, TAP_SCALE, size)
        }
    }

    private companion object {
        const val MAX_SCALE = 4f
        const val TAP_SCALE = 2.5f
    }
}

internal fun Modifier.previewZoom(zoom: PreviewZoom): Modifier = this
    .clipToBounds()
    .pointerInput(zoom) { detectTapGestures(onDoubleTap = { zoom.toggle(it, size.toSize()) }) }
    .pointerInput(zoom) { detectTransformGestures { centroid, pan, change, _ -> zoom.transform(centroid, pan, change, size.toSize()) } }
    .graphicsLayer {
        scaleX = zoom.scale
        scaleY = zoom.scale
        translationX = zoom.offset.x
        translationY = zoom.offset.y
    }
