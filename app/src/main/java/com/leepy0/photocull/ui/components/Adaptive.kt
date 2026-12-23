package com.leepy0.photocull.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.leepy0.photocull.ui.theme.Spacing

private const val LARGE_FONT_SCALE = 1.3f
private const val COMPACT_HEIGHT_DP = 480

/** 글자를 크게 쓰는 설정(1.3배 이상): 한 줄 고정 배치 대신 줄을 나누는 배치를 쓴다 */
@Composable
fun isLargeFont(): Boolean = LocalDensity.current.fontScale >= LARGE_FONT_SCALE

/** 가로로 돌린 접힌 폰처럼 높이가 낮은 화면: 위아래 고정 영역을 줄이고 상하 2단 정보를 두지 않는다 */
@Composable
fun isCompactHeight(): Boolean = LocalConfiguration.current.screenHeightDp < COMPACT_HEIGHT_DP

/** 보조 버튼(외곽선). 기본 외곽선 버튼은 글자가 회색이라 꺼진 것처럼 보여 강조 색 글자를 쓴다. */
@Composable
fun SecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
        content = content,
    )
}

/**
 * 몇 개 중 하나 고르기. 평소에는 iOS식 세그먼트, 글자를 크게 쓰면 낱말이 잘리지 않게 줄을 바꾸는 칩으로 그린다.
 * [showCheck] = false: 폭이 좁은 자리. 체크 대신 굵은 글자로 고른 것을 표시한다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> SegmentedChoice(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    showCheck: Boolean = true,
) {
    if (isLargeFont()) {
        FlowRow(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(label(option)) },
                    leadingIcon = if (option == selected) {
                        { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    } else {
                        null
                    },
                    modifier = Modifier.semantics { role = Role.RadioButton },
                )
            }
        }
        return
    }
    SingleChoiceSegmentedButtonRow(modifier) {
        options.forEachIndexed { index, option ->
            val isSelected = option == selected
            SegmentedButton(
                selected = isSelected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                icon = { if (showCheck) SegmentedButtonDefaults.Icon(isSelected) },
                label = {
                    Text(label(option), fontWeight = if (isSelected && !showCheck) FontWeight.SemiBold else null, maxLines = 1)
                },
            )
        }
    }
}
