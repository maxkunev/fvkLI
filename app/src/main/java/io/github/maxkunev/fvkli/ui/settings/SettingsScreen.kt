package io.github.maxkunev.fvkli.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.maxkunev.fvkli.core.util.FileUtils
import io.github.maxkunev.fvkli.data.LibraryBackupManager
import io.github.maxkunev.fvkli.models.Playlist
import io.github.maxkunev.fvkli.models.Track
import io.github.maxkunev.fvkli.ui.components.ExportLibraryDialog
import io.github.maxkunev.fvkli.ui.components.ImportLibraryDialog
import io.github.maxkunev.fvkli.ui.components.common.DarkDialog
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.rounded.SwipeLeft
import androidx.compose.foundation.layout.Arrangement
import io.github.maxkunev.fvkli.models.TrackSwipeAction
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Waves
import io.github.maxkunev.fvkli.models.TrackTransitionMode
import androidx.compose.material.icons.rounded.Hearing
import io.github.maxkunev.fvkli.player.ProximityEarController
import androidx.compose.runtime.remember
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.compose.material.icons.rounded.Update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    visible: Boolean,
    tracks: List<Track>,
    playlists: List<Playlist>,
    onImportStarted: () -> Unit,
    onClose: () -> Unit,
    viewModel: SettingsViewModel = viewModel()
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val uiState by viewModel.uiState.collectAsState()

    val exportFileSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        viewModel.onExportFileDestinationSelected(uri)
    }

    val importFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        viewModel.onImportFileSelected(uri, playlists, tracks)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(visible) {
        viewModel.onScreenVisibilityChanged(visible)
    }

    LaunchedEffect(visible, tracks) {
        if (visible) {
            viewModel.refreshLibrarySize(tracks)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is SettingsEvent.ShowToast -> {
                    Toast.makeText(
                        context,
                        event.message,
                        if (event.isLong) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
                    ).show()
                }
                is SettingsEvent.LaunchExportFileSaver -> {
                    exportFileSaver.launch(event.suggestedFileName)
                }
                is SettingsEvent.ShareBackupJson -> {
                    launch {
                        val ok = LibraryBackupManager.shareBackupJson(context, event.jsonContent)
                        if (!ok) {
                            Toast.makeText(context, "Failed to share backup", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                SettingsEvent.ImportStarted -> onImportStarted()
            }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(
            initialOffsetX = { it },
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(durationMillis = 200)),
        exit = slideOutHorizontally(
            targetOffsetX = { it },
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
        ) + fadeOut(animationSpec = tween(durationMillis = 180))
    ) {
        BackHandler(
            enabled = uiState.activeLegalDoc == null &&
                    uiState.exportPreview == null &&
                    uiState.importPreview == null,
            onBack = onClose
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(FvkColors.Background)
                .systemBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = FvkColors.TextPrimary,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Settings",
                        color = FvkColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.size(48.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                SettingsSectionTitle("Storage")
                SettingsCard {
                    SettingsRow(
                        icon = Icons.Rounded.Storage,
                        title = "Downloaded library",
                        subtitle = "${tracks.size} tracks on device",
                        trailingText = FileUtils.formatBytes(uiState.libraryBytes),
                        showChevron = false,
                        onClick = null
                    )
                    HorizontalDivider(color = FvkColors.Divider)
                    SettingsRow(
                        icon = Icons.Rounded.CleaningServices,
                        title = "Clear temporary cache",
                        subtitle = "Remove shared copies and temp files",
                        trailingText = FileUtils.formatBytes(uiState.cacheBytes),
                        showChevron = false,
                        onClick = viewModel::clearCache
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                SettingsSectionTitle("Backup")
                SettingsCard {
                    SettingsRow(
                        icon = Icons.Rounded.Upload,
                        title = "Export library (JSON)",
                        subtitle = "Save or share playlists and track links",
                        onClick = { viewModel.openExportDialog(playlists, tracks) }
                    )
                    HorizontalDivider(color = FvkColors.Divider)
                    SettingsRow(
                        icon = Icons.Rounded.Download,
                        title = "Import library (JSON)",
                        subtitle = "Restore playlists and tracks from a file",
                        onClick = {
                            if (viewModel.canStartImport()) {
                                importFilePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                SettingsSectionTitle("Audio")
                SettingsCard {
                    SettingsSwitchRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = "Smart normalization",
                        subtitle = "Keep all tracks at a consistent volume",
                        checked = uiState.smartNormalization,
                        onCheckedChange = viewModel::setSmartNormalization
                    )
                    HorizontalDivider(color = FvkColors.Divider)
                    SettingsRow(
                        icon = Icons.Rounded.Waves,
                        title = "Track transitions",
                        subtitle = uiState.trackTransitionMode.label,
                        onClick = viewModel::openTransitionDialog
                    )
                    val hasProximitySensor = remember { ProximityEarController.isSensorAvailable(context) }
                    if (hasProximitySensor) {
                        HorizontalDivider(color = FvkColors.Divider)
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Hearing,
                            title = "Ear speaker mode",
                            subtitle = "Play through the earpiece when held to your ear",
                            checked = uiState.earpieceProximityEnabled,
                            onCheckedChange = viewModel::setEarpieceProximityEnabled
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                SettingsSectionTitle("Player")
                SettingsCard {
                    SettingsSwitchRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "Ambient beat glow",
                        subtitle = "Soft color glow behind cover art pulsing to the beat",
                        checked = uiState.beatGlowEnabled,
                        onCheckedChange = viewModel::setBeatGlowEnabled
                    )
                    HorizontalDivider(color = FvkColors.Divider)
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Equalizer,
                        title = "Cover visualizer",
                        subtitle = "Minimalist audio wave on the cover",
                        checked = uiState.coverVisualizerEnabled,
                        onCheckedChange = viewModel::setCoverVisualizerEnabled
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                SettingsSectionTitle("Gestures")
                SettingsCard {
                    SettingsRow(
                        icon = Icons.Rounded.SwipeLeft,
                        title = "Left swipe",
                        subtitle = uiState.trackSwipeAction.label,
                        onClick = viewModel::openSwipeActionDialog
                    )
                    HorizontalDivider(color = FvkColors.Divider)
                    SettingsSwitchRow(
                        icon = Icons.Rounded.SwapVert,
                        title = "Vertical cover swipe",
                        subtitle = "Swipe cover up/down to switch tracks",
                        checked = uiState.verticalCoverSwipe,
                        onCheckedChange = viewModel::setVerticalCoverSwipe
                    )
                    HorizontalDivider(color = FvkColors.Divider)
                    SettingsSwitchRow(
                        icon = Icons.Rounded.SwapHoriz,
                        title = "Right-handed layout",
                        subtitle = "All tracks button on the right",
                        checked = uiState.isRightHandedLayout,
                        onCheckedChange = viewModel::setRightHandedLayout
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                SettingsSectionTitle("Legal")
                SettingsCard {
                    SettingsRow(
                        icon = Icons.Rounded.PrivacyTip,
                        title = "Privacy Policy",
                        onClick = { viewModel.openLegalDoc(LegalDoc.PRIVACY) }
                    )
                    HorizontalDivider(color = FvkColors.Divider)
                    SettingsRow(
                        icon = Icons.Rounded.Description,
                        title = "Terms of Use",
                        onClick = { viewModel.openLegalDoc(LegalDoc.TERMS) }
                    )
                    HorizontalDivider(color = FvkColors.Divider)
                    SettingsRow(
                        icon = Icons.Rounded.Gavel,
                        title = "Open Source Licenses",
                        onClick = { viewModel.openLegalDoc(LegalDoc.LICENSES) }
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                SettingsSectionTitle("Support")
                SettingsCard {
                    val ytDlpSubtitle = when {
                        uiState.isUpdatingYtDlp -> "Checking for updates..."
                        uiState.lastYtDlpUpdateMs > 0L -> {
                            val formatted = remember(uiState.lastYtDlpUpdateMs) {
                                SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())
                                    .format(Date(uiState.lastYtDlpUpdateMs))
                            }
                            "Last checked: $formatted"
                        }
                        else -> "Keep YouTube & TikTok extractor up to date"
                    }
                    SettingsRow(
                        icon = Icons.Rounded.Update,
                        title = "Update yt-dlp",
                        subtitle = ytDlpSubtitle,
                        showChevron = false,
                        onClick = if (uiState.isUpdatingYtDlp) null else viewModel::updateYtDlp
                    )
                    HorizontalDivider(color = FvkColors.Divider)
                    SettingsRow(
                        icon = Icons.Rounded.Code,
                        title = "Source Code",
                        subtitle = "github.com/maxkunev/fvkLI",
                        trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                        onClick = { openUrl(context, "https://github.com/maxkunev/fvkLI") }
                    )
                    HorizontalDivider(color = FvkColors.Divider)
                    SettingsRow(
                        icon = Icons.Rounded.BugReport,
                        title = "Report a Bug",
                        subtitle = "Open an issue on GitHub",
                        trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                        onClick = { openUrl(context, "https://github.com/maxkunev/fvkLI/issues") }
                    )
                    HorizontalDivider(color = FvkColors.Divider)
                    SettingsRow(
                        icon = Icons.Rounded.ContentCopy,
                        title = "Copy Device Info",
                        subtitle = "Useful when reporting an issue",
                        showChevron = false,
                        onClick = {
                            val info = "fvkLI ${uiState.appVersion} • Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) • ${Build.MANUFACTURER} ${Build.MODEL}"
                            clipboardManager.setText(AnnotatedString(info))
                            Toast.makeText(context, "Device info copied", Toast.LENGTH_SHORT).show()
                        }
                    )
                }

                Spacer(modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.height(28.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "fvkLI • ${uiState.appVersion}",
                        color = FvkColors.TextPrimary.copy(alpha = 0.45f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }

    uiState.activeLegalDoc?.let { doc ->
        DarkDialog(
            onDismissRequest = { viewModel.openLegalDoc(null) },
            title = doc.title,
            confirmText = "Close",
            dismissText = null,
            onConfirm = { viewModel.openLegalDoc(null) }
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = doc.body,
                    color = FvkColors.TextBody,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            }
        }
    }

    if (uiState.showSwipeActionDialog) {
        TrackSwipeActionDialog(
            selected = uiState.trackSwipeAction,
            onDismiss = viewModel::dismissSwipeActionDialog,
            onSelect = viewModel::selectTrackSwipeAction
        )
    }
    if (uiState.showTransitionDialog) {
        TrackTransitionDialog(
            selected = uiState.trackTransitionMode,
            onDismiss = viewModel::dismissTransitionDialog,
            onSelect = viewModel::selectTrackTransitionMode
        )
    }

    uiState.exportPreview?.let { preview ->
        ExportLibraryDialog(
            preview = preview,
            onDismiss = viewModel::dismissExportDialog,
            onSaveToFile = viewModel::saveExportToFile,
            onShare = viewModel::shareExport
        )
    }

    uiState.importPreview?.let { preview ->
        ImportLibraryDialog(
            preview = preview,
            existingPlaylists = playlists,
            onDismiss = viewModel::dismissImportDialog,
            onConfirm = { selectedPlaylistNames, includeStandalone, structureMode ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                viewModel.confirmImport(selectedPlaylistNames, includeStandalone, structureMode)
            }
        )
    }
}

@Composable
private fun SettingsSectionTitle(text: String) {
    Text(
        text = text,
        color = FvkColors.Accent,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
    )
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = FvkColors.Surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(content = content)
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    trailingText: String? = null,
    trailingIcon: ImageVector? = null,
    showChevron: Boolean = true,
    onClick: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = FvkColors.TextPrimary.copy(alpha = 0.85f),
            modifier = Modifier.size(22.dp)
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = FvkColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = FvkColors.TextMuted,
                    fontSize = 12.sp
                )
            }
        }

        if (trailingText != null) {
            Text(
                text = trailingText,
                color = FvkColors.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        } else if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = FvkColors.TextSubtle,
                modifier = Modifier.size(18.dp)
            )
        } else if (showChevron) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = FvkColors.TextSubtle,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = FvkColors.TextPrimary.copy(alpha = 0.85f),
            modifier = Modifier.size(22.dp)
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = FvkColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = FvkColors.TextMuted,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = FvkColors.Accent,
                uncheckedThumbColor = FvkColors.TextSecondary,
                uncheckedTrackColor = FvkColors.SurfaceElevated,
                uncheckedBorderColor = Color.White.copy(alpha = 0.16f)
            )
        )
    }
}
private fun openUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "No browser found", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun TrackSwipeActionDialog(
    selected: TrackSwipeAction,
    onDismiss: () -> Unit,
    onSelect: (TrackSwipeAction) -> Unit
) {
    DarkDialog(
        onDismissRequest = onDismiss,
        title = "Track swipe left",
        confirmText = "Close",
        confirmColor = FvkColors.TextSecondary,
        dismissText = null,
        cornerRadius = 20.dp,
        onConfirm = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TrackSwipeAction.entries.forEach { action ->
                val isSelected = action == selected
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) FvkColors.SurfaceSelected else FvkColors.SurfaceElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(action) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = action.label,
                                color = if (isSelected) FvkColors.Accent else FvkColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = action.description,
                                color = FvkColors.TextMuted,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) FvkColors.Accent else Color.Transparent)
                                .border(
                                    width = 1.5.dp,
                                    color = if (isSelected) FvkColors.Accent else Color.White.copy(alpha = 0.45f),
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackTransitionDialog(
    selected: TrackTransitionMode,
    onDismiss: () -> Unit,
    onSelect: (TrackTransitionMode) -> Unit
) {
    DarkDialog(
        onDismissRequest = onDismiss,
        title = "Track transitions",
        confirmText = "Close",
        confirmColor = FvkColors.TextSecondary,
        dismissText = null,
        cornerRadius = 20.dp,
        onConfirm = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TrackTransitionMode.entries.forEach { mode ->
                val isSelected = mode == selected
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) FvkColors.SurfaceSelected else FvkColors.SurfaceElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(mode) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.label,
                                color = if (isSelected) FvkColors.Accent else FvkColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = mode.description,
                                color = FvkColors.TextMuted,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) FvkColors.Accent else Color.Transparent)
                                .border(
                                    width = 1.5.dp,
                                    color = if (isSelected) FvkColors.Accent else Color.White.copy(alpha = 0.45f),
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}