package org.jellyfin.androidtv.ui.kiosk

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.base.Text

/**
 * What is broken in the chain "TV → router → media server".
 *
 * The kiosk is used by elderly viewers who cannot be expected to read an error
 * message, so each problem is rendered as a picture instead: the chain is drawn
 * with a green tick on the links that work and a blinking red cross on the one
 * that does not.
 */
enum class KioskProblem {
	/** The TV itself has no network: the first link is broken. */
	NO_NETWORK,

	/** Network is up but the Jellyfin server cannot be reached or refused the login. */
	SERVER_UNAVAILABLE,

	/** No server was provisioned yet, so there is nothing to connect to. */
	NOT_CONFIGURED,
}

@Composable
fun KioskProblemScreen(
	problem: KioskProblem,
	detail: String? = null,
	retrying: Boolean = true,
) {
	val pulse by rememberInfiniteTransition(label = "kiosk-problem")
		.animateFloat(
			initialValue = 1f,
			targetValue = 0.25f,
			animationSpec = infiniteRepeatable(
				animation = tween(durationMillis = 650, easing = LinearEasing),
				repeatMode = RepeatMode.Reverse,
			),
			label = "kiosk-problem-pulse",
		)

	val networkLink = if (problem == KioskProblem.NO_NETWORK) LinkState.BROKEN else LinkState.OK
	val serverLink = when (problem) {
		KioskProblem.NO_NETWORK -> LinkState.IDLE
		KioskProblem.SERVER_UNAVAILABLE -> LinkState.BROKEN
		KioskProblem.NOT_CONFIGURED -> LinkState.UNKNOWN
	}

	Box(
		modifier = Modifier
			.fillMaxSize()
			.background(colorResource(R.color.not_quite_black))
			.padding(horizontal = 48.dp, vertical = 32.dp),
		contentAlignment = Alignment.Center,
	) {
		Column(
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.spacedBy(36.dp),
		) {
			Row(verticalAlignment = Alignment.Top) {
				ChainNode(
					iconRes = R.drawable.ic_kiosk_tv,
					labelRes = R.string.kiosk_status_node_tv,
					state = NodeState.OK,
				)
				ChainLink(state = networkLink, pulse = pulse)
				ChainNode(
					iconRes = R.drawable.ic_kiosk_router,
					labelRes = R.string.kiosk_status_node_router,
					state = if (problem == KioskProblem.NO_NETWORK) NodeState.BAD else NodeState.OK,
				)
				ChainLink(state = serverLink, pulse = pulse)
				ChainNode(
					iconRes = R.drawable.ic_kiosk_server,
					labelRes = R.string.kiosk_status_node_server,
					state = when (problem) {
						KioskProblem.NO_NETWORK -> NodeState.IDLE
						KioskProblem.SERVER_UNAVAILABLE -> NodeState.BAD
						KioskProblem.NOT_CONFIGURED -> NodeState.UNKNOWN
					},
				)
			}

			Column(
				horizontalAlignment = Alignment.CenterHorizontally,
				verticalArrangement = Arrangement.spacedBy(12.dp),
			) {
				Text(
					text = stringResource(problem.titleRes),
					fontSize = 46.sp,
					fontWeight = FontWeight.Bold,
					color = Color.White,
					textAlign = TextAlign.Center,
				)
				Text(
					text = stringResource(problem.hintRes),
					fontSize = 28.sp,
					color = Color(0xFFBDBDBD),
					textAlign = TextAlign.Center,
				)
				if (retrying) {
					Text(
						text = stringResource(R.string.kiosk_login_error_retry),
						fontSize = 24.sp,
						color = Color(0xFF8A8A8A),
						textAlign = TextAlign.Center,
					)
				}
			}
		}

		// Technical detail, deliberately small: it is meant for the family member
		// who comes to fix the box, not for the person watching TV.
		if (!detail.isNullOrBlank()) {
			Text(
				text = detail,
				fontSize = 16.sp,
				color = Color(0xFF5A5A5A),
				textAlign = TextAlign.Center,
				modifier = Modifier
					.align(Alignment.BottomCenter)
					.fillMaxWidth(),
			)
		}
	}
}

private val KioskProblem.titleRes: Int
	@StringRes get() = when (this) {
		KioskProblem.NO_NETWORK -> R.string.kiosk_status_no_network_title
		KioskProblem.SERVER_UNAVAILABLE -> R.string.kiosk_status_server_title
		KioskProblem.NOT_CONFIGURED -> R.string.kiosk_status_not_configured_title
	}

private val KioskProblem.hintRes: Int
	@StringRes get() = when (this) {
		KioskProblem.NO_NETWORK -> R.string.kiosk_status_no_network_hint
		KioskProblem.SERVER_UNAVAILABLE -> R.string.kiosk_status_server_hint
		KioskProblem.NOT_CONFIGURED -> R.string.kiosk_status_not_configured_hint
	}

private enum class NodeState { OK, BAD, UNKNOWN, IDLE }

private enum class LinkState { OK, BROKEN, UNKNOWN, IDLE }

@Composable
private fun ChainNode(
	@DrawableRes iconRes: Int,
	@StringRes labelRes: Int,
	state: NodeState,
) {
	val accent = when (state) {
		NodeState.OK -> Color.White
		NodeState.BAD -> BadColor
		NodeState.UNKNOWN -> WarnColor
		NodeState.IDLE -> IdleColor
	}
	val shape = RoundedCornerShape(24.dp)

	Column(
		horizontalAlignment = Alignment.CenterHorizontally,
		modifier = Modifier.width(NODE_SIZE),
	) {
		Box(
			modifier = Modifier
				.size(NODE_SIZE)
				.clip(shape)
				.background(Color(0xFF1A1A1A))
				.border(4.dp, accent.copy(alpha = if (state == NodeState.OK) 0.35f else 1f), shape),
			contentAlignment = Alignment.Center,
		) {
			Image(
				painter = painterResource(iconRes),
				contentDescription = null,
				colorFilter = ColorFilter.tint(accent),
				modifier = Modifier.size(ICON_SIZE),
			)
		}
		Text(
			text = stringResource(labelRes),
			fontSize = 26.sp,
			fontWeight = FontWeight.SemiBold,
			color = accent,
			textAlign = TextAlign.Center,
			modifier = Modifier.padding(top = 14.dp),
		)
	}
}

/**
 * A cable between two nodes. A working link is a solid green bar with a tick;
 * a broken one is literally cut in half with a blinking red cross in the gap.
 */
@Composable
private fun ChainLink(
	state: LinkState,
	pulse: Float,
) {
	val color = when (state) {
		LinkState.OK -> OkColor
		LinkState.BROKEN -> BadColor
		LinkState.UNKNOWN -> WarnColor
		LinkState.IDLE -> IdleColor
	}
	val broken = state != LinkState.OK

	Box(
		modifier = Modifier
			.width(LINK_WIDTH)
			.height(NODE_SIZE),
		contentAlignment = Alignment.Center,
	) {
		Canvas(
			modifier = Modifier
				.fillMaxWidth()
				.height(CABLE_THICKNESS),
		) {
			val y = size.height / 2f
			val thickness = size.height
			if (broken) {
				drawLine(color, Offset(0f, y), Offset(size.width * 0.26f, y), thickness, StrokeCap.Round)
				drawLine(color, Offset(size.width * 0.74f, y), Offset(size.width, y), thickness, StrokeCap.Round)
			} else {
				drawLine(color, Offset(0f, y), Offset(size.width, y), thickness, StrokeCap.Round)
			}
		}

		// An idle link gets no badge at all, so the single red cross stays the
		// only thing on screen competing for attention.
		if (state != LinkState.IDLE) {
			Box(
				modifier = Modifier.alpha(if (state == LinkState.BROKEN) pulse else 1f),
				contentAlignment = Alignment.Center,
			) {
				LinkBadge(state = state, color = color)
			}
		}
	}
}

@Composable
private fun LinkBadge(
	state: LinkState,
	color: Color,
) {
	Box(contentAlignment = Alignment.Center) {
		Canvas(modifier = Modifier.size(BADGE_SIZE)) {
			val d = size.minDimension
			val stroke = d * 0.13f
			drawCircle(color = color, radius = d / 2f)

			when (state) {
				LinkState.OK -> drawPath(
					path = Path().apply {
						moveTo(d * 0.28f, d * 0.52f)
						lineTo(d * 0.43f, d * 0.68f)
						lineTo(d * 0.73f, d * 0.33f)
					},
					color = Color.White,
					style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
				)

				LinkState.BROKEN -> {
					drawLine(Color.White, Offset(d * 0.33f, d * 0.33f), Offset(d * 0.67f, d * 0.67f), stroke, StrokeCap.Round)
					drawLine(Color.White, Offset(d * 0.67f, d * 0.33f), Offset(d * 0.33f, d * 0.67f), stroke, StrokeCap.Round)
				}

				LinkState.UNKNOWN, LinkState.IDLE -> Unit
			}
		}

		if (state == LinkState.UNKNOWN) {
			Text(
				text = "?",
				fontSize = 34.sp,
				fontWeight = FontWeight.Bold,
				color = Color.White,
			)
		}
	}
}

private val OkColor = Color(0xFF43A047)
private val BadColor = Color(0xFFE53935)
private val WarnColor = Color(0xFFFFB300)
private val IdleColor = Color(0xFF4A4A4A)

private val NODE_SIZE = 168.dp
private val ICON_SIZE = 92.dp
private val LINK_WIDTH = 112.dp
private val BADGE_SIZE = 60.dp
private val CABLE_THICKNESS = 10.dp
