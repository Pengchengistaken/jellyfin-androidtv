package org.jellyfin.androidtv.ui.kiosk

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import java.util.UUID

class LiveTvChannelFiltersTests : FunSpec({
	test("channelFamilyKey strips quality and frame-rate tags") {
		LiveTvChannelFilters.channelFamilyKey("北京卫视 4K") shouldBe "北京卫视"
		LiveTvChannelFilters.channelFamilyKey("北京卫视高清") shouldBe "北京卫视"
		LiveTvChannelFilters.channelFamilyKey("深圳卫视 25p 4K") shouldBe "深圳卫视"
		LiveTvChannelFilters.channelFamilyKey("深圳卫视 4K") shouldBe "深圳卫视"
		LiveTvChannelFilters.channelFamilyKey("深圳卫视高清") shouldBe "深圳卫视"
		LiveTvChannelFilters.channelFamilyKey("广东4K 4K") shouldBe "广东"
		LiveTvChannelFilters.channelFamilyKey("广东卫视高清") shouldBe "广东卫视"
		// Dedicated UHD brand must keep its hyphenated 4K token.
		LiveTvChannelFilters.channelFamilyKey("CCTV-4K 4K") shouldBe "CCTV-4K"
		LiveTvChannelFilters.channelFamilyKey("CCTV-4高清") shouldBe "CCTV-4"
	}

	test("filterRedundant4kChannels drops siblings but keeps dedicated 4K") {
		val beijingHd = channel("北京卫视高清")
		val beijing4k = channel("北京卫视 4K")
		val shenzhenHd = channel("深圳卫视高清")
		val shenzhen4k = channel("深圳卫视 4K")
		val shenzhen25p = channel("深圳卫视 25p 4K")
		val cctv4k = channel("CCTV-4K 4K")
		val guangdong4k = channel("广东4K 4K")
		val guangdongHd = channel("广东卫视高清")

		val filtered = LiveTvChannelFilters.filterRedundant4kChannels(
			listOf(
				beijingHd,
				beijing4k,
				shenzhenHd,
				shenzhen4k,
				shenzhen25p,
				cctv4k,
				guangdong4k,
				guangdongHd,
			),
		)

		filtered.map { it.name } shouldContainExactly listOf(
			"北京卫视高清",
			"深圳卫视高清",
			"CCTV-4K 4K",
			"广东4K 4K",
			"广东卫视高清",
		)
	}

	test("pinPreferredChannels puts 广东4K first and 广东珠江 second") {
		val channels = listOf(
			channel("CCTV-1高清", number = "1"),
			channel("国学频道", number = "58"),
			channel("广东珠江", number = "53"),
			channel("广东卫视高清"),
			channel("广东4K 4K", number = "115"),
			channel("深圳卫视高清"),
		)

		LiveTvChannelFilters.pinPreferredChannels(channels).map { it.name } shouldContainExactly listOf(
			"广东4K 4K",
			"广东珠江",
			"CCTV-1高清",
			"国学频道",
			"广东卫视高清",
			"深圳卫视高清",
		)
	}

	test("applyKioskChannelOrder filters redundant 4K then pins") {
		val channels = listOf(
			channel("广东体育高清"),
			channel("深圳卫视高清"),
			channel("深圳卫视 4K"),
			channel("广东珠江", number = "53"),
			channel("广东4K 4K", number = "115"),
		)

		LiveTvChannelFilters.applyKioskChannelOrder(channels).map { it.name } shouldContainExactly listOf(
			"广东4K 4K",
			"广东珠江",
			"广东体育高清",
			"深圳卫视高清",
		)
	}
})

private fun channel(name: String, number: String? = null) = BaseItemDto(
	id = UUID.randomUUID(),
	name = name,
	number = number,
	type = BaseItemKind.TV_CHANNEL,
)
