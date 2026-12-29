package io.github.andrealfabet.stored.ui.a11y

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.rules.ActivityScenarioRule
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

typealias StoredComposeRule<A> = AndroidComposeTestRule<CheckedActivityRule<A>, A>

/** The Compose rule of every UI test: accessibility checks before each action and after the test (REQ-35.1). */
fun storedComposeRule() = storedAndroidComposeRule<ComponentActivity>()

/** [storedComposeRule] over a given activity. */
inline fun <reified A : ComponentActivity> storedAndroidComposeRule() = storedAndroidComposeRule(A::class.java)

fun <A : ComponentActivity> storedAndroidComposeRule(activity: Class<A>): StoredComposeRule<A> {
    val activityRule = CheckedActivityRule(activity)
    val compose = AndroidComposeTestRule(activityRule) { it.current() }
    // The framework needs API 34; on older devices the tests run without these checks.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        compose.setComposeAccessibilityValidator(StoredA11yValidator())
        // Compose checks before actions only, so a test that just renders a screen would check nothing.
        activityRule.afterTest = { compose.onAllNodes(isRoot()).onFirst().tryPerformAccessibilityChecks() }
    }
    return compose
}

/** Launches the activity and runs [afterTest] when the test passed, while its screen is still up. */
class CheckedActivityRule<A : ComponentActivity>(
    activity: Class<A>,
) : TestRule {
    private val rule = ActivityScenarioRule(activity)

    var afterTest: () -> Unit = {}

    val scenario: ActivityScenario<A> get() = rule.scenario

    fun current(): A {
        var found: A? = null
        scenario.onActivity { found = it }
        return checkNotNull(found) { "The activity is not running" }
    }

    override fun apply(
        base: Statement,
        description: Description,
    ): Statement =
        rule.apply(
            object : Statement() {
                override fun evaluate() {
                    base.evaluate()
                    afterTest()
                }
            },
            description,
        )
}
