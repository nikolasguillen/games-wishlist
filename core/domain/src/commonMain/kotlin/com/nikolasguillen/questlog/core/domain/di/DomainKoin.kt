package com.nikolasguillen.questlog.core.domain.di

import com.nikolasguillen.questlog.core.domain.radar.GetRadarTimelineUseCase
import com.nikolasguillen.questlog.core.domain.radar.RefreshReleaseDatesUseCase
import com.nikolasguillen.questlog.core.domain.usecase.GetGameDetailUseCase
import com.nikolasguillen.questlog.core.domain.usecase.GetSavedGamesUseCase
import com.nikolasguillen.questlog.core.domain.usecase.RefreshGameDetailUseCase
import com.nikolasguillen.questlog.core.domain.usecase.SetGameStatusUseCase
import com.nikolasguillen.questlog.core.domain.usecase.ToggleWishlistUseCase
import com.nikolasguillen.questlog.core.domain.usecase.UpdateGameUseCase
import com.nikolasguillen.questlog.core.domain.usecase.account.DeleteAccountUseCase
import com.nikolasguillen.questlog.core.domain.usecase.account.GetSignInProviderUseCase
import com.nikolasguillen.questlog.core.domain.usecase.account.ObserveAccountUseCase
import com.nikolasguillen.questlog.core.domain.usecase.account.SignInUseCase
import com.nikolasguillen.questlog.core.domain.usecase.account.SignOutUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.BackUpUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.DecideSignInBackupUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.GetBackupInfoUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.HasLocalUserDataUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.ObserveAutoBackupStateUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.RestoreBackupUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.SetAutoBackupEnabledUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.GetDiscoverFeedUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.GetKnownPlatformsUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.GetSelectedPlatformIdsUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.GetSelectedPlatformsUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.GetTasteProfileUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.SyncPlatformCatalogUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.ToggleOwnedPlatformUseCase
import com.nikolasguillen.questlog.core.domain.usecase.list.AddGameToListUseCase
import com.nikolasguillen.questlog.core.domain.usecase.list.CreateListUseCase
import com.nikolasguillen.questlog.core.domain.usecase.list.DeleteListUseCase
import com.nikolasguillen.questlog.core.domain.usecase.list.GetListsUseCase
import com.nikolasguillen.questlog.core.domain.usecase.list.GetWishlistAssignmentsUseCase
import com.nikolasguillen.questlog.core.domain.usecase.list.GetWishlistDetailUseCase
import com.nikolasguillen.questlog.core.domain.usecase.list.GetWishlistViewModeUseCase
import com.nikolasguillen.questlog.core.domain.usecase.list.GetWishlistedGameIdsUseCase
import com.nikolasguillen.questlog.core.domain.usecase.list.RemoveGameFromListUseCase
import com.nikolasguillen.questlog.core.domain.usecase.list.SetDefaultListUseCase
import com.nikolasguillen.questlog.core.domain.usecase.list.SetWishlistViewModeUseCase
import com.nikolasguillen.questlog.core.domain.usecase.list.UpdateListUseCase
import com.nikolasguillen.questlog.core.domain.usecase.notification.DeliverReleaseNotificationUseCase
import com.nikolasguillen.questlog.core.domain.usecase.notification.GetReleaseNotificationGameIdsUseCase
import com.nikolasguillen.questlog.core.domain.usecase.notification.SetReleaseNotificationEnabledUseCase
import com.nikolasguillen.questlog.core.domain.usecase.notification.SyncReleaseNotificationsUseCase
import com.nikolasguillen.questlog.core.domain.usecase.profile.GetCharacterGamesUseCase
import com.nikolasguillen.questlog.core.domain.usecase.profile.GetCharacterProfileUseCase
import com.nikolasguillen.questlog.core.domain.usecase.profile.GetDeveloperGamesUseCase
import com.nikolasguillen.questlog.core.domain.usecase.profile.GetDeveloperProfileUseCase
import com.nikolasguillen.questlog.core.domain.usecase.search.AddSearchToHistoryUseCase
import com.nikolasguillen.questlog.core.domain.usecase.search.BrowseGenreUseCase
import com.nikolasguillen.questlog.core.domain.usecase.search.ClearAllHistoryUseCase
import com.nikolasguillen.questlog.core.domain.usecase.search.ClearRecentGamesUseCase
import com.nikolasguillen.questlog.core.domain.usecase.search.DeleteSearchHistoryItemUseCase
import com.nikolasguillen.questlog.core.domain.usecase.search.GetBrowseGenresUseCase
import com.nikolasguillen.questlog.core.domain.usecase.search.GetRecentSearchActivityUseCase
import com.nikolasguillen.questlog.core.domain.usecase.search.GetSearchSuggestionsUseCase
import com.nikolasguillen.questlog.core.domain.usecase.search.RemoveRecentGameUseCase
import com.nikolasguillen.questlog.core.domain.usecase.search.SearchCharactersUseCase
import com.nikolasguillen.questlog.core.domain.usecase.search.SearchDevelopersUseCase
import com.nikolasguillen.questlog.core.domain.usecase.search.SearchGamesUseCase
import com.nikolasguillen.questlog.core.domain.usecase.settings.CompleteOnboardingUseCase
import com.nikolasguillen.questlog.core.domain.usecase.settings.GetAppearanceModeUseCase
import com.nikolasguillen.questlog.core.domain.usecase.settings.GetOnboardingCompletedUseCase
import com.nikolasguillen.questlog.core.domain.usecase.settings.SetAppearanceModeUseCase
import com.nikolasguillen.questlog.core.domain.usecase.translation.DownloadTranslationModelUseCase
import com.nikolasguillen.questlog.core.domain.usecase.translation.GetTranslationModelStatusUseCase
import com.nikolasguillen.questlog.core.domain.usecase.translation.TranslateDescriptionUseCase
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

/** Every use case and domain service is a plain class; a fresh instance per request is enough for all of them. */
val domainModule = module {
    factoryOf(::GetRadarTimelineUseCase)
    factoryOf(::RefreshReleaseDatesUseCase)
    factoryOf(::GetGameDetailUseCase)
    factoryOf(::GetSavedGamesUseCase)
    factoryOf(::RefreshGameDetailUseCase)
    factoryOf(::SetGameStatusUseCase)
    factoryOf(::ToggleWishlistUseCase)
    factoryOf(::UpdateGameUseCase)
    factoryOf(::ObserveAccountUseCase)
    factoryOf(::SignInUseCase)
    factoryOf(::SignOutUseCase)
    factoryOf(::DeleteAccountUseCase)
    factoryOf(::GetSignInProviderUseCase)
    factoryOf(::GetBackupInfoUseCase)
    factoryOf(::BackUpUseCase)
    factoryOf(::RestoreBackupUseCase)
    factoryOf(::HasLocalUserDataUseCase)
    factoryOf(::DecideSignInBackupUseCase)
    factoryOf(::ObserveAutoBackupStateUseCase)
    factoryOf(::SetAutoBackupEnabledUseCase)
    factoryOf(::GetDiscoverFeedUseCase)
    factoryOf(::GetKnownPlatformsUseCase)
    factoryOf(::GetSelectedPlatformIdsUseCase)
    factoryOf(::GetSelectedPlatformsUseCase)
    factoryOf(::GetTasteProfileUseCase)
    factoryOf(::SyncPlatformCatalogUseCase)
    factoryOf(::ToggleOwnedPlatformUseCase)
    factoryOf(::AddGameToListUseCase)
    factoryOf(::CreateListUseCase)
    factoryOf(::DeleteListUseCase)
    factoryOf(::GetListsUseCase)
    factoryOf(::GetWishlistAssignmentsUseCase)
    factoryOf(::GetWishlistDetailUseCase)
    factoryOf(::GetWishlistViewModeUseCase)
    factoryOf(::GetWishlistedGameIdsUseCase)
    factoryOf(::RemoveGameFromListUseCase)
    factoryOf(::SetDefaultListUseCase)
    factoryOf(::SetWishlistViewModeUseCase)
    factoryOf(::UpdateListUseCase)
    factoryOf(::DeliverReleaseNotificationUseCase)
    factoryOf(::GetReleaseNotificationGameIdsUseCase)
    factoryOf(::SetReleaseNotificationEnabledUseCase)
    // A single, not a factory: the use case serializes its body with a Mutex, and every caller (the toggle use case,
    // the refresh worker and runner, the iOS coordinator) must share that one lock for it to serialize anything.
    singleOf(::SyncReleaseNotificationsUseCase)
    factoryOf(::AddSearchToHistoryUseCase)
    factoryOf(::ClearAllHistoryUseCase)
    factoryOf(::ClearRecentGamesUseCase)
    factoryOf(::DeleteSearchHistoryItemUseCase)
    factoryOf(::GetRecentSearchActivityUseCase)
    factoryOf(::GetSearchSuggestionsUseCase)
    factoryOf(::RemoveRecentGameUseCase)
    factoryOf(::SearchGamesUseCase)
    factoryOf(::SearchCharactersUseCase)
    factoryOf(::SearchDevelopersUseCase)
    factoryOf(::GetCharacterProfileUseCase)
    factoryOf(::GetDeveloperProfileUseCase)
    factoryOf(::GetCharacterGamesUseCase)
    factoryOf(::GetDeveloperGamesUseCase)
    factoryOf(::BrowseGenreUseCase)
    factoryOf(::GetBrowseGenresUseCase)
    factoryOf(::CompleteOnboardingUseCase)
    factoryOf(::GetAppearanceModeUseCase)
    factoryOf(::GetOnboardingCompletedUseCase)
    factoryOf(::SetAppearanceModeUseCase)
    factoryOf(::DownloadTranslationModelUseCase)
    factoryOf(::GetTranslationModelStatusUseCase)
    factoryOf(::TranslateDescriptionUseCase)
}
