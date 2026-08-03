package org.jellyfin.androidtv.provisioning

/**
 * Login/kiosk configuration read from Android system properties.
 */
data class ProvisioningConfig(
	val serverAddress: String,
	val username: String,
	val password: String,
	val autoPlayLastChannel: Boolean = true,
	val defaultChannelNumber: String? = null,
)
