package com.leepy0.photocull.enhance

import kotlin.math.pow

/**
 * 프리셋 하나를 픽셀 계산에 쓸 값으로 푼 것. 곡선은 채널(R, G, B)별 256칸 표.
 * 적용 순서: base ↔ shadow(어두운 곳) 섞기 → post 곡선 → 부분 대비 → 선명도 → 비네팅 → 채도 → 초록 낮추기 → 입자
 */
internal class PresetRecipe(
    val base: Array<FloatArray>,
    val shadow: Array<FloatArray>,
    val post: Array<FloatArray>? = null,
    val saturation: Float,
    /** 언샵 마스크 세기(1 = 100%) */
    val sharpen: Float,
    /** 넓은 범위의 부분 대비 */
    val clarity: Float = 0f,
    /** 가장자리를 어둡게 하는 정도 */
    val vignette: Float = 0f,
    /** 노랑~초록(풀·나뭇잎) 채도를 낮추는 정도 */
    val muteGreens: Float = 0f,
    val grain: Float = 0f,
)

internal fun presetRecipe(preset: PhotoPreset, maps: ToneMaps): PresetRecipe = when (preset) {
    PhotoPreset.AUTO -> autoRecipe(maps)
    PhotoPreset.PRO -> lookRecipe(
        shadowLift = .38,
        curve = listOf(0 to 2, 40 to 35, 110 to 108, 190 to 190, 255 to 246),
        lowTint = doubleArrayOf(-3.0, 1.0, 5.0),
        highTint = doubleArrayOf(4.0, 1.0, -5.0),
        saturation = 1.08f,
        sharpen = .55f,
        clarity = .15f,
        vignette = .28f,
    )
    PhotoPreset.CLEAR_FILM -> lookRecipe(
        shadowLift = .42,
        curve = listOf(0 to 20, 40 to 58, 110 to 134, 190 to 205, 255 to 248),
        lowTint = doubleArrayOf(-3.0, 1.0, 8.0),
        highTint = doubleArrayOf(-7.0, 1.0, 9.0),
        saturation = .86f,
        sharpen = .20f,
        muteGreens = .25f,
    )
    PhotoPreset.VINTAGE_FILM -> lookRecipe(
        shadowLift = .25,
        curve = listOf(0 to 12, 40 to 38, 110 to 110, 190 to 182, 255 to 238),
        lowTint = doubleArrayOf(-2.0, 4.0, -3.0),
        highTint = doubleArrayOf(2.0, 2.0, -10.0),
        saturation = .85f,
        sharpen = .30f,
        clarity = .08f,
        grain = .16f,
    )
}

/** 사진 통계로 정하는 자동 보정. 회색에 가까운 밝은 부분이 거의 없으면 색은 건드리지 않는다. */
private fun autoRecipe(maps: ToneMaps): PresetRecipe {
    val gains = neutralGains(maps)
    val black = minOf(maps.lumaPercentile(.005), 25.0) * .5 / 255
    val lifted = DoubleArray(256) { ((it / 255.0 - black) / (1 - black)).coerceIn(0.0, 1.0) }
    // 밝은 중간 톤은 살짝 눌러 하늘·흰옷이 부드럽게
    val main = DoubleArray(256) { i ->
        val v = lifted[i]
        v - .22 * ((v - .6) / .4).coerceIn(0.0, 1.0) * (1 - v)
    }
    val dark = DoubleArray(256) { lifted[it].pow(1 / 1.38) }
    fun channels(curve: DoubleArray) = Array(3) { c ->
        FloatArray(256) { i ->
            val x = i / 255.0
            // 화이트밸런스는 흰색 가까이에서 서서히 뺀다(밝은 곳이 물들지 않게)
            val balanced = (x * (1 + (gains[c] - 1) * ((1 - x) / .15).coerceIn(0.0, 1.0))).coerceIn(0.0, 1.0)
            (sample(curve, balanced * 255) * 255).toFloat()
        }
    }
    return PresetRecipe(base = channels(main), shadow = channels(dark), saturation = 1.08f, sharpen = .5f)
}

private fun neutralGains(maps: ToneMaps): DoubleArray {
    val sum = DoubleArray(3)
    var count = 0
    for (i in maps.luma.indices) {
        val r = maps.red[i]
        val g = maps.green[i]
        val b = maps.blue[i]
        if (maxOf(r, g, b) - minOf(r, g, b) < 30 && maps.luma[i] > 120 && maps.luma[i] < 240) {
            sum[0] += r.toDouble()
            sum[1] += g.toDouble()
            sum[2] += b.toDouble()
            count++
        }
    }
    if (count < maps.luma.size * MIN_NEUTRAL_SHARE) return doubleArrayOf(1.0, 1.0, 1.0)
    val mean = sum.sum() / 3
    return DoubleArray(3) { (mean / sum[it]).pow(.6).coerceIn(.9, 1.1) }
}

private fun lookRecipe(
    shadowLift: Double,
    curve: List<Pair<Int, Int>>,
    lowTint: DoubleArray,
    highTint: DoubleArray,
    saturation: Float,
    sharpen: Float,
    clarity: Float = 0f,
    vignette: Float = 0f,
    muteGreens: Float = 0f,
    grain: Float = 0f,
): PresetRecipe {
    val identity = FloatArray(256) { it.toFloat() }
    val lifted = FloatArray(256) { (255 * (it / 255.0).pow(1 / (1 + shadowLift))).toFloat() }
    val tone = smoothCurve(curve)
    val post = Array(3) { c ->
        FloatArray(256) { i ->
            // 어두운 곳과 밝은 곳에 다른 색을 얹되 완전한 검정·흰색에서는 뺀다
            val x = tone[i] / 255
            val low = (x / .12).coerceIn(0.0, 1.0) * ((.55 - x) / .45).coerceIn(0.0, 1.0)
            val high = ((x - .3) / .35).coerceIn(0.0, 1.0) * ((1 - x) / .12).coerceIn(.35, 1.0)
            (tone[i] + lowTint[c] * low + highTint[c] * high).coerceIn(0.0, 255.0).toFloat()
        }
    }
    return PresetRecipe(
        base = Array(3) { identity },
        shadow = Array(3) { lifted },
        post = post,
        saturation = saturation,
        sharpen = sharpen,
        clarity = clarity,
        vignette = vignette,
        muteGreens = muteGreens,
        grain = grain,
    )
}

/** 점들을 지나는 단조 3차 곡선(Fritsch-Carlson). 톤이 뒤집히거나 튀지 않는다. */
internal fun smoothCurve(points: List<Pair<Int, Int>>): DoubleArray {
    val n = points.size
    val x = DoubleArray(n) { points[it].first.toDouble() }
    val y = DoubleArray(n) { points[it].second.toDouble() }
    val slope = DoubleArray(n - 1) { (y[it + 1] - y[it]) / (x[it + 1] - x[it]) }
    val m = DoubleArray(n) { i ->
        when (i) {
            0 -> slope.first()
            n - 1 -> slope.last()
            else -> {
                val a = slope[i - 1]
                val b = slope[i]
                if (a * b <= 0) 0.0 else 2 * a * b / (a + b)
            }
        }
    }
    return DoubleArray(256) { v ->
        val i = (0..n - 2).last { it == 0 || x[it] <= v }
        val h = x[i + 1] - x[i]
        val t = (v - x[i]) / h
        val t2 = t * t
        val t3 = t2 * t
        (2 * t3 - 3 * t2 + 1) * y[i] + (t3 - 2 * t2 + t) * h * m[i] + (3 * t2 - 2 * t3) * y[i + 1] + (t3 - t2) * h * m[i + 1]
    }
}

private fun sample(table: DoubleArray, at: Double): Double {
    val i = at.toInt().coerceIn(0, 254)
    return table[i] + (table[i + 1] - table[i]) * (at - i)
}

/** 회색에 가까운 부분이 이 비율보다 적으면 화이트밸런스를 믿을 수 없다 */
private const val MIN_NEUTRAL_SHARE = .005
