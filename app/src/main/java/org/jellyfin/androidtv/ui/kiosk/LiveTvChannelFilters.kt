package org.jellyfin.androidtv.ui.kiosk

import org.jellyfin.sdk.model.api.BaseItemDto

/**
 * Drops 4K live-TV channels when a non-4K sibling already carries the same
 * channel family (and typically the same EPG), so kiosk clients prefer the
 * lower-bitrate feed.
 */
object LiveTvChannelFilters {
	private val FOUR_K_NAME = Regex("""(?i)4\s*[Kk]|超高清|UHD""")
	private val PARENS = Regex("""[（(][^）)]*[）)]""")
	private val FRAME_RATE = Regex("""(?i)\b\d{2,3}p\b""")
	private val QUALITY = Regex(
		"""(?i)超高清|UHD|高清|(?<![A-Za-z])HD(?![A-Za-z])|标清|(?<![A-Za-z])SD(?![A-Za-z])""",
	)
	// Space-delimited "4K" marker (keeps hyphenated brands like CCTV-4K).
	private val SPACED_FOUR_K = Regex("""(?i)\s+4\s*[Kk]\b""")
	private val LEADING_FOUR_K = Regex("""(?i)^4\s*[Kk]\b""")
	// Glued Chinese + 4K, e.g. 广东4K → 广东.
	private val CJK_FOUR_K = Regex("""(?i)(?<=[\u4e00-\u9fff])4\s*[Kk]\b""")

	fun is4kChannelName(name: String?): Boolean =
		!name.isNullOrBlank() && FOUR_K_NAME.containsMatchIn(name)

	/**
	 * Normalize a channel display name to a "family" key used to detect
	 * HD/4K variants of the same station.
	 */
	fun channelFamilyKey(name: String): String {
		var n = name.trim()
		n = PARENS.replace(n, "")
		n = FRAME_RATE.replace(n, " ")
		n = QUALITY.replace(n, " ")
		n = SPACED_FOUR_K.replace(n, " ")
		n = LEADING_FOUR_K.replace(n, " ")
		n = CJK_FOUR_K.replace(n, "")
		return n.replace(Regex("""\s+"""), "").trim()
	}

	/**
	 * Remove 4K channels that have a non-4K sibling in the same family
	 * (same station name after stripping quality tags). Dedicated 4K-only
	 * stations such as CCTV-4K / 广东4K are kept.
	 */
	fun filterRedundant4kChannels(channels: List<BaseItemDto>): List<BaseItemDto> {
		if (channels.isEmpty()) return channels

		val non4kFamilyKeys = channels.asSequence()
			.filter { !is4kChannelName(it.name) }
			.mapNotNull { it.name?.let(::channelFamilyKey)?.takeIf(String::isNotEmpty) }
			.toSet()

		if (non4kFamilyKeys.isEmpty()) return channels

		val removeIds = channels.asSequence()
			.filter { is4kChannelName(it.name) }
			.filter { channel ->
				val key = channel.name?.let(::channelFamilyKey).orEmpty()
				key.isNotEmpty() && key in non4kFamilyKeys
			}
			.map { it.id }
			.toSet()

		if (removeIds.isEmpty()) return channels
		return channels.filter { it.id !in removeIds }
	}
}
