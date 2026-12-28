package com.zenkit.documents.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import com.zenkit.common.designsystem.ZenKitTheme

@Composable
fun DocumentsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    ZenKitTheme(darkTheme = darkTheme) {
        MaterialTheme(content = content)
    }
}
