package com.leepy0.photocull.ui.review

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.leepy0.photocull.ui.PHONE
import com.leepy0.photocull.ui.UNFOLDED
import com.leepy0.photocull.ui.capture
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE)
class GroupScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val group = FakeData.groups.first()

    private fun content(currentId: Long = group.bestId, selection: Set<Long> = group.defaultSelection()) =
        GroupUiState.Content(group = group, selection = selection, currentId = currentId)

    @Test fun groupOnBest() = compose.capture("group_phone") {
        GroupContent(content(), GroupActions())
    }

    @Test fun groupOnBlurryFrameDark() = compose.capture("group_phone_dark", dark = true) {
        GroupContent(content(currentId = 102), GroupActions())
    }

    @Test fun groupNothingSelected() = compose.capture("group_keep_all_phone") {
        GroupContent(content(selection = emptySet()), GroupActions())
    }

    @Test fun groupWithMoreToGo() = compose.capture("group_next_phone") {
        GroupContent(content().copy(otherGroups = 7), GroupActions())
    }

    @Test fun groupMissing() = compose.capture("group_missing_phone") {
        GroupContent(GroupUiState.Missing, GroupActions())
    }

    @Config(qualifiers = UNFOLDED)
    @Test fun groupUnfolded() = compose.capture("group_unfolded") {
        GroupContent(content(currentId = 103), GroupActions())
    }

    @Config(qualifiers = UNFOLDED)
    @Test fun groupUnfoldedDark() = compose.capture("group_unfolded_dark", dark = true) {
        GroupContent(content(), GroupActions())
    }

    /** 펼친 화면 오른쪽 칸 + 큰 글꼴: 버튼 글자가 여러 줄로 꺾이지 않아야 한다 */
    @Config(qualifiers = UNFOLDED, fontScale = 1.3f)
    @Test fun groupUnfoldedLargeFont() = compose.capture("group_unfolded_large_font") {
        GroupContent(content(), GroupActions())
    }

    @Config(fontScale = 1.3f)
    @Test fun groupPhoneLargeFont() = compose.capture("group_phone_large_font") {
        GroupContent(content(currentId = 103), GroupActions())
    }

    /** 실행 취소 스낵바가 떠 있어도 필름스트립과 버튼을 가리지 않아야 한다 */
    @Test fun groupWithSnackbar() = compose.capture("group_snackbar_phone") {
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(Unit) { snackbar.showSnackbar("3장 휴지통으로 이동", "실행 취소", withDismissAction = true, duration = SnackbarDuration.Indefinite) }
        GroupContent(content(), GroupActions(), snackbarHostState = snackbar)
    }
}
