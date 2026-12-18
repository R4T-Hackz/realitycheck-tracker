package com.tracker.realitycheck.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException

data class SharedWriteResult(
    val path: String? = null,
    val errorMessage: String? = null
)

object SharedFolderExporter {
    const val RELATIVE_SUBDIR = "RealityCheck"

    fun writeOrUpdateFile(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): SharedWriteResult {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                writeViaMediaStore(context, fileName, mimeType, bytes)
            } else {
                writeViaLegacyPublicDocuments(fileName, bytes)
            }
        } catch (sec: SecurityException) {
            SharedWriteResult(null, "Storage permission denied: ${sec.message ?: "Access denied"}")
        } catch (io: IOException) {
            SharedWriteResult(null, "Device storage write failed (low space or unavailable): ${io.message ?: "I/O error"}")
        } catch (t: Throwable) {
            SharedWriteResult(null, "Shared folder sync failed: ${t.message ?: "Unknown error"}")
        }
    }

    fun deleteFilesMatching(
        context: Context,
        predicate: (fileName: String) -> Boolean
    ): Pair<Int, Long> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                deleteViaMediaStore(context, predicate)
            } else {
                deleteViaLegacyPublicDocuments(predicate)
            }
        }.getOrDefault(0 to 0L)
    }

    private fun writeViaMediaStore(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): SharedWriteResult {
        val resolver = context.contentResolver
        val collection = MediaStore.Files.getContentUri("external")
        val relativePath = "${Environment.DIRECTORY_DOCUMENTS}/$RELATIVE_SUBDIR/"

        val existingUri = findExistingMediaStoreUri(context, collection, relativePath, fileName)
        if (existingUri != null) {
            val wrote = runCatching {
                resolver.openOutputStream(existingUri, "wt")?.use { out ->
                    out.write(bytes)
                } ?: throw IOException("Could not open existing file output stream")
                true
            }.getOrDefault(false)
            if (wrote) {
                return SharedWriteResult("${Environment.DIRECTORY_DOCUMENTS}/$RELATIVE_SUBDIR/$fileName", null)
            } else {
                // User manually deleted folder/file externally; remove orphaned MediaStore row cleanly
                runCatching { resolver.delete(existingUri, null, null) }
            }
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val insertedUri = resolver.insert(collection, values)
            ?: return SharedWriteResult(null, "MediaStore declined insert for $fileName")

        return try {
            val stream = resolver.openOutputStream(insertedUri, "w")
                ?: throw IOException("MediaStore returned null output stream")
            stream.use { out ->
                out.write(bytes)
            }
            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(insertedUri, publishValues, null, null)
            SharedWriteResult("${Environment.DIRECTORY_DOCUMENTS}/$RELATIVE_SUBDIR/$fileName", null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(insertedUri, null, null) }
            throw t
        }
    }

    private fun deleteViaMediaStore(
        context: Context,
        predicate: (String) -> Boolean
    ): Pair<Int, Long> {
        val resolver = context.contentResolver
        val collection = MediaStore.Files.getContentUri("external")
        val relativePath = "${Environment.DIRECTORY_DOCUMENTS}/$RELATIVE_SUBDIR/"
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} = ?"
        val args = arrayOf(relativePath)

        var deletedCount = 0
        var freedBytes = 0L

        resolver.query(collection, projection, selection, args, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val name = cursor.getString(1) ?: continue
                val size = cursor.getLong(2)
                if (predicate(name)) {
                    val uri = Uri.withAppendedPath(collection, id.toString())
                    val rows = runCatching { resolver.delete(uri, null, null) }.getOrDefault(0)
                    if (rows > 0) {
                        deletedCount++
                        freedBytes += size.coerceAtLeast(0L)
                    }
                }
            }
        }
        return deletedCount to freedBytes
    }

    private fun findExistingMediaStoreUri(
        context: Context,
        collection: Uri,
        relativePath: String,
        fileName: String
    ): Uri? {
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?"
        val args = arrayOf(relativePath, fileName)
        return runCatching {
            context.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(0)
                    Uri.withAppendedPath(collection, id.toString())
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    internal fun writeToDirectory(dir: File, fileName: String, bytes: ByteArray): SharedWriteResult {
        if (!dir.exists() && !dir.mkdirs()) {
            return SharedWriteResult(null, "Could not create directory: ${dir.absolutePath}")
        }
        val target = File(dir, fileName)
        target.writeBytes(bytes)
        return SharedWriteResult(target.absolutePath, null)
    }

    @Suppress("DEPRECATION")
    private fun writeViaLegacyPublicDocuments(fileName: String, bytes: ByteArray): SharedWriteResult {
        val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        return writeToDirectory(File(docs, RELATIVE_SUBDIR), fileName, bytes)
    }

    @Suppress("DEPRECATION")
    internal fun deleteFromDirectory(dir: File, predicate: (String) -> Boolean): Pair<Int, Long> {
        if (!dir.exists()) return 0 to 0L
        var count = 0
        var bytes = 0L
        dir.listFiles()?.forEach { file ->
            if (file.isFile && predicate(file.name)) {
                val len = file.length()
                if (file.delete()) {
                    count++
                    bytes += len
                }
            }
        }
        return count to bytes
    }

    @Suppress("DEPRECATION")
    private fun deleteViaLegacyPublicDocuments(predicate: (String) -> Boolean): Pair<Int, Long> {
        val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        return deleteFromDirectory(File(docs, RELATIVE_SUBDIR), predicate)
    }
}
