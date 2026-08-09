package org.jellyfin.androidtv.ui.kiosk

import org.jellyfin.sdk.model.api.BaseItemDto
import java.util.UUID

/**
 * Kiosk live-TV channel presentation: keep only the [EXPLICIT_PINS] whitelist, drop
 * same-name duplicates (prefer the lower-bitrate feed measured on device), then sort
 * into the preferred browse / zap order.
 *
 * The whitelist drives both the channel list and the in-player up/down zap order, so the
 * two can never disagree. Zapping wraps around the ends of this list.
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

	/**
	 * The complete kiosk channel list, in display order. Anything not named here is hidden
	 * from both the list and the zap order.
	 *
	 * Matched by name only. Channel numbers are deliberately not used: the server renumbers
	 * channels between catalog refreshes (verified 2026-08-08 — 广东珠江 moved 53→51, 老故事
	 * 100→97), and a stale number can collide with a different station's current number.
	 */
	private val EXPLICIT_PINS = listOf(
		PinSpec(names = setOf("广东珠江")),
		PinSpec(names = setOf("大湾区卫视")),
		PinSpec(names = setOf("广东卫视高清")),
		PinSpec(names = setOf("IPTV谍战剧场")),
		PinSpec(names = setOf("IPTV热播剧场")),
		PinSpec(names = setOf("爱大剧")),
		PinSpec(names = setOf("老故事")),
		// No CCTV-5: every feed the server carries for it ("CCTV-5体育 高清", the
		// "(央视网备)" backup, and the separate "CCTV-5+高清") stutters on this TV.
	)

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
	 * 1. Drop 4K  2. Dedup same names  3. Keep only [EXPLICIT_PINS], in pin order.
	 */
	fun applyKioskChannelOrder(channels: List<BaseItemDto>): List<BaseItemDto> {
		val visible = dedupeSameNameChannels(filterOut4kChannels(channels))
		if (visible.isEmpty()) return visible

		return visible
			.mapNotNull { channel -> pinIndex(channel)?.let { rank -> rank to channel } }
			.sortedBy { it.first }
			.map { it.second }
	}

	/** Position of [channel] in the whitelist, or `null` when it is not a kiosk channel. */
	internal fun pinIndex(channel: BaseItemDto): Int? {
		val index = EXPLICIT_PINS.indexOfFirst { spec -> spec.matches(channel) }
		return if (index >= 0) index else null
	}

	private data class PinSpec(
		val names: Set<String>,
	) {
		fun matches(channel: BaseItemDto): Boolean {
			val name = channel.name?.trim().orEmpty()
			return name.isNotEmpty() && name in names
		}
	}
}
