package org.jellyfin.androidtv.ui.kiosk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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

	private val _focusedIndex = MutableStateFlow(0)
	val focusedIndex: StateFlow<Int> = _focusedIndex.asStateFlow()

	private val _playRequests = MutableSharedFlow<BaseItemDto>(extraBufferCapacity = 1)
	val playRequests: SharedFlow<BaseItemDto> = _playRequests.asSharedFlow()

	private var retryJob: Job? = null

	val autoPlayEnabled: Boolean
		get() = systemPreferences[SystemPreferences.kioskAutoPlayLastChannel]

	val lastChannelId: UUID?
		get() = TvManager.getLastLiveTvChannel()

	val hasAutoPlayed: Boolean
		get() = kioskSessionState.hasAutoPlayed

	fun markAutoPlayed() {
		kioskSessionState.hasAutoPlayed = true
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
					val preferred = lastChannelId?.let { id ->
						channels.indexOfFirst { it.id == id }.takeIf { it >= 0 }
					} ?: _focusedIndex.value.coerceIn(0, (channels.size - 1).coerceAtLeast(0))
					_focusedIndex.value = if (channels.isEmpty()) 0 else preferred.coerceIn(0, channels.lastIndex)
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

	/**
	 * Move the highlight by [delta] rows. Returns true when the list is ready
	 * so callers can consume the key event even at the first/last item.
	 */
	fun moveFocus(delta: Int): Boolean {
		val channels = (_uiState.value as? SimpleLiveTvUiState.Ready)?.channels ?: return false
		if (channels.isEmpty()) return false
		_focusedIndex.value = (_focusedIndex.value + delta).coerceIn(0, channels.lastIndex)
		return true
	}

	fun setFocusedIndex(index: Int) {
		val channels = (_uiState.value as? SimpleLiveTvUiState.Ready)?.channels ?: return
		if (channels.isEmpty()) return
		_focusedIndex.value = index.coerceIn(0, channels.lastIndex)
	}

	/** Play the currently highlighted channel. */
	fun confirmFocused(): Boolean {
		val channels = (_uiState.value as? SimpleLiveTvUiState.Ready)?.channels ?: return false
		val channel = channels.getOrNull(_focusedIndex.value) ?: return false
		return _playRequests.tryEmit(channel)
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

	companion object {
		private const val RETRY_DELAY_MS = 5_000L
	}
}
