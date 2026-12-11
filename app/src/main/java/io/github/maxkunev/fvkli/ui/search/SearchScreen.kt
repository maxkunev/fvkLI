package io.github.maxkunev.fvkli.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.maxkunev.fvkli.models.Playlist
import io.github.maxkunev.fvkli.models.Track
import io.github.maxkunev.fvkli.ui.components.TrackItem
import io.github.maxkunev.fvkli.ui.library.playlist.PlaylistTile
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.items
private enum class SearchContentState {
    EMPTY,
    NO_RESULTS,
    RESULTS
}

private class SearchRenderCache {
    var playlists: List<Playlist> = emptyList()
    var tracks: List<Track> = emptyList()
    var notFoundQuery: String = ""
}

private class IndexedPlaylist(
    val playlist: Playlist,
    val nameLower: String
)

private class IndexedTrack(
    val track: Track,
    val titleLower: String,
    val artistLower: String,
    val haystackLower: String
)

@Composable
fun SearchScreen(
    visible: Boolean,
    tracks: List<Track>,
    playlists: List<Playlist>,
    tracksByPlaylist: Map<String, List<Track>>,
    currentTrackId: String?,
    playingPlaylistId: String?,
    isPlaying: Boolean,
    onTrackSelect: (Track) -> Unit,
    onPlaylistSelect: (Playlist) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = visible) { onClose() }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 20 },
        exit = fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { it / 24 },
        modifier = modifier.fillMaxSize()
    ) {
        val focusRequester = remember { FocusRequester() }
        val focusManager = LocalFocusManager.current
        var query by remember { mutableStateOf("") }

        LaunchedEffect(Unit) {
            runCatching { focusRequester.requestFocus() }
        }

        val playlistNamesById = remember(playlists) {
            playlists.associate { it.id to it.name }
        }

        val indexedPlaylists = remember(playlists) {
            playlists.map { pl -> IndexedPlaylist(pl, pl.name.lowercase()) }
        }
        val indexedTracks = remember(tracks) {
            tracks.map { tr ->
                val titleLower = tr.title.lowercase()
                val artistLower = tr.artist.lowercase()
                IndexedTrack(
                    track = tr,
                    titleLower = titleLower,
                    artistLower = artistLower,
                    haystackLower = "$titleLower $artistLower"
                )
            }
        }

        val trimmedQuery = query.trim()
        val joinedLower = remember(trimmedQuery) { trimmedQuery.lowercase() }
        val tokens = remember(joinedLower) {
            if (joinedLower.isEmpty()) emptyList()
            else joinedLower.split(Regex("\\s+")).filter { it.isNotEmpty() }
        }

        val matchingPlaylists = remember(tokens, joinedLower, indexedPlaylists) {
            if (tokens.isEmpty()) {
                emptyList()
            } else {
                indexedPlaylists
                    .filter { item -> tokens.all { token -> item.nameLower.contains(token) } }
                    .sortedByDescending { it.nameLower.startsWith(joinedLower) }
                    .map { it.playlist }
            }
        }

        val matchingTracks = remember(tokens, joinedLower, indexedTracks) {
            if (tokens.isEmpty()) {
                emptyList()
            } else {
                indexedTracks
                    .filter { item -> tokens.all { token -> item.haystackLower.contains(token) } }
                    .sortedWith(
                        compareByDescending<IndexedTrack> { it.titleLower.startsWith(joinedLower) }
                            .thenByDescending { it.artistLower.startsWith(joinedLower) }
                            .thenByDescending { it.track.createdAt }
                    )
                    .map { it.track }
            }
        }

        val contentState = when {
            tokens.isEmpty() -> SearchContentState.EMPTY
            matchingPlaylists.isEmpty() && matchingTracks.isEmpty() -> SearchContentState.NO_RESULTS
            else -> SearchContentState.RESULTS
        }

        val renderCache = remember { SearchRenderCache() }
        if (contentState == SearchContentState.RESULTS) {
            renderCache.playlists = matchingPlaylists
            renderCache.tracks = matchingTracks
        } else if (contentState == SearchContentState.NO_RESULTS) {
            renderCache.notFoundQuery = trimmedQuery
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(FvkColors.Background)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        focusManager.clearFocus()
                        onClose()
                    },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Close search",
                        tint = FvkColors.TextPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(FvkColors.SurfaceElevated)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = FvkColors.TextMuted,
                        modifier = Modifier.size(19.dp)
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Tracks, artists, playlists...",
                                color = FvkColors.TextMuted,
                                fontSize = 15.sp,
                                maxLines = 1
                            )
                        }

                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = FvkColors.TextPrimary,
                                fontSize = 15.sp
                            ),
                            cursorBrush = SolidColor(FvkColors.Accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { focusManager.clearFocus() }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                        )
                    }

                    AnimatedVisibility(
                        visible = query.isNotEmpty(),
                        enter = fadeIn(tween(150)) + scaleIn(tween(150), initialScale = 0.8f),
                        exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.8f)
                    ) {
                        IconButton(
                            onClick = { query = "" },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear query",
                                tint = FvkColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))
            }

            Spacer(modifier = Modifier.height(10.dp))

            AnimatedContent(
                targetState = contentState,
                transitionSpec = {
                    val enter = fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 28 }
                    val exit = fadeOut(tween(170, easing = FastOutSlowInEasing))
                    enter togetherWith exit
                },
                label = "searchContentState",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { state ->
                when (state) {
                    SearchContentState.EMPTY -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = FvkColors.TextMuted.copy(alpha = 0.45f),
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Search your library",
                                    color = FvkColors.TextSecondary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                val stats = buildString {
                                    append("${tracks.size} ${if (tracks.size == 1) "track" else "tracks"}")
                                    if (playlists.isNotEmpty()) {
                                        append(" · ${playlists.size} ${if (playlists.size == 1) "playlist" else "playlists"}")
                                    }
                                }
                                Text(
                                    text = stats,
                                    color = FvkColors.TextMuted,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    SearchContentState.NO_RESULTS -> {
                        val displayQuery = if (contentState == SearchContentState.NO_RESULTS) {
                            trimmedQuery
                        } else {
                            renderCache.notFoundQuery
                        }
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Nothing found for \"$displayQuery\"",
                                color = FvkColors.TextMuted,
                                fontSize = 14.sp
                            )
                        }
                    }

                    SearchContentState.RESULTS -> {
                        val displayPlaylists = if (contentState == SearchContentState.RESULTS) {
                            matchingPlaylists
                        } else {
                            renderCache.playlists
                        }
                        val displayTracks = if (contentState == SearchContentState.RESULTS) {
                            matchingTracks
                        } else {
                            renderCache.tracks
                        }

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (displayPlaylists.isNotEmpty()) {
                                item(key = "section_playlists") {
                                    Text(
                                        text = "Playlists",
                                        color = FvkColors.TextMuted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                            .animateItem(
                                                fadeInSpec = tween(240, easing = FastOutSlowInEasing),
                                                placementSpec = tween(280, easing = FastOutSlowInEasing),
                                                fadeOutSpec = tween(180, easing = FastOutSlowInEasing)
                                            )
                                    )
                                }

                                item(key = "playlists_row") {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.animateItem(
                                            fadeInSpec = tween(240, easing = FastOutSlowInEasing),
                                            placementSpec = tween(280, easing = FastOutSlowInEasing),
                                            fadeOutSpec = tween(180, easing = FastOutSlowInEasing)
                                        )
                                    ) {
                                        items(displayPlaylists, key = { it.id }) { playlist ->
                                            PlaylistTile(
                                                playlist = playlist,
                                                isCurrent = playlist.id == playingPlaylistId,
                                                isPlaying = isPlaying,
                                                playlistTracks = tracksByPlaylist[playlist.id].orEmpty(),
                                                isSelectionMode = false,
                                                isSelected = false,
                                                onClick = {
                                                    focusManager.clearFocus()
                                                    onPlaylistSelect(playlist)
                                                },
                                                onLongClick = {},
                                                modifier = Modifier
                                                    .width(106.dp)
                                                    .animateItem(
                                                        fadeInSpec = tween(240, easing = FastOutSlowInEasing),
                                                        placementSpec = tween(280, easing = FastOutSlowInEasing),
                                                        fadeOutSpec = tween(180, easing = FastOutSlowInEasing)
                                                    )
                                            )
                                        }
                                    }
                                }
                            }

                            if (displayTracks.isNotEmpty()) {
                                if (displayPlaylists.isNotEmpty()) {
                                    item(key = "section_tracks") {
                                        Text(
                                            text = "Tracks",
                                            color = FvkColors.TextMuted,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .padding(
                                                    start = 10.dp,
                                                    end = 10.dp,
                                                    top = 10.dp,
                                                    bottom = 2.dp
                                                )
                                                .animateItem(
                                                    fadeInSpec = tween(240, easing = FastOutSlowInEasing),
                                                    placementSpec = tween(280, easing = FastOutSlowInEasing),
                                                    fadeOutSpec = tween(180, easing = FastOutSlowInEasing)
                                                )
                                        )
                                    }
                                }

                                items(displayTracks, key = { it.id }) { track ->
                                    TrackItem(
                                        track = track,
                                        isCurrent = currentTrackId == track.id,
                                        isPlaying = isPlaying,
                                        playlistLabel = track.playlistId?.let { playlistNamesById[it] },
                                        onClick = {
                                            focusManager.clearFocus()
                                            onTrackSelect(track)
                                        },
                                        modifier = Modifier.animateItem(
                                            fadeInSpec = tween(260, easing = FastOutSlowInEasing),
                                            placementSpec = tween(300, easing = FastOutSlowInEasing),
                                            fadeOutSpec = tween(180, easing = FastOutSlowInEasing)
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}