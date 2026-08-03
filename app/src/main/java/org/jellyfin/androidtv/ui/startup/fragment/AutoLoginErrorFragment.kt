package org.jellyfin.androidtv.ui.startup.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.Text

/**
 * Large-text error screen shown when automatic provisioning / login fails.
 * The hosting activity is responsible for retrying.
 */
class AutoLoginErrorFragment : Fragment() {
	companion object {
		const val ARG_MESSAGE = "message"

		fun create(message: String) = AutoLoginErrorFragment().apply {
			arguments = Bundle().apply { putString(ARG_MESSAGE, message) }
		}
	}

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	) = content {
		val message = arguments?.getString(ARG_MESSAGE).orEmpty()
		JellyfinTheme {
			AutoLoginErrorScreen(message = message)
		}
	}
}

@Composable
fun AutoLoginErrorScreen(message: String) {
	Box(
		modifier = Modifier
			.fillMaxSize()
			.background(colorResource(R.color.not_quite_black))
			.padding(48.dp),
		contentAlignment = Alignment.Center,
	) {
		Column(
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.spacedBy(24.dp),
		) {
			Text(
				text = stringResource(R.string.kiosk_login_error_title),
				fontSize = 42.sp,
				fontWeight = FontWeight.Bold,
				color = colorResource(android.R.color.white),
				textAlign = TextAlign.Center,
			)
			if (message.isNotBlank()) {
				Text(
					text = message,
					fontSize = 28.sp,
					color = colorResource(android.R.color.darker_gray),
					textAlign = TextAlign.Center,
				)
			}
			Text(
				text = stringResource(R.string.kiosk_login_error_retry),
				fontSize = 24.sp,
				color = colorResource(android.R.color.darker_gray),
				textAlign = TextAlign.Center,
			)
		}
	}
}
