package io.github.andrealfabet.stored.data.backup

import java.io.IOException

/**
 * [DocumentAccess] in memory, for backup and import tests. [documents] maps a URI to its content; the flags make
 * the next operations fail the way a real provider can.
 */
class FakeDocumentAccess : DocumentAccess {
    val documents = mutableMapOf<String, ByteArray>()
    val names = mutableMapOf<String, String>()
    val deleted = mutableListOf<String>()

    var failWrite = false
    var failRead = false

    /** Read back something other than what was written, as a provider that mangles the file would. */
    var corruptOnRead = false

    /** Called inside [write], e.g. to cancel the caller while it writes. */
    var onWrite: () -> Unit = {}

    override fun write(
        uri: String,
        bytes: ByteArray,
    ) {
        onWrite()
        if (failWrite) throw IOException("write failed")
        documents[uri] = bytes.copyOf()
    }

    override fun read(
        uri: String,
        maxBytes: Long,
    ): ByteArray {
        if (failRead) throw IOException("read failed")
        val bytes = documents[uri] ?: throw IOException("no such document")
        if (bytes.size > maxBytes) throw IOException("too large")
        val copy = bytes.copyOf()
        if (corruptOnRead && copy.isNotEmpty()) copy[copy.size - 1] = (copy[copy.size - 1] + 1).toByte()
        return copy
    }

    override fun delete(uri: String): Boolean {
        deleted += uri
        return documents.remove(uri) != null
    }

    override fun info(uri: String): DocumentInfo? =
        documents[uri]?.let { DocumentInfo(names[uri] ?: uri.substringAfterLast('/'), it.size.toLong()) }
}
