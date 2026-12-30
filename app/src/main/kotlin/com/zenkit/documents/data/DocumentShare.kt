package com.zenkit.documents.data

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.zenkit.documents.domain.DocumentClassifier
import com.zenkit.documents.domain.DocumentEntry
import java.io.File

/** 分享 / 用其他应用打开的结果，用于在信息面板里给出对应提示。 */
enum class ShareResult { LAUNCHED, MISSING, NO_APP }

/**
 * 通过 FileProvider 把文档以 content:// 形式临时授权给其他应用：
 * 分享走 ACTION_SEND 选择器，用其他应用打开走 ACTION_VIEW 选择器。
 * 只授予只读权限，不暴露本应用的任何其他数据。
 */
object DocumentShare {
    fun share(context: Context, entry: DocumentEntry): ShareResult {
        val file = File(entry.path)
        if (!file.isFile) return ShareResult.MISSING
        val uri = contentUri(context, file) ?: return ShareResult.MISSING
        val send = Intent(Intent.ACTION_SEND).apply {
            type = DocumentClassifier.mimeOf(entry.name)
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, entry.name)
            // ClipData 保证授权能随 chooser 传递给最终接收的应用（Android 4.1+ 推荐做法）
            clipData = ClipData.newRawUri(entry.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return launchChooser(context, send, "分享文档")
    }

    /** 多选批量分享：把多个文件 URI 以 ACTION_SEND_MULTIPLE 一次性授权给目标应用。 */
    fun shareMultiple(context: Context, entries: List<DocumentEntry>): ShareResult {
        if (entries.isEmpty()) return ShareResult.MISSING
        val uris = ArrayList<Uri>()
        for (entry in entries) {
            val file = File(entry.path)
            if (!file.isFile) continue
            uris += contentUri(context, file) ?: continue
        }
        if (uris.isEmpty()) return ShareResult.MISSING
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            putExtra(Intent.EXTRA_SUBJECT, "${entries.size} 个文档")
            clipData = ClipData.newRawUri("documents", uris.first()).apply {
                for (index in 1 until uris.size) addItem(ClipData.Item(uris[index]))
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return launchChooser(context, send, "分享文档")
    }

    /** 分享纯文本（如 PDF 当前页文字），不涉及文件授权。 */
    fun shareText(context: Context, subject: String, text: String): ShareResult {
        if (text.isBlank()) return ShareResult.MISSING
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        return launchChooser(context, send, "分享文字")
    }

    fun openWith(context: Context, entry: DocumentEntry): ShareResult {
        val file = File(entry.path)
        if (!file.isFile) return ShareResult.MISSING
        val uri = contentUri(context, file) ?: return ShareResult.MISSING
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, DocumentClassifier.mimeOf(entry.name))
            clipData = ClipData.newRawUri(entry.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return launchChooser(context, view, "用其他应用打开")
    }

    private fun launchChooser(context: Context, target: Intent, title: String): ShareResult {
        val chooser = Intent.createChooser(target, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            // 系统选择器不会自动继承目标 Intent 的授权：把只读授权与 ClipData 同步到选择器上，
            // 否则部分 Android 版本上接收应用打开 content:// 时会报 SecurityException
            if (target.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = target.clipData
            }
        }
        return try {
            context.startActivity(chooser)
            ShareResult.LAUNCHED
        } catch (_: ActivityNotFoundException) {
            ShareResult.NO_APP
        } catch (_: SecurityException) {
            // 个别系统在 Provider 未就绪或权限受限时会抛 SecurityException
            ShareResult.NO_APP
        }
    }

    private fun contentUri(context: Context, file: File) =
        runCatching { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file) }.getOrNull()
}
