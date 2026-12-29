package com.zenkit.documents.data

import android.content.Context
import com.zenkit.documents.domain.DocumentRepository
import com.zenkit.documents.domain.ReadingPositionStore
import com.zenkit.documents.domain.RecentStore
import com.zenkit.documents.domain.SettingsStore

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val repository: DocumentRepository by lazy { LocalDocumentRepository(appContext) }
    val recentStore: RecentStore by lazy { SharedPrefsRecentStore(appContext) }
    val settingsStore: SettingsStore by lazy { SharedPrefsSettingsStore(appContext) }
    val positionStore: ReadingPositionStore by lazy { SharedPrefsReadingPositionStore(appContext) }
}
