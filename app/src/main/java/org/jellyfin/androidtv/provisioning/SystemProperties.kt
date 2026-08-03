package org.jellyfin.androidtv.provisioning

import timber.log.Timber

/**
 * Reads Android system properties.
 *
 * Tries the hidden `android.os.SystemProperties` API first and falls back to the `getprop`
 * binary, which stays accessible to normal apps even when hidden API access is blocked.
 */
object SystemProperties {
	private val getMethod by lazy {
		runCatching {
			Class.forName("android.os.SystemProperties")
				.getMethod("get", String::class.java, String::class.java)
		}.onFailure {
			Timber.w(it, "android.os.SystemProperties unavailable, using getprop instead")
		}.getOrNull()
	}

	/**
	 * @return the trimmed property value, or null when unset/empty.
	 */
	fun get(key: String): String? {
		getMethod?.let { method ->
			val value = runCatching { method.invoke(null, key, "") as? String }
				.onFailure { Timber.w(it, "Reflective read of %s failed", key) }
				.getOrNull()
			if (!value.isNullOrBlank()) return value.trim()
		}

		return getProp(key)
	}

	private fun getProp(key: String): String? = runCatching {
		val process = ProcessBuilder("getprop", key)
			.redirectErrorStream(true)
			.start()
		val value = process.inputStream.bufferedReader().use { it.readText() }.trim()
		process.waitFor()
		value.ifBlank { null }
	}.onFailure { Timber.w(it, "getprop %s failed", key) }.getOrNull()
}
