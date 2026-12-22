package io.github.andrealfabet.stored.ui.settings

/**
 * What the Data section of Settings can do (REQ-26.1). [onImport] is null until import exists (STR-30): the row is
 * shown, inactive.
 */
class DataActions(
    val onBackup: () -> Unit,
    val onImport: (() -> Unit)? = null,
)
