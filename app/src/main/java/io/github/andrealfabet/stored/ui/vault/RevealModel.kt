package io.github.andrealfabet.stored.ui.vault

import io.github.andrealfabet.stored.crypto.AuthenticationFailedException
import io.github.andrealfabet.stored.data.EntryVersions
import io.github.andrealfabet.stored.data.VaultLockedException

/** Seconds the "Lihat password" popup stays open (REQ-15.5). */
const val REVEAL_SECONDS = 60

/** Characters per group in the popup, each group numbered by position (REQ-15.2). */
const val REVEAL_GROUP = 4

/**
 * Kind of a password character, each drawn in its own colour and brightness (REQ-15.3). Upper case also gets an
 * underline, so it does not depend on colour at all.
 */
enum class CharClass { Upper, Lower, Digit, Symbol }

fun charClassOf(c: Char): CharClass =
    when {
        c.isUpperCase() -> CharClass.Upper
        c.isLowerCase() -> CharClass.Lower
        c.isDigit() -> CharClass.Digit
        else -> CharClass.Symbol
    }

/**
 * Index ranges of the groups of a password of [length] characters: 0 until 4, 4 until 8, ... The last group may be
 * shorter. Positions shown to the user are these plus one ("1–4").
 */
fun revealGroups(length: Int): List<IntRange> =
    (0 until length step REVEAL_GROUP).map { start -> start until minOf(start + REVEAL_GROUP, length) }

/**
 * Current password of [entryId] for the popup. Null when the entry is gone or the vault locked meanwhile;
 * [PasswordRead.Failed] when the stored value fails authentication (REQ-14.4).
 */
@Suppress("SwallowedException") // Each failure is a result for the UI; none may log the entry (REQ-8.5).
suspend fun EntryVersions.readForReveal(entryId: String): PasswordRead? =
    try {
        decryptCurrent(entryId)?.let { PasswordRead.Ok(it) }
    } catch (e: AuthenticationFailedException) {
        PasswordRead.Failed
    } catch (e: VaultLockedException) {
        null
    }
