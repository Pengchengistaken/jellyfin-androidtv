package org.jellyfin.androidtv.ui.playback

import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.data.compat.PlaybackException
import org.jellyfin.androidtv.data.compat.StreamInfo
import org.jellyfin.androidtv.data.compat.VideoOptions
import org.jellyfin.androidtv.util.apiclient.Response
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.hlsSegmentApi
import org.jellyfin.sdk.api.client.extensions.mediaInfoApi
import org.jellyfin.sdk.api.client.extensions.videosApi
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.PlaybackInfoDto
import org.jellyfin.sdk.model.api.PlaybackInfoResponse
import timber.log.Timber

private fun createStreamInfo(
	api: ApiClient,
	options: VideoOptions,
	response: PlaybackInfoResponse,
): StreamInfo = StreamInfo().apply {
	val source = response.mediaSources.firstOrNull {
		options.mediaSourceId != null && it.id == options.mediaSourceId
	} ?: response.mediaSources.firstOrNull()

	itemId = options.itemId
	mediaSource = source
	runTimeTicks = source?.runTimeTicks
	playSessionId = response.playSessionId

	if (source == null) return@apply

	if (options.enableDirectPlay && source.supportsDirectPlay) {
		playMethod = PlayMethod.DIRECT_PLAY
		container = source.container
		mediaUrl = when {
			source.isRemote && source.path != null -> source.path
			else -> api.videosApi.getVideoStreamUrl(
				itemId = itemId,
				container = container,
				mediaSourceId = source.id,
				static = true,
				tag = source.eTag,
				liveStreamId = source.liveStreamId,
			)
		}
	} else if (options.enableDirectStream && source.supportsDirectStream) {
		playMethod = PlayMethod.DIRECT_STREAM
		container = source.transcodingContainer
		mediaUrl = api.createUrl(requireNotNull(source.transcodingUrl), ignorePathParameters = true)
	} else if (source.supportsTranscoding) {
		playMethod = PlayMethod.TRANSCODE
		container = source.transcodingContainer
		mediaUrl = api.createUrl(requireNotNull(source.transcodingUrl), ignorePathParameters = true)
	}
}

class PlaybackManager(
	private val api: ApiClient
) {
	fun getVideoStreamInfo(
		lifecycleOwner: LifecycleOwner,
		options: VideoOptions,
		startTimeTicks: Long,
		callback: Response<StreamInfo>,
	) = lifecycleOwner.lifecycleScope.launch {
		getVideoStreamInfoInternal(options, startTimeTicks).fold(
			onSuccess = { callback.onResponse(it) },
			onFailure = { callback.onError(Exception(it)) },
		)
	}

	fun changeVideoStream(
		lifecycleOwner: LifecycleOwner,
		stream: StreamInfo,
		options: VideoOptions,
		startTimeTicks: Long,
		callback: Response<StreamInfo>
	) = lifecycleOwner.lifecycleScope.launch {
		stopEncodingProcess(stream)

		getVideoStreamInfoInternal(options, startTimeTicks).fold(
			onSuccess = { callback.onResponse(it) },
			onFailure = { callback.onError(Exception(it)) },
		)
	}

	/**
	 * Tell the server to tear down an in-flight transcode / live-stream session.
	 * Call this before opening a new live-TV channel so the global live-stream
	 * lock and ffmpeg worker are freed promptly.
	 */
	fun stopEncoding(
		lifecycleOwner: LifecycleOwner,
		stream: StreamInfo?,
	) = lifecycleOwner.lifecycleScope.launch {
		stopEncodingProcess(stream)
	}

	suspend fun awaitStopEncoding(stream: StreamInfo?) = stopEncodingProcess(stream)

	private suspend fun stopEncodingProcess(stream: StreamInfo?) {
		if (stream == null) return
		val liveStreamId = stream.mediaSource?.liveStreamId
		val playSessionId = stream.playSessionId

		runCatching {
			withContext(Dispatchers.IO) {
				// DirectPlay live TV still holds a server-side live-stream lock; release
				// it before opening the next channel or zaps race and return empty TS.
				if (!liveStreamId.isNullOrEmpty()) {
					api.mediaInfoApi.closeLiveStream(liveStreamId)
				}
				if (!playSessionId.isNullOrEmpty() && stream.playMethod != PlayMethod.DIRECT_PLAY) {
					api.hlsSegmentApi.stopEncodingProcess(api.deviceInfo.id, playSessionId)
				}
			}
		}

		// Brief pause so the tuner/proxy can tear down before the next open —
		// without this, progressive DirectPlay occasionally returns unreadable TS.
		if (!liveStreamId.isNullOrEmpty()) {
			kotlinx.coroutines.delay(350)
		}
	}

	private suspend fun getVideoStreamInfoInternal(
		options: VideoOptions,
		startTimeTicks: Long
	) = runCatching {
		val response = withContext(Dispatchers.IO) {
			Timber.i(
				"Requesting PlaybackInfo: directPlay=%s directStream=%s allowVideoCopy=%s maxBitrate=%s subIdx=%s burnSubs=%s",
				options.enableDirectPlay,
				options.enableDirectStream,
				options.allowVideoStreamCopy,
				options.profile?.maxStreamingBitrate,
				options.subtitleStreamIndex,
				options.alwaysBurnInSubtitleWhenTranscoding,
			)
			api.mediaInfoApi.getPostedPlaybackInfo(
				itemId = requireNotNull(options.itemId) { "Item id cannot be null" },
				data = PlaybackInfoDto(
					mediaSourceId = options.mediaSourceId,
					startTimeTicks = startTimeTicks,
					deviceProfile = options.profile,
					enableDirectStream = options.enableDirectStream,
					enableDirectPlay = options.enableDirectPlay,
					maxAudioChannels = options.maxAudioChannels,
					audioStreamIndex = options.audioStreamIndex.takeIf { it != null && it >= 0 },
					// -1 means "disabled"; null means "server default" (which can force
					// subtitle burn-in and a full live-TV re-encode).
					subtitleStreamIndex = options.subtitleStreamIndex ?: -1,
					allowVideoStreamCopy = options.allowVideoStreamCopy,
					allowAudioStreamCopy = true,
					autoOpenLiveStream = true,
					alwaysBurnInSubtitleWhenTranscoding = options.alwaysBurnInSubtitleWhenTranscoding,
				)
			).content
		}

		val source = response.mediaSources.firstOrNull()
		Timber.i(
			"PlaybackInfo result: error=%s sources=%d supportsDirectPlay=%s supportsDirectStream=%s transcodeUrl=%s",
			response.errorCode,
			response.mediaSources.size,
			source?.supportsDirectPlay,
			source?.supportsDirectStream,
			source?.transcodingUrl != null,
		)

		if (response.errorCode != null) {
			throw PlaybackException().apply {
				errorCode = response.errorCode!!
			}
		}

		createStreamInfo(api, options, response)
	}
}
