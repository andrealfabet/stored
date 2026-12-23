package io.github.andrealfabet.stored.ui.settings

/** What the Data section of Settings can do (REQ-26.1). Without [onImport] the import row is shown, inactive. */
class DataActions(
    val onBackup: () -> Unit,
    val onImport: (() -> Unit)? = null,
)
