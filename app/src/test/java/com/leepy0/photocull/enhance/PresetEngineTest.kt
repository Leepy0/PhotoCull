package com.leepy0.photocull.enhance

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class PresetEngineTest {
    private class ArrayRows(override val width: Int, override val height: Int, val pixels: IntArray) : PixelRows {
        override fun read(y: Int, rows: Int, out: IntArray, offset: Int) {
            pixels.copyInto(out, offset, y * width, (y + rows) * width)
        }

        override fun write(y: Int, rows: Int, pixels: IntArray, offset: Int) {
            pixels.copyInto(this.pixels, y * width, offset, offset + rows * width)
        }
    }

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun Int.red() = this shr 16 and 0xFF
    private fun Int.green() = this shr 8 and 0xFF
    private fun Int.blue() = this and 0xFF
    private fun flat(color: Int, w: Int = 60, h: Int = 40) = IntArray(w * h) { color }

    private fun edit(w: Int, h: Int, pixels: IntArray, preset: PhotoPreset, strength: Float = 1f): IntArray =
        ArrayRows(w, h, pixels.copyOf()).also { PresetEngine.apply(it, preset, strength) }.pixels

    /** 가로 밝기 그라데이션 + 약한 질감 */
    private fun scene(w: Int, h: Int): IntArray {
        val random = Random(3)
        return IntArray(w * h) { i ->
            val v = (i % w) * 230 / w + random.nextInt(20)
            rgb(v, (v * .9).toInt(), (v * .8).toInt())
        }
    }

    @Test fun strengthZero_keepsPixels() {
        val src = scene(300, 200)
        for (preset in PhotoPreset.entries) assertThat(edit(300, 200, src, preset, 0f)).isEqualTo(src)
    }

    @Test fun halfStrength_isBetweenOriginalAndFull() {
        val src = scene(300, 200)
        for (preset in PhotoPreset.entries) {
            val half = edit(300, 200, src, preset, .5f)
            val full = edit(300, 200, src, preset)
            for (i in src.indices) {
                assertWithMessage("$preset $i").that(abs(half[i].red() * 2 - src[i].red() - full[i].red())).isAtMost(2)
            }
        }
    }

    @Test fun allPresets_keepAlphaOpaque_andDiffer() {
        val src = scene(300, 200)
        val results = PhotoPreset.entries.map { edit(300, 200, src, it) }
        for (r in results) assertThat(r.all { it ushr 24 == 0xFF }).isTrue()
        for (a in results.indices) for (b in 0 until a) assertThat(results[a]).isNotEqualTo(results[b])
    }

    /** 띠 경계에서 윗줄의 원래 값을 써야 줄무늬가 생기지 않는다: 세로로 고른 큰 사진은 결과도 세로로 고르다 */
    @Test fun bandsLeaveNoSeams() {
        val w = 3000
        val h = 300
        val src = IntArray(w * h) { val v = if ((it % w) / 7 % 2 == 0) 90 else 150; rgb(v, v, v) }
        val out = edit(w, h, src, PhotoPreset.CLEAR_FILM)
        for (x in 0 until w step 13) {
            val column = (0 until h).map { out[it * w + x].green() }
            assertWithMessage("x=$x").that(column.max() - column.min()).isAtMost(1)
        }
    }

    @Test fun auto_liftsShadows_keepsWhite() {
        val w = 300
        val h = 200
        val src = IntArray(w * h) { if (it % w < 150) rgb(40, 40, 40) else rgb(255, 255, 255) }
        val out = edit(w, h, src, PhotoPreset.AUTO)
        assertThat(out[100 * w + 20].red()).isGreaterThan(45)
        assertThat(out[100 * w + 280]).isEqualTo(rgb(255, 255, 255))
    }

    @Test fun auto_neutralizesColdCast() {
        val out = edit(60, 40, flat(rgb(170, 175, 190)), PhotoPreset.AUTO)[0]
        assertThat(out.blue() - out.red()).isLessThan(20)
    }

    /** 회색이 없는 장면(붉은 벽)은 화이트밸런스를 바꾸지 않는다 */
    @Test fun auto_leavesColorfulSceneHue() {
        val out = edit(60, 40, flat(rgb(200, 80, 60)), PhotoPreset.AUTO)[0]
        assertThat(out.red()).isGreaterThan(out.green() + 100)
        assertThat(out.green()).isGreaterThan(out.blue())
    }

    @Test fun filmTints_coolAndWarm() {
        val gray = flat(rgb(180, 180, 180))
        val clear = edit(60, 40, gray, PhotoPreset.CLEAR_FILM)[0]
        val vintage = edit(60, 40, gray, PhotoPreset.VINTAGE_FILM)[0]
        assertThat(clear.blue()).isGreaterThan(clear.red())
        assertThat(vintage.red()).isGreaterThan(vintage.blue())
    }

    @Test fun pro_darkensCorners() {
        val out = edit(300, 200, flat(rgb(180, 180, 180), 300, 200), PhotoPreset.PRO)
        assertThat(out[0].green()).isLessThan(out[100 * 300 + 150].green() - 15)
    }

    @Test fun tinyImages_work() {
        for (preset in PhotoPreset.entries) {
            edit(1, 1, flat(rgb(10, 200, 90), 1, 1), preset)
            edit(1, 500, flat(rgb(10, 200, 90), 1, 500), preset)
        }
    }

    @Test fun smoothCurve_hitsPointsAndNeverFalls() {
        val points = listOf(0 to 12, 40 to 38, 110 to 110, 190 to 182, 255 to 238)
        val curve = smoothCurve(points)
        for ((x, y) in points) assertThat(curve[x]).isWithin(1e-9).of(y.toDouble())
        for (i in 1..255) assertThat(curve[i]).isAtLeast(curve[i - 1])
    }
}
