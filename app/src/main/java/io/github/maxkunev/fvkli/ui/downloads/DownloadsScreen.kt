package io.github.maxkunev.fvkli.ui.downloads

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.maxkunev.fvkli.data.DownloadHistoryStorage
import io.github.maxkunev.fvkli.models.DownloadQueueState
import io.github.maxkunev.fvkli.models.DownloadTask
import io.github.maxkunev.fvkli.models.DownloadTaskKind
import io.github.maxkunev.fvkli.models.DownloadTaskStatus
import io.github.maxkunev.fvkli.ui.components.common.DarkDialog
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import androidx.compose.foundation.lazy.items

@Composable
fun DownloadsScreen(
    visible: Boolean,
    queueState: DownloadQueueState,
    onRetryTask: (String) -> Unit,
    onCancelOrRemoveTask: (String) -> Unit,
    onDismissCompletedTask: (String) -> Unit,
    onClearCompleted: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var taskPendingRemove by remember { mutableStateOf<DownloadTask?>(null) }

    val activeAndQueued = remember(queueState.tasks) {
        val running = queueState.tasks.filter { it.status == DownloadTaskStatus.RUNNING }
        val queued = queueState.tasks
            .filter { it.status == DownloadTaskStatus.QUEUED }
            .sortedBy { it.createdAt }
        running + queued
    }
    val failedTasks = remember(queueState.tasks) {
        queueState.tasks
            .filter { it.status == DownloadTaskStatus.FAILED }
            .sortedByDescending { it.updatedAt }
    }
    val completedTasks = remember(queueState.tasks) {
        queueState.tasks
            .filter { it.status == DownloadTaskStatus.COMPLETED }
            .sortedByDescending { it.updatedAt }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(
            initialOffsetX = { it },
            animationSpec = tween(260, easing = FastOutSlowInEasing)
        ) + fadeIn(tween(200)),
        exit = slideOutHorizontally(
            targetOffsetX = { it },
            animationSpec = tween(220, easing = FastOutSlowInEasing)
        ) + fadeOut(tween(180))
    ) {
        BackHandler(enabled = visible, onBack = onClose)

        Surface(
            color = FvkColors.Background,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                DownloadsTopBar(
                    totalCount = queueState.tasks.size,
                    hasCompleted = completedTasks.isNotEmpty(),
                    onClearCompleted = onClearCompleted,
                    onBack = onClose
                )

                if (queueState.tasks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                tint = FvkColors.TextHint,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "No downloads yet",
                                color = FvkColors.TextSecondary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = 6.dp,
                            bottom = 24.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (activeAndQueued.isNotEmpty()) {
                            item(key = "header_queue") {
                                SectionHeader("Queue (${activeAndQueued.size})")
                            }
                            items(activeAndQueued, key = { it.id }) { task ->
                                Box(modifier = Modifier.animateItem()) {
                                    ActiveOrQueuedTaskCard(
                                        task = task,
                                        onCancelClick = { taskPendingRemove = task }
                                    )
                                }
                            }
                        }

                        if (failedTasks.isNotEmpty()) {
                            item(key = "header_failed") {
                                SectionHeader(
                                    text = "Failed (${failedTasks.size})",
                                    color = FvkColors.DangerSoft
                                )
                            }
                            items(failedTasks, key = { it.id }) { task ->
                                Box(modifier = Modifier.animateItem()) {
                                    FailedTaskCard(
                                        task = task,
                                        onRetryClick = { onRetryTask(task.id) },
                                        onRemoveClick = { taskPendingRemove = task },
                                        onCopyError = {
                                            copyErrorToClipboard(context, task)
                                        }
                                    )
                                }
                            }
                        }

                        if (completedTasks.isNotEmpty()) {
                            item(key = "header_completed") {
                                SectionHeader("Completed (${completedTasks.size})")
                            }
                            items(completedTasks, key = { it.id }) { task ->
                                Box(modifier = Modifier.animateItem()) {
                                    SwipeableCompletedTaskCard(
                                        task = task,
                                        onDismiss = { onDismissCompletedTask(task.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    taskPendingRemove?.let { task ->
        val (title, body, confirmText) = when (task.status) {
            DownloadTaskStatus.RUNNING -> Triple(
                "Cancel download?",
                "Stop downloading \"${task.title}\"? Any already saved tracks will remain in your library.",
                "Stop"
            )
            DownloadTaskStatus.QUEUED -> Triple(
                "Cancel queued download?",
                "Remove \"${task.title}\" from the download queue?",
                "Remove"
            )
            else -> Triple(
                "Remove failed download?",
                "Remove \"${task.title}\" from the list?",
                "Remove"
            )
        }

        DarkDialog(
            onDismissRequest = { taskPendingRemove = null },
            title = title,
            confirmText = confirmText,
            confirmColor = FvkColors.Danger,
            onConfirm = {
                taskPendingRemove = null
                onCancelOrRemoveTask(task.id)
            }
        ) {
            Text(text = body)
        }
    }
}

@Composable
private fun DownloadsTopBar(
    totalCount: Int,
    hasCompleted: Boolean,
    onClearCompleted: () -> Unit,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(44.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                tint = FvkColors.TextPrimary
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
        ) {
            Text(
                text = "Downloads",
                color = FvkColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (totalCount > 0) {
                Text(
                    text = "$totalCount/${DownloadHistoryStorage.MAX_ITEMS}",
                    color = FvkColors.TextMuted,
                    fontSize = 11.sp
                )
            }
        }

        if (hasCompleted) {
            TextButton(onClick = onClearCompleted) {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = null,
                    tint = FvkColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Clear",
                    color = FvkColors.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(
    text: String,
    color: Color = FvkColors.TextMuted
) {
    Text(
        text = text,
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
    )
}

@Composable
private fun ActiveOrQueuedTaskCard(
    task: DownloadTask,
    onCancelClick: () -> Unit
) {
    val isRunning = task.status == DownloadTaskStatus.RUNNING

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isRunning) FvkColors.SurfaceElevated else FvkColors.SurfaceCard,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            if (isRunning) FvkColors.Accent.copy(alpha = 0.16f)
                            else FvkColors.Surface
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            task.kind == DownloadTaskKind.JSON_IMPORT -> Icons.Rounded.Description
                            isRunning -> Icons.Rounded.Download
                            else -> Icons.Rounded.Schedule
                        },
                        contentDescription = null,
                        tint = if (isRunning) FvkColors.Accent else FvkColors.TextMuted,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        color = FvkColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val subtitle = buildString {
                            append(task.statusText.ifBlank { if (isRunning) "Downloading..." else "Queued" })
                            if (!task.targetPlaylistName.isNullOrBlank()) {
                                append(" • ${task.targetPlaylistName}")
                            }
                        }
                        Text(
                            text = subtitle,
                            color = FvkColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isRunning && task.progress != null) {
                            Text(
                                text = "${(task.progress * 100).toInt()}%",
                                color = FvkColors.Accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onCancelClick,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cancel",
                        tint = FvkColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (isRunning) {
                Spacer(modifier = Modifier.height(10.dp))
                val progressModifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))

                if (task.progress == null) {
                    LinearProgressIndicator(
                        color = FvkColors.Accent,
                        trackColor = Color.White.copy(alpha = 0.12f),
                        modifier = progressModifier
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { task.progress.coerceIn(0f, 1f) },
                        color = FvkColors.Accent,
                        trackColor = Color.White.copy(alpha = 0.12f),
                        modifier = progressModifier
                    )
                }
            }
        }
    }
}

@Composable
private fun FailedTaskCard(
    task: DownloadTask,
    onRetryClick: () -> Unit,
    onRemoveClick: () -> Unit,
    onCopyError: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = FvkColors.SurfaceCard,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, FvkColors.Danger.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onRetryClick,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Retry download",
                    tint = FvkColors.Accent,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
            ) {
                Text(
                    text = task.title,
                    color = FvkColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (task.statusText.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = task.statusText,
                        color = FvkColors.DangerSoft,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                val code = task.errorCode ?: "ERR_UNKNOWN"
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(FvkColors.Danger.copy(alpha = 0.16f))
                        .clickable(onClick = onCopyError)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = code,
                        color = FvkColors.DangerSoft,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy error details",
                        tint = FvkColors.DangerSoft,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }

            IconButton(
                onClick = onRemoveClick,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Remove failed item",
                    tint = FvkColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableCompletedTaskCard(
    task: DownloadTask,
    onDismiss: () -> Unit
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart || value == SwipeToDismissBoxValue.StartToEnd) {
                onDismiss()
                true
            } else {
                false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            val alignment = when (dismissState.dismissDirection) {
                SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                else -> Alignment.CenterEnd
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(FvkColors.SurfaceElevated)
                    .padding(horizontal = 20.dp),
                contentAlignment = alignment
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Dismiss",
                    tint = FvkColors.TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        },
        content = {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = FvkColors.SurfaceCard,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = FvkColors.Accent.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp)
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = task.title,
                            color = FvkColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (task.statusText.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = buildString {
                                    append(task.statusText)
                                    if (!task.targetPlaylistName.isNullOrBlank()) {
                                        append(" • ${task.targetPlaylistName}")
                                    }
                                },
                                color = FvkColors.TextMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    )
}

private fun copyErrorToClipboard(context: Context, task: DownloadTask) {
    val code = task.errorCode ?: "ERR_UNKNOWN"
    val fullText = task.errorDetails?.takeIf { it.isNotBlank() }
        ?: "Code: $code\nSource: ${task.sourceUrl.ifBlank { task.title }}\nStatus: ${task.statusText}"

    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("fvkLI Error $code", fullText))
    Toast.makeText(context, "Error copied ($code)", Toast.LENGTH_SHORT).show()
}