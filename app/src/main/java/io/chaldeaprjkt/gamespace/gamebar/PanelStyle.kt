/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.chaldeaprjkt.gamespace.gamebar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal object PanelStyle {
    private val OuterCorner = 20.dp
    private val InnerCorner = 6.dp

    val Padding = 12.dp
    val SectionGap = 8.dp
    val TileGap = 6.dp
    val JoinedGap = 2.dp

    val PanelShape = RoundedCornerShape(32.dp)
    val CardShape = RoundedCornerShape(OuterCorner)

    fun joinedShape(top: Boolean, bottom: Boolean, start: Boolean, end: Boolean) = RoundedCornerShape(
        topStart = if (top && start) OuterCorner else InnerCorner,
        topEnd = if (top && end) OuterCorner else InnerCorner,
        bottomEnd = if (bottom && end) OuterCorner else InnerCorner,
        bottomStart = if (bottom && start) OuterCorner else InnerCorner,
    )
}

@Composable
internal fun ConnectedChoiceRow(
    count: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    checkedContainerColor: Color,
    checkedContentColor: Color,
    modifier: Modifier = Modifier,
    minHeight: Dp = 40.dp,
    content: @Composable RowScope.(Int) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val colors = ToggleButtonDefaults.toggleButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = checkedContainerColor,
        checkedContentColor = checkedContentColor,
    )
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Row(
            modifier = modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            repeat(count) { index ->
                ToggleButton(
                    checked = index == selected,
                    onCheckedChange = {
                        if (index != selected) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(index)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = minHeight)
                        .semantics { role = Role.RadioButton },
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        count - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    colors = colors,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    content(index)
                }
            }
        }
    }
}

@Composable
internal fun PanelIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        FilledTonalIconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(),
            modifier = modifier.size(40.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            content = content,
        )
    }
}
