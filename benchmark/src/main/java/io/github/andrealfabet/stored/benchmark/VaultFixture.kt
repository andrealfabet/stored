package io.github.andrealfabet.stored.benchmark

import android.app.Instrumentation
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import java.io.ByteArrayOutputStream
import java.util.regex.Pattern

/**
 * Prepares the vault the benchmarks measure, through Stored's own screens (REQ-33.8, spec 5 ADR-35): onboarding with
 * a fake PIN, then "Import backup" of the sample file `bench-vault.stored`. The release code has no other way in.
 *
 * With a vault that has another PIN the unlock fails and the scenario stops; nothing in that vault changes.
 */
class VaultFixture(
    private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation(),
) {
    private val device = UiDevice.getInstance(instrumentation)
    val ui = StoredUi(device)

    /** Leaves Stored unlocked on a list of [ENTRIES] entries. A vault prepared by an earlier run is used again. */
    @RequiresApi(Build.VERSION_CODES.S)
    fun prepareLargeVault() {
        openVault()
        if (ui.findOrNull(By.text(HISTORY_TITLE), StoredUi.SHORT_MILLIS) == null) importSample()
    }

    /** Cold start, then the PIN; creates the vault first when there is none. */
    fun openVault() {
        ui.restart()
        // Whichever of the two screens comes up.
        val title = ui.find(By.text(Pattern.compile("$CREATE_PIN|$LOCKED"))).text
        if (title == CREATE_PIN) createVault() else ui.enterPin(PIN)
        ui.find(By.desc(SETTINGS), UNLOCK_MILLIS)
    }

    /** From the lock screen to the list of the sample vault. */
    fun unlock() {
        ui.find(By.text(LOCKED))
        ui.enterPin(PIN)
        ui.find(By.text(HISTORY_TITLE), UNLOCK_MILLIS)
    }

    /** Replaces the vault with the sample file, after checking what the summary says it holds (REQ-29.1). */
    @RequiresApi(Build.VERSION_CODES.S)
    fun importSample() {
        try {
            pushSample()
            ui.tap(By.desc(SETTINGS))
            ui.tap(By.text("Import backup"))
            ui.pickDownload(FILE_NAME)
            ui.type("Password backup", BACKUP_PASSWORD)
            // Enabled once the password is in the field (REQ-28.3).
            ui.press("Buka file")
            ui.find(By.text("File berhasil dibuka"), IMPORT_MILLIS)
            ui.find(By.text(ENTRIES.toString()))
            ui.find(By.text(VERSIONS.toString()))
            ui.press("Ganti vault dengan backup")
            ui.find(By.text(HISTORY_TITLE), IMPORT_MILLIS)
        } finally {
            device.executeShellCommand("rm -f $DEVICE_PATH")
        }
    }

    private fun createVault() {
        ui.enterPin(PIN)
        ui.press(CONTINUE)
        ui.find(By.text(REPEAT_PIN))
        ui.enterPin(PIN)
        ui.press(CONTINUE)
        ui.waitGone(By.text(REPEAT_PIN), UNLOCK_MILLIS)
        // The fingerprint offer shows only on a device with a fingerprint enrolled (REQ-2.1).
        if (ui.findOrNull(By.text(LATER), StoredUi.SHORT_MILLIS) != null) ui.tap(By.text(LATER))
    }

    /**
     * Writes the sample file as the shell user, so neither app needs a storage permission. No shell reads the command
     * line, so there is no `>` redirection, hence `dd`.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun pushSample() {
        val bytes =
            instrumentation.context.assets
                .open(ASSET)
                .use { it.readBytes() }
        val (stdout, stdin) = instrumentation.uiAutomation.executeShellCommandRw("dd of=$DEVICE_PATH")
        ParcelFileDescriptor.AutoCloseOutputStream(stdin).use { it.write(bytes) }
        // End of output means dd has finished writing.
        ParcelFileDescriptor.AutoCloseInputStream(stdout).use { it.copyTo(ByteArrayOutputStream()) }
        val written = device.executeShellCommand("stat -c %s $DEVICE_PATH").trim()
        check(written == bytes.size.toString()) { "Sample file not written: '$written' of ${bytes.size} bytes" }
    }

    companion object {
        /** Fake, for benchmark vaults only (REQ-32.4). */
        const val PIN = "284617"

        /** Same values as `BenchmarkVault` in the unit tests of `:app`, which writes the sample file. */
        const val BACKUP_PASSWORD = "benchmark-vault-palsu"
        const val HISTORY_TITLE = "AA Riwayat panjang"
        const val ENTRIES = 1_001
        const val VERSIONS = 5_050

        /** Versions of the entry [HISTORY_TITLE]. */
        const val HISTORY_VERSIONS = 50

        private const val ASSET = "bench-vault.stored"
        private const val FILE_NAME = "stored-bench-vault.stored"
        private const val DEVICE_PATH = "/sdcard/Download/$FILE_NAME"
        private const val CREATE_PIN = "Buat PIN"
        private const val REPEAT_PIN = "Ulangi PIN"
        private const val LOCKED = "Stored terkunci"
        private const val CONTINUE = "Lanjut"
        private const val LATER = "Nanti saja"
        private const val SETTINGS = "Pengaturan"
        private const val UNLOCK_MILLIS = 30_000L
        private const val IMPORT_MILLIS = 60_000L
    }
}
