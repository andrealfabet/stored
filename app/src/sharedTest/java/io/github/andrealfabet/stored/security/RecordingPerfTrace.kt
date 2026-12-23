package io.github.andrealfabet.stored.security

/** [PerfTrace] that records "begin <name>" and "end <name>" in order, for tests of trace sections. */
class RecordingPerfTrace : PerfTrace {
    val events = mutableListOf<String>()

    override fun begin(name: String): Int {
        events += "begin $name"
        return events.size
    }

    override fun end(
        name: String,
        cookie: Int,
    ) {
        events += "end $name"
    }
}
