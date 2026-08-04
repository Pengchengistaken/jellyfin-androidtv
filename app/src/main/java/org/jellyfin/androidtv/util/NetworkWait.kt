package org.jellyfin.androidtv.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Suspend until the device has an internet-capable network, or [timeout] elapses.
 * Returns true if network became available, false on timeout.
 */
suspend fun waitForNetwork(
	context: Context,
	timeout: Duration = 30.seconds,
): Boolean {
	val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

	if (isNetworkAvailable(connectivityManager)) {
		Timber.d("Network already available")
		return true
	}

	Timber.i("Waiting up to %s for network…", timeout)
	val result = withTimeoutOrNull(timeout) {
		suspendCancellableCoroutine { cont ->
			lateinit var callback: ConnectivityManager.NetworkCallback
			callback = object : ConnectivityManager.NetworkCallback() {
				private fun succeed() {
					runCatching { connectivityManager.unregisterNetworkCallback(callback) }
					if (cont.isActive) cont.resume(true)
				}

				override fun onAvailable(network: Network) = succeed()

				override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
					if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
						succeed()
					}
				}
			}

			val request = NetworkRequest.Builder()
				.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
				.build()

			runCatching { connectivityManager.registerNetworkCallback(request, callback) }
				.onFailure {
					Timber.w(it, "Failed to register network callback")
					if (cont.isActive) cont.resume(isNetworkAvailable(connectivityManager))
				}

			cont.invokeOnCancellation {
				runCatching { connectivityManager.unregisterNetworkCallback(callback) }
			}
		}
	}

	val available = result == true || isNetworkAvailable(connectivityManager)
	Timber.i("Network wait finished: available=%s", available)
	return available
}

/** Whether the device currently has an internet-capable network. */
fun isNetworkAvailable(context: Context): Boolean {
	val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
		?: return false
	return isNetworkAvailable(connectivityManager)
}

private fun isNetworkAvailable(connectivityManager: ConnectivityManager): Boolean {
	val network = connectivityManager.activeNetwork ?: return false
	val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
	return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
