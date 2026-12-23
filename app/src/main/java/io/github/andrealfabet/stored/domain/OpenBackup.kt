package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.crypto.AuthenticationFailedException
import io.github.andrealfabet.stored.data.backup.BackupContainer
import io.github.andrealfabet.stored.data.backup.BackupHeader
import io.github.andrealfabet.stored.data.backup.BackupKdf
import io.github.andrealfabet.stored.data.backup.BackupPayload
import io.github.andrealfabet.stored.data.backup.DocumentAccess
import io.github.andrealfabet.stored.data.backup.DocumentInfo
import io.github.andrealfabet.stored.data.backup.HeaderRead
import io.github.andrealfabet.stored.data.backup.InvalidPayloadException
import io.github.andrealfabet.stored.data.backup.PayloadCodec
import io.github.andrealfabet.stored.security.PerfTrace
import io.github.andrealfabet.stored.security.traced
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** What the first bytes of the chosen file say (REQ-28.2). */
sealed interface HeaderCheck {
    /** A Stored backup this version can open; [file] fills the card of `ui-13`. */
    data class Ok(
        val file: DocumentInfo,
    ) : HeaderCheck

    /** "File ini bukan backup Stored." */
    data object NotStored : HeaderCheck

    /** "Versi file backup ini tidak didukung." */
    data object Unsupported : HeaderCheck

    /** "File backup tidak bisa dibuka.": too large, cut short, out-of-bounds costs, or unreadable. */
    data object Unsafe : HeaderCheck
}

/** A decrypted, valid backup, held only by the import screen's ViewModel until it is applied or dropped. */
class OpenedBackup(
    val payload: BackupPayload,
) {
    /** "Backup dibuat", "Entri", "Versi di riwayat" (REQ-29.1). */
    val createdAt: Long get() = payload.createdAt
    val entries: Int get() = payload.entries.size
    val versions: Int get() = payload.versionCount

    fun wipe() = payload.wipe()
}

/** How "Buka file" ended (REQ-28.4 to REQ-28.6). */
sealed interface OpenResult {
    class Opened(
        val backup: OpenedBackup,
    ) : OpenResult

    /** "Password salah atau file rusak." (GCM failed; never more detail). */
    data object WrongPassword : OpenResult

    /** "File backup rusak dan tidak bisa diimport.": the password was right, the content is not valid. */
    data object Corrupt : OpenResult

    /** "File backup tidak bisa dibuka.": the header changed meanwhile, or there was not enough memory. */
    data object Unsafe : OpenResult
}

/**
 * Step 1 of import (REQ-28): checks the header of the chosen document, then with the password derives the key and
 * decrypts the whole file in memory, off the main thread. Nothing in the vault, the prefs or the snapshot changes
 * here (REQ-28.7). The password, the key and the decrypted bytes are zero-filled whatever happens.
 */
class OpenBackup(
    private val documents: DocumentAccess,
    private val container: BackupContainer = BackupContainer(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Sections of [BackupTraces] (REQ-NF.12). */
    private val trace: PerfTrace = PerfTrace.None,
) {
    suspend fun readHeader(uri: String): HeaderCheck =
        withContext(io) {
            val info = documents.info(uri)
            val bytes = readFile(uri)
            if (info == null || bytes == null) {
                HeaderCheck.Unsafe
            } else {
                when (val read = BackupHeader.read(bytes, bytes.size.toLong())) {
                    is HeaderRead.Ok -> {
                        // A snapshot never comes from outside the app (ADR-27).
                        if (read.header.kdf == BackupKdf.Argon2id) HeaderCheck.Ok(info) else HeaderCheck.Unsupported
                    }

                    HeaderRead.NotStored -> {
                        HeaderCheck.NotStored
                    }

                    HeaderRead.Unsupported -> {
                        HeaderCheck.Unsupported
                    }

                    HeaderRead.Unsafe -> {
                        HeaderCheck.Unsafe
                    }
                }
            }
        }

    /**
     * Opens the document with [password], which is wiped. If the caller is cancelled (the vault locked) after the
     * file was decrypted, the decrypted backup is wiped here, as nobody else will ever see it (REQ-31.1).
     */
    suspend fun open(
        uri: String,
        password: CharArray,
    ): OpenResult {
        var result: OpenResult? = null
        val cookie = trace.begin(BackupTraces.OPEN)
        return try {
            withContext(io) { openFile(uri, password).also { result = it } }
        } catch (e: CancellationException) {
            (result as? OpenResult.Opened)?.backup?.wipe()
            throw e
        } finally {
            password.fill('\u0000')
            trace.end(BackupTraces.OPEN, cookie)
        }
    }

    // Each failure is a result for the screen with a fixed message; no detail may be shown or logged (REQ-28.5).
    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    private fun openFile(
        uri: String,
        password: CharArray,
    ): OpenResult {
        val file = readFile(uri)
        val header = file?.let { (BackupHeader.read(it, it.size.toLong()) as? HeaderRead.Ok)?.header }
        if (file == null || header == null || header.kdf != BackupKdf.Argon2id) return OpenResult.Unsafe
        var key: ByteArray? = null
        var plain: ByteArray? = null
        return try {
            key = trace.traced(BackupTraces.OPEN_ARGON2) { container.passwordKey(password, header) }
            plain = container.open(file, key)
            OpenResult.Opened(OpenedBackup(PayloadCodec.decode(plain)))
        } catch (e: AuthenticationFailedException) {
            OpenResult.WrongPassword
        } catch (e: InvalidPayloadException) {
            OpenResult.Corrupt
        } catch (e: OutOfMemoryError) {
            OpenResult.Unsafe
        } finally {
            key?.fill(0)
            plain?.fill(0)
        }
    }

    /** The whole document, or null when it cannot be read or is larger than any backup may be. */
    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    private fun readFile(uri: String): ByteArray? =
        try {
            documents.read(uri, BackupHeader.MAX_FILE_BYTES)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        }
}
