package org.jellyfin.androidtv.ui.kiosk

import android.os.SystemClock

/**
 * Process-scoped state for the kiosk / elderly-friendly Live TV mode.
 *
 * The kiosk has no channel list to fall back to: it boots straight into the first whitelisted
 * channel and Back quits the app. So when playback drops out on its own (stream error, tuner
 * hiccup) and the player closes, the channel screen must start it again rather than leave a
 * blank page. [canAutoPlayNow] rate-limits that so a channel which fails instantly cannot spin
 * in a tight restart loop.
 */
class KioskSessionState {
	@Volatile
	private var lastAutoPlayAt: Long = 0L

	val hasAutoPlayed: Boolean
		get() = lastAutoPlayAt != 0L

	fun canAutoPlayNow(): Boolean {
		val now = SystemClock.elapsedRealtime()
		return !hasAutoPlayed || now - lastAutoPlayAt >= AUTO_PLAY_MIN_INTERVAL_MS
	}

	fun markAutoPlayed() {
		lastAutoPlayAt = SystemClock.elapsedRealtime()
	}

	private companion object {
		/** Slow enough that a permanently broken channel retries calmly instead of hammering. */
		const val AUTO_PLAY_MIN_INTERVAL_MS = 5_000L
	}
}
