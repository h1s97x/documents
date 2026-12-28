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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zenkit.documents.domain.DocumentPath
import com.zenkit.documents.domain.ThemeMode
import com.zenkit.documents.ui.components.DocIconKind
import com.zenkit.documents.ui.components.DocumentsBackdrop
import com.zenkit.documents.ui.components.HeaderIconButton
import com.zenkit.documents.ui.theme.DocumentsTheme
import com.zenkit.documents.ui.theme.LocalDocumentsPalette
import androidx.compose.foundation.isSystemInDarkTheme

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

                        is Route.Reader -> ReaderScreen(state = state, viewModel = viewModel)
                        is Route.PdfReader -> RoutePlaceholder(path = route.path, onBack = viewModel::back)
                    }
                }
            }
        }
        if (state.settingsOpen) {
            ReaderSettingsSheet(
                fontSizeSp = state.fontSizeSp,
                themeMode = state.themeMode,
                onDecreaseFontSize = viewModel::decreaseFontSize,
                onIncreaseFontSize = viewModel::increaseFontSize,
                onThemeMode = viewModel::setThemeMode,
                onDismiss = viewModel::closeSettings,
            )
        }
    }
}

private fun sectionOf(route: Route): Int = when (route) {
    Route.Home -> 0
    is Route.Reader -> 1
    is Route.PdfReader -> 2
}

/** PDF 阅读器占位骨架：后续提交替换为逐页渲染与页面搜索。 */
@Composable
private fun RoutePlaceholder(path: String, onBack: () -> Unit) {
    val palette = LocalDocumentsPalette.current
    DocumentsBackdrop {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderIconButton(
                icon = DocIconKind.Back,
                contentDescription = "返回",
                onClick = onBack,
            )
            Text(
                text = DocumentPath.nameOf(path),
                style = MaterialTheme.typography.titleLarge,
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            )
        }
    }
}
