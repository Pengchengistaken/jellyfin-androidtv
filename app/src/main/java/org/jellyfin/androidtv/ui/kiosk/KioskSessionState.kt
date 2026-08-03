package org.jellyfin.androidtv.ui.kiosk

/**
 * Process-scoped state for the kiosk / elderly-friendly Live TV mode.
 * Used to ensure auto-play of the last channel only happens once per process,
 * so returning from the player to the channel list does not immediately re-start playback.
 */
class KioskSessionState {
	@Volatile
	var hasAutoPlayed: Boolean = false
}
