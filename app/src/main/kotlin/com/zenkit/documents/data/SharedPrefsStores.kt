package com.zenkit.documents.data

import android.content.Context
import com.zenkit.documents.domain.CategoryFilter
import com.zenkit.documents.domain.FavoriteCodec
import com.zenkit.documents.domain.FavoriteEntry
import com.zenkit.documents.domain.FavoriteStore
import com.zenkit.documents.domain.FontSizeSpec
import com.zenkit.documents.domain.LineSpacing
import com.zenkit.documents.domain.ReaderSettings
import com.zenkit.documents.domain.ReadingPosition
import com.zenkit.documents.domain.ReadingPositionCodec
import com.zenkit.documents.domain.ReadingPositionStore
import com.zenkit.documents.domain.RecentCodec
import com.zenkit.documents.domain.RecentEntry
import com.zenkit.documents.domain.RecentStore
import com.zenkit.documents.domain.RecycleCodec
import com.zenkit.documents.domain.RecycleEntry
import com.zenkit.documents.domain.RecycleStore
import com.zenkit.documents.domain.SearchHistoryCodec
import com.zenkit.documents.domain.SearchHistoryStore
import com.zenkit.documents.domain.SettingsStore
import com.zenkit.documents.domain.SortOrder
import com.zenkit.documents.domain.ThemeMode
import com.zenkit.documents.domain.ViewMode

class SharedPrefsRecentStore(context: Context) : RecentStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): List<RecentEntry> = RecentCodec.decode(prefs.getString(KEY_RECENT, "").orEmpty())

    override fun save(entries: List<RecentEntry>) {
        prefs.edit().putString(KEY_RECENT, RecentCodec.encode(entries)).apply()
    }

    private companion object {
        const val PREFS_NAME = "documents_recent"
        const val KEY_RECENT = "recent_v1"
    }
}

class SharedPrefsReadingPositionStore(context: Context) : ReadingPositionStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): List<ReadingPosition> =
        ReadingPositionCodec.decode(prefs.getString(KEY_POSITIONS, "").orEmpty())

    override fun save(positions: List<ReadingPosition>) {
        prefs.edit().putString(KEY_POSITIONS, ReadingPositionCodec.encode(positions)).apply()
    }

    private companion object {
        const val PREFS_NAME = "documents_positions"
        const val KEY_POSITIONS = "positions_v1"
    }
}

class SharedPrefsRecycleStore(context: Context) : RecycleStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): List<RecycleEntry> = RecycleCodec.decode(prefs.getString(KEY_RECYCLE, "").orEmpty())

    override fun save(entries: List<RecycleEntry>) {
        prefs.edit().putString(KEY_RECYCLE, RecycleCodec.encode(entries)).apply()
    }

    private companion object {
        const val PREFS_NAME = "documents_recycle"
        const val KEY_RECYCLE = "recycle_v1"
    }
}

class SharedPrefsFavoriteStore(context: Context) : FavoriteStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): List<FavoriteEntry> =
        FavoriteCodec.decode(prefs.getString(KEY_FAVORITES, "").orEmpty())

    override fun save(entries: List<FavoriteEntry>) {
        prefs.edit().putString(KEY_FAVORITES, FavoriteCodec.encode(entries)).apply()
    }

    private companion object {
        const val PREFS_NAME = "documents_favorites"
        const val KEY_FAVORITES = "favorites_v1"
    }
}

class SharedPrefsSearchHistoryStore(context: Context) : SearchHistoryStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): List<String> = SearchHistoryCodec.decode(prefs.getString(KEY_HISTORY, "").orEmpty())

    override fun save(entries: List<String>) {
        prefs.edit().putString(KEY_HISTORY, SearchHistoryCodec.encode(entries)).apply()
    }

    private companion object {
        const val PREFS_NAME = "documents_search"
        const val KEY_HISTORY = "history_v1"
    }
}

class SharedPrefsSettingsStore(context: Context) : SettingsStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): ReaderSettings = ReaderSettings(
        fontSizeSp = FontSizeSpec.clamp(prefs.getInt(KEY_FONT_SIZE, FontSizeSpec.DEFAULT)),
        themeMode = enumOrDefault(prefs.getString(KEY_THEME, null), ThemeMode.SYSTEM),
        viewMode = enumOrDefault(prefs.getString(KEY_VIEW, null), ViewMode.LIST),
        sortOrder = enumOrDefault(prefs.getString(KEY_SORT, null), SortOrder.MODIFIED_DESC),
        sortReversed = prefs.getBoolean(KEY_SORT_REVERSED, false),
        filter = enumOrDefault(prefs.getString(KEY_FILTER, null), CategoryFilter.ALL),
        lineSpacing = enumOrDefault(prefs.getString(KEY_LINE_SPACING, null), LineSpacing.NORMAL),
        eyeCare = prefs.getBoolean(KEY_EYE_CARE, false),
    )

    override fun save(settings: ReaderSettings) {
        prefs.edit()
            .putInt(KEY_FONT_SIZE, FontSizeSpec.clamp(settings.fontSizeSp))
            .putString(KEY_THEME, settings.themeMode.name)
            .putString(KEY_VIEW, settings.viewMode.name)
            .putString(KEY_SORT, settings.sortOrder.name)
            .putBoolean(KEY_SORT_REVERSED, settings.sortReversed)
            .putString(KEY_FILTER, settings.filter.name)
            .putString(KEY_LINE_SPACING, settings.lineSpacing.name)
            .putBoolean(KEY_EYE_CARE, settings.eyeCare)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
        name?.let { raw -> runCatching { enumValueOf<T>(raw) }.getOrNull() } ?: default

    private companion object {
        const val PREFS_NAME = "documents_settings"
        const val KEY_FONT_SIZE = "font_size_sp"
        const val KEY_THEME = "theme_mode"
        const val KEY_VIEW = "view_mode"
        const val KEY_SORT = "sort_order"
        const val KEY_SORT_REVERSED = "sort_reversed"
        const val KEY_FILTER = "filter"
        const val KEY_LINE_SPACING = "line_spacing"
        const val KEY_EYE_CARE = "eye_care"
    }
}
