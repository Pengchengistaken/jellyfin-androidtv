package org.jellyfin.androidtv.ui.kiosk

import org.jellyfin.sdk.model.api.BaseItemDto

/**
 * Kiosk live-TV channel presentation: hide every 4K/UHD station and sort the
 * remainder into the preferred browse / zap order.
 */
object LiveTvChannelFilters {
	private val FOUR_K_NAME = Regex("""(?i)4\s*[Kk]|超高清|UHD""")

	/** Exact / numbered pins, in display order (before regional groups). */
	private val EXPLICIT_PINS = listOf(
		PinSpec(names = setOf("广东珠江"), numbers = setOf("53")),
		PinSpec(names = setOf("大湾区卫视"), numbers = setOf("10")),
		PinSpec(names = setOf("广东卫视高清"), numbers = emptySet()),
		PinSpec(names = setOf("IPTV谍战剧场"), numbers = setOf("42")),
		PinSpec(names = setOf("IPTV热播剧场"), numbers = setOf("49")),
		PinSpec(names = setOf("爱大剧"), numbers = setOf("41")),
		PinSpec(names = setOf("老故事"), numbers = setOf("100")),
	)

	private const val RANK_SHENZHEN = 100
	private const val RANK_GUANGDONG = 200
	private const val RANK_CCTV = 300
	private const val RANK_SATELLITE = 400
	private const val RANK_OTHER = 500

	fun is4kChannelName(name: String?): Boolean =
		!name.isNullOrBlank() && FOUR_K_NAME.containsMatchIn(name)

	/** Drop every channel whose display name looks like 4K / UHD. */
	fun filterOut4kChannels(channels: List<BaseItemDto>): List<BaseItemDto> {
		if (channels.isEmpty()) return channels
		return channels.filterNot { is4kChannelName(it.name) }
	}

	/**
	 * Kiosk channel list + in-player zap order:
	 * 1. Explicit pins (珠江, 大湾区, 广东卫视, IPTV…, 老故事)
	 * 2. 深圳*  3. 广东*  4. CCTV*  5. *卫视  6. 其他
	 * Relative SortName order is preserved within each group.
	 */
	fun applyKioskChannelOrder(channels: List<BaseItemDto>): List<BaseItemDto> {
		val visible = filterOut4kChannels(channels)
		if (visible.size <= 1) return visible

		return visible
			.mapIndexed { index, channel -> Triple(sortRank(channel), index, channel) }
			.sortedWith(compareBy({ it.first }, { it.second }))
			.map { it.third }
	}

	internal fun sortRank(channel: BaseItemDto): Int {
		EXPLICIT_PINS.forEachIndexed { index, spec ->
			if (spec.matches(channel)) return index
		}

		val name = channel.name.orEmpty()
		return when {
			name.contains("深圳") -> RANK_SHENZHEN
			name.contains("广东") -> RANK_GUANGDONG
			name.contains("CCTV", ignoreCase = true) -> RANK_CCTV
			name.contains("卫视") -> RANK_SATELLITE
			else -> RANK_OTHER
		}
	}

	private data class PinSpec(
		val names: Set<String>,
		val numbers: Set<String> = emptySet(),
	) {
		fun matches(channel: BaseItemDto): Boolean {
			val number = channel.number?.trim().orEmpty()
			if (number.isNotEmpty() && number in numbers) return true
			val name = channel.name?.trim().orEmpty()
			return name.isNotEmpty() && name in names
		}
	}
}
