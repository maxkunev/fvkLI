package io.github.maxkunev.fvkli.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.maxkunev.fvkli.models.Playlist
import io.github.maxkunev.fvkli.ui.library.playlist.PlaylistDestinationSelector
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import io.github.maxkunev.fvkli.ui.theme.fvkOutlinedTextFieldColors

@Composable
fun AddLinkDialog(
    url: String,
    onUrlChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onDownloadClick: () -> Unit,
    playlists: List<Playlist> = emptyList(),
    selectedPlaylistId: String? = null,
    isCreatingNewPlaylist: Boolean = false,
    newPlaylistName: String = "",
    onSelectPlaylistId: (String?) -> Unit = {},
    onSelectCreateNewPlaylist: () -> Unit = {},
    onNewPlaylistNameChange: (String) -> Unit = {}
) {
    val clipboardManager = LocalClipboardManager.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = FvkColors.Surface,
            shadowElevation = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                Text(
                    text = "Add from link",
                    color = FvkColors.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = url,
                    onValueChange = onUrlChange,
                    placeholder = {
                        Text(
                            text = "YouTube, TikTok or SoundCloud link",
                            color = FvkColors.TextHint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    trailingIcon = {
                        if (url.isNotEmpty()) {
                            IconButton(onClick = { onUrlChange("") }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear",
                                    tint = FvkColors.TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    clipboardManager.getText()?.text?.trim()?.let { pasted ->
                                        if (pasted.isNotEmpty()) onUrlChange(pasted)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentPaste,
                                    contentDescription = "Paste",
                                    tint = FvkColors.TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = fvkOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                PlaylistDestinationSelector(
                    playlists = playlists,
                    selectedPlaylistId = selectedPlaylistId,
                    enabled = true,
                    allowCreateNew = true,
                    isCreatingNew = isCreatingNewPlaylist,
                    newPlaylistName = newPlaylistName,
                    onSelect = onSelectPlaylistId,
                    onSelectCreateNew = onSelectCreateNewPlaylist,
                    onNewPlaylistNameChange = onNewPlaylistNameChange
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = "Cancel",
                            color = FvkColors.TextSecondary
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    val downloadEnabled = url.isNotBlank() &&
                            (!isCreatingNewPlaylist || newPlaylistName.isNotBlank())
                    TextButton(
                        onClick = onDownloadClick,
                        enabled = downloadEnabled
                    ) {
                        Text(
                            text = "Download",
                            color = if (downloadEnabled) FvkColors.Accent else Color.Gray,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}