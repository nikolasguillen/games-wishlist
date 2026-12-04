package com.nikolasguillen.questlog.feature.onboarding

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nikolasguillen.questlog.core.domain.usecase.account.GetSignInProviderUseCase
import com.nikolasguillen.questlog.core.domain.usecase.account.ObserveAccountUseCase
import com.nikolasguillen.questlog.core.domain.usecase.account.SignInUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.GetBackupInfoUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.RestoreBackupUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.GetKnownPlatformsUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.GetSelectedPlatformIdsUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.SyncPlatformCatalogUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.ToggleOwnedPlatformUseCase
import com.nikolasguillen.questlog.core.domain.usecase.settings.CompleteOnboardingUseCase
import com.nikolasguillen.questlog.core.model.AppResult
import com.nikolasguillen.questlog.core.model.RepositoryError
import com.nikolasguillen.questlog.core.ui.mapper.toPlatformPickerContentState
import com.nikolasguillen.questlog.core.ui.mapper.toUiText
import com.nikolasguillen.questlog.core.ui.model.UiText
import com.nikolasguillen.questlog.core.ui.util.UiConstants
import com.nikolasguillen.questlog.feature.onboarding.mapper.buildOnboardingPages
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingContentState
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingUiEffect
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingUiEvent
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingUiState
import com.nikolasguillen.questlog.feature.onboarding.model.ReminderStepState
import com.nikolasguillen.questlog.feature.onboarding.model.SignInStepState
import com.nikolasguillen.questlog.feature.onboarding.resources.Res
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_sign_in_cancelled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class OnboardingViewModel(
    private val firstLaunch: Boolean,
    getKnownPlatformsUseCase: GetKnownPlatformsUseCase,
    private val getSelectedPlatformIdsUseCase: GetSelectedPlatformIdsUseCase,
    private val toggleOwnedPlatformUseCase: ToggleOwnedPlatformUseCase,
    private val syncPlatformCatalogUseCase: SyncPlatformCatalogUseCase,
    private val completeOnboardingUseCase: CompleteOnboardingUseCase,
    private val observeAccountUseCase: ObserveAccountUseCase,
    private val signInUseCase: SignInUseCase,
    getSignInProviderUseCase: GetSignInProviderUseCase,
    private val getBackupInfoUseCase: GetBackupInfoUseCase,
    private val restoreBackupUseCase: RestoreBackupUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        OnboardingUiState(signInProvider = getSignInProviderUseCase(), canSkip = !firstLaunch)
    )
    internal val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<OnboardingUiEffect>(Channel.BUFFERED)
    internal val uiEffect = _uiEffect.receiveAsFlow()

    internal val textFieldState = TextFieldState()

    /**
     * The selection as it stood when the flow opened, kept only to float those rows to the top — empty on a
     * first launch, the current picks on a replay. `null` until the first read lands, which is what holds
     * the picker on `Loading` instead of rendering once unordered and then jumping.
     */
    private val pinnedPlatformIds = MutableStateFlow<Set<Int>?>(null)

    /** True while the catalogue is being fetched, so an empty cache reads as loading rather than empty. */
    private val isSyncing = MutableStateFlow(false)

    // The two inputs of the page list: what the screen reports about notifications, and whether the user was already
    // signed in when the flow opened. The list is built once both have arrived.
    private val notificationFacts = MutableStateFlow<OnboardingUiEvent.NotificationFactsResolved?>(null)
    private val signedInAtStart = MutableStateFlow<Boolean?>(null)

    // Completing is guarded rather than idempotent-by-effect: a second tap would otherwise send a second
    // Finished, and the host would pop two screens.
    private var isCompleting = false

    init {
        buildPagesOnce()
        viewModelScope.launch {
            signedInAtStart.value = observeAccountUseCase().first() != null
        }
        viewModelScope.launch {
            pinnedPlatformIds.value = getSelectedPlatformIdsUseCase().first()
        }
        syncCatalog()

        // The picker is derived from continuously-observed sources, but the rest of the state is changed
        // by event handlers, so it is folded into the same MutableStateFlow rather than exposed separately.
        viewModelScope.launch {
            combine(
                getKnownPlatformsUseCase(),
                getSelectedPlatformIdsUseCase(),
                snapshotFlow { textFieldState.text.toString() }.distinctUntilChanged(),
                pinnedPlatformIds,
                isSyncing
            ) { known, selected, query, pinned, syncing ->
                known.toPlatformPickerContentState(
                    selectedIds = selected,
                    query = query,
                    pinnedIds = pinned,
                    isSyncing = syncing
                ) to selected.size
            }.collect { (picker, selectedCount) ->
                _uiState.update {
                    it.copy(platformPicker = picker, selectedPlatformCount = selectedCount)
                }
            }
        }
    }

    internal fun onEvent(event: OnboardingUiEvent) {
        when (event) {
            is OnboardingUiEvent.NotificationFactsResolved -> resolveFacts(event)
            is OnboardingUiEvent.PlatformToggled -> togglePlatform(event.platformId)
            OnboardingUiEvent.ClearPlatformQuery -> textFieldState.clearText()
            OnboardingUiEvent.RetryPlatformSync -> syncCatalog()
            OnboardingUiEvent.AllowNotificationsClicked -> {
                viewModelScope.launch { _uiEffect.send(OnboardingUiEffect.RequestNotificationPermission) }
            }

            OnboardingUiEvent.NotNowClicked -> setReminderStep(ReminderStepState.Declined)
            is OnboardingUiEvent.NotificationPermissionResult -> setReminderStep(
                if (event.granted) ReminderStepState.Granted else ReminderStepState.Declined
            )

            is OnboardingUiEvent.PermissionStateChanged -> onPermissionStateChanged(event.canDeliver)
            OnboardingUiEvent.SignInClicked -> signIn()
            OnboardingUiEvent.RestoreRetryClicked -> retryRestore()
            OnboardingUiEvent.ContinuePastSignInClicked -> continuePastSignIn()
            OnboardingUiEvent.FinishClicked -> complete()
            // A first launch cannot be skipped: the sign-in page's own exit is the way past it.
            OnboardingUiEvent.SkipClicked -> if (_uiState.value.canSkip) complete()
        }
    }

    private fun resolveFacts(event: OnboardingUiEvent.NotificationFactsResolved) {
        // Only the first report counts: see buildPagesOnce.
        if (notificationFacts.value == null) notificationFacts.value = event
    }

    // Built once: the facts can change while the flow is open (the user grants the permission from system
    // settings), but a page count that shifts under the user's thumb is worse than a stale page. The same goes for
    // the account: signing in on page 2 must not remove page 2.
    private fun buildPagesOnce() {
        viewModelScope.launch {
            val facts = notificationFacts.filterNotNull().first()
            val signedIn = signedInAtStart.filterNotNull().first()
            _uiState.update { state ->
                state.copy(
                    contentState = OnboardingContentState.Ready(
                        buildOnboardingPages(
                            firstLaunch = firstLaunch,
                            offerSignIn = firstLaunch && !signedIn,
                            requiresRuntimePermission = facts.requiresRuntimePermission,
                            canDeliver = facts.canDeliver
                        )
                    )
                )
            }
        }
    }

    // One operation at a time: a tap while the step is busy, signed in, or waiting on a restore retry is ignored.
    // Sign-in and restore never record the flow as completed (FR-013): only FinishClicked and a replay's Skip do.
    private fun signIn() {
        val step = _uiState.value.signInStep
        // Covers isBusy too: only an untouched page or a failed sign-in can start one.
        if (step != SignInStepState.Idle && step !is SignInStepState.SignInFailed) return
        setSignInStep(SignInStepState.SigningIn)
        viewModelScope.launch {
            try {
                when (val result = signInUseCase()) {
                    is AppResult.Failure -> setSignInStep(
                        SignInStepState.SignInFailed(
                            if (result.error == RepositoryError.SignInCancelled) {
                                UiText.StringResource(Res.string.onboarding_sign_in_cancelled)
                            } else {
                                result.error.toUiText()
                            }
                        )
                    )

                    is AppResult.Success -> restoreFromBackup()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setSignInStep(SignInStepState.SignInFailed(RepositoryError.Unknown(e).toUiText()))
            }
        }
    }

    // The exit buttons are not shown while a sign-in or restore runs; the guard keeps a late tap from leaving mid-way.
    private fun continuePastSignIn() {
        if (_uiState.value.signInStep.isBusy) return
        _uiState.update { it.copy(continuedPastSignIn = true) }
    }

    // Only after a failed restore: the user is already signed in, so the sign-in is not run again. Restoring is set
    // before the coroutine starts, so a second tap finds the step busy.
    private fun retryRestore() {
        if (_uiState.value.signInStep !is SignInStepState.RestoreFailed) return
        setSignInStep(SignInStepState.Restoring)
        viewModelScope.launch { restoreFromBackup() }
    }

    // Reads the backup and restores it with no confirmation: a first launch has nothing local to protect. An account
    // with no backup ends in SignedIn(restored = false) without calling restore, so the page says nothing about it.
    private suspend fun restoreFromBackup() {
        setSignInStep(SignInStepState.Restoring)
        try {
            when (val info = getBackupInfoUseCase()) {
                is AppResult.Failure -> setSignInStep(SignInStepState.RestoreFailed(info.error.toUiText()))
                is AppResult.Success -> if (info.data == null) {
                    setSignInStep(SignInStepState.SignedIn(restored = false))
                } else {
                    when (val restored = restoreBackupUseCase()) {
                        is AppResult.Failure -> setSignInStep(SignInStepState.RestoreFailed(restored.error.toUiText()))
                        is AppResult.Success -> {
                            // The picks that came back float to the top of the platforms step.
                            pinnedPlatformIds.value = getSelectedPlatformIdsUseCase().first()
                            setSignInStep(SignInStepState.SignedIn(restored = true))
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            setSignInStep(SignInStepState.RestoreFailed(RepositoryError.Unknown(e).toUiText()))
        }
    }

    private fun setSignInStep(step: SignInStepState) {
        _uiState.update { it.copy(signInStep = step) }
    }

    private fun setReminderStep(step: ReminderStepState) {
        _uiState.update { it.copy(reminderStep = step) }
    }

    // Only a declined step can be overturned from outside the flow: the user can switch notifications on
    // in system settings and come back. Anything else changing underneath an undecided page would be
    // the page deciding for the user.
    private fun onPermissionStateChanged(canDeliver: Boolean) {
        _uiState.update { state ->
            if (canDeliver && state.reminderStep == ReminderStepState.Declined) {
                state.copy(reminderStep = ReminderStepState.Granted)
            } else {
                state
            }
        }
    }

    // The list renders from Room either way, so a failed sync leaves whatever is already cached. Only an
    // empty cache reaches the user, as the picker's Empty state, which is also what RetryPlatformSync
    // retries. While the sync runs that empty cache reads as Loading, held for at least
    // MIN_LOADING_FEEDBACK_MILLIS so a retry that fails instantly still visibly did something.
    private fun syncCatalog() {
        viewModelScope.launch {
            isSyncing.value = true
            try {
                coroutineScope {
                    launch { delay(UiConstants.MIN_LOADING_FEEDBACK_MILLIS) }
                    syncPlatformCatalogUseCase()
                }
            } finally {
                isSyncing.value = false
            }
        }
    }

    // Saved the moment it is tapped: the step has no confirm button, so skipping the flow or closing the
    // app part-way never discards a pick. The flip itself is atomic in the data layer.
    private fun togglePlatform(platformId: Int) {
        viewModelScope.launch {
            toggleOwnedPlatformUseCase(platformId)
        }
    }

    private fun complete() {
        if (isCompleting) return
        isCompleting = true
        viewModelScope.launch {
            completeOnboardingUseCase()
            _uiEffect.send(OnboardingUiEffect.Finished)
        }
    }
}
