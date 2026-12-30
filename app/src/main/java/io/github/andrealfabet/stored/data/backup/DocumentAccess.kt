package io.github.andrealfabet.stored.data.backup

import android.content.ContentResolver
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.net.toUri
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Name and size of a document the user picked, for the import file card (`ui-13`). */
data class DocumentInfo(
    val name: String,
    val size: Long,
)

/**
 * Reading and writing the documents the system file picker hands back (spec 4 ADR-32). URIs are strings, so the
 * backup and import logic runs in JVM tests against a fake; the Android version uses [ContentResolver].
 */
interface DocumentAccess {
    /** Replaces the document's content with [bytes]. */
    fun write(
        uri: String,
        bytes: ByteArray,
    )

    /** The whole document; throws [IOException] if it is longer than [maxBytes]. */
    fun read(
        uri: String,
        maxBytes: Long,
    ): ByteArray

    /** Deletes a document Stored created; false when the provider refuses or it is already gone. */
    fun delete(uri: String): Boolean

    fun info(uri: String): DocumentInfo?
}

class AndroidDocumentAccess(
    private val resolver: ContentResolver,
) : DocumentAccess {
    override fun write(
        uri: String,
        bytes: ByteArray,
    ) {
        val out = resolver.openOutputStream(uri.toUri(), "wt") ?: throw IOException("No output stream")
        out.use { it.write(bytes) }
    }

    override fun read(
        uri: String,
        maxBytes: Long,
    ): ByteArray {
        val input = resolver.openInputStream(uri.toUri()) ?: throw IOException("No input stream")
        return input.use { stream ->
            val out = ByteArrayOutputStream()
            val chunk = ByteArray(CHUNK)
            while (true) {
                val n = stream.read(chunk)
                if (n < 0) break
                if (out.size() + n > maxBytes) throw IOException("Document larger than $maxBytes bytes")
                out.write(chunk, 0, n)
            }
            out.toByteArray()
        }
    }

    override fun delete(uri: String): Boolean =
        try {
            DocumentsContract.deleteDocument(resolver, uri.toUri())
        } catch (
            @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
        ) {
            // Best effort (REQ-26.8): some providers do not support deleting; there is nothing more to do.
            false
        }

    private companion object {
        const val CHUNK = 64 * 1024
    }

    override fun info(uri: String): DocumentInfo? {
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return resolver.query(uri.toUri(), columns, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val name = cursor.getString(0).orEmpty()
            val size = if (cursor.isNull(1)) -1L else cursor.getLong(1)
            DocumentInfo(name, size)
        }
    }
}
