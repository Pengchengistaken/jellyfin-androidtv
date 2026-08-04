package org.jellyfin.androidtv.ui.startup

import android.Manifest
import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.add
import androidx.fragment.app.commit
import androidx.fragment.app.replace
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.work.WorkManager
import androidx.work.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.SessionRepositoryState
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.data.eventhandling.SocketHandler
import org.jellyfin.androidtv.databinding.ActivityStartupBinding
import org.jellyfin.androidtv.integration.LeanbackChannelWorker
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.provisioning.AutoLoginManager
import org.jellyfin.androidtv.provisioning.AutoLoginResult
import org.jellyfin.androidtv.provisioning.ProvisioningRepository
import org.jellyfin.androidtv.ui.background.AppBackground
import org.jellyfin.androidtv.ui.browsing.MainActivity
import org.jellyfin.androidtv.ui.itemhandling.ItemLauncher
import org.jellyfin.androidtv.ui.kiosk.KioskProblem
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.playback.MediaManager
import org.jellyfin.androidtv.ui.startup.fragment.AutoLoginErrorFragment
import org.jellyfin.androidtv.ui.startup.fragment.SelectServerFragment
import org.jellyfin.androidtv.ui.startup.fragment.ServerFragment
import org.jellyfin.androidtv.ui.startup.fragment.SplashFragment
import org.jellyfin.androidtv.ui.startup.fragment.StartupToolbarFragment
import org.jellyfin.androidtv.util.applyTheme
import org.jellyfin.androidtv.util.createBundle
import org.jellyfin.androidtv.util.isNetworkAvailable
import org.jellyfin.androidtv.util.waitForNetwork
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import timber.log.Timber
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

class StartupActivity : FragmentActivity() {
	companion object {
		const val EXTRA_ITEM_ID = "ItemId"
		const val EXTRA_ITEM_IS_USER_VIEW = "ItemIsUserView"
		const val EXTRA_HIDE_SPLASH = "HideSplash"

		private val AUTO_LOGIN_RETRY_DELAY = 5.seconds
	}

	private val startupViewModel: StartupViewModel by viewModel()
	private val api: ApiClient by inject()
	private val mediaManager: MediaManager by inject()
	private val sessionRepository: SessionRepository by inject()
	private val userRepository: UserRepository by inject()
	private val navigationRepository: NavigationRepository by inject()
	private val itemLauncher: ItemLauncher by inject()
	private val workManager: WorkManager by inject()
	private val socketListener: SocketHandler by inject()
	private val provisioningRepository: ProvisioningRepository by inject()
	private val autoLoginManager: AutoLoginManager by inject()
	private val userPreferences: UserPreferences by inject()

	private lateinit var binding: ActivityStartupBinding
	private var autoLoginJob: Job? = null

	private val networkPermissionsRequester = registerForActivityResult(
		ActivityResultContracts.RequestMultiplePermissions()
	) { grants ->
		val anyRejected = grants.any { !it.value }

		if (anyRejected) {
			// Permission denied, exit the app.
			Toast.makeText(this, R.string.no_network_permissions, Toast.LENGTH_LONG).show()
			finish()
		} else {
			onPermissionsGranted()
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		applyTheme()

		super.onCreate(savedInstanceState)

		binding = ActivityStartupBinding.inflate(layoutInflater)
		binding.background.setContent { AppBackground() }
		binding.screensaver.isVisible = false
		setContentView(binding.root)

		if (!intent.getBooleanExtra(EXTRA_HIDE_SPLASH, false)) showSplash()

		if (BuildConfig.KIOSK_MODE) applyKioskPlaybackDefaults()

		// Ensure basic permissions
		networkPermissionsRequester.launch(arrayOf(Manifest.permission.INTERNET, Manifest.permission.ACCESS_NETWORK_STATE))
	}

	/**
	 * Kiosk live-TV defaults: allow DirectPlay and keep a high bitrate ceiling so
	 * HD live streams are not forced into a slow server-side transcode
	 * (ContainerBitrateExceedsLimit). Re-applied on every launch.
	 */
	private fun applyKioskPlaybackDefaults() {
		userPreferences[UserPreferences.liveTvDirectPlayEnabled] = true
		// "100" is the app default (~100 Mbps). The previous "8" Mbps cap forced
		// every HD channel through ffmpeg and made zapping take ~20 seconds.
		userPreferences[UserPreferences.maxBitrate] = "100"
	}

	override fun onResume() {
		super.onResume()

		applyTheme()
	}

	private fun onPermissionsGranted() = sessionRepository.state
		.flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
		.filter { it == SessionRepositoryState.READY }
		.map { sessionRepository.currentSession.value }
		.distinctUntilChanged()
		.onEach { session ->
			if (session != null) {
				Timber.i("Found a session in the session repository, waiting for the currentUser in the application class.")

				showSplash()

				val currentUser = userRepository.currentUser.first { it != null }
				Timber.i("CurrentUser changed to ${currentUser?.id} while waiting for startup.")

				lifecycleScope.launch {
					openNextActivity()
				}
			} else {
				// Clear audio queue in case left over from last run
				mediaManager.clearAudioQueue()

				if (BuildConfig.KIOSK_MODE) {
					startKioskAutoLogin()
				} else {
					val server = startupViewModel.getLastServer()
					if (server != null) showServer(server.id)
					else showServerSelection()
				}
			}
		}.launchIn(lifecycleScope)

	private fun startKioskAutoLogin() {
		if (autoLoginJob?.isActive == true) return

		autoLoginJob = lifecycleScope.launch {
			// The splash is only shown while the first attempt is running. Later
			// retries keep the picture of the fault on screen instead of flashing
			// back and forth every few seconds.
			var firstAttempt = true

			while (isActive) {
				val config = provisioningRepository.loadConfig()
				if (config == null) {
					showAutoLoginProblem(KioskProblem.NOT_CONFIGURED)
					firstAttempt = false
					delay(AUTO_LOGIN_RETRY_DELAY)
					continue
				}

				// Booting without a cable/Wi-Fi is the common case, so tell the
				// viewer right away rather than after the network wait times out.
				if (!isNetworkAvailable(this@StartupActivity)) {
					showAutoLoginProblem(KioskProblem.NO_NETWORK)
				} else if (firstAttempt) {
					showSplash()
				}

				if (!waitForNetwork(this@StartupActivity)) {
					showAutoLoginProblem(KioskProblem.NO_NETWORK)
					firstAttempt = false
					delay(AUTO_LOGIN_RETRY_DELAY)
					continue
				}

				if (firstAttempt) showSplash()

				when (val result = autoLoginManager.login(config)) {
					is AutoLoginResult.Success -> {
						// Session observation above will call openNextActivity()
						Timber.i("Kiosk auto-login succeeded, waiting for session")
						return@launch
					}
					is AutoLoginResult.Failure -> {
						showAutoLoginProblem(KioskProblem.SERVER_UNAVAILABLE, result.message)
						firstAttempt = false
						delay(AUTO_LOGIN_RETRY_DELAY)
					}
				}
			}
		}
	}

	private suspend fun openNextActivity() {
		val itemId = when {
			intent.action == Intent.ACTION_VIEW && intent.data != null -> intent.data.toString()
			else -> intent.getStringExtra(EXTRA_ITEM_ID)
		}?.toUUIDOrNull()
		val itemIsUserView = intent.getBooleanExtra(EXTRA_ITEM_IS_USER_VIEW, false)

		Timber.i("Determining next activity (action=${intent.action}, itemId=$itemId, itemIsUserView=$itemIsUserView)")

		// Update background worker
		with(ProcessLifecycleOwner.get().lifecycleScope) {
			launch {
				// Cancel all current workers
				workManager.cancelAllWork().await()

				// Recreate periodic workers
				LeanbackChannelWorker.enqueue(workManager)
			}

			// Update WebSockets
			launch { socketListener.updateSession() }
		}

		// Create destination
		val destination = when {
			// Search is requested
			intent.action == Intent.ACTION_SEARCH -> Destinations.search(
				query = intent.getStringExtra(SearchManager.QUERY)
			)
			// User view item is requested
			itemId != null && itemIsUserView -> runCatching {
				val item = withContext(Dispatchers.IO) {
					api.userLibraryApi.getItem(itemId = itemId).content
				}
				itemLauncher.getUserViewDestination(item)
			}.onFailure { throwable ->
				Timber.w(throwable, "Failed to retrieve item $itemId from server.")
			}.getOrNull()
			// Other item is requested
			itemId != null -> Destinations.itemDetails(itemId)
			// Kiosk: always land on the simple live TV page
			BuildConfig.KIOSK_MODE -> Destinations.simpleLiveTv
			// No destination requested, use default
			else -> null
		}

		navigationRepository.reset(destination, true)

		val intent = Intent(this, MainActivity::class.java)
		// Clear navigation history
		intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_TASK_ON_HOME)
		Timber.i("Opening next activity $intent")
		startActivity(intent)
		finishAfterTransition()
	}

	// Fragment switching
	private fun showSplash() {
		// Prevent progress bar flashing
		if (supportFragmentManager.findFragmentById(R.id.content_view) is SplashFragment) return

		supportFragmentManager.commit {
			replace<SplashFragment>(R.id.content_view)
		}
	}

	private fun showAutoLoginProblem(problem: KioskProblem, detail: String? = null) {
		// Re-committing the same fragment would restart the blink animation.
		val current = supportFragmentManager.findFragmentById(R.id.content_view)
		if (current is AutoLoginErrorFragment && current.problem == problem) return

		supportFragmentManager.commit {
			replace(R.id.content_view, AutoLoginErrorFragment.create(problem, detail))
		}
	}

	private fun showServer(id: UUID) = supportFragmentManager.commit {
		replace<StartupToolbarFragment>(R.id.content_view)
		add<ServerFragment>(
			R.id.content_view, null, createBundle {
				putString(ServerFragment.ARG_SERVER_ID, id.toString())
			}
		)
	}

	private fun showServerSelection() = supportFragmentManager.commit {
		replace<StartupToolbarFragment>(R.id.content_view)
		add<SelectServerFragment>(R.id.content_view)
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		setIntent(intent)
	}
}
