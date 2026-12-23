package com.leepy0.photocull.ui.enhance

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PreviewZoomTest {
    private val size = Size(400f, 200f)

    @Test fun doubleTapZoomsAtTheTappedPoint_andBack() {
        val zoom = PreviewZoom()
        zoom.toggle(Offset(300f, 100f), size)
        assertThat(zoom.scale).isEqualTo(2.5f)
        // 누른 점(가운데에서 오른쪽 100)이 제자리에 남는다: 100 * 2.5 + x = 100
        assertThat(zoom.offset.x).isWithin(0.01f).of(-150f)
        zoom.toggle(Offset(10f, 10f), size)
        assertThat(zoom.scale).isEqualTo(1f)
        assertThat(zoom.offset).isEqualTo(Offset.Zero)
    }

    @Test fun panStopsAtTheEdges_andScaleIsLimited() {
        val zoom = PreviewZoom()
        zoom.transform(size.run { Offset(width / 2, height / 2) }, Offset(5_000f, -5_000f), 100f, size)
        assertThat(zoom.scale).isEqualTo(4f)
        assertThat(zoom.offset).isEqualTo(Offset(600f, -300f))
        zoom.transform(Offset.Zero, Offset(50f, 50f), 0.001f, size)
        assertThat(zoom.scale).isEqualTo(1f)
        assertThat(zoom.offset.getDistance()).isEqualTo(0f)
    }
}
