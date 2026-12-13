package dev.omnikit.core.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

enum class OutputCategory(
    val publicDir: String,
) {
    IMAGE(Environment.DIRECTORY_PICTURES),
    VIDEO(Environment.DIRECTORY_MOVIES),
    AUDIO(Environment.DIRECTORY_MUSIC),
    DOCUMENT(Environment.DIRECTORY_DOCUMENTS),
}

data class FileMetadata(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String?,
)

@Singleton
class OmniStorage
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        suspend fun readMetadata(uri: Uri): FileMetadata =
            withContext(Dispatchers.IO) {
                var name = "file"
                var size = -1L
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                        if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                    }
                }
                val mime = context.contentResolver.getType(uri)
                FileMetadata(uri = uri, displayName = name, sizeBytes = size, mimeType = mime)
            }

        /**
         * Writes output bytes into the public MediaStore folder for the given category.
         */
        suspend fun saveBytes(
            bytes: ByteArray,
            fileName: String,
            mimeType: String,
            category: OutputCategory,
            subfolder: String = "Omnikit",
        ): Uri =
            withContext(Dispatchers.IO) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val collection = collectionUri(category)
                    val relativePath = "${category.publicDir}/$subfolder"
                    val values =
                        ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                            put(MediaStore.MediaColumns.IS_PENDING, 1)
                        }
                    val uri =
                        context.contentResolver.insert(collection, values)
                            ?: error("Failed to create MediaStore entry for $fileName.")
                    @Suppress("TooGenericExceptionCaught")
                    try {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(bytes)
                        } ?: error("Failed to open output stream for $uri.")
                        val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                        context.contentResolver.update(uri, done, null, null)
                        uri
                    } catch (e: Exception) {
                        context.contentResolver.delete(uri, null, null)
                        throw e
                    }
                } else {
                    saveLegacy(bytes, fileName, category, subfolder)
                }
            }

        /**
         * Streams an existing file into the public MediaStore folder without loading it into RAM.
         */
        suspend fun saveFile(
            sourceFile: File,
            fileName: String,
            mimeType: String,
            category: OutputCategory,
            subfolder: String = "Omnikit",
        ): Uri =
            withContext(Dispatchers.IO) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val collection = collectionUri(category)
                    val relativePath = "${category.publicDir}/$subfolder"
                    val values =
                        ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                            put(MediaStore.MediaColumns.IS_PENDING, 1)
                        }
                    val uri =
                        context.contentResolver.insert(collection, values)
                            ?: error("Failed to create MediaStore entry for $fileName.")
                    @Suppress("TooGenericExceptionCaught")
                    try {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            sourceFile.inputStream().use { input -> input.copyTo(out) }
                        } ?: error("Failed to open output stream for $uri.")
                        val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                        context.contentResolver.update(uri, done, null, null)
                        uri
                    } catch (e: Exception) {
                        context.contentResolver.delete(uri, null, null)
                        throw e
                    }
                } else {
                    val base = Environment.getExternalStoragePublicDirectory(category.publicDir)
                    val dir = File(base, subfolder).apply { mkdirs() }
                    val target = File(dir, fileName)
                    sourceFile.copyTo(target, overwrite = true)
                    Uri.fromFile(target)
                }
            }

        fun openFile(
            uri: Uri,
            mimeType: String?,
        ) {
            val intent =
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mimeType ?: context.contentResolver.getType(uri) ?: "*/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            context.startActivity(Intent.createChooser(intent, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }

        fun shareFile(
            uri: Uri,
            mimeType: String?,
        ) {
            val intent =
                Intent(Intent.ACTION_SEND).apply {
                    type = mimeType ?: context.contentResolver.getType(uri) ?: "*/*"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            val chooser = Intent.createChooser(intent, "Share file").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        }

        private fun collectionUri(category: OutputCategory): Uri =
            when (category) {
                OutputCategory.IMAGE -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                OutputCategory.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                OutputCategory.AUDIO -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                OutputCategory.DOCUMENT -> MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }

        @Suppress("DEPRECATION")
        private fun saveLegacy(
            bytes: ByteArray,
            fileName: String,
            category: OutputCategory,
            subfolder: String,
        ): Uri {
            val base = Environment.getExternalStoragePublicDirectory(category.publicDir)
            val dir = File(base, subfolder).apply { mkdirs() }
            val file = File(dir, fileName)
            file.writeBytes(bytes)
            return Uri.fromFile(file)
        }
    }
