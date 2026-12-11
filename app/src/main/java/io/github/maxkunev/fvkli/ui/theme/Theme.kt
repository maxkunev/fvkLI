package io.github.maxkunev.fvkli.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val FvkDarkColorScheme = darkColorScheme(
    primary = FvkColors.Accent,
    onPrimary = Color.Black,
    background = FvkColors.Background,
    onBackground = FvkColors.TextPrimary,
    surface = FvkColors.Surface,
    onSurface = FvkColors.TextPrimary,
    surfaceVariant = FvkColors.SurfaceElevated,
    onSurfaceVariant = FvkColors.TextSecondary,
    error = FvkColors.Danger,
    onError = Color.White
)

@Composable
fun FvkLITheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = FvkDarkColorScheme,
        typography = Typography,
        content = content
    )
}

@Composable
fun fvkOutlinedTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = FvkColors.TextPrimary,
    unfocusedTextColor = FvkColors.TextPrimary,
    disabledTextColor = FvkColors.TextPrimary.copy(alpha = 0.5f),
    errorTextColor = FvkColors.TextPrimary,
    cursorColor = FvkColors.Accent,
    errorCursorColor = FvkColors.Danger,
    focusedBorderColor = FvkColors.Accent,
    unfocusedBorderColor = FvkColors.FieldBorderUnfocused,
    disabledBorderColor = FvkColors.FieldBorderDisabled,
    errorBorderColor = FvkColors.Danger,
    focusedLabelColor = FvkColors.Accent,
    unfocusedLabelColor = FvkColors.TextSecondary,
    errorLabelColor = FvkColors.Danger
)