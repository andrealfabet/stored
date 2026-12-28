package io.github.andrealfabet.stored.benchmark

import androidx.test.uiautomator.By

/** What the scenarios look for on Stored's screens. */
internal object Screens {
    val ENTRY = By.text(VaultFixture.HISTORY_TITLE)
    val LAST_ENTRY = By.text("Contoh 1000")
    val COPIED = By.text("Disalin")
    val BACK = By.desc("Kembali")
    val EDIT_TITLE = By.text("Edit entri")
    val HISTORY_ROW = By.desc("Riwayat versi")
    val NEWEST_VERSION = By.descStartsWith("Versi ${VaultFixture.HISTORY_VERSIONS}")
}
