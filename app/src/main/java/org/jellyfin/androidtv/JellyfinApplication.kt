package org.jellyfin.androidtv

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Process
import org.jellyfin.androidtv.telemetry.TelemetryService
import org.jellyfin.androidtv.ui.startup.StartupActivity
import timber.log.Timber
import kotlin.system.exitProcess

class JellyfinApplication : Application() {
	override fun attachBaseContext(base: Context?) {
		super.attachBaseContext(base)
		// Kiosk build: do not send crash reports to upstream Jellyfin servers.
		if (!BuildConfig.KIOSK_MODE) {
			TelemetryService.init(this)
		}
	}

	override fun onCreate() {
		super.onCreate()
		installCrashRestartHandler()
	}

	/**
	 * As a HOME launcher, an uncaught crash would leave a blank screen.
	 * Schedule a restart of [StartupActivity] then hand off to any previous handler (e.g. ACRA).
	 */
	private fun installCrashRestartHandler() {
		val previous = Thread.getDefaultUncaughtExceptionHandler()
		Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
			Timber.e(throwable, "Uncaught exception on %s — scheduling launcher restart", thread.name)
			try {
				val intent = Intent(this, StartupActivity::class.java).apply {
					addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
				}
				val pending = PendingIntent.getActivity(
					this,
					0,
					intent,
					PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE,
				)
				val alarmManager = getSystemService(ALARM_SERVICE) as AlarmManager
				alarmManager.set(
					AlarmManager.RTC,
					System.currentTimeMillis() + RESTART_DELAY_MS,
					pending,
				)
			} catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
				Timber.e(e, "Failed to schedule crash restart")
			}

			previous?.uncaughtException(thread, throwable)
				?: run {
					Process.killProcess(Process.myPid())
					exitProcess(10)
				}
		}
	}

	companion object {
		private const val RESTART_DELAY_MS = 1_000L
	}
}
