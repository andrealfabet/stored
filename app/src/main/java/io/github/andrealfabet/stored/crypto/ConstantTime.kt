package io.github.andrealfabet.stored.crypto

/**
 * Compares two secrets without stopping at the first difference, so timing says nothing about the content
 * (spec 2 SaveEntryVersion, spec 3 ADR-20).
 */
fun constantTimeEquals(
    a: CharArray,
    b: CharArray,
): Boolean {
    var diff = a.size xor b.size
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = if (i < a.size) a[i].code else 0
        val y = if (i < b.size) b[i].code else 0
        diff = diff or (x xor y)
    }
    return diff == 0
}
