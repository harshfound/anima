package com.anima.app.di

import com.anima.app.feature.details.DetailsViewModel
import com.anima.app.feature.explore.ExploreViewModel
import com.anima.app.feature.extensions.ExtensionsViewModel
import com.anima.app.feature.home.HomeViewModel
import com.anima.app.feature.library.LibraryViewModel
import com.anima.app.feature.schedule.ScheduleViewModel
import com.anima.app.feature.settings.SettingsViewModel
import com.anima.app.navigation.AnimaShellViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val uiModule = module {
    viewModel {
        AnimaShellViewModel(
            preferencesStore = get(),
            cfChallengeSolver = get(),
        )
    }
    viewModel {
        HomeViewModel(
            catalogRepository = get(),
            userPreferencesStore = get(),
            addonRepository = get(),
        )
    }
    viewModel { ScheduleViewModel(catalogRepository = get()) }
    viewModel { ExploreViewModel(catalogRepository = get()) }
    viewModel {
        DetailsViewModel(
            catalogRepository = get(),
            preferencesStore = get(),
            downloadStore = get(),
            addonRepository = get(),
        )
    }
    viewModel {
        LibraryViewModel(
            catalogRepository = get(),
            downloadStore = get(),
        )
    }
    viewModel {
        SettingsViewModel(
            preferencesStore = get(),
            addonRepository = get(),
            backupRepository = get(),
            catalogRepository = get(),
            downloadStore = get(),
            dubInfoRepository = get(),
        )
    }
    viewModel {
        ExtensionsViewModel(
            preferencesStore = get(),
            addonRepository = get(),
            json = get(),
            dubInfoRepository = get(),
        )
    }
}
