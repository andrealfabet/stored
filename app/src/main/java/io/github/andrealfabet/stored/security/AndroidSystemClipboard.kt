package io.github.andrealfabet.stored.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import java.nio.CharBuffer

/** [SystemClipboard] on [ClipboardManager]. */
class AndroidSystemClipboard(
    context: Context,
) : SystemClipboard {
    private val manager = context.getSystemService(ClipboardManager::class.java)

    /**
     * The clip text wraps [chars] instead of copying them into a String here; the platform still turns it into a
     * String when it sends the clip to the system (an exception REQ-20.8 allows, design.md section 9).
     */
    override fun writeSecret(
        chars: CharArray,
        token: String,
    ) {
        val clip = ClipData.newPlainText(LABEL, CharBuffer.wrap(chars))
        clip.description.extras =
            PersistableBundle().apply {
                putBoolean(sensitiveKey(), true)
                putString(TOKEN_KEY, token)
            }
        manager.setPrimaryClip(clip)
    }

    /** `getPrimaryClipDescription()` returns null when Stored has no focus, and for an empty clipboard. */
    override fun readToken(): ClipToken {
        val description = manager.primaryClipDescription ?: return ClipToken.Unknown
        return ClipToken.Readable(description.extras?.getString(TOKEN_KEY))
    }

    override fun clear() {
        manager.clearPrimaryClip()
    }

    companion object {
        const val LABEL = "Stored"
        const val TOKEN_KEY = "io.github.andrealfabet.stored.CLIP_TOKEN"

        /** `ClipDescription.EXTRA_IS_SENSITIVE` from API 33; the same string as a plain extra below it. */
        fun sensitiveKey(): String =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ClipDescription.EXTRA_IS_SENSITIVE
            } else {
                "android.content.extra.IS_SENSITIVE"
            }
    }
}
