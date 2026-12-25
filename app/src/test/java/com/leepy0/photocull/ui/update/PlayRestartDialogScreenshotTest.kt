package com.leepy0.photocull.ui.update

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.leepy0.photocull.ui.PHONE
import com.leepy0.photocull.ui.ScreenshotFrame
import com.leepy0.photocull.ui.home.HomeActions
import com.leepy0.photocull.ui.home.HomeContent
import com.leepy0.photocull.ui.home.HomeUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE)
class PlayRestartDialogScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test fun ready() = shot("play_restart_dialog", dark = false, importRunning = false)

    @Test fun waitsForImportDark() = shot("play_restart_dialog_dark", dark = true, importRunning = true)

    /** 대화상자는 별도 창이라 화면 전체를 찍는다 */
    private fun shot(name: String, dark: Boolean, importRunning: Boolean) {
        compose.setContent {
            ScreenshotFrame(dark) {
                HomeContent(HomeUiState(updateAvailable = true), HomeActions())
                PlayRestartDialog(versionName = "0.6.0", importRunning = importRunning, onRestart = {}, onLater = {})
            }
        }
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/$name.png")
    }
}
