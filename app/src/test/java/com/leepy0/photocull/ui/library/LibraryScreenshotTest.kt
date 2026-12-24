package com.leepy0.photocull.ui.library

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.leepy0.photocull.ui.PHONE
import com.leepy0.photocull.ui.UNFOLDED
import com.leepy0.photocull.ui.capture
import com.leepy0.photocull.ui.review.FakeData
import com.leepy0.photocull.ui.review.LoadPhase
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE)
class LibraryScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val ready = LibraryUiState(
        phase = LoadPhase.READY,
        items = FakeData.videos + FakeData.blur.map { it.copy(capturedAt = it.capturedAt - 86_400_000L) },
    )

    @Test fun content() = compose.capture("library_phone") { LibraryContent(ready, LibraryActions()) }

    @Test fun selectedDark() = compose.capture("library_selected_phone_dark", dark = true) {
        LibraryContent(ready.copy(selection = setOf(1, 2, 51)), LibraryActions())
    }

    @Config(qualifiers = UNFOLDED)
    @Test fun unfolded() = compose.capture("library_unfolded") {
        LibraryContent(ready.copy(selection = setOf(1)), LibraryActions())
    }

    @Test fun loading() = compose.capture("library_loading_phone") { LibraryContent(LibraryUiState(), LibraryActions()) }

    @Test fun empty() = compose.capture("library_empty_phone") {
        LibraryContent(LibraryUiState(phase = LoadPhase.READY), LibraryActions())
    }

    @Test fun error() = compose.capture("library_error_phone") {
        LibraryContent(LibraryUiState(phase = LoadPhase.ERROR), LibraryActions())
    }
}
