import org.junit.Assert.assertEquals
import org.junit.Test

class SecureWindowInventoryTest {
    private val wrappers =
        listOf(
            KotlinSource(
                "ui/designsystem/secure/SecureWindows.kt",
                "@Composable\nfun SecureDialog(\n) {\n}\n\nfun SecurePopup(content: () -> Unit) {}\n\nprivate fun helper() {}\n",
            ),
        )

    private fun scan(text: String) = SecureWindowInventory.of(wrappers, listOf(KotlinSource("ui/a/A.kt", text.trimIndent())))

    private fun assertWindows(
        text: String,
        vararg windows: String,
    ) {
        val inventory = scan(text)
        assertEquals(emptyList<String>(), inventory.problems)
        assertEquals(windows.toList(), inventory.windows)
    }

    @Test
    fun callerIsFoundForOneLineAndMultiLineSignatures() =
        assertWindows(
            """
            import x.secure.SecureDialog

            @Composable
            private fun First() {
                if (open) {
                    SecureDialog(onDismissRequest = {})
                }
            }

            @Composable
            internal fun <T> Second(
                a: T,
                b: () -> Unit,
            ) {
                Column {
                }
                SecurePopup {
                }
            }
            """,
            "A.kt First",
            "A.kt Second",
        )

    @Test
    fun expressionBodyAndMemberFunctionAreFound() =
        assertWindows(
            """
            fun Short() = SecurePopup { }

            class Screen {
                fun other() {
                }

                fun Show(
                    a: Int,
                ) =
                    SecureDialog()
            }
            """,
            "A.kt Short",
            "A.kt Show",
        )

    @Test
    fun commentsAndStringsDoNotCount() =
        assertWindows(
            """
            /** Opens a [SecureDialog]: SecureDialog(). */
            fun A() {
                // SecureDialog()
                log("SecureDialog(")
                NotSecureDialog()
            }
            """,
        )

    @Test
    fun aliasReferenceAndTopLevelLambdaAreProblems() {
        val direct = "call a secure window wrapper directly, by its own name"
        assertEquals(listOf("ui/a/A.kt:1: $direct"), scan("import x.secure.SecureDialog as D").problems)
        assertEquals(listOf("ui/a/A.kt:2: $direct"), scan("fun A() {\n    show(::SecureDialog)\n}").problems)
        assertEquals(
            listOf("ui/a/A.kt:5: call a secure window wrapper inside a named function"),
            scan("fun A() {\n}\n\nval b = {\n    SecureDialog()\n}").problems,
        )
    }

    @Test
    fun noWrapperIsAProblem() {
        assertEquals(1, SecureWindowInventory.of(emptyList(), emptyList()).problems.size)
    }
}
