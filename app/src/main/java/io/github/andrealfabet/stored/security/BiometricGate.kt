package io.github.andrealfabet.stored.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.crypto.Cipher
import kotlin.coroutines.resume

/** Text shown by the system fingerprint prompt. */
data class BiometricPromptText(
    val title: String,
    val negativeButton: String,
    val subtitle: String? = null,
)

sealed interface BiometricResult {
    /** [cipher] is the CryptoObject's cipher, now authenticated for one operation. */
    class Success(
        val cipher: Cipher,
    ) : BiometricResult

    /** The user closed the prompt or pressed the negative button. */
    data object Cancelled : BiometricResult

    /** The prompt ended with an error, such as lockout after too many tries. */
    data class Failed(
        val code: Int,
    ) : BiometricResult
}

/**
 * Fingerprint availability and BiometricPrompt with a CryptoObject (REQ-2, REQ-4, ADR-9). Abstracted so
 * onboarding and the lock screen can be tested with a fake.
 */
interface BiometricGate {
    /** True when BIOMETRIC_STRONG is supported and at least one fingerprint is enrolled (REQ-2.1, REQ-2.2). */
    fun isAvailable(): Boolean

    suspend fun authenticate(
        activity: FragmentActivity,
        cipher: Cipher,
        text: BiometricPromptText,
    ): BiometricResult
}

class AndroidBiometricGate(
    private val context: Context,
) : BiometricGate {
    override fun isAvailable(): Boolean {
        val status = BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG)
        return status == BiometricManager.BIOMETRIC_SUCCESS
    }

    override suspend fun authenticate(
        activity: FragmentActivity,
        cipher: Cipher,
        text: BiometricPromptText,
    ): BiometricResult =
        suspendCancellableCoroutine { cont ->
            val callback =
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        val authenticated = result.cryptoObject?.cipher
                        if (!cont.isActive) return
                        val outcome = authenticated?.let(BiometricResult::Success) ?: BiometricResult.Failed(NO_CIPHER)
                        cont.resume(outcome)
                    }

                    override fun onAuthenticationError(
                        errorCode: Int,
                        errString: CharSequence,
                    ) {
                        if (!cont.isActive) return
                        val cancelled =
                            errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                                errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                                errorCode == BiometricPrompt.ERROR_CANCELED
                        cont.resume(if (cancelled) BiometricResult.Cancelled else BiometricResult.Failed(errorCode))
                    }
                    // onAuthenticationFailed (finger not recognised) keeps the prompt open; nothing to do.
                }
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
            val info =
                BiometricPrompt.PromptInfo
                    .Builder()
                    .setTitle(text.title)
                    .setSubtitle(text.subtitle)
                    .setNegativeButtonText(text.negativeButton)
                    .setAllowedAuthenticators(BIOMETRIC_STRONG)
                    .setConfirmationRequired(false)
                    .build()
            prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
            cont.invokeOnCancellation { prompt.cancelAuthentication() }
        }

    private companion object {
        const val NO_CIPHER = -1
    }
}
