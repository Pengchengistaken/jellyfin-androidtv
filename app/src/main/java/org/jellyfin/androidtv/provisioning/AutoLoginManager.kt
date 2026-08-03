package org.jellyfin.androidtv.provisioning

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import org.jellyfin.androidtv.auth.model.AuthenticatedState
import org.jellyfin.androidtv.auth.model.ConnectedState
import org.jellyfin.androidtv.auth.model.CredentialAuthenticateMethod
import org.jellyfin.androidtv.auth.model.LoginState
import org.jellyfin.androidtv.auth.model.ServerAdditionState
import org.jellyfin.androidtv.auth.repository.AuthenticationRepository
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.preference.SystemPreferences
import timber.log.Timber

sealed class AutoLoginResult {
	data object Success : AutoLoginResult()
	data class Failure(val message: String, val cause: Throwable? = null) : AutoLoginResult()
}

/**
 * Adds the Jellyfin server from [ProvisioningConfig] and signs in with username/password.
 */
class AutoLoginManager(
	private val serverRepository: ServerRepository,
	private val authenticationRepository: AuthenticationRepository,
	private val systemPreferences: SystemPreferences,
) {
	suspend fun login(config: ProvisioningConfig): AutoLoginResult {
		// Apply kiosk options from the provisioned configuration
		systemPreferences[SystemPreferences.kioskAutoPlayLastChannel] = config.autoPlayLastChannel

		val address = config.serverAddress.trim()
		if (address.isEmpty()) {
			return AutoLoginResult.Failure("Server address is empty")
		}

		Timber.i("Auto-login: adding server %s", address)
		val additionState: ServerAdditionState = try {
			serverRepository.addServer(address).first { state ->
				state is ConnectedState || state is org.jellyfin.androidtv.auth.model.UnableToConnectState
			}
		} catch (e: Exception) {
			Timber.e(e, "Auto-login: addServer failed")
			return AutoLoginResult.Failure("Unable to reach server", e)
		}

		val connected = additionState as? ConnectedState
			?: return AutoLoginResult.Failure("Unable to connect to server at $address")

		val server = serverRepository.getServer(connected.id)
			?: return AutoLoginResult.Failure("Server was added but could not be loaded")

		Timber.i("Auto-login: authenticating as %s", config.username)
		val loginState: LoginState = try {
			authenticationRepository
				.authenticate(server, CredentialAuthenticateMethod(config.username, config.password))
				.firstOrNull { it !is org.jellyfin.androidtv.auth.model.AuthenticatingState }
				?: return AutoLoginResult.Failure("Authentication produced no result")
		} catch (e: Exception) {
			Timber.e(e, "Auto-login: authenticate failed")
			return AutoLoginResult.Failure("Authentication error", e)
		}

		return when (loginState) {
			is AuthenticatedState -> {
				Timber.i("Auto-login succeeded")
				AutoLoginResult.Success
			}
			else -> {
				Timber.w("Auto-login failed with state %s", loginState)
				AutoLoginResult.Failure("Login failed: ${loginState::class.simpleName}")
			}
		}
	}
}
