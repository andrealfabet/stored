package io.github.andrealfabet.stored.security

import android.os.Trace
import java.util.concurrent.atomic.AtomicInteger

/**
 * Async trace sections that Perfetto shows, for measuring unlock without the KDF (task 12.5, REQ-NF.2) and
 * later Macrobenchmark (spec 5). Async because a coroutine may end a section on another thread. Section
 * names are fixed strings: never a PIN, a key or an entry title.
 */
interface PerfTrace {
    /** Starts [name] and returns the cookie for [end]. */
    fun begin(name: String): Int

    fun end(
        name: String,
        cookie: Int,
    )

    /** For JVM tests, where android.os.Trace does not exist. */
    object None : PerfTrace {
        override fun begin(name: String) = 0

        override fun end(
            name: String,
            cookie: Int,
        ) = Unit
    }
}

class AndroidPerfTrace : PerfTrace {
    private val cookies = AtomicInteger()

    override fun begin(name: String): Int = cookies.incrementAndGet().also { Trace.beginAsyncSection(name, it) }

    override fun end(
        name: String,
        cookie: Int,
    ) = Trace.endAsyncSection(name, cookie)
}

/** Runs [block], which does not suspend, inside the async section [name]. */
inline fun <T> PerfTrace.traced(
    name: String,
    block: () -> T,
): T {
    val cookie = begin(name)
    try {
        return block()
    } finally {
        end(name, cookie)
    }
}

/** Runs [block] inside the async section [name]. */
internal suspend inline fun <T> PerfTrace.section(
    name: String,
    block: suspend () -> T,
): T {
    val cookie = begin(name)
    try {
        return block()
    } finally {
        end(name, cookie)
    }
}
