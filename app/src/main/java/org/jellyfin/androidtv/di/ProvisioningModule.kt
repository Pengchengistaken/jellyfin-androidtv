package org.jellyfin.androidtv.di

import org.jellyfin.androidtv.provisioning.AutoLoginManager
import org.jellyfin.androidtv.provisioning.ProvisioningRepository
import org.jellyfin.androidtv.ui.kiosk.KioskSessionState
import org.jellyfin.androidtv.ui.kiosk.SimpleLiveTvViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val provisioningModule = module {
	single { ProvisioningRepository() }
	single { AutoLoginManager(get(), get(), get()) }
	single { KioskSessionState() }

	viewModel { SimpleLiveTvViewModel(get(), get(), get()) }
}
