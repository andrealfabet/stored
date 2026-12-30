package io.github.andrealfabet.stored.domain

/** The list orders of the "Urutkan daftar" sheet (REQ-18.2). Stored by [name] in ListPrefs. */
enum class SortMode {
    /** Title, A to Z. The default. */
    AZ,

    /** Title, Z to A. */
    ZA,

    /** Current version's time, newest first ("Terakhir diubah"). */
    RECENT,

    /** `sort_index`, set by dragging. */
    MANUAL,
    ;

    companion object {
        val DEFAULT = AZ
    }
}
