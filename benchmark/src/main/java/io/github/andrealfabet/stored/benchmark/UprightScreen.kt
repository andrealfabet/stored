package io.github.andrealfabet.stored.benchmark

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.rules.ExternalResource

/**
 * Holds the screen upright during a test, then lets it turn again. An emulator can start on its side, where part of the
 * PIN pad is off screen and the measured layout is not the one a phone in the hand shows.
 */
class UprightScreen : ExternalResource() {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    override fun before() = device.setOrientationNatural()

    override fun after() = device.unfreezeRotation()
}
