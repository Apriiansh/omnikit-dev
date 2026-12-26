package dev.omnikit.feature.search.engine

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.omnikit.feature.search.data.DiscoveredFile
import dev.omnikit.feature.search.data.MANUAL_SOURCE_ID
import dev.omnikit.feature.search.data.ManualFileSource
import dev.omnikit.feature.search.data.WatchedFolder
import dev.omnikit.feature.search.data.folderSourceId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

interface FileSourceScanner {
    suspend fun scan(
        watchedFolders: List<WatchedFolder>,
        manualFiles: List<ManualFileSource>,
    ): List<DiscoveredFile>
}

@Singleton
class SafFileScanner
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : FileSourceScanner {
        override suspend fun scan(
            watchedFolders: List<WatchedFolder>,
            manualFiles: List<ManualFileSource>,
        ): List<DiscoveredFile> =
            withContext(Dispatchers.IO) {
                val seenUris = LinkedHashSet<String>()
                val discovered = mutableListOf<DiscoveredFile>()

                for (folder in watchedFolders) {
                    scanFolder(folder, seenUris, discovered)
                }

                for (manual in manualFiles) {
                    if (!seenUris.add(manual.fileUri)) continue
                    val refreshed = querySingleDocument(Uri.parse(manual.fileUri)) ?: manual
                    discovered.add(
                        DiscoveredFile(
                            fileUri = refreshed.fileUri,
                            sourceId = MANUAL_SOURCE_ID,
                            displayName = refreshed.displayName,
                            mimeType = refreshed.mimeType,
                            lastModified = refreshed.lastModified,
                            size = refreshed.size,
                        ),
                    )
                }

                discovered
            }

        private fun scanFolder(
            folder: WatchedFolder,
            seenUris: MutableSet<String>,
            out: MutableList<DiscoveredFile>,
        ) {
            val treeUri = runCatching { Uri.parse(folder.treeUri) }.getOrNull() ?: return
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return
            walkTree(
                treeUri = treeUri,
                parentDocId = rootDocId,
                sourceId = folderSourceId(folder.treeUri),
                depth = 0,
                seenUris = seenUris,
                out = out,
            )
        }

        private fun walkTree(
            treeUri: Uri,
            parentDocId: String,
            sourceId: String,
            depth: Int,
            seenUris: MutableSet<String>,
            out: MutableList<DiscoveredFile>,
        ) {
            if (depth > MAX_FOLDER_DEPTH) return
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            val projection =
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    DocumentsContract.Document.COLUMN_SIZE,
                )

            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                    while (cursor.moveToNext()) {
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        if (docId.isNullOrBlank() || name.startsWith(".")) continue

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            walkTree(treeUri, docId, sourceId, depth + 1, seenUris, out)
                        } else {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()
                            if (seenUris.add(docUri)) {
                                out.add(
                                    DiscoveredFile(
                                        fileUri = docUri,
                                        sourceId = sourceId,
                                        displayName = name.ifBlank { docId },
                                        mimeType = mime.ifBlank { DEFAULT_MIME },
                                        lastModified = if (modIdx >= 0) cursor.getLong(modIdx) else 0L,
                                        size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        private fun querySingleDocument(uri: Uri): ManualFileSource? {
            val projection =
                arrayOf(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    DocumentsContract.Document.COLUMN_SIZE,
                )
            return runCatching {
                context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val displayName =
                        if (nameIdx >= 0) {
                            cursor.getString(nameIdx).orEmpty()
                        } else {
                            uri.lastPathSegment.orEmpty()
                        }
                    val mimeType =
                        (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null)
                            ?: context.contentResolver.getType(uri)
                            ?: DEFAULT_MIME
                    ManualFileSource(
                        fileUri = uri.toString(),
                        displayName = displayName,
                        mimeType = mimeType,
                        lastModified = if (modIdx >= 0) cursor.getLong(modIdx) else 0L,
                        size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L,
                    )
                }
            }.getOrNull()
        }

        private companion object {
            const val MAX_FOLDER_DEPTH = 6
            const val DEFAULT_MIME = "application/octet-stream"
        }
    }
