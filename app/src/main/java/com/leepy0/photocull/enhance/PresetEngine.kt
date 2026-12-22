package com.leepy0.photocull.enhance

import java.util.Random
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * 프리셋을 사진 픽셀에 적용한다(순수 Kotlin, DESIGN.md §4.6).
 * [BAND_ROWS]줄씩 제자리에서 고쳐 쓰므로 2,400만 화소도 비트맵 하나 외에는 큰 메모리가 필요 없다.
 * 반경(선명도·입자)은 사진 크기에 비례해, 작은 미리보기가 원본 크기 결과와 같은 느낌이 된다.
 */
object PresetEngine {
    private const val BAND_ROWS = 128

    /** 프리셋 값을 맞춘 사진의 긴 변 */
    private const val REFERENCE_LONG_SIDE = 6000f
    private const val SHARPEN_SIGMA = 2.0

    /** 이보다 작으면(작은 미리보기) 선명도 차이가 보이지 않는다 */
    private const val MIN_SHARPEN_SIGMA = .3
    private const val SHARPEN_THRESHOLD = 3f
    private const val CLARITY_BLUR = .0133

    /**
     * [image]를 고친다. [strength] 0 = 원본, 1 = 프리셋 그대로.
     * [checkActive]는 몇 줄마다 불린다(취소하려면 예외를 던진다).
     */
    fun apply(image: PixelRows, preset: PhotoPreset, strength: Float = 1f, checkActive: () -> Unit = {}) {
        val amount = strength.coerceIn(0f, 1f)
        if (amount == 0f) return
        val maps = ToneMaps.of(image)
        checkActive()
        Pass(image, maps, presetRecipe(preset, maps), amount).run(checkActive)
    }

    private class Pass(
        private val image: PixelRows,
        private val maps: ToneMaps,
        private val recipe: PresetRecipe,
        private val amount: Float,
    ) {
        private val w = image.width
        private val h = image.height
        private val scale = maxOf(w, h) / REFERENCE_LONG_SIDE
        private val kernel = (SHARPEN_SIGMA * scale).takeIf { it >= MIN_SHARPEN_SIGMA }?.let(::gaussianKernel)
        private val halo = (kernel?.size ?: 0) / 2

        /** 부분 대비용: 톤을 입힌 밝기를 넓게 흐린 지도 */
        private val wideLuma: FloatArray? = if (recipe.clarity > 0f) tonedMapLuma() else null

        // 가로 방향 지도 보간 위치
        private val mapX = IntArray(w)
        private val mapFx = FloatArray(w)

        init {
            for (x in 0 until w) {
                val at = ((x + .5f) * maps.width / w - .5f).coerceIn(0f, maps.width - 1f)
                mapX[x] = at.toInt().coerceAtMost(maxOf(0, maps.width - 2))
                mapFx[x] = at - mapX[x]
            }
        }

        fun run(checkActive: () -> Unit) {
            val capacity = minOf(h, BAND_ROWS + halo * 2)
            val pixels = IntArray(capacity * w)
            val red = FloatArray(capacity * w)
            val green = FloatArray(capacity * w)
            val blue = FloatArray(capacity * w)
            val light = FloatArray(capacity * w)
            val soft = if (kernel != null) FloatArray(capacity * w) else null
            val result = IntArray(minOf(h, BAND_ROWS) * w)
            // 이미 고쳐 쓴 윗줄의 원래 픽셀(선명도 계산에 필요)
            val above = IntArray(halo * w)
            var y0 = 0
            while (y0 < h) {
                checkActive()
                val y1 = minOf(h, y0 + BAND_ROWS)
                val top = maxOf(0, y0 - halo)
                val bottom = minOf(h, y1 + halo)
                val kept = y0 - top
                System.arraycopy(above, (halo - kept) * w, pixels, 0, kept * w)
                image.read(y0, bottom - y0, pixels, kept * w)

                parallelRows(bottom - top) { row -> toneRow(top + row, row * w, pixels, red, green, blue, light, soft) }
                parallelRows(y1 - y0) { row ->
                    finishRow(y0 + row, kept + row, bottom - top, pixels, red, green, blue, light, soft, result, row * w)
                }

                if (halo > 0 && y1 < h) System.arraycopy(pixels, (y1 - top - halo) * w, above, 0, halo * w)
                image.write(y0, y1 - y0, result, 0)
                y0 = y1
            }
        }

        /** 1단계: 톤 곡선·색을 입히고, 부분 대비까지 반영한 밝기와 그 가로 흐림을 만든다 */
        private fun toneRow(
            y: Int, at: Int, pixels: IntArray,
            red: FloatArray, green: FloatArray, blue: FloatArray, light: FloatArray, soft: FloatArray?,
        ) {
            val rowMap = MapRow(y)
            val rgb = FloatArray(3)
            for (x in 0 until w) {
                val p = pixels[at + x]
                rgb[0] = (p shr 16 and 0xFF).toFloat()
                rgb[1] = (p shr 8 and 0xFF).toFloat()
                rgb[2] = (p and 0xFF).toFloat()
                tone(rgb, rowMap.at(maps.darkArea, x))
                val l = luma(rgb[0], rgb[1], rgb[2])
                red[at + x] = rgb[0] - l
                green[at + x] = rgb[1] - l
                blue[at + x] = rgb[2] - l
                light[at + x] = if (wideLuma == null) {
                    l
                } else {
                    val wide = rowMap.at(wideLuma, x)
                    (wide + (l - wide) * (1 + recipe.clarity)).coerceIn(0f, 255f)
                }
            }
            if (kernel == null || soft == null) return
            for (x in 0 until w) {
                var s = 0f
                for (k in kernel.indices) s += kernel[k] * light[at + (x + k - halo).coerceIn(0, w - 1)]
                soft[at + x] = s
            }
        }

        /** 2단계: 선명도·비네팅·채도·입자를 입히고 원본과 섞는다. [row]는 읽어 둔 띠 안의 줄 번호 */
        private fun finishRow(
            y: Int, row: Int, rows: Int, pixels: IntArray,
            red: FloatArray, green: FloatArray, blue: FloatArray, light: FloatArray, soft: FloatArray?,
            result: IntArray, out: Int,
        ) {
            val at = row * w
            val dy = ((y + .5f) / h - .5f) / .75f
            for (x in 0 until w) {
                var l = light[at + x]
                if (kernel != null && soft != null) {
                    var s = 0f
                    for (k in kernel.indices) s += kernel[k] * soft[(row + k - halo).coerceIn(0, rows - 1) * w + x]
                    val detail = l - s
                    if (abs(detail) > SHARPEN_THRESHOLD) l = (l + detail * recipe.sharpen).coerceIn(0f, 255f)
                }
                if (recipe.vignette > 0f) {
                    val edge = ((hypot(((x + .5f) / w - .5f) / .75f, dy) - .35f) / .6f).coerceIn(0f, 1f)
                    l *= 1 - recipe.vignette * edge * sqrt(edge)
                }
                var r = l + red[at + x] * recipe.saturation
                var g = l + green[at + x] * recipe.saturation
                var b = l + blue[at + x] * recipe.saturation
                if (recipe.muteGreens > 0f) {
                    val mute = recipe.muteGreens * greenness(r, g, b)
                    r += (l - r) * mute
                    g += (l - g) * mute
                    b += (l - b) * mute
                }
                if (recipe.grain > 0f) {
                    // 중간 톤에서 가장 잘 보이고 아주 어둡거나 밝은 곳에서는 약하게
                    val visible = (l / 50).coerceIn(.3f, 1f) * ((262 - l) / 60).coerceIn(.15f, 1f)
                    val n = Grain.at(x / scale, y / scale) * recipe.grain * visible * minOf(1f, scale)
                    r += n
                    g += n
                    b += n
                }
                val p = pixels[at + x]
                result[out + x] = (p and 0xFF.shl(24)) or
                    (mix(p shr 16 and 0xFF, r) shl 16) or
                    (mix(p shr 8 and 0xFF, g) shl 8) or
                    mix(p and 0xFF, b)
            }
        }

        private fun mix(original: Int, edited: Float): Int =
            (original + (edited.coerceIn(0f, 255f) - original) * amount + .5f).toInt()

        private fun tone(rgb: FloatArray, darkArea: Float) {
            // 어두운 구역 안의 어두운 픽셀만 밝힌다(밝은 픽셀 둘레에 띠가 생기지 않게)
            val lift = darkArea * ((190 - luma(rgb[0], rgb[1], rgb[2])) / 110).coerceIn(0f, 1f)
            for (c in 0..2) {
                val main = lookup(recipe.base[c], rgb[c])
                val v = main + (lookup(recipe.shadow[c], rgb[c]) - main) * lift
                rgb[c] = if (recipe.post == null) v else lookup(recipe.post[c], v)
            }
        }

        private fun tonedMapLuma(): FloatArray {
            val rgb = FloatArray(3)
            val toned = FloatArray(maps.luma.size) { i ->
                rgb[0] = maps.red[i]
                rgb[1] = maps.green[i]
                rgb[2] = maps.blue[i]
                tone(rgb, maps.darkArea[i])
                luma(rgb[0], rgb[1], rgb[2])
            }
            return blur(toned, maps.width, maps.height, maps.sigma(CLARITY_BLUR))
        }

        /** 사진 [y]줄에 해당하는 지도 값(쌍선형 보간) */
        private inner class MapRow(y: Int) {
            private val row: Int
            private val fy: Float

            init {
                val at = ((y + .5f) * maps.height / h - .5f).coerceIn(0f, maps.height - 1f)
                row = at.toInt().coerceAtMost(maxOf(0, maps.height - 2))
                fy = at - row
            }

            private val upper = row * maps.width
            private val lower = minOf(row + 1, maps.height - 1) * maps.width

            fun at(map: FloatArray, x: Int): Float {
                val left = mapX[x]
                val right = minOf(left + 1, maps.width - 1)
                val fx = mapFx[x]
                val a = map[upper + left] + (map[upper + right] - map[upper + left]) * fx
                val b = map[lower + left] + (map[lower + right] - map[lower + left]) * fx
                return a + (b - a) * fy
            }
        }
    }

    private fun lookup(table: FloatArray, value: Float): Float {
        val i = value.toInt().coerceIn(0, 254)
        return table[i] + (table[i + 1] - table[i]) * (value - i)
    }

    /** 색상(hue)이 노랑~초록(38°~170°)이면 1, 양 끝 12°는 서서히 0 */
    private fun greenness(r: Float, g: Float, b: Float): Float {
        val max = maxOf(r, g, b)
        val range = max - minOf(r, g, b)
        if (range <= 0f) return 0f
        val hue = when (max) {
            r -> 60 * (g - b) / range
            g -> 120 + 60 * (b - r) / range
            else -> return 0f
        }
        return ((hue - 38) / 12).coerceIn(0f, 1f) * ((170 - hue) / 12).coerceIn(0f, 1f)
    }

    private inline fun parallelRows(count: Int, crossinline body: (Int) -> Unit) {
        IntStream.range(0, count).parallel().forEach { body(it) }
    }

    /** 필름 입자. 같은 사진은 언제나 같은 무늬가 나온다. */
    private object Grain {
        private const val SIZE = 512
        private const val CELL = 2f

        /** 보간한 뒤 표준편차가 이 값이 되게 맞춘다 */
        private const val DEVIATION = 16f

        private val tile: FloatArray by lazy {
            val random = Random(7)
            // 쌍선형 보간이 줄이는 만큼(평균 2/3) 미리 키운다
            FloatArray(SIZE * SIZE) { random.nextGaussian().toFloat() * DEVIATION * 1.5f }
        }

        fun at(x: Float, y: Float): Float {
            val u = x / CELL
            val v = y / CELL
            val iu = u.toInt()
            val iv = v.toInt()
            val fu = u - iu
            val fv = v - iv
            val left = iu and (SIZE - 1)
            val right = (iu + 1) and (SIZE - 1)
            val upper = (iv and (SIZE - 1)) * SIZE
            val lower = ((iv + 1) and (SIZE - 1)) * SIZE
            val a = tile[upper + left] + (tile[upper + right] - tile[upper + left]) * fu
            val b = tile[lower + left] + (tile[lower + right] - tile[lower + left]) * fu
            return a + (b - a) * fv
        }
    }
}
