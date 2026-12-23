package com.leepy0.photocull.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/** 밝은 테마의 글자색은 흰 셀과 회색 배경 위에서 대비 4.5:1을 넘어야 한다 */
class ContrastTest {
    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test fun lightTextColorsAreReadable() {
        val texts = mapOf(
            "primary" to LightColors.primary,
            "error" to LightColors.error,
            "onSurfaceVariant" to LightColors.onSurfaceVariant,
            "success" to LightStatusColors.success,
            "warning" to LightStatusColors.warning,
        )
        for ((name, text) in texts) {
            for (background in listOf(LightColors.surfaceContainer, LightColors.background)) {
                assertWithMessage("$name on $background").that(contrast(text, background)).isAtLeast(4.5f)
            }
        }
        assertWithMessage("onPrimary").that(contrast(LightColors.onPrimary, LightColors.primary)).isAtLeast(4.5f)
        assertWithMessage("onError").that(contrast(LightColors.onError, LightColors.error)).isAtLeast(4.5f)
    }
}
