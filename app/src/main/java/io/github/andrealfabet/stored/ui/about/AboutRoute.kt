package io.github.andrealfabet.stored.ui.about

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/** "Tentang Stored" (REQ-36.6): the installed version and the bundled licences, no vault data. */
@Composable
fun AboutRoute(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val vm = viewModel { AboutViewModel(installedVersion(context)) { readLicenses(context.assets) } }
    val state by vm.state.collectAsStateWithLifecycle()
    AboutScreen(state, onBack)
}

internal fun installedVersion(context: Context): AppVersion {
    val pm = context.packageManager
    val info =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
    return AppVersion(info.versionName.orEmpty(), info.longVersionCode)
}
