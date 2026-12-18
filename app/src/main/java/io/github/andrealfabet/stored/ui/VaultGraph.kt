package io.github.andrealfabet.stored.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.andrealfabet.stored.ui.vault.EmptyVaultScreen

/** Routes inside an open vault. The whole graph is dropped on lock (StoredRoot). */
private object VaultRoutes {
    const val LIST = "vault"
}

/**
 * The vault graph. Its start screen is the first screen after setup and after every unlock (REQ-6.6).
 * Adding an entry (spec 2) and Settings (task 13.1) are not there yet; their buttons do nothing for now.
 */
@Composable
fun VaultNavHost() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = VaultRoutes.LIST) {
        composable(VaultRoutes.LIST) { EmptyVaultScreen(onAddEntry = {}, onSettings = {}) }
    }
}
