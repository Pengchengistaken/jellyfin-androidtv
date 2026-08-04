package org.jellyfin.androidtv.ui.kiosk

import org.jellyfin.sdk.model.api.BaseItemDto
import java.util.UUID

/**
 * Kiosk live-TV channel presentation: hide every 4K/UHD station, drop
 * same-name duplicates (prefer the lower-bitrate feed measured on device),
 * then sort into the preferred browse / zap order.
 */
object LiveTvChannelFilters {
	private val FOUR_K_NAME = Regex("""(?i)4\s*[Kk]|超高清|UHD""")

	/**
	 * Preferred channel id for each duplicated display name, picked by probing
	 * PlaybackInfo bitrate (then H.264 over MPEG-2) against the live tuner on
	 * 2026-08-04. When the preferred id is missing from a future catalog, we
	 * fall back to the first occurrence of that name.
	 */
	private val PREFERRED_DUPLICATE_ID_BY_NAME = mapOf(
		"CCTV-11高清" to UUID.fromString("0382c44a-ee76-20ad-579b-af934f941981"),
		"CCTV-14高清" to UUID.fromString("159c0b74-9d8d-d318-7aa3-30d85f0fbbe5"),
		"CCTV-15高清" to UUID.fromString("0430c654-d3a8-aaeb-1a86-c55271be2a86"),
		"CCTV-1高清" to UUID.fromString("594b28ca-ed34-aef6-7a5e-377d934e2179"),
		"CCTV-4高清" to UUID.fromString("96e45a15-0831-f56a-6fca-95a4ca190acf"),
		"北京卫视高清" to UUID.fromString("74a3b078-9305-a8aa-d4a9-0c4826f70b16"),
		"宁夏卫视高清" to UUID.fromString("1e613b8b-ecbf-53f9-9503-782b74d14198"),
		"广东卫视高清" to UUID.fromString("85180fb9-40a1-6059-93b9-ae955412d86a"),
		"早期教育高清" to UUID.fromString("46a0959f-ea34-664c-3eaa-4574d726beb5"),
		"深圳卫视高清" to UUID.fromString("f21eeb81-a719-fe6f-b065-cfb9064af0e8"),
		"深圳电视剧频道高清" to UUID.fromString("bd6493be-f521-72c2-1899-0c18f1715a10"),
		"深圳都市频道高清" to UUID.fromString("9243b309-5a0e-1787-b16a-4bbebec7c0de"),
		// Lower measured bitrate than the H.264 sibling (~17.4 vs ~20.3 Mbps).
		"湖北卫视高清" to UUID.fromString("cf35abfa-041b-9b47-b7f9-27c3fd90bee2"),
		"黑龙江卫视高清" to UUID.fromString("bc7cf398-8a33-b817-49dc-b32d92a64acf"),
	)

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
	 * Keep one channel per display name. Uses [PREFERRED_DUPLICATE_ID_BY_NAME]
	 * when present; otherwise keeps the first occurrence.
	 */
	fun dedupeSameNameChannels(channels: List<BaseItemDto>): List<BaseItemDto> {
		if (channels.size <= 1) return channels

		return channels
			.groupBy { it.name?.trim().orEmpty() }
			.values
			.map { group ->
				if (group.size == 1) return@map group.first()
				val name = group.first().name?.trim().orEmpty()
				val preferredId = PREFERRED_DUPLICATE_ID_BY_NAME[name]
				group.firstOrNull { it.id == preferredId } ?: group.first()
			}
	}

	/**
	 * Kiosk channel list + in-player zap order:
	 * 1. Drop 4K  2. Dedup same names  3. Explicit pins then regional groups.
	 */
	fun applyKioskChannelOrder(channels: List<BaseItemDto>): List<BaseItemDto> {
		val visible = dedupeSameNameChannels(filterOut4kChannels(channels))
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
