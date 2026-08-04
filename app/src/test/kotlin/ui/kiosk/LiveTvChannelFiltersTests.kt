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
		LiveTvChannelFilters.is4kChannelName("深圳卫视高清") shouldBe false
	}

	test("filterOut4kChannels drops every 4K station") {
		val filtered = LiveTvChannelFilters.filterOut4kChannels(
			listOf(
				channel("北京卫视高清"),
				channel("北京卫视 4K"),
				channel("广东珠江", number = "53"),
			),
		)

		filtered.map { it.name } shouldContainExactly listOf(
			"北京卫视高清",
			"广东珠江",
		)
	}

	test("dedupeSameNameChannels keeps measured lower-bitrate feed") {
		val higher = channel(
			"广东卫视高清",
			id = UUID.fromString("4ffac41f-5f6f-4e7c-24d1-d3ab5d1d6989"),
		)
		val lower = channel(
			"广东卫视高清",
			id = UUID.fromString("85180fb9-40a1-6059-93b9-ae955412d86a"),
		)

		LiveTvChannelFilters.dedupeSameNameChannels(listOf(higher, lower))
			.map { it.id } shouldContainExactly listOf(lower.id)
	}

	test("dedupeSameNameChannels keeps first when no preference is recorded") {
		val first = channel("未知重复台")
		val second = channel("未知重复台")

		LiveTvChannelFilters.dedupeSameNameChannels(listOf(first, second))
			.map { it.id } shouldContainExactly listOf(first.id)
	}

	test("applyKioskChannelOrder dedupes then follows curated groups") {
		val preferredGuangdong = channel(
			"广东卫视高清",
			id = UUID.fromString("85180fb9-40a1-6059-93b9-ae955412d86a"),
		)
		val otherGuangdong = channel(
			"广东卫视高清",
			id = UUID.fromString("4ffac41f-5f6f-4e7c-24d1-d3ab5d1d6989"),
		)

		val ordered = LiveTvChannelFilters.applyKioskChannelOrder(
			listOf(
				channel("浙江卫视高清"),
				channel("CCTV-1高清"),
				otherGuangdong,
				preferredGuangdong,
				channel("深圳都市频道高清", number = "72"),
				channel("老故事", number = "100"),
				channel("广东珠江", number = "53"),
				channel("广东4K 4K", number = "115"),
			),
		)

		ordered.map { it.name } shouldContainExactly listOf(
			"广东珠江",
			"广东卫视高清",
			"老故事",
			"深圳都市频道高清",
			"CCTV-1高清",
			"浙江卫视高清",
		)
		ordered.first { it.name == "广东卫视高清" }.id shouldBe preferredGuangdong.id
	}

	test("sortRank puts Shenzhen ahead of other Guangdong and satellites") {
		LiveTvChannelFilters.sortRank(channel("深圳卫视高清")) shouldBeLessThan
			LiveTvChannelFilters.sortRank(channel("广东体育"))
		LiveTvChannelFilters.sortRank(channel("广东体育")) shouldBeLessThan
			LiveTvChannelFilters.sortRank(channel("CCTV-1高清"))
		LiveTvChannelFilters.sortRank(channel("CCTV-1高清")) shouldBeLessThan
			LiveTvChannelFilters.sortRank(channel("湖南卫视高清"))
	}
})

private fun channel(
	name: String,
	number: String? = null,
	id: UUID = UUID.randomUUID(),
) = BaseItemDto(
	id = id,
	name = name,
	number = number,
	type = BaseItemKind.TV_CHANNEL,
)
