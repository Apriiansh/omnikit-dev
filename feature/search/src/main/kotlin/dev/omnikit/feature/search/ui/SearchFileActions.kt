package dev.omnikit.feature.search.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import dev.omnikit.feature.search.data.ManualFileSource
import dev.omnikit.feature.search.data.SearchResultItem

internal object SearchFileActions {
    fun shortTypeLabel(mimeType: String): String {
        val mime = mimeType.lowercase()
        return when {
            mime == "application/pdf" -> "PDF"
            mime.startsWith("image/") -> "Image"
            mime.startsWith("text/") || mime == "application/json" -> "Text"
            else -> "File"
        }
    }

    fun takePersistableReadPermission(
        context: Context,
        uri: Uri,
    ) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun releasePersistableReadPermission(
        context: Context,
        uriString: String,
    ) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(uriString),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    fun resolveFolderDisplayName(treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        val segment = docId.substringAfterLast(':').substringAfterLast('/')
        return segment.ifBlank { treeUri.lastPathSegment ?: "Folder" }
    }

    fun queryManualFileSource(
        context: Context,
        uri: Uri,
    ): ManualFileSource {
        val projection =
            arrayOf(
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_SIZE,
            )
        val fallback =
            ManualFileSource(
                fileUri = uri.toString(),
                displayName = uri.lastPathSegment ?: "File",
                mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream",
                lastModified = 0L,
                size = 0L,
            )
        return runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use fallback
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val resolvedName =
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx).orEmpty().ifBlank { fallback.displayName }
                    } else {
                        fallback.displayName
                    }
                val resolvedMime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null) ?: fallback.mimeType
                ManualFileSource(
                    fileUri = uri.toString(),
                    displayName = resolvedName,
                    mimeType = resolvedMime,
                    lastModified = if (modIdx >= 0) cursor.getLong(modIdx) else 0L,
                    size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L,
                )
            } ?: fallback
        }.getOrDefault(fallback)
    }

    fun openFileWithSystemViewer(
        context: Context,
        item: SearchResultItem,
    ) {
        val intent =
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(item.fileUri), item.mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        runCatching { context.startActivity(Intent.createChooser(intent, "Open file")) }
    }

    fun shareFile(
        context: Context,
        item: SearchResultItem,
    ) {
        val intent =
            Intent(Intent.ACTION_SEND).apply {
                type = item.mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, Uri.parse(item.fileUri))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        runCatching { context.startActivity(Intent.createChooser(intent, "Share file")) }
    }
}
