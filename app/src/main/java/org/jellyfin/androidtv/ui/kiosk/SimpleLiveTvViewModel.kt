package org.jellyfin.androidtv.ui.kiosk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.preference.SystemPreferences
import org.jellyfin.androidtv.ui.livetv.TvManager
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.liveTvApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import timber.log.Timber
import java.util.UUID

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

	val autoPlayEnabled: Boolean
		get() = systemPreferences[SystemPreferences.kioskAutoPlayLastChannel]

	val lastChannelId: UUID?
		get() = TvManager.getLastLiveTvChannel()

	val hasAutoPlayed: Boolean
		get() = kioskSessionState.hasAutoPlayed

	fun markAutoPlayed() {
		kioskSessionState.hasAutoPlayed = true
	}

	fun loadChannels() {
		viewModelScope.launch {
			_uiState.value = SimpleLiveTvUiState.Loading
			runCatching {
				withContext(Dispatchers.IO) {
					api.liveTvApi.getLiveTvChannels(
						addCurrentProgram = true,
						sortBy = setOf(ItemSortBy.SORT_NAME),
						sortOrder = SortOrder.ASCENDING,
					).content.items
				}
			}.fold(
				onSuccess = { channels ->
					Timber.i("Loaded %d live TV channels", channels.size)
					_uiState.value = SimpleLiveTvUiState.Ready(channels)
				},
				onFailure = { error ->
					Timber.e(error, "Failed to load live TV channels")
					_uiState.value = SimpleLiveTvUiState.Error(error.message ?: "Unknown error")
				},
			)
		}
	}

	/**
	 * Find a channel whose [BaseItemDto.number] equals [number], or whose
	 * 1-based index in the sorted list matches (for TVs without channel numbers).
	 */
	fun findChannelByNumber(channels: List<BaseItemDto>, number: String): BaseItemDto? {
		val trimmed = number.trim()
		if (trimmed.isEmpty()) return null

		channels.firstOrNull { it.number?.trim() == trimmed }?.let { return it }

		val index = trimmed.toIntOrNull()?.minus(1) ?: return null
		return channels.getOrNull(index)
	}
}
