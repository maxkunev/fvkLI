package io.github.maxkunev.fvkli.ui.components.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.maxkunev.fvkli.ui.theme.FvkColors

@Composable
fun DarkDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirmText: String,
    onConfirm: () -> Unit,
    confirmColor: Color = FvkColors.Accent,
    confirmEnabled: Boolean = true,
    secondaryConfirmText: String? = null,
    onSecondaryConfirm: (() -> Unit)? = null,
    secondaryConfirmColor: Color = FvkColors.TextPrimary,
    secondaryConfirmEnabled: Boolean = confirmEnabled,
    dismissText: String? = "Cancel",
    dismissColor: Color = FvkColors.TextSecondary,
    onDismissButtonClick: (() -> Unit)? = null,
    cornerRadius: Dp = 16.dp,
    titleTrailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        containerColor = FvkColors.Surface,
        titleContentColor = FvkColors.TextPrimary,
        textContentColor = FvkColors.TextSecondary,
        shape = RoundedCornerShape(cornerRadius),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                titleTrailing?.invoke()
            }
        },
        text = content,
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (secondaryConfirmText != null && onSecondaryConfirm != null) {
                    TextButton(
                        onClick = onSecondaryConfirm,
                        enabled = secondaryConfirmEnabled
                    ) {
                        Text(
                            text = secondaryConfirmText,
                            color = if (secondaryConfirmEnabled) secondaryConfirmColor else FvkColors.TextDisabled,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                TextButton(onClick = onConfirm, enabled = confirmEnabled) {
                    Text(
                        text = confirmText,
                        color = if (confirmEnabled) confirmColor else FvkColors.TextDisabled,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        dismissButton = {
            if (dismissText != null) {
                TextButton(onClick = onDismissButtonClick ?: onDismissRequest) {
                    Text(dismissText, color = dismissColor)
                }
            }
        }
    )
}