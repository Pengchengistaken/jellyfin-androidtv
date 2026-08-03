package org.jellyfin.androidtv.ui.kiosk

import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import org.jellyfin.sdk.model.api.BaseItemDto
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.koin.androidx.viewmodel.ext.android.viewModel

/**
 * Elderly-friendly Live TV channel list: large type, big focus ring,
 * number-pad channel jumping, and one-shot auto-play of the last channel.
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
			// Swallow Back on the root page so we don't finish MainActivity (HOME launcher).
			BackHandler(enabled = true) { }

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
	 * Long-press MENU (~3s) opens the hidden settings dialog for maintenance.
	 * Forwarded from [org.jellyfin.androidtv.ui.browsing.MainActivity].
	 */
	fun handleKeyEvent(keyCode: Int, event: KeyEvent?): Boolean {
		if (keyCode != KeyEvent.KEYCODE_MENU && keyCode != KeyEvent.KEYCODE_INFO) return false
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
				Box(
					modifier = Modifier
						.fillMaxSize()
						.background(colorResource(R.color.not_quite_black))
						.padding(48.dp),
					contentAlignment = Alignment.Center,
				) {
					Column(horizontalAlignment = Alignment.CenterHorizontally) {
						Text(
							text = stringResource(R.string.kiosk_channels_error),
							fontSize = 36.sp,
							fontWeight = FontWeight.Bold,
							color = Color.White,
						)
						Text(
							text = state.message,
							fontSize = 24.sp,
							color = Color.LightGray,
							modifier = Modifier.padding(top = 16.dp),
						)
					}
				}
			}

			is SimpleLiveTvUiState.Ready -> {
				// One-shot auto-play of the last channel for this process
				LaunchedEffect(state.channels) {
					if (
						!viewModel.hasAutoPlayed &&
						viewModel.autoPlayEnabled &&
						state.channels.isNotEmpty()
					) {
						val lastId = viewModel.lastChannelId
						val channel = state.channels.firstOrNull { it.id == lastId }
						if (channel != null) {
							viewModel.markAutoPlayed()
							onPlayChannel(channel)
						} else {
							// Stay on the list when there is no last channel
							viewModel.markAutoPlayed()
						}
					}
				}

				ChannelList(
					channels = state.channels,
					onPlayChannel = onPlayChannel,
					findByNumber = { number -> viewModel.findChannelByNumber(state.channels, number) },
				)
			}
		}
	}
}

@Composable
private fun ChannelList(
	channels: List<BaseItemDto>,
	onPlayChannel: (BaseItemDto) -> Unit,
	findByNumber: (String) -> BaseItemDto?,
) {
	val listState = rememberLazyListState()
	val focusRequester = remember { FocusRequester() }
	var focusedIndex by remember { mutableIntStateOf(0) }
	var numberBuffer by remember { mutableStateOf("") }
	val scope = rememberCoroutineScope()
	var numberClearJob by remember { mutableStateOf<Job?>(null) }

	LaunchedEffect(Unit) {
		focusRequester.requestFocus()
	}

	fun appendDigit(digit: Char) {
		numberBuffer = (numberBuffer + digit).take(4)
		numberClearJob?.cancel()
		numberClearJob = scope.launch {
			delay(NUMBER_ENTRY_TIMEOUT_MS)
			val channel = findByNumber(numberBuffer)
			numberBuffer = ""
			if (channel != null) {
				val index = channels.indexOfFirst { it.id == channel.id }
				if (index >= 0) {
					focusedIndex = index
					listState.animateScrollToItem(index)
					onPlayChannel(channel)
				}
			}
		}
	}

	Box(
		modifier = Modifier
			.fillMaxSize()
			.background(colorResource(R.color.not_quite_black))
			.onPreviewKeyEvent { event ->
				// Number pad channel entry
				if (event.type == KeyEventType.KeyDown) {
					val digit = when (event.key) {
						Key.Zero, Key.NumPad0 -> '0'
						Key.One, Key.NumPad1 -> '1'
						Key.Two, Key.NumPad2 -> '2'
						Key.Three, Key.NumPad3 -> '3'
						Key.Four, Key.NumPad4 -> '4'
						Key.Five, Key.NumPad5 -> '5'
						Key.Six, Key.NumPad6 -> '6'
						Key.Seven, Key.NumPad7 -> '7'
						Key.Eight, Key.NumPad8 -> '8'
						Key.Nine, Key.NumPad9 -> '9'
						else -> null
					}
					if (digit != null) {
						appendDigit(digit)
						return@onPreviewKeyEvent true
					}
				}
				false
			},
	) {
		Column(modifier = Modifier.fillMaxSize()) {
			Text(
				text = stringResource(R.string.kiosk_live_tv_title),
				fontSize = 40.sp,
				fontWeight = FontWeight.Bold,
				color = Color.White,
				modifier = Modifier.padding(horizontal = 48.dp, vertical = 24.dp),
			)

			LazyColumn(
				state = listState,
				contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
				verticalArrangement = Arrangement.spacedBy(12.dp),
				modifier = Modifier.fillMaxSize(),
			) {
				itemsIndexed(channels, key = { _, item -> item.id }) { index, channel ->
					ChannelRow(
						channel = channel,
						selected = index == focusedIndex,
						focusRequester = if (index == 0) focusRequester else null,
						onFocused = { focusedIndex = index },
						onClick = { onPlayChannel(channel) },
					)
				}
			}
		}

		if (numberBuffer.isNotEmpty()) {
			Box(
				modifier = Modifier
					.align(Alignment.Center)
					.clip(RoundedCornerShape(16.dp))
					.background(Color.Black.copy(alpha = 0.85f))
					.padding(horizontal = 48.dp, vertical = 24.dp),
			) {
				Text(
					text = numberBuffer,
					fontSize = 72.sp,
					fontWeight = FontWeight.Bold,
					color = Color.White,
				)
			}
		}
	}
}

@Composable
private fun ChannelRow(
	channel: BaseItemDto,
	selected: Boolean,
	focusRequester: FocusRequester? = null,
	onFocused: () -> Unit,
	onClick: () -> Unit,
) {
	val shape = RoundedCornerShape(12.dp)
	val borderColor = if (selected) Color(0xFF4FC3F7) else Color.Transparent
	val background = if (selected) Color(0xFF1E3A5F) else Color(0xFF1A1A1A)

	Row(
		modifier = Modifier
			.fillMaxWidth()
			.height(ROW_HEIGHT)
			.then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
			.clip(shape)
			.background(background)
			.border(4.dp, borderColor, shape)
			.focusable()
			.onFocusChanged { if (it.isFocused) onFocused() }
			.onPreviewKeyEvent { event ->
				if (event.type == KeyEventType.KeyDown &&
					(event.key == Key.Enter || event.key == Key.DirectionCenter)
				) {
					onClick()
					true
				} else {
					false
				}
			}
			.padding(horizontal = 24.dp, vertical = 12.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Text(
			text = channel.number?.takeIf { it.isNotBlank() } ?: "—",
			fontSize = 36.sp,
			fontWeight = FontWeight.Bold,
			color = Color(0xFF4FC3F7),
			modifier = Modifier.width(96.dp),
		)
		Column(modifier = Modifier.weight(1f)) {
			Text(
				text = channel.name.orEmpty(),
				fontSize = 32.sp,
				fontWeight = FontWeight.SemiBold,
				color = Color.White,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			val programName = channel.currentProgram?.name
			if (!programName.isNullOrBlank()) {
				Text(
					text = programName,
					fontSize = 22.sp,
					color = Color.LightGray,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
					modifier = Modifier.padding(top = 4.dp),
				)
			}
		}
	}
}

private val ROW_HEIGHT = 96.dp
private const val NUMBER_ENTRY_TIMEOUT_MS = 1_500L
