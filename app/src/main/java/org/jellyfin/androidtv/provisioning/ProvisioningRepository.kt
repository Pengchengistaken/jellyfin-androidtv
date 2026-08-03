package org.jellyfin.androidtv.provisioning

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.BuildConfig
import timber.log.Timber

/**
 * Builds the auto-login configuration from Android system properties, for example:
 *
 * ```
 * setprop persist.sys.jellyfin.server   http://192.168.1.10:8096
 * setprop persist.sys.jellyfin.user     grandpa
 * setprop persist.sys.jellyfin.password secret
 * setprop persist.sys.jellyfin.autoplay true
 * setprop persist.sys.jellyfin.channel  1
 * ```
 *
 * Each key is looked up under [PREFIXES] in order, so a vendor can bake values into
 * `ro.jellyfin.*` at build time or set `persist.sys.jellyfin.*` during provisioning.
 *
 * In debug builds only, values from `local.properties` act as a fallback so the app can be
 * tested on devices where `setprop` is not permitted.
 */
class ProvisioningRepository {
	suspend fun loadConfig(): ProvisioningConfig? = withContext(Dispatchers.IO) {
		val serverAddress = read(KEY_SERVER) ?: devFallback(BuildConfig.KIOSK_DEV_SERVER)
		val username = read(KEY_USER) ?: devFallback(BuildConfig.KIOSK_DEV_USER)
		val password = read(KEY_PASSWORD) ?: devFallback(BuildConfig.KIOSK_DEV_PASSWORD)

		if (serverAddress == null || username == null) {
			Timber.e(
				"Auto-login properties missing (server=%s, user=%s). Set %s%s / %s%s / %s%s",
				serverAddress != null,
				username != null,
				PREFIXES.first(), KEY_SERVER,
				PREFIXES.first(), KEY_USER,
				PREFIXES.first(), KEY_PASSWORD,
			)
			return@withContext null
		}

		val config = ProvisioningConfig(
			serverAddress = serverAddress,
			username = username,
			// An empty Jellyfin password is valid, so treat a missing property as blank
			password = password.orEmpty(),
			autoPlayLastChannel = read(KEY_AUTOPLAY)?.toBooleanFlag() ?: true,
			defaultChannelNumber = read(KEY_CHANNEL),
		)

		Timber.i(
			"Loaded auto-login config from system properties (server=%s, user=%s, autoPlay=%s)",
			config.serverAddress,
			config.username,
			config.autoPlayLastChannel,
		)

		config
	}

	private fun read(key: String): String? = PREFIXES.firstNotNullOfOrNull { prefix ->
		SystemProperties.get(prefix + key)
	}

	private fun devFallback(value: String): String? =
		if (BuildConfig.DEBUG) value.trim().ifBlank { null } else null

	private fun String.toBooleanFlag(): Boolean = when (lowercase()) {
		"1", "true", "yes", "on" -> true
		else -> false
	}

	private companion object {
		/** Keys are kept under 31 characters for compatibility with Android 6/7. */
		val PREFIXES = listOf(
			"persist.sys.jellyfin.",
			"persist.jellyfin.",
			"ro.jellyfin.",
		)

		const val KEY_SERVER = "server"
		const val KEY_USER = "user"
		const val KEY_PASSWORD = "password"
		const val KEY_AUTOPLAY = "autoplay"
		const val KEY_CHANNEL = "channel"
	}
}
