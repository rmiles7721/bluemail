package io.github.rmiles7721.bluemail.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

/** Wraps any control so a long-press (or mouse hover) shows [label] above it. */
@Composable
fun WithTooltip(label: String, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        content = content,
    )
}

/** Icon button with a long-press label; the label is also its accessibility description. */
@Composable
fun TipIconButton(icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    WithTooltip(label) {
        IconButton(onClick = onClick, enabled = enabled) { Icon(icon, label) }
    }
}
