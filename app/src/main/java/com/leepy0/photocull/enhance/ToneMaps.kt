package com.leepy0.photocull.enhance

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.roundToInt

/** 행 단위로 읽고 쓰는 ARGB 영상. 큰 사진을 자바 힙에 통째로 올리지 않기 위한 것. */
interface PixelRows {
    val width: Int
    val height: Int

    /** [y]부터 [rows]줄을 [out]의 [offset]부터 채운다 */
    fun read(y: Int, rows: Int, out: IntArray, offset: Int)

    /** [pixels]의 [offset]부터 [rows]줄을 [y]에 쓴다 */
    fun write(y: Int, rows: Int, pixels: IntArray, offset: Int)
}

/**
 * 사진을 긴 변 [MAP_LONG_SIDE]px로 줄인 작은 지도. 통계와 넓은 흐림(그림자 마스크·부분 대비)에 쓴다.
 * 크기가 고정이라 미리보기와 원본 크기에서 같은 결과가 나온다.
 */
internal class ToneMaps(
    val width: Int,
    val height: Int,
    val red: FloatArray,
    val green: FloatArray,
    val blue: FloatArray,
) {
    val luma = FloatArray(width * height) { luma(red[it], green[it], blue[it]) }

    /** 어두운 구역 = 1. 경계는 넓게 번진다 */
    val darkArea: FloatArray = blur(luma, width, height, sigma(SHADOW_BLUR)).also { map ->
        for (i in map.indices) map[i] = ((130 - map[i]) / 90).coerceIn(0f, 1f)
    }

    fun sigma(shareOfLongSide: Double): Double = shareOfLongSide * maxOf(width, height)

    fun lumaPercentile(share: Double): Double {
        val sorted = luma.sortedArray()
        return sorted[((sorted.size - 1) * share).roundToInt()].toDouble()
    }

    companion object {
        const val MAP_LONG_SIDE = 600
        private const val SHADOW_BLUR = .0093

        fun of(source: PixelRows): ToneMaps {
            val scale = minOf(1.0, MAP_LONG_SIDE.toDouble() / maxOf(source.width, source.height))
            val w = (source.width * scale).roundToInt().coerceAtLeast(1)
            val h = (source.height * scale).roundToInt().coerceAtLeast(1)
            val r = FloatArray(w * h)
            val g = FloatArray(w * h)
            val b = FloatArray(w * h)
            val n = IntArray(w * h)
            val columns = IntArray(source.width) { (it.toLong() * w / source.width).toInt() }
            val row = IntArray(source.width)
            for (y in 0 until source.height) {
                source.read(y, 1, row, 0)
                val base = (y.toLong() * h / source.height).toInt() * w
                for (x in row.indices) {
                    val p = row[x]
                    val i = base + columns[x]
                    r[i] += (p shr 16 and 0xFF).toFloat()
                    g[i] += (p shr 8 and 0xFF).toFloat()
                    b[i] += (p and 0xFF).toFloat()
                    n[i]++
                }
            }
            for (i in n.indices) {
                r[i] /= n[i]
                g[i] /= n[i]
                b[i] /= n[i]
            }
            return ToneMaps(w, h, r, g, b)
        }
    }
}

internal fun luma(r: Float, g: Float, b: Float): Float = .299f * r + .587f * g + .114f * b

/** 합이 1인 가우시안 가중치. 가운데 칸 = size / 2 */
internal fun gaussianKernel(sigma: Double): FloatArray {
    val radius = ceil(sigma * 3).toInt()
    val k = DoubleArray(radius * 2 + 1) { exp(-(it - radius) * (it - radius) / (2 * sigma * sigma)) }
    val sum = k.sum()
    return FloatArray(k.size) { (k[it] / sum).toFloat() }
}

/** 가장자리 값을 늘여 쓰는 분리형 가우시안 흐림 */
internal fun blur(src: FloatArray, w: Int, h: Int, sigma: Double): FloatArray {
    val kernel = gaussianKernel(sigma)
    val radius = kernel.size / 2
    val tmp = FloatArray(src.size)
    for (y in 0 until h) for (x in 0 until w) {
        var s = 0f
        for (k in kernel.indices) s += kernel[k] * src[y * w + (x + k - radius).coerceIn(0, w - 1)]
        tmp[y * w + x] = s
    }
    val out = FloatArray(src.size)
    for (y in 0 until h) for (k in kernel.indices) {
        val from = (y + k - radius).coerceIn(0, h - 1) * w
        for (x in 0 until w) out[y * w + x] += kernel[k] * tmp[from + x]
    }
    return out
}
