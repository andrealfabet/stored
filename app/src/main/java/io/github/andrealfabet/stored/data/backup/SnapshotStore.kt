package io.github.andrealfabet.stored.data.backup

import android.content.Context
import io.github.andrealfabet.stored.data.KeyBlobStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The one pre-import snapshot (REQ-30.4, spec 4 ADR-27): a `.stored` file sealed with the snapshot key, in the
 * vault's `noBackupFilesDir` folder, which Android backup never includes. A new snapshot replaces the old one only
 * once it is fully written: it goes to a temporary file first and is then renamed over the old one atomically.
 *
 * [afterTempWritten] exists for tests that need a write to fail half way.
 */
class SnapshotStore(
    private val directory: File,
    private val afterTempWritten: () -> Unit = {},
) {
    private val file = File(directory, FILE_NAME)
    private val pending = File(directory, "$FILE_NAME.tmp")

    /** Writes [sealed] as the snapshot. On failure the previous snapshot, if any, is left as it was. */
    fun write(sealed: ByteArray) {
        try {
            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create snapshot folder")
            FileOutputStream(pending).use { out ->
                out.write(sealed)
                out.fd.sync()
            }
            afterTempWritten()
            Files.move(
                pending.toPath(),
                file.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            pending.delete()
        }
    }

    /** The sealed snapshot, or null when there is none. */
    fun read(): ByteArray? = if (file.isFile) file.readBytes() else null

    /** When the snapshot was made, i.e. just before the import it can undo (REQ-30.1); null when there is none. */
    fun createdAt(): Long? = if (file.isFile) file.lastModified() else null

    fun delete() {
        pending.delete()
        file.delete()
    }

    companion object {
        const val FILE_NAME = "snapshot.stored"

        /** Next to keys.json, in `noBackupFilesDir/vault`. */
        fun forContext(context: Context) = SnapshotStore(File(context.noBackupFilesDir, KeyBlobStore.DIRECTORY_NAME))
    }
}
