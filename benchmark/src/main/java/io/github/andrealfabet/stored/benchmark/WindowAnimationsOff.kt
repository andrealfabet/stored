package io.github.andrealfabet.stored.benchmark

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.rules.ExternalResource

/**
 * Turns the system's window animations off during a test and puts the old values back after it (spec 5 ADR-48).
 *
 * Killing Stored again and again while its window still slides in leaves a splash window stuck on top of it on the
 * API 37 emulator. Stored then drops every touch on the PIN pad, as it must for a covered window (REQ-7.3). Animations
 * inside the app follow another setting and stay as they are.
 */
class WindowAnimationsOff : ExternalResource() {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val before = mutableMapOf<String, String>()

    override fun before() {
        for (name in SETTINGS) {
            before[name] = device.executeShellCommand("settings get global $name").trim()
            device.executeShellCommand("settings put global $name 0")
        }
    }

    override fun after() {
        for ((name, value) in before) {
            val restore = if (value == UNSET) "delete global $name" else "put global $name $value"
            device.executeShellCommand("settings $restore")
        }
    }

    private companion object {
        val SETTINGS = listOf("window_animation_scale", "transition_animation_scale")

        /** What `settings get` prints for a setting that was never written. */
        const val UNSET = "null"
    }
}
