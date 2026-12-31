package com.zenkit.documents.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zenkit.documents.domain.ThemeMode
import com.zenkit.documents.ui.theme.DocumentsTheme

/**
 * 应用根界面：按阅读设置套用主题，处理权限闸门、一次性提示与页面路由。
 * 打开系统授权页 / 设置页的动作由 Activity 回调传入。
 */
@Composable
fun DocumentsApp(
    viewModel: DocumentsViewModel,
    onRequestAccess: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (state.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    DocumentsTheme(darkTheme = darkTheme) {
        val snackbarHostState = remember { SnackbarHostState() }
        LaunchedEffect(state.message) {
            val message = state.message
            if (message != null) {
                snackbarHostState.showSnackbar(message)
                viewModel.consumeMessage()
            }
        }
        BackHandler(enabled = state.hasAccess && (state.route != Route.Home || state.infoEntry != null)) {
            if (state.infoEntry != null) viewModel.dismissInfo() else viewModel.back()
        }
        AnimatedContent(
            targetState = state.hasAccess,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
            label = "accessGate",
        ) { granted ->
            if (!granted) {
                PermissionScreen(
                    usesLegacyPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.R,
                    onRequestAccess = onRequestAccess,
                    onOpenSettings = onOpenSettings,
                    onRecheck = viewModel::refreshAccess,
                )
            } else {
                AnimatedContent(
                    targetState = state.route,
                    transitionSpec = {
                        val forward = sectionOf(targetState) > sectionOf(initialState)
                        if (forward) {
                            (slideInHorizontally(tween(280)) { it / 4 } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(220)) { -it / 8 } + fadeOut(tween(160)))
                        } else {
                            (slideInHorizontally(tween(280)) { -it / 4 } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(220)) { it / 8 } + fadeOut(tween(160)))
                        }
                    },
                    label = "route",
                ) { route ->
                    when (route) {
                        Route.Home -> HomeScreen(
                            state = state,
                            snackbarHostState = snackbarHostState,
                            viewModel = viewModel,
                        )

                        Route.Search -> SearchScreen(state = state, viewModel = viewModel)
                        Route.About -> AboutScreen(viewModel = viewModel)
                        is Route.Source -> SourceScreen(
                            state = state,
                            sourceKey = route.sourceKey,
                            viewModel = viewModel,
                        )
                        Route.RecycleBin -> RecycleBinScreen(state = state, viewModel = viewModel)
                        Route.Editor -> TextEditorScreen(state = state, viewModel = viewModel)
                        Route.PdfTools -> PdfToolsScreen(state = state, viewModel = viewModel)
                        is Route.Reader -> ReaderScreen(state = state, viewModel = viewModel)
                        is Route.PdfReader -> PdfReaderScreen(state = state, viewModel = viewModel)
                    }
                }
            }
        }
        if (state.settingsOpen) {
            ReaderSettingsSheet(
                fontSizeSp = state.fontSizeSp,
                lineSpacing = state.lineSpacing,
                eyeCare = state.eyeCare,
                themeMode = state.themeMode,
                onDecreaseFontSize = viewModel::decreaseFontSize,
                onIncreaseFontSize = viewModel::increaseFontSize,
                onLineSpacing = viewModel::setLineSpacing,
                onEyeCare = viewModel::setEyeCare,
                onThemeMode = viewModel::setThemeMode,
                onDismiss = viewModel::closeSettings,
            )
        }
        val infoEntry = state.infoEntry
        if (infoEntry != null) {
            DocumentInfoSheet(
                entry = infoEntry,
                storageRoot = state.storageRoot,
                onDismiss = viewModel::dismissInfo,
                onEdit = { entry ->
                    viewModel.dismissInfo()
                    viewModel.openEditorFor(entry)
                },
                onDelete = viewModel::deleteDocument,
                onRename = viewModel::renameDocument,
                onMoveToAppDir = viewModel::moveDocumentToAppDir,
                isFavorite = state.favorites.any { it.path == infoEntry.path },
                onToggleFavorite = viewModel::toggleFavorite,
                onPdfTool = { entry, mode ->
                    viewModel.dismissInfo()
                    viewModel.openPdfTools(mode, paths = listOf(entry.path))
                },
            )
        }
    }
}

private fun sectionOf(route: Route): Int = when (route) {
    Route.Home -> 0
    Route.Search, Route.About, is Route.Source, Route.RecycleBin, Route.Editor, Route.PdfTools -> 1
    is Route.Reader -> 2
    is Route.PdfReader -> 3
}
