package io.github.andrealfabet.stored.security

import androidx.fragment.app.FragmentActivity
import javax.crypto.Cipher

/**
 * [BiometricGate] for tests. [next] decides what the "prompt" returns; [Outcome.Success] hands back the
 * very cipher it got, which the fake Keystore has already initialised, as BiometricPrompt would after a
 * fingerprint.
 */
class FakeBiometricGate(
    var available: Boolean = true,
    var next: Outcome = Outcome.Success,
) : BiometricGate {
    enum class Outcome { Success, Cancelled, Failed }

    var prompts = 0
        private set

    override fun isAvailable() = available

    override suspend fun authenticate(
        activity: FragmentActivity,
        cipher: Cipher,
        text: BiometricPromptText,
    ): BiometricResult = resultFor(cipher)

    fun resultFor(cipher: Cipher): BiometricResult {
        prompts++
        return when (next) {
            Outcome.Success -> BiometricResult.Success(cipher)
            Outcome.Cancelled -> BiometricResult.Cancelled
            Outcome.Failed -> BiometricResult.Failed(7)
        }
    }
}
