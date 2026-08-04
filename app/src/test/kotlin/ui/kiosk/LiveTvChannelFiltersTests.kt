package org.jellyfin.androidtv.ui.kiosk

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import java.util.UUID

class LiveTvChannelFiltersTests : FunSpec({
	test("is4kChannelName detects UHD labels") {
		LiveTvChannelFilters.is4kChannelName("北京卫视 4K") shouldBe true
		LiveTvChannelFilters.is4kChannelName("广东4K 4K") shouldBe true
		LiveTvChannelFilters.is4kChannelName("CCTV-4K 4K") shouldBe true
		LiveTvChannelFilters.is4kChannelName("深圳卫视高清") shouldBe false
		LiveTvChannelFilters.is4kChannelName("广东珠江") shouldBe false
	}

	test("filterOut4kChannels drops every 4K station") {
		val filtered = LiveTvChannelFilters.filterOut4kChannels(
			listOf(
				channel("北京卫视高清"),
				channel("北京卫视 4K"),
				channel("广东4K 4K", number = "115"),
				channel("广东珠江", number = "53"),
			),
		)

		filtered.map { it.name } shouldContainExactly listOf(
			"北京卫视高清",
			"广东珠江",
		)
	}

	test("applyKioskChannelOrder follows explicit pins then regional groups") {
		val ordered = LiveTvChannelFilters.applyKioskChannelOrder(
			listOf(
				channel("浙江卫视高清"),
				channel("IPTV1高清", number = "6"),
				channel("CCTV-1高清"),
				channel("广东体育（深圳）", number = "54"),
				channel("深圳都市频道高清", number = "72"),
				channel("湖南卫视高清"),
				channel("老故事", number = "100"),
				channel("爱大剧", number = "41"),
				channel("IPTV热播剧场", number = "49"),
				channel("IPTV谍战剧场", number = "42"),
				channel("广东卫视高清"),
				channel("大湾区卫视", number = "10"),
				channel("广东珠江", number = "53"),
				channel("广东4K 4K", number = "115"),
				channel("深圳市未知"), // still 深圳*
			),
		)

		ordered.map { it.name } shouldContainExactly listOf(
			"广东珠江",
			"大湾区卫视",
			"广东卫视高清",
			"IPTV谍战剧场",
			"IPTV热播剧场",
			"爱大剧",
			"老故事",
			"广东体育（深圳）",
			"深圳都市频道高清",
			"深圳市未知",
			"CCTV-1高清",
			"浙江卫视高清",
			"湖南卫视高清",
			"IPTV1高清",
		)
	}

	test("sortRank puts Shenzhen ahead of other Guangdong and satellites") {
		LiveTvChannelFilters.sortRank(channel("深圳卫视高清")) shouldBeLessThan
			LiveTvChannelFilters.sortRank(channel("广东体育"))
		LiveTvChannelFilters.sortRank(channel("广东体育")) shouldBeLessThan
			LiveTvChannelFilters.sortRank(channel("CCTV-1高清"))
		LiveTvChannelFilters.sortRank(channel("CCTV-1高清")) shouldBeLessThan
			LiveTvChannelFilters.sortRank(channel("湖南卫视高清"))
		LiveTvChannelFilters.sortRank(channel("湖南卫视高清")) shouldBeLessThan
			LiveTvChannelFilters.sortRank(channel("老故事备用"))
	}
})

private fun channel(name: String, number: String? = null) = BaseItemDto(
	id = UUID.randomUUID(),
	name = name,
	number = number,
	type = BaseItemKind.TV_CHANNEL,
)
