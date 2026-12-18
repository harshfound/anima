package com.anima.app.core.designsystem.components

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import com.anima.app.R

/**
 * Canonical typed registry for UI vector drawables so feature screens never hardcode raw `R.drawable.ic_*`.
 */
@Immutable
object AnimaIcons {
    // Navigation
    @DrawableRes val Home: Int = R.drawable.ic_home
    @DrawableRes val HomeFilled: Int = R.drawable.ic_home_filled
    @DrawableRes val Calendar: Int = R.drawable.ic_calendar
    @DrawableRes val CalendarFilled: Int = R.drawable.ic_calendar_filled
    @DrawableRes val Search: Int = R.drawable.ic_search
    @DrawableRes val SearchFilled: Int = R.drawable.ic_search_filled
    @DrawableRes val Bookmark: Int = R.drawable.ic_bookmark
    @DrawableRes val BookmarkFilled: Int = R.drawable.ic_bookmark_filled
    @DrawableRes val Settings: Int = R.drawable.ic_settings
    @DrawableRes val SettingsFilled: Int = R.drawable.ic_settings_filled
    @DrawableRes val ChevronLeft: Int = R.drawable.ic_chevron_left
    @DrawableRes val ChevronRight: Int = R.drawable.ic_chevron_right
    @DrawableRes val ChevronDown: Int = R.drawable.ic_chevron_down

    // Playback
    @DrawableRes val Play: Int = R.drawable.ic_play
    @DrawableRes val Pause: Int = R.drawable.ic_player_pause
    @DrawableRes val ClosedCaption: Int = R.drawable.ic_closed_caption
    @DrawableRes val Server: Int = R.drawable.ic_player_server

    // Actions
    @DrawableRes val Add: Int = R.drawable.ic_plus
    @DrawableRes val Check: Int = R.drawable.ic_check
    @DrawableRes val Close: Int = R.drawable.ic_close
    @DrawableRes val Delete: Int = R.drawable.ic_delete
    @DrawableRes val Download: Int = R.drawable.ic_download
    @DrawableRes val Refresh: Int = R.drawable.ic_refresh
    @DrawableRes val Share: Int = R.drawable.ic_share
    @DrawableRes val MoreVert: Int = R.drawable.ic_more_vert

    // Status & Meta
    @DrawableRes val Star: Int = R.drawable.ic_star
    @DrawableRes val Info: Int = R.drawable.ic_info
    @DrawableRes val History: Int = R.drawable.ic_history

    // Settings & Filtering
    @DrawableRes val Filter: Int = R.drawable.ic_filter
    @DrawableRes val Sort: Int = R.drawable.ic_sort
}
