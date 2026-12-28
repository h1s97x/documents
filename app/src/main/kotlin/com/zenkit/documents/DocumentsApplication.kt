package com.zenkit.documents

import android.app.Application
import com.zenkit.documents.data.AppContainer

class DocumentsApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
