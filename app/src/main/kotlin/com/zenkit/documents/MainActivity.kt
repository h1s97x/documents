package com.zenkit.documents

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.zenkit.documents.data.StorageAccess
import com.zenkit.documents.ui.DocumentsApp
import com.zenkit.documents.ui.DocumentsViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: DocumentsViewModel by viewModels {
        DocumentsViewModel.factory((application as DocumentsApplication).container)
    }

    private val legacyPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        // 无论用户是否允许都重新核对；拒绝时仍停留在权限引导页
        viewModel.refreshAccess()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DocumentsApp(
                viewModel = viewModel,
                onRequestAccess = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        StorageAccess.openAllFilesSettings(this)
                    } else {
                        legacyPermissionLauncher.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
                    }
                },
                onOpenSettings = { openAppDetailsSettings(this) },
            )
        }
        viewModel.refreshAccess()
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    /** 提取外部传入的 PDF（打开 / 分享单个 / 分享多个），交给 ViewModel 导入或进入合并工具。 */
    private fun handleIncomingIntent(intent: Intent) {
        val uris = mutableListOf<Uri>()
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.let { uris += it }
            Intent.ACTION_SEND -> streamUri(intent)?.let { uris += it }
            Intent.ACTION_SEND_MULTIPLE -> streamUris(intent)?.let { uris += it }
        }
        if (uris.isNotEmpty()) viewModel.onIncomingUris(uris.map { it.toString() })
    }

    private fun streamUri(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

    private fun streamUris(intent: Intent): List<Uri>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
        }

    override fun onResume() {
        super.onResume()
        viewModel.onResume()
    }
}

/** 打开本应用的系统设置详情页（所有文件访问权限入口不可用时的兜底）。 */
private fun openAppDetailsSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
