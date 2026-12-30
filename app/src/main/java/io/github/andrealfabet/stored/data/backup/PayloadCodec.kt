package io.github.andrealfabet.stored.data.backup

import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.domain.SortMode
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** The payload cannot be read or breaks a rule of REQ-28.6. The message is for tests and never shown or logged. */
class InvalidPayloadException(
    message: String,
) : Exception(message)

/**
 * Binary payload v1 (spec 4 design.md section 4, ADR-24): big-endian numbers, `str` = u32 length + UTF-8,
 * `str?` = u8 0/1 + `str`, password = u32 length + UTF-8 bytes. [encode] sizes the output exactly first, so no
 * growing buffer leaves copies of passwords behind. [decode] checks every rule of REQ-28.6 and wipes what it read
 * when it fails.
 */
object PayloadCodec {
    const val PAYLOAD_VERSION = 1

    /** Sort codes 0, 1, 2, 3 in this fixed order, independent of [SortMode]'s declaration order. */
    private val SORT_ORDER = listOf(SortMode.AZ, SortMode.ZA, SortMode.RECENT, SortMode.MANUAL)

    val SORT_CODES: Map<SortMode, Int> = SORT_ORDER.withIndex().associate { it.value to it.index }

    fun encode(payload: BackupPayload): ByteArray {
        val counter = CountingSink()
        counter.write(payload)
        val out = BufferSink(Math.toIntExact(counter.size))
        out.write(payload)
        return out.buffer.array()
    }

    /** Reads and validates [bytes]; the caller owns and wipes the returned payload. [bytes] is not changed. */
    fun decode(bytes: ByteArray): BackupPayload {
        val read = mutableListOf<BackupEntry>()
        try {
            return wipingOnFailure({ read.wipeAll() }) {
                val reader = Reader(ByteBuffer.wrap(bytes))
                if (reader.u16() != PAYLOAD_VERSION) invalid("payload version")
                val createdAt = reader.i64()
                val appVersion = reader.str()
                val sortCode = reader.u8()
                val sortMode = SORT_CODES.entries.firstOrNull { it.value == sortCode }?.key ?: invalid("sort mode")
                repeat(reader.count()) { read += reader.entry() }
                if (reader.remaining() != 0) invalid("trailing bytes")
                BackupPayload(createdAt, appVersion, sortMode, read.toList()).also(::validate)
            }
        } catch (e: BufferUnderflowException) {
            throw InvalidPayloadException("truncated: $e")
        }
    }

    private fun validate(payload: BackupPayload) {
        val entryIds = HashSet<String>()
        val versionIds = HashSet<String>()
        for (entry in payload.entries) {
            if (entry.id.isEmpty() || !entryIds.add(entry.id)) invalid("entry id")
            if (entry.versions.isEmpty()) invalid("entry without versions")
            entry.versions.forEachIndexed { index, version ->
                if (version.versionNo != index + 1) invalid("version numbers")
                if (version.id.isEmpty() || !versionIds.add(version.id)) invalid("version id")
                if (version.fields.title.isBlank() || version.password.isEmpty()) invalid("empty title or password")
            }
        }
    }

    private fun List<BackupEntry>.wipeAll() = forEach { entry -> entry.versions.forEach { it.password.fill(0) } }

    private fun invalid(rule: String): Nothing = throw InvalidPayloadException(rule)

    private fun Sink.write(payload: BackupPayload) {
        u16(PAYLOAD_VERSION)
        i64(payload.createdAt)
        str(payload.appVersion)
        u8(checkNotNull(SORT_CODES[payload.sortMode]))
        u32(payload.entries.size.toLong())
        for (entry in payload.entries) {
            str(entry.id)
            i64(entry.createdAt)
            i64(entry.sortIndex)
            u32(entry.versions.size.toLong())
            entry.versions.forEach { writeVersion(it) }
        }
    }

    private fun Sink.writeVersion(version: BackupVersion) {
        str(version.id)
        u32(version.versionNo.toLong())
        i64(version.createdAt)
        str(version.fields.title)
        optStr(version.fields.url)
        optStr(version.fields.username)
        u32(version.password.size.toLong())
        bytes(version.password)
        optStr(version.changeNote)
    }

    private fun Reader.entry(): BackupEntry {
        val id = str()
        val createdAt = i64()
        val sortIndex = i64()
        val versions = mutableListOf<BackupVersion>()
        wipingOnFailure({ versions.forEach { it.password.fill(0) } }) { repeat(count()) { versions += version() } }
        return BackupEntry(id, createdAt, sortIndex, versions.toList())
    }

    private fun Reader.version(): BackupVersion {
        val id = str()
        val versionNo = count()
        val createdAt = i64()
        val title = str()
        val url = optStr()
        val username = optStr()
        val password = password()
        val changeNote = wipingOnFailure({ password.fill(0) }) { optStr() }
        return BackupVersion(id, versionNo, createdAt, EntryFields(title, url, username), password, changeNote)
    }
}

/** Runs [block]; if it throws, [wipe] runs before the exception goes on. */
private inline fun <T> wipingOnFailure(
    wipe: () -> Unit,
    block: () -> T,
): T =
    try {
        block()
    } catch (
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        wipe()
        throw e
    }

/** Where [PayloadCodec] writes: first a counter for the exact size, then the buffer. */
private interface Sink {
    fun u8(value: Int)

    fun u16(value: Int)

    fun u32(value: Long)

    fun i64(value: Long)

    fun bytes(value: ByteArray)

    fun str(value: String) {
        val utf8 = value.toByteArray(StandardCharsets.UTF_8)
        u32(utf8.size.toLong())
        bytes(utf8)
    }

    fun optStr(value: String?) {
        if (value == null) {
            u8(0)
        } else {
            u8(1)
            str(value)
        }
    }
}

private class CountingSink : Sink {
    var size = 0L
        private set

    override fun u8(value: Int) {
        size += Byte.SIZE_BYTES
    }

    override fun u16(value: Int) {
        size += Short.SIZE_BYTES
    }

    override fun u32(value: Long) {
        size += Int.SIZE_BYTES
    }

    override fun i64(value: Long) {
        size += Long.SIZE_BYTES
    }

    override fun bytes(value: ByteArray) {
        size += value.size
    }
}

private class BufferSink(
    size: Int,
) : Sink {
    val buffer: ByteBuffer = ByteBuffer.allocate(size)

    override fun u8(value: Int) {
        buffer.put(value.toByte())
    }

    override fun u16(value: Int) {
        buffer.putShort(value.toShort())
    }

    override fun u32(value: Long) {
        buffer.putInt(value.toInt())
    }

    override fun i64(value: Long) {
        buffer.putLong(value)
    }

    override fun bytes(value: ByteArray) {
        buffer.put(value)
    }
}

/** Reads big-endian fields; every length is checked against what is left before anything is allocated. */
private class Reader(
    private val buffer: ByteBuffer,
) {
    fun remaining() = buffer.remaining()

    fun u8(): Int = buffer.get().toUByte().toInt()

    fun u16(): Int = buffer.short.toUShort().toInt()

    fun i64(): Long = buffer.long

    /** A u32 used as a count or version number. */
    fun count(): Int {
        val value = buffer.int.toUInt().toLong()
        if (value > Int.MAX_VALUE) throw InvalidPayloadException("count too large")
        return value.toInt()
    }

    fun str(): String {
        val bytes = sized()
        return try {
            strictUtf8().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            throw InvalidPayloadException("bad UTF-8: $e")
        }
    }

    fun optStr(): String? =
        when (u8()) {
            0 -> null
            1 -> str()
            else -> throw InvalidPayloadException("optional flag")
        }

    /** Password bytes, checked to be valid UTF-8 without keeping the decoded characters. */
    fun password(): ByteArray {
        val bytes = sized()
        var chars: CharBuffer? = null
        try {
            chars = strictUtf8().decode(ByteBuffer.wrap(bytes))
        } catch (e: CharacterCodingException) {
            bytes.fill(0)
            throw InvalidPayloadException("bad UTF-8 password: $e")
        } finally {
            chars?.let { it.array().fill('\u0000') }
        }
        return bytes
    }

    private fun sized(): ByteArray {
        val length = count()
        if (length > buffer.remaining()) throw BufferUnderflowException()
        return ByteArray(length).also { buffer.get(it) }
    }

    private fun strictUtf8() =
        StandardCharsets.UTF_8
            .newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
}
