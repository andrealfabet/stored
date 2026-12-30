package io.github.andrealfabet.stored.domain

/**
 * Perfetto section names of backup and import (task 30.4, REQ-NF.12). Each step has its Argon2id work in a section
 * of its own, so the time outside Argon2id is the step minus those sections. Fixed strings only.
 */
object BackupTraces {
    /** "Pilih lokasi dan simpan", after the picker: payload, Argon2id, seal, temp file check, write, read back. */
    const val EXPORT = "stored.backup.export"

    /** The one Argon2id sample that sets the costs of a new file, once per process (ADR-25). */
    const val EXPORT_CALIBRATE = "stored.backup.export.calibrate"

    /** Deriving the key of the new file from the backup password. */
    const val EXPORT_ARGON2 = "stored.backup.export.argon2"

    /** "Buka file": read, Argon2id, decrypt, inflate, decode, validate. */
    const val OPEN = "stored.backup.open"

    /** Deriving the key from the typed password. */
    const val OPEN_ARGON2 = "stored.backup.open.argon2"

    /** "Ganti vault dengan backup": snapshot, then the one replaceAll transaction (no Argon2id). */
    const val IMPORT = "stored.backup.import"
}
