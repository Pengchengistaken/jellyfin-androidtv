package org.jellyfin.androidtv.ui.startup.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.kiosk.KioskProblem
import org.jellyfin.androidtv.ui.kiosk.KioskProblemScreen

/**
 * Pictogram error screen shown when automatic provisioning / login fails.
 * The hosting activity is responsible for retrying.
 */
class AutoLoginErrorFragment : Fragment() {
	companion object {
		const val ARG_PROBLEM = "problem"
		const val ARG_DETAIL = "detail"

		fun create(problem: KioskProblem, detail: String? = null) = AutoLoginErrorFragment().apply {
			arguments = Bundle().apply {
				putString(ARG_PROBLEM, problem.name)
				putString(ARG_DETAIL, detail)
			}
		}
	}

	val problem: KioskProblem
		get() = arguments?.getString(ARG_PROBLEM)
			?.let { name -> runCatching { KioskProblem.valueOf(name) }.getOrNull() }
			?: KioskProblem.SERVER_UNAVAILABLE

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	) = content {
		JellyfinTheme {
			KioskProblemScreen(
				problem = problem,
				detail = arguments?.getString(ARG_DETAIL),
			)
		}
	}
}
