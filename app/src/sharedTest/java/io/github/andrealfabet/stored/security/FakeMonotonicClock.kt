package io.github.andrealfabet.stored.security

/** Test clock: [advance] moves monotonic time, [reboot] restarts it near 0 under a new boot count. */
class FakeMonotonicClock(
    var now: Long = 1_000_000,
    var boot: Int = 1,
) : MonotonicClock {
    override fun elapsedRealtime() = now

    override fun bootCount() = boot

    fun advance(millis: Long) {
        now += millis
    }

    fun reboot(uptimeMillis: Long = 5_000) {
        boot++
        now = uptimeMillis
    }
}
