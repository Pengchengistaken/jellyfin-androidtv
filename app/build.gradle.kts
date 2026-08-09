import java.util.Properties

plugins {
	alias(libs.plugins.aboutlibraries)
	alias(libs.plugins.android.application)
	alias(libs.plugins.kotlin.compose)
	alias(libs.plugins.kotlin.serialization)
}

// local.properties is not exposed as a Gradle property (AGP only reads sdk.dir from it), so load
// it here. Kiosk credentials live in this file because it is gitignored.
val localProperties = Properties().apply {
	val file = rootProject.file("local.properties")
	if (file.exists()) file.inputStream().use { load(it) }
}

android {
	namespace = "org.jellyfin.androidtv"
	compileSdk = libs.versions.android.compileSdk.get().toInt()

	defaultConfig {
		minSdk = libs.versions.android.minSdk.get().toInt()
		targetSdk = libs.versions.android.targetSdk.get().toInt()

		// Release version
		applicationId = namespace
		versionName = project.getVersionName()
		versionCode = getVersionCode(versionName!!)

		// Prefer ABIs used by Android 6 TV boxes / phones; drop x86 to shrink the APK.
		ndk {
			abiFilters += listOf("armeabi-v7a", "arm64-v8a")
		}

		// Kiosk / elderly-friendly live TV launcher mode
		buildConfigField("boolean", "KIOSK_MODE", "true")
	}

	buildFeatures {
		buildConfig = true
		viewBinding = true
		compose = true
		resValues = true
	}

	compileOptions {
		isCoreLibraryDesugaringEnabled = true
	}

	// Android 6.0 / old TV boxes: extract .so at install time instead of mmap-from-APK.
	// Modern AGP defaults (uncompressed libs + extractNativeLibs=false) often fail with
	// "There was a problem parsing the package" on those PackageManagers.
	packaging {
		jniLibs {
			useLegacyPackaging = true
		}
	}

	signingConfigs {
		val keystoreFile = getProperty("keystore.file")
		val keystorePassword = getProperty("keystore.password")
		val signingKeyAlias = getProperty("signing.key.alias")
		val signingKeyPassword = getProperty("signing.key.password")

		if (keystoreFile != null && keystorePassword != null && signingKeyAlias != null && signingKeyPassword != null) {
			create("release") {
				storeFile = file(keystoreFile)
				storePassword = keystorePassword
				keyAlias = signingKeyAlias
				keyPassword = signingKeyPassword
				// Android 6 / old TV installers: keep JAR signing; v2 optional.
				enableV1Signing = true
				enableV2Signing = true
			}
		}

		// Ensure debug-signed local installs keep JAR (v1) signing for API 23.
		getByName("debug") {
			enableV1Signing = true
			enableV2Signing = true
		}
	}

	dependenciesInfo {
		includeInBundle = false
		includeInApk = false
	}

	// Kiosk auto-login values baked in at compile time from local.properties (gitignored).
	// Used as a fallback when the persist.sys.jellyfin.* system properties are unset, which is
	// the case on retail TVs where `setprop` needs root.
	fun kioskProperty(name: String) = (localProperties.getProperty(name) ?: project.getProperty(name))
		.orEmpty()
		.replace("\\", "\\\\")
		.replace("\"", "\\\"")

	buildTypes {
		release {
			isMinifyEnabled = true
			isShrinkResources = true
			proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")

			// Set package names used in various XML files
			resValue("string", "app_id", namespace!!)
			resValue("string", "app_search_suggest_authority", "${namespace}.content")
			resValue("string", "app_search_suggest_intent_data", "content://${namespace}.content/intent")

			// Set flavored application name
			resValue("string", "app_name", "@string/app_name_release")

			buildConfigField("boolean", "DEVELOPMENT", "false")

			// Bake the kiosk credentials in: this TV cannot be rooted, so setprop is unavailable.
			buildConfigField("String", "KIOSK_DEV_SERVER", "\"${kioskProperty("kiosk.server")}\"")
			buildConfigField("String", "KIOSK_DEV_USER", "\"${kioskProperty("kiosk.user")}\"")
			buildConfigField("String", "KIOSK_DEV_PASSWORD", "\"${kioskProperty("kiosk.password")}\"")

			// Prefer configured release keystore; fall back to debug signing for local kiosk installs.
			signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
		}

		debug {
			// Use different application id to run release and debug at the same time
			applicationIdSuffix = ".debug"

			// Set package names used in various XML files
			resValue("string", "app_id", namespace + applicationIdSuffix)
			resValue("string", "app_search_suggest_authority", "${namespace + applicationIdSuffix}.content")
			resValue("string", "app_search_suggest_intent_data", "content://${namespace + applicationIdSuffix}.content/intent")

			// Set flavored application name
			resValue("string", "app_name", "@string/app_name_debug")

			buildConfigField("boolean", "DEVELOPMENT", (defaultConfig.versionCode!! < 100).toString())

			// Fallback for kiosk auto-login, used when the system properties are unset.
			// Configure in local.properties: kiosk.server / kiosk.user / kiosk.password
			buildConfigField("String", "KIOSK_DEV_SERVER", "\"${kioskProperty("kiosk.server")}\"")
			buildConfigField("String", "KIOSK_DEV_USER", "\"${kioskProperty("kiosk.user")}\"")
			buildConfigField("String", "KIOSK_DEV_PASSWORD", "\"${kioskProperty("kiosk.password")}\"")
		}
	}

	lint {
		lintConfig = file("$rootDir/android-lint.xml")
		abortOnError = false
		sarifReport = true
		checkDependencies = true
	}

	testOptions.unitTests.all {
		it.useJUnitPlatform()
	}
}

base.archivesName.set("jellyfin-androidtv-v${project.getVersionName()}")

tasks.register("versionTxt") {
	val path = layout.buildDirectory.asFile.get().resolve("version.txt")

	doLast {
		val versionString = "v${android.defaultConfig.versionName}=${android.defaultConfig.versionCode}"
		logger.info("Writing [$versionString] to $path")
		path.writeText("$versionString\n")
	}
}

dependencies {
	// Jellyfin
	implementation(projects.design)
	implementation(projects.playback.core)
	implementation(projects.playback.jellyfin)
	implementation(projects.playback.media3.exoplayer)
	implementation(projects.playback.media3.session)
	implementation(projects.preference)
	implementation(libs.jellyfin.sdk) {
		// Change version if desired
		val sdkVersion = findProperty("sdk.version")?.toString()
		when (sdkVersion) {
			"local" -> version { strictly("latest-SNAPSHOT") }
			"snapshot" -> version { strictly("master-SNAPSHOT") }
			"unstable-snapshot" -> version { strictly("openapi-unstable-SNAPSHOT") }
		}
	}

	// Kotlin
	implementation(libs.kotlinx.coroutines)
	implementation(libs.kotlinx.serialization.json)

	// Android(x)
	implementation(libs.androidx.core)
	implementation(libs.androidx.activity)
	implementation(libs.androidx.activity.compose)
	implementation(libs.androidx.fragment)
	implementation(libs.androidx.fragment.compose)
	implementation(libs.androidx.leanback.core)
	implementation(libs.androidx.leanback.preference)
	implementation(libs.androidx.navigation3.ui)
	implementation(libs.androidx.preference)
	implementation(libs.androidx.appcompat)
	implementation(libs.androidx.tvprovider)
	implementation(libs.androidx.constraintlayout)
	implementation(libs.androidx.recyclerview)
	implementation(libs.androidx.work.runtime)
	implementation(libs.bundles.androidx.lifecycle)
	implementation(libs.androidx.window)
	implementation(libs.androidx.cardview)
	implementation(libs.androidx.startup)
	implementation(libs.bundles.androidx.compose)
	implementation(libs.accompanist.permissions)

	// Dependency Injection
	implementation(libs.bundles.koin)

	// Media players
	implementation(libs.androidx.media3.exoplayer)
	implementation(libs.androidx.media3.datasource.okhttp)
	implementation(libs.androidx.media3.exoplayer.hls)
	implementation(libs.androidx.media3.ui)
	implementation(libs.jellyfin.androidx.media3.ffmpeg.decoder)
	implementation(libs.libass.media3)

	// Markdown
	implementation(libs.bundles.markwon)

	// Image utility
	implementation(libs.bundles.coil)

	// Crash Reporting
	implementation(libs.bundles.acra)

	// Licenses
	implementation(libs.aboutlibraries)

	// Logging
	implementation(libs.timber)
	implementation(libs.slf4j.timber)

	// Compatibility (desugaring)
	coreLibraryDesugaring(libs.android.desugar)

	// Testing
	testImplementation(libs.kotest.runner.junit5)
	testImplementation(libs.kotest.assertions)
	testImplementation(libs.mockk)
}
