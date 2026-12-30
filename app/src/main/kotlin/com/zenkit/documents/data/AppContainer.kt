package com.zenkit.documents.data

import android.content.Context
import android.os.Environment
import com.zenkit.documents.domain.DocumentFiles
import com.zenkit.documents.domain.DocumentRepository
import com.zenkit.documents.domain.FavoriteStore
import com.zenkit.documents.domain.FullTextIndexStore
import com.zenkit.documents.domain.ReadingPositionStore
import com.zenkit.documents.domain.RecentStore
import com.zenkit.documents.domain.RecycleBin
import com.zenkit.documents.domain.RecycleStore
import com.zenkit.documents.domain.SearchHistoryStore
import com.zenkit.documents.domain.SettingsStore
import com.zenkit.documents.domain.ThumbnailDiskCache
import com.zenkit.documents.domain.ThumbnailLoader
import java.io.File

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val rootPath: String
        get() = Environment.getExternalStorageDirectory().absolutePath

    val repository: DocumentRepository by lazy { LocalDocumentRepository(appContext) }
    val recentStore: RecentStore by lazy { SharedPrefsRecentStore(appContext) }
    val settingsStore: SettingsStore by lazy { SharedPrefsSettingsStore(appContext) }
    val positionStore: ReadingPositionStore by lazy { SharedPrefsReadingPositionStore(appContext) }
    val recycleStore: RecycleStore by lazy { SharedPrefsRecycleStore(appContext) }
    val recycleBin: RecycleBin by lazy { LocalRecycleBin(rootPath) }
    val documentFiles: DocumentFiles by lazy { LocalDocumentFiles(appContext, rootPath) }
    val thumbnailCache: ThumbnailDiskCache by lazy { ThumbnailDiskCache(File(appContext.cacheDir, "thumbs")) }
    val thumbnailLoader: ThumbnailLoader by lazy { LocalThumbnailLoader(thumbnailCache) }
    val fullTextStore: FullTextIndexStore by lazy { LocalFullTextIndexStore(File(appContext.cacheDir, "fulltext-index.tsv")) }
    val favoriteStore: FavoriteStore by lazy { SharedPrefsFavoriteStore(appContext) }
    val searchHistoryStore: SearchHistoryStore by lazy { SharedPrefsSearchHistoryStore(appContext) }
}
