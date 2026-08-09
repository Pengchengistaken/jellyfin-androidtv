package org.jellyfin.androidtv.ui.kiosk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.preference.SystemPreferences
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.liveTvApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import timber.log.Timber

sealed class SimpleLiveTvUiState {
	data object Loading : SimpleLiveTvUiState()
	data class Ready(val channels: List<BaseItemDto>) : SimpleLiveTvUiState()
	data class Error(val message: String) : SimpleLiveTvUiState()
}

class SimpleLiveTvViewModel(
	private val api: ApiClient,
	private val systemPreferences: SystemPreferences,
	private val kioskSessionState: KioskSessionState,
) : ViewModel() {
	private val _uiState = MutableStateFlow<SimpleLiveTvUiState>(SimpleLiveTvUiState.Loading)
	val uiState: StateFlow<SimpleLiveTvUiState> = _uiState.asStateFlow()

	private var retryJob: Job? = null

	val autoPlayEnabled: Boolean
		get() = systemPreferences[SystemPreferences.kioskAutoPlayLastChannel]

	fun canAutoPlayNow(): Boolean = kioskSessionState.canAutoPlayNow()

	fun markAutoPlayed() {
		kioskSessionState.markAutoPlayed()
	}

	fun loadChannels() = load(showLoading = true)

	private fun load(showLoading: Boolean) {
		retryJob?.cancel()
		retryJob = null

		viewModelScope.launch {
			if (showLoading) _uiState.value = SimpleLiveTvUiState.Loading
			runCatching {
				withContext(Dispatchers.IO) {
					api.liveTvApi.getLiveTvChannels(
						addCurrentProgram = true,
						sortBy = setOf(ItemSortBy.SORT_NAME),
						sortOrder = SortOrder.ASCENDING,
					).content.items
				}
			}.fold(
				onSuccess = { rawChannels ->
					val channels = LiveTvChannelFilters.applyKioskChannelOrder(rawChannels)
					val removed = rawChannels.size - channels.size
					if (removed > 0) {
						Timber.i(
							"Loaded %d live TV channels (removed %d 4K/duplicates)",
							channels.size,
							removed,
						)
					} else {
						Timber.i("Loaded %d live TV channels", channels.size)
					}
					_uiState.value = SimpleLiveTvUiState.Ready(channels)
				},
				onFailure = { error ->
					Timber.e(error, "Failed to load live TV channels")
					_uiState.value = SimpleLiveTvUiState.Error(error.message ?: "Unknown error")
					scheduleRetry()
				},
			)
		}
	}

	/**
	 * Nobody is going to press a button on the error screen, so recover on our
	 * own once the network or the server comes back. The reload is silent to
	 * keep the fault picture on screen instead of flashing the loading state.
	 */
	private fun scheduleRetry() {
		retryJob = viewModelScope.launch {
			delay(RETRY_DELAY_MS)
			retryJob = null
			load(showLoading = false)
		}
	}


	companion object {
		private const val RETRY_DELAY_MS = 5_000L
	}
}
