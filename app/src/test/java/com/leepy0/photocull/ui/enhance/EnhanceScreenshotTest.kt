package com.leepy0.photocull.ui.enhance

import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.leepy0.photocull.enhance.EnhanceFailure
import com.leepy0.photocull.enhance.EnhancePhoto
import com.leepy0.photocull.enhance.PhotoPreset
import com.leepy0.photocull.enhance.withPreset
import com.leepy0.photocull.ui.capture
import com.leepy0.photocull.ui.fakePhoto
import com.leepy0.photocull.ui.importer.KO_PHONE
import com.leepy0.photocull.ui.importer.KO_UNFOLDED
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = KO_PHONE)
class EnhanceScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun ready(preset: PhotoPreset, strength: Int = 100, portrait: Boolean = false): EnhanceUiState {
        val original = if (portrait) fakePhoto("IMG_0001.JPG", 600, 900) else fakePhoto("IMG_0001.JPG", 900, 600)
        val photo = EnhancePhoto(
            uri = Uri.EMPTY,
            fileName = "IMG_0001.JPG",
            preview = original,
            thumbnails = PhotoPreset.entries.associateWith { original.withPreset(it, 320) },
        )
        return EnhanceUiState(EnhancePhase.Ready(photo), preset, strength, edited = original.withPreset(preset))
    }

    @Test fun empty() = compose.capture("enhance_empty_phone") { EnhanceContent(EnhanceUiState(), EnhanceActions()) }

    @Test fun loading() = compose.capture("enhance_loading_phone") {
        EnhanceContent(EnhanceUiState(EnhancePhase.Loading), EnhanceActions())
    }

    @Test fun notJpeg() = compose.capture("enhance_not_jpeg_phone") {
        EnhanceContent(EnhanceUiState(EnhancePhase.Failed(EnhanceFailure.NOT_JPEG)), EnhanceActions())
    }

    @Test fun editing() = compose.capture("enhance_editing_phone") {
        EnhanceContent(ready(PhotoPreset.VINTAGE_FILM, strength = 80, portrait = true), EnhanceActions())
    }

    @Test fun editingDark() = compose.capture("enhance_editing_phone_dark", dark = true) {
        EnhanceContent(ready(PhotoPreset.PRO), EnhanceActions())
    }

    @Test fun comparing() = compose.capture("enhance_original_phone") {
        EnhanceContent(ready(PhotoPreset.CLEAR_FILM).copy(showOriginal = true), EnhanceActions())
    }

    @Test fun saving() = compose.capture("enhance_saving_phone") {
        EnhanceContent(ready(PhotoPreset.AUTO).copy(saving = true), EnhanceActions())
    }

    @Config(qualifiers = KO_UNFOLDED)
    @Test fun editingUnfolded() = compose.capture("enhance_editing_unfolded") {
        EnhanceContent(ready(PhotoPreset.CLEAR_FILM, strength = 70), EnhanceActions())
    }

    @Test fun previewFailed() = compose.capture("enhance_preview_failed_phone") {
        EnhanceContent(ready(PhotoPreset.PRO).copy(edited = null, previewFailed = true), EnhanceActions())
    }

    @Config(fontScale = 1.5f)
    @Test fun editingLargeFont() = compose.capture("enhance_editing_phone_large_font") {
        EnhanceContent(ready(PhotoPreset.VINTAGE_FILM, strength = 80), EnhanceActions())
    }
}
