package com.example.fvkli.data

import android.content.Context
import com.example.fvkli.models.SortOption
import com.example.fvkli.models.TrackSwipeAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class UserPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    var isGridView: Boolean
        get() = prefs.getBoolean(KEY_IS_GRID_VIEW, false)
        set(value) = prefs.edit().putBoolean(KEY_IS_GRID_VIEW, value).apply()

    var sortOption: SortOption
        get() = runCatching {
            SortOption.valueOf(prefs.getString(KEY_SORT_OPTION, SortOption.DATE.name) ?: SortOption.DATE.name)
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

    companion object {
        private const val PREFS_NAME = "fvkli_prefs"
        private const val KEY_IS_GRID_VIEW = "is_grid_view"
        private const val KEY_SORT_OPTION = "sort_option"
        private const val KEY_SORT_ASCENDING = "sort_ascending"
        private const val KEY_TRACK_SWIPE_ACTION = "track_swipe_action"

        private val _trackSwipeActionFlow = MutableStateFlow<TrackSwipeAction?>(null)
        val trackSwipeActionFlow: StateFlow<TrackSwipeAction?> = _trackSwipeActionFlow.asStateFlow()
    }
}