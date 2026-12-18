package com.tracker.realitycheck.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.Deflater
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object StorageCompressor {

    fun gzipString(input: String): ByteArray {
        return runCatching {
            val bos = ByteArrayOutputStream()
            GZIPOutputStream(bos).use { gzip ->
                gzip.write(input.toByteArray(Charsets.UTF_8))
            }
            bos.toByteArray()
        }.getOrDefault(ByteArray(0))
    }

    fun gunzipToString(compressed: ByteArray): String {
        if (compressed.isEmpty()) return ""
        return runCatching {
            GZIPInputStream(ByteArrayInputStream(compressed))
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
        }.getOrDefault("")
    }

    fun createCompressedArchive(
        destZip: File,
        textEntries: Map<String, String>
    ): Long {
        if (textEntries.isEmpty()) return 0L
        return runCatching {
            destZip.parentFile?.mkdirs()
            val tempZip = File(destZip.parentFile, "${destZip.name}.tmp")
            ZipOutputStream(FileOutputStream(tempZip)).use { zos ->
                zos.setLevel(Deflater.BEST_COMPRESSION)
                textEntries.forEach { (name, content) ->
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }
            if (destZip.exists()) destZip.delete()
            if (!tempZip.renameTo(destZip)) {
                tempZip.copyTo(destZip, overwrite = true)
                tempZip.delete()
            }
            if (destZip.exists()) destZip.length() else 0L
        }.getOrDefault(0L)
    }
}
