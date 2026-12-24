package com.leepy0.photocull.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/** 글자색은 배경·셀·대화상자 면 위에서, 버튼·배지의 흰 글자는 면 색 위에서 대비 4.5:1을 넘어야 한다 */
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

    @Test fun darkTextColorsAreReadable() {
        val texts = mapOf(
            "primary" to DarkColors.primary,
            "error" to DarkColors.error,
            "onSurfaceVariant" to DarkColors.onSurfaceVariant,
            "success" to DarkStatusColors.success,
            "warning" to DarkStatusColors.warning,
        )
        // surfaceContainerHigh = 대화상자 면
        for ((name, text) in texts) {
            for (background in listOf(DarkColors.background, DarkColors.surfaceContainer, DarkColors.surfaceContainerHigh)) {
                assertWithMessage("$name on $background").that(contrast(text.compositeOver(background), background)).isAtLeast(4.5f)
            }
        }
        assertWithMessage("onPrimary").that(contrast(DarkColors.onPrimary, DarkColors.primary)).isAtLeast(4.5f)
        assertWithMessage("onError").that(contrast(DarkColors.onError, DarkColors.error)).isAtLeast(4.5f)
    }

    @Test fun textOnFilledButtonsIsReadable() {
        for ((name, fill) in mapOf("light" to LightFillColors, "dark" to DarkFillColors)) {
            assertWithMessage("$name primary").that(contrast(fill.onFill, fill.primary)).isAtLeast(4.5f)
            assertWithMessage("$name error").that(contrast(fill.onFill, fill.error)).isAtLeast(4.5f)
        }
    }
}
