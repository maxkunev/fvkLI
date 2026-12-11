package io.github.maxkunev.fvkli.data

import android.content.Context
import io.github.maxkunev.fvkli.models.SortOption
import io.github.maxkunev.fvkli.models.TrackSwipeAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import io.github.maxkunev.fvkli.models.TrackTransitionMode

class UserPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    var isRoomMigrated: Boolean
        get() = prefs.getBoolean(KEY_ROOM_MIGRATED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_ROOM_MIGRATED, value).commit()
        }

    var lastYtDlpUpdateMs: Long
        get() = prefs.getLong(KEY_LAST_YTDLP_UPDATE_MS, 0L).coerceAtLeast(0L)
        set(value) = prefs.edit().putLong(KEY_LAST_YTDLP_UPDATE_MS, value.coerceAtLeast(0L)).apply()
    var isGridView: Boolean
        get() = prefs.getBoolean(KEY_IS_GRID_VIEW, false)
        set(value) = prefs.edit().putBoolean(KEY_IS_GRID_VIEW, value).apply()

    var sortOption: SortOption
        get() = runCatching {
            SortOption.valueOf(
                prefs.getString(KEY_SORT_OPTION, SortOption.DATE.name) ?: SortOption.DATE.name
            )
        }.getOrDefault(SortOption.DATE)
        set(value) = prefs.edit().putString(KEY_SORT_OPTION, value.name).apply()

    var sortAscending: Boolean
        get() = prefs.getBoolean(KEY_SORT_ASCENDING, false)
        set(value) = prefs.edit().putBoolean(KEY_SORT_ASCENDING, value).apply()

    var trackSwipeAction: TrackSwipeAction
        get() = runCatching {
            TrackSwipeAction.valueOf(
                prefs.getString(KEY_TRACK_SWIPE_ACTION, TrackSwipeAction.NONE.name)
                    ?: TrackSwipeAction.NONE.name
            )
        }.getOrDefault(TrackSwipeAction.NONE)
        set(value) {
            prefs.edit().putString(KEY_TRACK_SWIPE_ACTION, value.name).apply()
            _trackSwipeActionFlow.value = value
        }

    var verticalCoverSwipe: Boolean
        get() = prefs.getBoolean(KEY_VERTICAL_COVER_SWIPE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_VERTICAL_COVER_SWIPE, value).apply()
            _verticalCoverSwipeFlow.value = value
        }

    var smartNormalization: Boolean
        get() = prefs.getBoolean(KEY_SMART_NORMALIZATION, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SMART_NORMALIZATION, value).apply()
            _smartNormalizationFlow.value = value
        }

    var trackTransitionMode: TrackTransitionMode
        get() = runCatching {
            TrackTransitionMode.valueOf(
                prefs.getString(KEY_TRACK_TRANSITION_MODE, TrackTransitionMode.OFF.name)
                    ?: TrackTransitionMode.OFF.name
            )
        }.getOrDefault(TrackTransitionMode.OFF)
        set(value) {
            prefs.edit().putString(KEY_TRACK_TRANSITION_MODE, value.name).apply()
            _trackTransitionModeFlow.value = value
        }
    var beatGlowEnabled: Boolean
        get() = prefs.getBoolean(KEY_BEAT_GLOW_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_BEAT_GLOW_ENABLED, value).apply()
            _beatGlowEnabledFlow.value = value
        }

    var coverVisualizerEnabled: Boolean
        get() = prefs.getBoolean(KEY_COVER_VISUALIZER_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_COVER_VISUALIZER_ENABLED, value).apply()
            _coverVisualizerEnabledFlow.value = value
        }

    var isRightHandedLayout: Boolean
        get() = prefs.getBoolean(KEY_IS_RIGHT_HANDED_LAYOUT, true)
        set(value) {
            prefs.edit().putBoolean(KEY_IS_RIGHT_HANDED_LAYOUT, value).apply()
            _isRightHandedLayoutFlow.value = value
        }

    var shuffleEnabled: Boolean
        get() = prefs.getBoolean(KEY_SHUFFLE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_SHUFFLE_ENABLED, value).apply()

    var repeatOneEnabled: Boolean
        get() = prefs.getBoolean(KEY_REPEAT_ONE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_REPEAT_ONE_ENABLED, value).apply()

    var lastTrackId: String?
        get() = prefs.getString(KEY_LAST_TRACK_ID, null)
        set(value) = prefs.edit().putString(KEY_LAST_TRACK_ID, value).apply()

    var lastPositionMs: Long
        get() = prefs.getLong(KEY_LAST_POSITION_MS, 0L).coerceAtLeast(0L)
        set(value) = prefs.edit().putLong(KEY_LAST_POSITION_MS, value.coerceAtLeast(0L)).apply()

    val lastScopeType: String?
        get() = prefs.getString(KEY_LAST_SCOPE_TYPE, null)

    val lastScopePlaylistId: String?
        get() = prefs.getString(KEY_LAST_SCOPE_PLAYLIST_ID, null)

    fun saveLastPlaybackScope(type: String, playlistId: String?) {
        prefs.edit()
            .putString(KEY_LAST_SCOPE_TYPE, type)
            .putString(KEY_LAST_SCOPE_PLAYLIST_ID, playlistId)
            .apply()
    }

    fun clearLastPlaybackSession() {
        prefs.edit()
            .remove(KEY_LAST_TRACK_ID)
            .remove(KEY_LAST_POSITION_MS)
            .remove(KEY_LAST_SCOPE_TYPE)
            .remove(KEY_LAST_SCOPE_PLAYLIST_ID)
            .apply()
    }

    var earpieceProximityEnabled: Boolean
        get() = prefs.getBoolean(KEY_EARPIECE_PROXIMITY_ENABLED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_EARPIECE_PROXIMITY_ENABLED, value).apply()
            _earpieceProximityEnabledFlow.value = value
        }

    companion object {
        private const val KEY_ROOM_MIGRATED = "room_migrated_v1"
        private const val KEY_LAST_YTDLP_UPDATE_MS = "last_ytdlp_update_ms"
        private const val PREFS_NAME = "fvkli_prefs"
        private const val KEY_IS_GRID_VIEW = "is_grid_view"
        private const val KEY_SORT_OPTION = "sort_option"
        private const val KEY_SORT_ASCENDING = "sort_ascending"
        private const val KEY_TRACK_SWIPE_ACTION = "track_swipe_action"
        private const val KEY_SHUFFLE_ENABLED = "shuffle_enabled"
        private const val KEY_REPEAT_ONE_ENABLED = "repeat_one_enabled"
        private const val KEY_LAST_TRACK_ID = "last_track_id"
        private const val KEY_LAST_POSITION_MS = "last_position_ms"
        private const val KEY_LAST_SCOPE_TYPE = "last_scope_type"
        private const val KEY_LAST_SCOPE_PLAYLIST_ID = "last_scope_playlist_id"
        private const val KEY_SMART_NORMALIZATION = "smart_normalization"
        private const val KEY_BEAT_GLOW_ENABLED = "beat_glow_enabled"
        private const val KEY_COVER_VISUALIZER_ENABLED = "cover_visualizer_enabled"
        private const val KEY_VERTICAL_COVER_SWIPE = "vertical_cover_swipe"
        private const val KEY_IS_RIGHT_HANDED_LAYOUT = "is_right_handed_layout"

        private const val KEY_TRACK_TRANSITION_MODE = "track_transition_mode"

        private val _trackTransitionModeFlow = MutableStateFlow<TrackTransitionMode?>(null)
        val trackTransitionModeFlow: StateFlow<TrackTransitionMode?> = _trackTransitionModeFlow.asStateFlow()
        const val SCOPE_LOOSE = "LOOSE"
        const val SCOPE_ALL = "ALL"
        const val SCOPE_PLAYLIST = "PLAYLIST"

        private val _smartNormalizationFlow = MutableStateFlow<Boolean?>(null)
        val smartNormalizationFlow: StateFlow<Boolean?> = _smartNormalizationFlow.asStateFlow()

        private val _beatGlowEnabledFlow = MutableStateFlow<Boolean?>(null)
        val beatGlowEnabledFlow: StateFlow<Boolean?> = _beatGlowEnabledFlow.asStateFlow()

        private val _coverVisualizerEnabledFlow = MutableStateFlow<Boolean?>(null)
        val coverVisualizerEnabledFlow: StateFlow<Boolean?> = _coverVisualizerEnabledFlow.asStateFlow()

        private val _verticalCoverSwipeFlow = MutableStateFlow<Boolean?>(null)
        val verticalCoverSwipeFlow: StateFlow<Boolean?> = _verticalCoverSwipeFlow.asStateFlow()

        private val _isRightHandedLayoutFlow = MutableStateFlow<Boolean?>(null)
        val isRightHandedLayoutFlow: StateFlow<Boolean?> = _isRightHandedLayoutFlow.asStateFlow()

        private val _trackSwipeActionFlow = MutableStateFlow<TrackSwipeAction?>(null)
        val trackSwipeActionFlow: StateFlow<TrackSwipeAction?> = _trackSwipeActionFlow.asStateFlow()

        private const val KEY_EARPIECE_PROXIMITY_ENABLED = "earpiece_proximity_enabled"

        private val _earpieceProximityEnabledFlow = MutableStateFlow<Boolean?>(null)
        val earpieceProximityEnabledFlow: StateFlow<Boolean?> = _earpieceProximityEnabledFlow.asStateFlow()
    }
}