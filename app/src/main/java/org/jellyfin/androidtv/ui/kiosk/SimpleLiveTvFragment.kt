package org.jellyfin.androidtv.ui.kiosk

import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.settings.compat.SettingsViewModel
import org.jellyfin.androidtv.util.PlaybackHelper
import org.jellyfin.androidtv.util.isNetworkAvailable
import org.jellyfin.sdk.model.api.BaseItemDto
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Elderly-friendly Live TV entry point. There is no channel list to browse: this screen only
 * loads the channel whitelist and hands the first one straight to the player, showing large
 * status text while that happens and a fault screen when the server cannot be reached.
 */
class SimpleLiveTvFragment : Fragment() {
	private val viewModel: SimpleLiveTvViewModel by viewModel()
	private val playbackHelper: PlaybackHelper by inject()
	private val settingsViewModel: SettingsViewModel by activityViewModel()

	private var menuLongPressJob: Job? = null

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	) = content {
		JellyfinTheme {
			// Back on this screen quits the kiosk, matching Back inside the player.
			BackHandler(enabled = true) { requireActivity().finish() }

			SimpleLiveTvScreen(
				viewModel = viewModel,
				onPlayChannel = { channel ->
					playbackHelper.retrieveAndPlay(channel.id, false, requireContext())
				},
				onMenuLongPress = { settingsViewModel.show() },
			)
		}
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		viewModel.loadChannels()
	}

	override fun onResume() {
		super.onResume()
		val state = viewModel.uiState.value
		if (state is SimpleLiveTvUiState.Ready || state is SimpleLiveTvUiState.Error) {
			viewModel.loadChannels()
		}
	}

	/**
	 * Long-press MENU (~3s) opens the hidden settings screen. Forwarded from
	 * [org.jellyfin.androidtv.ui.browsing.MainActivity] so it still works after returning
	 * from the video player (Compose may not have focus).
	 *
	 * Every other key is dead here — there is nothing on this screen to navigate.
	 */
	fun handleKeyEvent(keyCode: Int, event: KeyEvent?): Boolean {
		if (!isResumed) return false

		if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_INFO) {
			when (event?.action) {
				KeyEvent.ACTION_DOWN -> {
					if (event.repeatCount == 0 && menuLongPressJob == null) {
						menuLongPressJob = viewLifecycleOwner.lifecycleScope.launch {
							delay(MENU_LONG_PRESS_MS)
							settingsViewModel.show()
							menuLongPressJob = null
						}
					}
					return true
				}
				KeyEvent.ACTION_UP -> {
					menuLongPressJob?.cancel()
					menuLongPressJob = null
					return true
				}
			}
		}

		return false
	}

	companion object {
		const val MENU_LONG_PRESS_MS = 3_000L
	}
}

@Composable
private fun SimpleLiveTvScreen(
	viewModel: SimpleLiveTvViewModel,
	onPlayChannel: (BaseItemDto) -> Unit,
	onMenuLongPress: () -> Unit,
) {
	val uiState by viewModel.uiState.collectAsState()
	val scope = rememberCoroutineScope()
	var menuJob by remember { mutableStateOf<Job?>(null) }

	Box(
		modifier = Modifier
			.fillMaxSize()
			.onPreviewKeyEvent { event ->
				if (event.key == Key.Menu || event.key == Key.Info) {
					when (event.type) {
						KeyEventType.KeyDown -> {
							if (menuJob == null) {
								menuJob = scope.launch {
									delay(SimpleLiveTvFragment.MENU_LONG_PRESS_MS)
									onMenuLongPress()
									menuJob = null
								}
							}
							true
						}
						KeyEventType.KeyUp -> {
							menuJob?.cancel()
							menuJob = null
							true
						}
						else -> false
					}
				} else {
					false
				}
			},
	) {
		when (val state = uiState) {
			is SimpleLiveTvUiState.Loading -> {
				Box(
					modifier = Modifier
						.fillMaxSize()
						.background(colorResource(R.color.not_quite_black)),
					contentAlignment = Alignment.Center,
				) {
					Text(
						text = stringResource(R.string.loading),
						fontSize = 36.sp,
						color = Color.White,
					)
				}
			}

			is SimpleLiveTvUiState.Error -> {
				val context = LocalContext.current
				val problem = remember(state) {
					if (isNetworkAvailable(context)) KioskProblem.SERVER_UNAVAILABLE
					else KioskProblem.NO_NETWORK
				}

				KioskProblemScreen(problem = problem, detail = state.message)
			}

			is SimpleLiveTvUiState.Ready -> {
				val bootChannel = state.channels.firstOrNull()

				// Always start on the first whitelisted channel, never the last-watched one.
				// This also re-arms when the player closes on its own (stream dropped), so the
				// TV goes back to picture instead of sitting on this screen.
				LaunchedEffect(state.channels) {
					if (bootChannel != null && viewModel.autoPlayEnabled && viewModel.canAutoPlayNow()) {
						viewModel.markAutoPlayed()
						onPlayChannel(bootChannel)
					}
				}

				StandbyScreen(channelName = bootChannel?.name)
			}
		}
	}
}

@Composable
private fun StandbyScreen(channelName: String?) {
	val localIp = remember { getLocalIpv4Address() }

	Box(
		modifier = Modifier
			.fillMaxSize()
			.background(colorResource(R.color.not_quite_black)),
		contentAlignment = Alignment.Center,
	) {
		Column(
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.spacedBy(16.dp),
		) {
			Text(
				text = stringResource(R.string.kiosk_live_tv_title),
				fontSize = 40.sp,
				fontWeight = FontWeight.Bold,
				color = Color.White,
			)
			Text(
				text = channelName.orEmpty().ifBlank { stringResource(R.string.loading) },
				fontSize = 32.sp,
				color = Color.White.copy(alpha = 0.8f),
			)
			if (!localIp.isNullOrBlank()) {
				Text(
					text = localIp,
					fontSize = 24.sp,
					color = Color.White.copy(alpha = 0.5f),
				)
			}
		}
	}
}


private fun getLocalIpv4Address(): String? {
	return try {
		NetworkInterface.getNetworkInterfaces()?.toList()
			?.asSequence()
			?.filter { it.isUp && !it.isLoopback }
			?.flatMap { it.inetAddresses.toList().asSequence() }
			?.filterIsInstance<Inet4Address>()
			?.firstOrNull { !it.isLoopbackAddress }
			?.hostAddress
	} catch (_: Exception) {
		null
	}
}
