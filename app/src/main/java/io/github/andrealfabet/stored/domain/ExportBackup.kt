package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.data.EntryVersions
import io.github.andrealfabet.stored.data.UnreadableEntryException
import io.github.andrealfabet.stored.data.backup.BackupContainer
import io.github.andrealfabet.stored.data.backup.BackupPayload
import io.github.andrealfabet.stored.data.backup.DocumentAccess
import io.github.andrealfabet.stored.data.backup.PayloadCodec
import io.github.andrealfabet.stored.security.PerfTrace
import io.github.andrealfabet.stored.security.traced
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** How "Pilih lokasi dan simpan" ended (REQ-26.7, REQ-26.8, REQ-26.11). */
sealed interface ExportResult {
    /** "Backup tersimpan". */
    data object Saved : ExportResult

    /** "Backup gagal dibuat. Coba lagi.": nothing usable was left at the chosen location. */
    data object Failed : ExportResult

    /** "Backup gagal: ada data yang tidak bisa dibaca.": a password failed to decrypt; nothing was written. */
    data object Unreadable : ExportResult
}

/** What [ExportBackup] needs besides the entries and the document. */
class ExportSettings(
    /** Argon2id costs for a new file; [io.github.andrealfabet.stored.crypto.BackupKdfCalibrator.calibrate]. */
    val params: () -> Argon2Params,
    val sortMode: suspend () -> SortMode,
    val appVersion: String,
    val now: () -> Long = System::currentTimeMillis,
    /** Sections of [BackupTraces] (REQ-NF.12). */
    val trace: PerfTrace = PerfTrace.None,
)

/**
 * Writes the whole vault to the document at a URI the user chose (REQ-26, REQ-27, spec 4 ADR-26):
 * 1. build and encode the payload, derive the key, seal;
 * 2. write the file to [tempDir] and open it again with the same key, comparing the payload;
 * 3. copy it to the document and read the document back, comparing every byte.
 *
 * Anything but success deletes the document, as far as the provider allows (REQ-26.8), including cancellation
 * when the vault locks (REQ-31.3). The temporary file always goes. The password, the key, the payload and every
 * decrypted copy are zero-filled before returning (REQ-27.6).
 */
class ExportBackup(
    private val store: EntryVersions,
    private val documents: DocumentAccess,
    private val tempDir: File,
    private val settings: ExportSettings,
    private val container: BackupContainer = BackupContainer(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /** Exports to [uri]; [password] is wiped. */
    suspend operator fun invoke(
        uri: String,
        password: CharArray,
    ): ExportResult {
        var saved = false
        val cookie = settings.trace.begin(BackupTraces.EXPORT)
        try {
            val result = attempt { withContext(io) { export(uri, password) } }
            saved = result == ExportResult.Saved
            return result
        } finally {
            password.fill('\u0000')
            if (!saved) withContext(NonCancellable + io) { documents.delete(uri) }
            settings.trace.end(BackupTraces.EXPORT, cookie)
        }
    }

    // Any failure means "Backup gagal dibuat", with no detail to show or log (REQ-26.8).
    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private suspend fun export(
        uri: String,
        password: CharArray,
    ): ExportResult {
        val payload =
            try {
                BackupPayload(settings.now(), settings.appVersion, settings.sortMode(), store.exportAll())
            } catch (e: UnreadableEntryException) {
                return ExportResult.Unreadable
            }
        val plain = PayloadCodec.encode(payload)
        payload.wipe()
        val temp = File(tempDir, "backup-${System.nanoTime()}.tmp")
        var key: ByteArray? = null
        return try {
            val trace = settings.trace
            val header = container.newHeader(trace.traced(BackupTraces.EXPORT_CALIBRATE) { settings.params() })
            key = trace.traced(BackupTraces.EXPORT_ARGON2) { container.passwordKey(password, header) }
            val sealed = container.seal(plain, header, key)
            currentCoroutineContext().ensureActive()
            writeAndVerifyTemp(temp, sealed, plain, key)
            currentCoroutineContext().ensureActive()
            documents.write(uri, sealed)
            val back = documents.read(uri, sealed.size.toLong())
            if (MessageDigest.isEqual(back, sealed)) ExportResult.Saved else ExportResult.Failed
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ExportResult.Failed
        } finally {
            plain.fill(0)
            key?.fill(0)
            temp.delete()
        }
    }

    private fun writeAndVerifyTemp(
        temp: File,
        sealed: ByteArray,
        plain: ByteArray,
        key: ByteArray,
    ) {
        if (!tempDir.isDirectory) tempDir.mkdirs()
        temp.writeBytes(sealed)
        val opened = container.open(temp.readBytes(), key)
        try {
            check(MessageDigest.isEqual(opened, plain)) { "Backup does not open to what was written" }
        } finally {
            opened.fill(0)
        }
    }

    /** A locked vault or any other failure outside [export]'s own handling is a plain failure (REQ-31.3). */
    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private suspend fun attempt(block: suspend () -> ExportResult): ExportResult =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ExportResult.Failed
        }
}
