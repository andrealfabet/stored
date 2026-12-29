package io.github.andrealfabet.stored.ui.about

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The installed version, as in "Versi 1.0.0 (10000)". */
data class AppVersion(
    val name: String,
    val code: Long,
)

sealed interface AboutUiState {
    data object Loading : AboutUiState

    data class Ready(
        val version: AppVersion,
        val groups: List<LicenseGroup>,
    ) : AboutUiState
}

/** "Tentang Stored" (REQ-36.6). Holds no vault data. */
class AboutViewModel(
    version: AppVersion,
    io: CoroutineDispatcher = Dispatchers.IO,
    readLicenses: () -> List<LicenseGroup>,
) : ViewModel() {
    private val mutableState = MutableStateFlow<AboutUiState>(AboutUiState.Loading)
    val state: StateFlow<AboutUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            val groups = withContext(io) { readLicenses() }
            mutableState.value = AboutUiState.Ready(version, groups)
        }
    }
}
