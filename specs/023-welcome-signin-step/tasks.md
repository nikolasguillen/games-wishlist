---

description: "Task list for the sign-in step in the welcome flow"
---

# Tasks: Sign-in Step in the Welcome Flow

**Input**: Design documents from `specs/023-welcome-signin-step/`

**Prerequisites**: [plan.md](./plan.md), [spec.md](./spec.md), [research.md](./research.md),
[data-model.md](./data-model.md), [contracts/ui-contract.md](./contracts/ui-contract.md),
[quickstart.md](./quickstart.md)

**Tests**: Included. The constitution (Principle V) requires a test for new ViewModel, mapper and use-case logic, in
the module's own `androidHostTest`, with JUnit4 + MockK + `kotlinx-coroutines-test`, mocking use cases and not the
repository.

**Organization**: grouped by user story. US1, US2 and US3 are all P1 and share one page and one state machine, so
**US1 and US3 must ship together**: without US3's exit buttons a failed sign-in would trap the user. US1 alone is not a
releasable increment; see the Implementation Strategy.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: can run in parallel (different files, no dependency on an unfinished task)
- Paths are relative to the repository root. `ONB` = `feature/onboarding/src/commonMain/kotlin/com/nikolasguillen/questlog/feature/onboarding`,
  `ONB_TEST` = `feature/onboarding/src/androidHostTest/kotlin/com/nikolasguillen/questlog/feature/onboarding`,
  `UI` = `core/ui/src/commonMain/kotlin/com/nikolasguillen/questlog/core/ui`,
  `SET` = `feature/settings/src/commonMain/kotlin/com/nikolasguillen/questlog/feature/settings`,
  `SHARED` = `shared/src/commonMain/kotlin/com/nikolasguillen/questlog/shared`
- Rules that apply to every task: one type per file (sealed hierarchies keep their implementations in one file);
  UI models carry the `UiModel` suffix; display text is `UiText` or a string resource, never hardcoded; read
  `MaterialTheme.spacing` before writing a `dp` literal; a cross-module `Res` import is aliased `<Module>Res`; comments in
  English; every new composable gets a private `@QuestLogPreviews`; never touch `build/generated/`.

---

## Phase 1: Setup

**Purpose**: settle the one open item before building on it.

- [X] T001 Read `BackupRepositoryImpl.restore()` (core/data/src/commonMain/kotlin/com/nikolasguillen/questlog/core/data/repository/BackupRepositoryImpl.kt, line ~120) and the snapshot-to-entities mapping at `core/data/src/commonMain/kotlin/com/nikolasguillen/questlog/core/data/mapper/BackupMapper.kt:148` and confirm that a restore writes `ownedPlatformIds` and `ownedPlatforms` back so `getOwnedPlatformIds()` returns them. If it does, add a test to `core/data/src/androidHostTest/kotlin/com/nikolasguillen/questlog/core/data/repository/BackupRepositoryImplTest.kt` that restores a snapshot with owned platforms and asserts they are observable. If it does not, fix the restore in `:core:data` first and test the fix. Run `./gradlew :core:data:testAndroidHostTest --console=plain -q`. Spec FR-012 depends on this (research R4).

---

## Phase 2: Foundational (blocks every user story)

**Purpose**: the shared button, the route flag and the ViewModel's new first parameter.

**⚠️ CRITICAL**: no story work starts before T011 passes.

### Shared sign-in button (research R7)

- [X] T002 [P] Move `ProviderSignInButton` from `SET/components/ProviderSignInButton.kt` to `UI/component/ProviderSignInButton.kt` (package `...core.ui.component`), make it `public`, keep its parameters and previews as they are, and delete the old file.
- [X] T003 [P] Create `UI/mapper/AuthProviderUiMapper.kt` with `fun AuthProvider.toSignInLabelUiText(): UiText` (`GOOGLE` → `sign_in_continue_with_google`, `APPLE` → `sign_in_with_apple`) and add those two strings to `core/ui/src/commonMain/composeResources/values/strings.xml`, copying the wording of `account_backup_continue_with_google` and `account_backup_sign_in_with_apple` exactly. `:core:ui` already depends on `:core:model`; add no dependency.
- [X] T004 Switch Settings to the moved pieces: update the import in `SET/components/BackupCard.kt` (line ~103) and make `SET/AccountBackupScreen.kt` (`SignedOutContent`, line ~182) use `ProviderSignInButton` from `:core:ui` with its label resolved from `state.signInProvider.toSignInLabelUiText()`; remove `account_backup_continue_with_google` and `account_backup_sign_in_with_apple` from `feature/settings/src/commonMain/composeResources/values/strings.xml`. Settings must look and behave exactly as before. Depends on T002, T003.
- [X] T005 Run `./gradlew :core:ui:compileAndroidMain :feature:settings:testAndroidHostTest --console=plain -q`; `AccountBackupViewModelTest` must stay green untouched.

### Route flag (research R1)

- [X] T006 In `core/navigation/src/commonMain/kotlin/com/nikolasguillen/questlog/core/navigation/Routes.kt` change `OnboardingRoute` from `data object` to `@Serializable data class OnboardingRoute(val firstLaunch: Boolean) : GameNavKey` with **no default value**, and document the two values in its KDoc. `GameNavSavedStateConfiguration.kt` keeps its `subclass(OnboardingRoute::class)` line unchanged.
- [X] T007 Update `core/navigation/src/androidHostTest/kotlin/com/nikolasguillen/questlog/core/navigation/RoutesSerializationTest.kt` so the route list (line ~28) round-trips both `OnboardingRoute(firstLaunch = true)` and `OnboardingRoute(firstLaunch = false)`. Depends on T006.
- [X] T008 In `SHARED/QuestLogRoot.kt` (line ~70) start the back stack with `OnboardingRoute(firstLaunch = true)`; the deep-link check `backStack.firstOrNull() is OnboardingRoute` (line ~77) must stay as it is. Depends on T006.
- [X] T009 Add `firstLaunch: Boolean` as the **first** constructor parameter of `OnboardingViewModel` in `ONB/OnboardingViewModel.kt` (unused for now) and update `createViewModel()` in `ONB_TEST/OnboardingViewModelTest.kt` to pass `firstLaunch = true`. No `SavedStateHandle`. `viewModelOf(::OnboardingViewModel)` in `SHARED/di/ViewModelModule.kt` stays unchanged.
- [X] T010 In `SHARED/QuestLogNavDisplay.kt`: (a) the `OnboardingRoute` entry (line ~280) obtains the ViewModel with `koinViewModel<OnboardingViewModel> { parametersOf(key.firstLaunch) }` and `onFinish` branches on `key.firstLaunch` (replace the `backStack.size == 1` check: first launch replaces the root with `SearchRoute`, a replay does `removeLastOrNull()`); (b) `onShowWelcomeTourClick` (line ~168) pushes `OnboardingRoute(firstLaunch = false)` guarded by `backStack.lastOrNull() !is OnboardingRoute`. Depends on T006, T009.
- [X] T011 Run `./gradlew :core:navigation:testAndroidHostTest :feature:onboarding:testAndroidHostTest :shared:testAndroidHostTest --console=plain -q` (`KoinGraphTest` already lists `Boolean::class` in `extraTypes`) and `./gradlew :androidApp:assembleDebug`. App behaviour is unchanged at this point.

**Checkpoint**: Android builds, tests are green, Settings unchanged, the route carries its flag.

---

## Phase 3: User Story 1 - Returning user signs in and gets their data back (Priority: P1) 🎯 MVP core

**Goal**: page 2 signs in and restores the backup automatically, and the platform step shows the restored picks.

**Independent Test**: fresh install, sign in on page 2 with an account that has a backup, confirm the restore runs with
progress and the platform step shows the backed-up selection (quickstart scenario 2).

### State and model

- [ ] T012 [P] [US1] Create `ONB/model/SignInStepState.kt`: `@Immutable internal sealed interface SignInStepState` with, in the same file, `data object Idle`, `data object SigningIn`, `data object Restoring`, `data class SignInFailed(val message: UiText)`, `data class RestoreFailed(val message: UiText)`, `data class SignedIn(val restored: Boolean)`. KDoc each as in [data-model.md](./data-model.md).
- [ ] T013 [P] [US1] Add `data object SignIn` to `ONB/model/OnboardingPage.kt` ("Signs in to the cloud backup and restores it. First launch only, second page.") and change `buildOnboardingPages` in `ONB/mapper/OnboardingPageUiMapper.kt` to `buildOnboardingPages(firstLaunch, offerSignIn, requiresRuntimePermission, canDeliver)`: Welcome, **SignIn** (only when `offerSignIn`), Discover, Lists, Radar, Platforms, then Reminders under today's condition. `OnboardingPage.SignIn.toInfoUiModel()` returns `null`.
- [ ] T014 [US1] Add `signInProvider: AuthProvider = AuthProvider.GOOGLE` and `signInStep: SignInStepState = SignInStepState.Idle` to `ONB/model/OnboardingUiState.kt`, and `data object SignInClicked` to `ONB/model/OnboardingUiEvent.kt` ("The provider button, and also the retry after a sign-in failure."). Depends on T012.

### ViewModel

- [ ] T015 [US1] In `ONB/OnboardingViewModel.kt` add constructor parameters `observeAccountUseCase: ObserveAccountUseCase`, `signInUseCase: SignInUseCase`, `getSignInProviderUseCase: GetSignInProviderUseCase`, `getBackupInfoUseCase: GetBackupInfoUseCase`, `restoreBackupUseCase: RestoreBackupUseCase` (after `completeOnboardingUseCase`), set `signInProvider` from `getSignInProviderUseCase()` in the initial state, and implement (see research R2, R4):
  - read `observeAccountUseCase().first()` once in `init`; build the page list only when both that value and the screen's `NotificationFactsResolved` have arrived, with `offerSignIn = firstLaunch && account == null` (built once, never rebuilt);
  - `SignInClicked` → refuse unless the step is `Idle` or `SignInFailed`; `SigningIn` → `signInUseCase()`; on `Failure(SignInCancelled)` → `SignInFailed(<cancel text, string added in T028>)`, on any other failure → `SignInFailed(error.toUiText())`; on success → `Restoring` → `getBackupInfoUseCase()`: `Success(null)` → `SignedIn(restored = false)` without calling restore; `Success(info)` → `restoreBackupUseCase()` directly (no `HasLocalUserDataUseCase`, no confirmation) → `SignedIn(restored = true)` and set `pinnedPlatformIds` to the restored selection; any `Failure` → `RestoreFailed(error.toUiText())`;
  - one operation at a time: refuse while `SigningIn` or `Restoring`, reset in a `finally`, rethrow `CancellationException`;
  - **never** call `completeOnboardingUseCase` from sign-in or restore (FR-013): `complete()` stays single-shot and is only reached from `FinishClicked` and, on a replay, `SkipClicked`.
  Depends on T009, T012, T013, T014. (`SignInFailed`'s cancel text needs T028's string; use a placeholder resource name and add the string in T016 if T028 has not run.)

### UI

- [ ] T016 [P] [US1] Add to `feature/onboarding/src/commonMain/composeResources/values/strings.xml`: `onboarding_sign_in_headline`, `onboarding_sign_in_body` (what the cloud backup gives the user), `onboarding_restoring`, `onboarding_signed_in`, `onboarding_signed_in_restored`, `onboarding_sign_in_cancelled`.
- [ ] T017 [P] [US1] Create `ONB/components/OnboardingSignInPage.kt`: a stateless page taking `signInStep`, `signInProvider`, `onSignInClick`, `modifier`. Renders per [ui-contract.md](./contracts/ui-contract.md) §4: `Idle` explainer + provider button; `SigningIn` the button with its spinner, disabled; `Restoring` progress + `onboarding_restoring`; `SignedIn` "Signed in", plus the restored line only when `restored`, and **nothing about restoring when `restored` is false** (FR-007); failure states show their `message` and the provider button. Use `ProviderSignInButton` and `signInProvider.toSignInLabelUiText()` from `:core:ui`, `MaterialTheme.spacing` for all spacing, and reuse the layout of `OnboardingInfoPage.kt`/`OnboardingRemindersPage.kt`. One `@QuestLogPreviews` per step.
- [ ] T018 [US1] In `ONB/components/OnboardingBottomBar.kt` add `showPrimaryAction: Boolean = true` (hides the Next/"Get started" button, keeping its slot so the indicator stays centred) and `backEnabled: Boolean = true`; update the existing preview.
- [ ] T019 [US1] In `ONB/OnboardingScreen.kt`: add the `OnboardingPage.SignIn` branch rendering `OnboardingSignInPage`; pass `showPrimaryAction = page != SignIn || signInStep is SignedIn` and `backEnabled = signInStep !is SigningIn && signInStep !is Restoring` to the bar; set `HorizontalPager(userScrollEnabled = …)` off while busy; keep the `NavigationBackHandler` enabled while busy with an `onBackCompleted` that does nothing, so the system gesture cannot pop the screen mid-restore (research R6). Compute "busy" once from state, not in the pager. Depends on T014, T017, T018.

### Tests (US1)

- [ ] T020 [P] [US1] Create `ONB_TEST/OnboardingPageUiMapperTest.kt` covering `buildOnboardingPages`: `offerSignIn = true` gives Welcome, SignIn, Discover, Lists, Radar, Platforms (+ Reminders when `requiresRuntimePermission && !canDeliver`); `offerSignIn = false` gives today's list.
- [ ] T021 [US1] Extend `ONB_TEST/OnboardingViewModelTest.kt`: add the new use-case mocks and constructor arguments; add cases for `firstLaunch = true` with no account (SignIn is page 2), already signed in (no SignIn page, nothing restored), sign-in success with a backup (`RestoreBackupUseCase` called exactly once, no confirmation, `SignedIn(restored = true)`, restored platforms reach the picker's pinned order), and `Restoring` blocking a second `SignInClicked`. Depends on T015.
- [ ] T022 [US1] Run `./gradlew :feature:onboarding:testAndroidHostTest :shared:testAndroidHostTest --console=plain -q` and `./gradlew :androidApp:assembleDebug`.

**Checkpoint**: page 2 signs in and restores on Android. A failed sign-in still shows only its message and the provider button; the exit comes with US3.

---

## Phase 4: User Story 2 - New user signs in with no backup (Priority: P1)

**Goal**: an account without a backup signs in, restores nothing, says nothing about restoring, and the tour goes on.

**Independent Test**: sign in with an account that has no backup, finish the tour, confirm Settings → Account & backup
shows the account (quickstart scenario 3).

- [ ] T023 [US2] Add tests to `ONB_TEST/OnboardingViewModelTest.kt`: sign-in success with `getBackupInfoUseCase` returning `AppResult.success(null)` ends in `SignedIn(restored = false)` with `restoreBackupUseCase` never called; neither sign-in nor restore calls `completeOnboardingUseCase`; after `SignedIn`, `FinishClicked` on the last page records completion exactly once and sends `Finished` once.
- [ ] T024 [US2] Check `OnboardingSignInPage` for `SignedIn(restored = false)` against FR-007: confirm in its preview and in the quickstart scenario 3 that no restore wording shows. Fix the page in `ONB/components/OnboardingSignInPage.kt` if it does.

**Checkpoint**: both account kinds sign in; completion stays tied to finishing the tour.

---

## Phase 5: User Story 3 - Never trapped, never skipped (Priority: P1)

**Goal**: no Skip on first launch, and every failure keeps an explained way forward that only advances the tour.

**Independent Test**: on page 2, cancel the provider dialog, then repeat offline; in each case read the explanation,
retry, and continue to page 3 and finish the tour (quickstart scenarios 4–8).

- [ ] T025 [US3] Add `canSkip: Boolean = true` to `ONB/model/OnboardingUiState.kt`; in `ONB/OnboardingViewModel.kt` set it to `!firstLaunch` once, and make `SkipClicked` do nothing when `canSkip` is false (it still completes when true). Add `data object RestoreRetryClicked` to `ONB/model/OnboardingUiEvent.kt` ("'Try again' after a failed restore. Re-runs the restore, not the sign-in.") and handle it in the ViewModel: only from `RestoreFailed`, back to `Restoring`, then the same read-and-restore step as T015 without signing in again.
- [ ] T026 [US3] In `ONB/OnboardingScreen.kt` draw the Skip row only when `state.canSkip`, keeping the row's height when it is not shown so pages do not shift between launch kinds; rewrite the comment at the old line 165 (it cites 009 FR-004) to say Skip is on every page of a replay and absent on first launch, where the sign-in page's "Continue without an account" is the way past it. Depends on T025.
- [ ] T027 [US3] In `ONB/components/OnboardingSignInPage.kt` add `onContinueClick` and `onRestoreRetryClick`, and the exit buttons (a `CustomTextButton` from `:core:ui`): "Continue without an account" in `Idle` and `SignInFailed`; "Continue" and "Try again" in `RestoreFailed` together with the pointer text to Settings → Account & backup; no exit button while `SigningIn`, `Restoring` or `SignedIn`. In `ONB/OnboardingScreen.kt` wire `onContinueClick` to `scrollToPage(pagerState.currentPage + 1)` (page navigation, no event, nothing recorded), and `onRestoreRetryClick` to `OnboardingUiEvent.RestoreRetryClicked`. Depends on T025.
- [ ] T028 [P] [US3] Add to `feature/onboarding/src/commonMain/composeResources/values/strings.xml`: `onboarding_continue_without_account`, `onboarding_continue`, `onboarding_try_again`, `onboarding_restore_failed_later` (says the backup can be restored from Settings → Account & backup), and confirm `onboarding_sign_in_cancelled` from T016 explains that signing in is optional and that the user can try again or continue.
- [ ] T029 [P] [US3] Add one `@QuestLogPreviews` each for `SignInFailed` and `RestoreFailed` in `ONB/components/OnboardingSignInPage.kt`. (Same file as T027; do it in the same pass if working serially.)
- [ ] T030 [US3] Add tests to `ONB_TEST/OnboardingViewModelTest.kt`: `canSkip` is false on first launch and `SkipClicked` does not call `completeOnboardingUseCase` nor send `Finished`; sign-in `Failure(SignInCancelled)` → `SignInFailed` with the cancel text; `Failure(NoNetwork)` → `SignInFailed` with the `NoNetwork` text; a second `SignInClicked` while `SigningIn` calls `SignInUseCase` once; a backup read failure → `RestoreFailed` with restore not called; a restore failure → `RestoreFailed`, and `RestoreRetryClicked` re-runs restore without calling `SignInUseCase` again; a retry after `SignInFailed` goes through `SigningIn` again. Depends on T025.
- [ ] T031 [US3] Run `./gradlew :feature:onboarding:testAndroidHostTest --console=plain -q`.

**Checkpoint**: first launch cannot be skipped and cannot be trapped. US1 + US3 are now releasable together.

---

## Phase 6: User Story 4 - Replaying the tour from Settings (Priority: P2)

**Goal**: the replay is exactly as today: no sign-in page, Skip on every page, returns to Settings.

**Independent Test**: Settings → "Show welcome tour" (quickstart scenario 11).

- [ ] T032 [US4] Add tests to `ONB_TEST/OnboardingViewModelTest.kt` with `firstLaunch = false`: the page list has no `SignIn` even with no account, `canSkip` is true, `SkipClicked` calls `completeOnboardingUseCase` once and sends `Finished`, and no account use case is called beyond the construction-time read. Update any existing test whose expectation assumed a signed-out `firstLaunch = true` default.
- [ ] T033 [US4] Verify in `SHARED/QuestLogNavDisplay.kt` that a replay pushes `OnboardingRoute(firstLaunch = false)` and its `onFinish` pops back to Settings, and that a deep link received while `OnboardingRoute` is the first entry is still dropped (`QuestLogRoot.kt:77`). Fix anything that still assumes `OnboardingRoute` is a singleton.

**Checkpoint**: all four stories work independently.

---

## Phase 7: Polish & cross-cutting

- [ ] T034 [P] Delete the "Sign-in step in the welcome flow" entry from `docs/backlog.md` (the file's rule: a finished item is deleted, with no "fixed in" note). Do this in the commit that completes the feature, not before.
- [ ] T035 [P] Search `CLAUDE.md`, `feature/CLAUDE.md`, `docs/roadmap.md`, `docs/tech-debt.md` and `specs/010-kmp-migration/contracts/platform-contracts.md` for statements the feature makes stale (the onboarding flow, "Skip", `OnboardingRoute` as a `data object`, where `ProviderSignInButton` lives) and update or delete them in the same commit. Do not annotate; remove or rewrite.
- [ ] T036 Run `./gradlew test` and `./gradlew :androidApp:assembleDebug`; both must pass with no test deleted or weakened.
- [ ] T037 Run the quickstart's Android scenarios 1–12 by hand and record the real text shown in scenarios 5 and 6 (whether the offline sign-in surfaces `NoNetwork` is unverified, research R5). Fix any scenario that fails before closing the feature.
- [ ] T038 Record the iOS simulator and desktop rows of the quickstart as **not run** unless a Mac session actually ran them. Apple sign-in has never run on a device (`docs/tech-debt.md`), so scenarios 2, 3 and 7 on iOS stay unverified. Say so in the final summary rather than assuming.

---

## Dependencies & execution order

- **Phase 1 (T001)** has no dependency, but T015's restore behaviour and the FR-012 test assume its outcome.
- **Phase 2** blocks everything. Inside it: T002 ‖ T003 → T004 → T005; T006 → T007, T008, T009 → T010 → T011.
  The button work (T002–T005) and the route work (T006–T011) are independent of each other.
- **US1 (Phase 3)** needs Phase 2. T012 ‖ T013 → T014 → T015; T016 ‖ T017 → T018 → T019; T020 ‖ T021 after T015.
- **US2 (Phase 4)** needs US1 (it exercises the same state machine). Tests only, plus a wording check.
- **US3 (Phase 5)** needs US1. It edits the same page, screen and ViewModel files, so it does not parallelise with
  US1's UI tasks. **Ship US1 and US3 together.**
- **US4 (Phase 6)** needs Phase 2 and T013/T015 (the `firstLaunch` page rule). Tests and verification only.
- **Polish** last. T034 only once everything else is done.

### Parallel opportunities

- Phase 2: T002 ‖ T003; and the button track ‖ the route track.
- US1: T012 ‖ T013; T016 ‖ T017; T020 ‖ T021.
- Phase 7: T034 ‖ T035.
- Everything that edits `OnboardingViewModelTest.kt` (T021, T023, T030, T032) or `OnboardingSignInPage.kt` (T017, T024,
  T027, T029) is serial within its file.

### Parallel example (Phase 2)

```text
Track A: T002 + T003 (parallel) → T004 → T005
Track B: T006 → T007 / T008 / T009 → T010
Both tracks → T011
```

---

## Implementation strategy

**MVP = US1 + US3 together (+ US2's tests).** Land Phase 1 and 2, then US1, then immediately US3, so the first-launch
flow never exists without both the sign-in and its exit. Phase 2 can be committed on its own: it changes no behaviour
and keeps Android green.

Suggested commits (types and scopes per `.githooks/commit-msg`):
1. `refactor(ui): move the provider sign-in button and labels to core ui` (T002–T005)
2. `refactor(navigation): tell a first launch from a welcome tour replay` (T006–T011)
3. `feat(onboarding): sign in and restore the backup in the welcome flow` (T012–T031, if US1 and US3 cannot be split cleanly)
4. `test(onboarding): cover the replay and no-backup paths` (T023, T032)
5. `docs: drop the welcome sign-in backlog entry` (T034, T035)

If T001 finds a gap in the restore, that fix is its own `fix(data): ...` commit before anything else.

Verification is local only (no CI, no lint gate): the per-module commands in each checkpoint, then `./gradlew test` and
`./gradlew :androidApp:assembleDebug`. Anything only the Mac can verify is reported as not run.
