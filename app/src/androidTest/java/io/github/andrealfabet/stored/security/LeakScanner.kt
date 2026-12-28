package io.github.andrealfabet.stored.security

import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import android.os.Parcel
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

/**
 * Looks for fake secrets in the places Android may write to disk or show outside Stored (REQ-34.5, ADR-41): saved
 * state, the device log, notifications and file names. [markers] maps a name for messages to the text to look for;
 * findings name the marker and never repeat its text.
 */
class LeakScanner(
    private val markers: Map<String, String>,
) : Application.ActivityLifecycleCallbacks {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val startMillis = System.currentTimeMillis()

    /** The parcelled saved state of the last Activity that was saved, or null. */
    @Volatile
    var savedState: ByteArray? = null
        private set

    fun start() = (context.applicationContext as Application).registerActivityLifecycleCallbacks(this)

    fun stop() = (context.applicationContext as Application).unregisterActivityLifecycleCallbacks(this)

    fun forgetSavedState() {
        savedState = null
    }

    /** "Post": Compose, navigation and SavedStateHandle write after Activity.onSaveInstanceState has returned. */
    override fun onActivityPostSaveInstanceState(
        activity: Activity,
        outState: Bundle,
    ) {
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(outState)
            savedState = parcel.marshall()
        } finally {
            parcel.recycle()
        }
    }

    fun inSavedState(): List<String> {
        val bytes = checkNotNull(savedState) { "No saved state was captured" }
        val found = markers.filterValues { text -> encodings(text).any { bytes.contains(it) } }
        return found.keys.map { "saved state: $it" }
    }

    /** Every process, not only Stored: the system may log what Stored hands to it. */
    fun inLog(): List<String> {
        val since = "%d.%03d".format(startMillis / MILLIS, startMillis % MILLIS)
        val fd = instrumentation.uiAutomation.executeShellCommand("logcat -d -v epoch -T $since")
        val found = sortedSetOf<String>()
        ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().useLines { lines ->
            for (line in lines) {
                for ((name, text) in markers) if (text in line) found += "log: $name in \"${redacted(line)}\""
            }
        }
        return found.toList()
    }

    fun inNotifications(): List<String> =
        context.getSystemService(NotificationManager::class.java).activeNotifications.map { "notification: ${it.id}" }

    /** The whole private folder: filesDir, cacheDir, noBackupFilesDir, databases and preferences. */
    fun inFileNames(): List<String> =
        context.dataDir
            .walkTopDown()
            .map(File::getName)
            .flatMap { file -> markers.filterValues { it in file }.keys }
            .map { "file name: $it" }
            .toList()

    fun everywhere(): List<String> = inSavedState() + inLog() + inNotifications() + inFileNames()

    private fun redacted(line: String) = markers.entries.fold(line) { s, (name, text) -> s.replace(text, "<$name>") }

    /** As a string (UTF-8 or UTF-16), and as a CharArray, which a Parcel stores as one Int per character. */
    private fun encodings(text: String) =
        listOf(text.toByteArray(), text.toByteArray(Charsets.UTF_16LE), text.toByteArray(Charsets.UTF_32LE))

    private fun ByteArray.contains(part: ByteArray): Boolean =
        (0..size - part.size).any { start -> part.indices.all { this[start + it] == part[it] } }

    override fun onActivityCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) = Unit

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(
        activity: Activity,
        outState: Bundle,
    ) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit

    private companion object {
        const val MILLIS = 1_000
    }
}
