# Technical debt

Known places where the codebase deviates from the rules in `CLAUDE.md`, plus technical risks worth
tracking. This file exists so those rules can stay strict without an agent either "fixing" legacy code
unasked or copying a deviation as if it were the convention.

**For AI agents:** do not fix anything listed here as a side effect of unrelated work, and do not treat
these patterns as the house style. Mention the relevant item if it blocks you, then move on.

**When an item is fixed, delete it.** No "fixed in", no note explaining what changed, no leftover row —
`git log` is the history, this file is only the present. It is meant to shrink until it is empty, and then
to be deleted.

Last audited: 2026-10-09.

## Technical risks

- **Room migrations are deferred until release**: the database is deliberately pinned to `version = 1`
  with `.fallbackToDestructiveMigration(true)`, so every entity change wipes the device. That is the
  owner's decision while the app is unpublished — **it is not a bug to fix, and the version must not be
  bumped**. Before the first release: freeze the schema, decide where `Migration` objects live, and
  replace the blanket fallback. `exportSchema` is already on and the schema under `core/database/schemas/`
  is checked in, which is the starting point.
- **Release is signed with the debug key**: `androidApp/build.gradle.kts` still uses
  `signingConfigs.getByName("debug")`, so the APK cannot be distributed. Needs a real keystore read from a
  git-ignored `keystore.properties`.
- **The Discover "More from &lt;studio&gt;" shelf misses multi-studio franchises**: IGDB gives each
  sub-studio its own `Company` id (e.g. Ubisoft Montreal, Ubisoft Quebec, Ubisoft Singapore all developed
  different Assassin's Creed entries), so `GetTasteProfileUseCase` splits the recurrence count for one
  series across several ids and none of them clears `MIN_DEVELOPER_SAVED_GAMES` in
  `GetDiscoverFeedUseCase`. Rolling counts up to the parent/publisher company was considered and rejected:
  that is exactly what the developer signal was built to avoid (see the "publishers are deliberately not
  a signal" comment in `GetTasteProfileUseCase`) — a big publisher's catalogue spans genres the user never
  chose. The better fix is a signal keyed on IGDB's franchise/collection field rather than the developer,
  which is a real feature addition (new IGDB field, new `ShelfReason` case, a precedence rule against the
  developer and genre shelves for the two available slots), not a tweak. Left alone for now: the common
  case — one prolific single-studio developer — already works.
- **`WishlistFormSheet` keeps two component-size literals**: the `72.dp` cover circle and the `48.dp` icon
  button have no token in `MaterialTheme.spacing`, and the root `CLAUDE.md` rule against `dp` literals has
  no exemption for component sizes. They came over unchanged from the create-list sheet. Resolve it by
  adding size tokens to `:core:designsystem`, or by agreeing that component sizes are exempt.

- **The iOS 16 floor is untested**: the app targets iOS 16.0, but the oldest runtime it has been run on is
  iOS 17.0 (simulator; the others are 26.5 and 27.0), and it has never run on a physical device or on iOS 16.x.
  The static framework links against 16.0 with a version warning from a bundled ICU object (built for 18.5).
  Run it on an iOS 16 runtime, or raise the deployment target to 17.0, before shipping. FoundationModels is
  weak-linked (`-weak_framework`), so a run below iOS 26 is also what proves the weak link at runtime.
- **The iOS translation row can show Android's wording**: the system downloads Apple's model, so Settings only
  polls for it (`AppleLanguageModelTranslator.downloadModel()`). If the model becomes unavailable while it polls,
  for example because the user switched Apple Intelligence off, the row ends on "Download failed. Tap to try
  again.", and tapping it opens the confirm dialog that says the model is several gigabytes and Wi-Fi only. The
  retry is harmless, since it only polls again, but both texts are written for Android's download. Fix it with a
  distinct `TranslationModelDownload` outcome that hides the row, handled in `SettingsViewModel`.
- **Compose Multiplatform runs ahead of the Android BOM and Material 3 is split**: on Android, Compose
  UI/runtime/foundation resolve to 1.12.1 (the BOM said 1.10) and Material 3 is pinned to androidx `1.5.0-beta01`
  by `questlog.kmp.compose`, while iOS uses JetBrains' `1.12.0-alpha03`, so the search bar needs the
  `SearchBarScrollBehaviorCompat` `expect`/`actual`. JetBrains' `1.13.0-alpha02` was rejected. Drop the pin and
  the `expect` when both sides ship the same stable Material 3.
- **The iOS background refresh was never dispatched by the system**: the Simulator cannot run background tasks, and
  `_simulateLaunchForTaskWithIdentifier:` / `_simulateExpirationForTaskWithIdentifier:` work only on a device. What was
  run is the Kotlin path, through the `#if DEBUG` hooks `ReleaseRefreshTask.debugRun()` and `debugCancel()`. Not
  exercised: the system-launched run, the system's expiration, and a background launch with no UI (the app delegate
  starts Koin so that it should work, but no scene-less launch has been observed). Close it on a physical iPhone when
  device distribution lands, using the two debugger commands, with the app never opened.
- **iOS scroll smoothness and the offline error path were never run**: the first frame appears within 1.4 s on a
  simulator and the Discover shelves and the search grid scroll with every cover loading, but frame pacing needs
  a device (Instruments' Animation Hitches template refuses to record on a simulator). A simulator also cannot be
  taken offline without switching the Mac's network off (the Darwin error mapping is unit-tested instead).
- **The cloud backup has no reminder**: backup and restore are manual buttons in Settings, so a user who never
  presses "Back up now" has nothing to restore after losing the device. The follow-up is a dialog (built on
  `CustomAlertDialog`) that offers a backup when the last successful one is older than a threshold or has never
  happened, with a "not now" that snoozes it. The last-backup time it needs is now stored on the device
  (`backup_sync_record`, written by every backup and restore, spec 024), so only the dialog is missing. Left out of
  the first version to keep it to the two buttons.
- **The iOS Firebase SDK is pinned to 11.x behind GitLive 2.7.0**: the Xcode package requirement is
  `11.15.0 ..< 12.0.0` because GitLive's Kotlin/Native bindings are generated from 11.x headers, and 12 or 13 is the
  likeliest way to a link error or a crash on the first call. Revisit when GitLive 3.0 is stable (only
  `3.0.0-alpha02` exists).
- **The cloud backup's Apple half has never run on a device**: Sign in with Apple fails in the iOS Simulator with
  "Invalid client" (the Apple server rejects it), and a real device needs the paid developer membership. So the iOS
  sign-in, its token revocation on account deletion and every iOS row of `specs/016-cloud-backup-restore/quickstart.md`
  are unrun. The Kotlin side is covered by the JVM tests against fakes.
- **App Check is not enabled** on the Firebase project, so Firestore rules are the only gate on the backup documents.
- **A device with only the seeded default list and no owned platform counts as "no data"** for the empty-backup
  confirmation (`UserDataDao.hasUserData`), even if the user renamed that list or gave it a cover. Backing up from
  that device replaces a real backup without asking. Counting a renamed or customised default list would close it.
- **The sign-in buttons are text-only**: the Google and Apple brand marks were not supplied, so
  `ProviderSignInButton` carries no logo.
- **The cloud backup's size and speed targets were not measured**: SC-001 and SC-002 (a 500-game collection on mobile
  data) have not been timed on a device.
- **A `"` in a search query breaks the IGDB request**: `GameRepositoryImpl` interpolates the user's text unescaped into
  the apicalypse body (`search "$query"`, and the `name ~ *"$query"*` filters), so a query containing a double quote
  comes back as an HTTP 400 and shows the generic error. Every search query has it, including the character and
  developer ones. The fix is to escape `\` and `"` once, where the query string is built.

- **The desktop app's Windows reminders have never run on Windows**: the scheduled-toast layer
  (`core/common/.../desktop/windows/`) calls WinRT through JNA vtables, and its interface ids and slot numbers
  were written from memory of the SDK headers. The spike that proves it (`specs/020-desktop-app` T034) is open.
  The click-through from a closed app (the COM activator, T071-T074, T076) is not written, because it depends on
  that spike: if it fails, the owner has to choose between it and a C# helper that adds the .NET SDK to Windows
  builds. Until then a toast click does nothing on Windows. Also open on Windows: the US2/US4 walkthroughs (T068,
  T081) and building and installing the `.msi` (T102, T105).
- **The desktop macOS reminders were never seen delivered**: the Swift library loads and schedules from a bundle, but
  no notification or click was observed, because that needs the permission prompt answered (T035). The installed
  `.dmg` was not opened (T103), and closed-app reminders are not part of acceptance without signing.
- **The desktop walkthroughs have not been done**: US1 smoke and quickstart rows 1-9 (T033, T048), the unsaved-game
  reminder path (T075), the Settings/onboarding/opt-in audit (T080), the real-Firebase round trip with Android
  (T098) and the complete walkthrough with its record (T113).
- **The documents still describe a two-platform project**: the root `CLAUDE.md` says iOS is the only platform
  besides Android and has no desktop commands, `core/cloud/CLAUDE.md` still has GitLive in `commonMain`, the platform
  contracts have no Desktop column, `docs/roadmap.md` says "iOS only", and the constitution is at 1.3.5 (T104,
  T106-T111; the constitution amendment needs the owner's approval). The final gate and spec review (T112, T114)
  also wait for the above. These were held back so they describe what was verified.
- **The Discover wide layout's keyboard, screen reader and mouse wheel checks were not done**:
  `specs/021-discover-wide-layout` T022 and T023 are open. Not verified on desktop: Tab moving through the search bar,
  the hero's two buttons, each shelf's "See all" and each card in screen order with Enter activating them; the
  "See all: <shelf title>" announcement and the save action's label and state; and the banner and card text staying
  legible over every cover in light and dark (SC-008, FR-014). Also unchecked is whether the mouse wheel and the
  trackpad now scroll Discover vertically over the shelf rows. If they do, delete the backlog item "Mouse wheel does
  not scroll in Discover (and maybe other screens)"; if not, add what was seen to it.
- **The Search dropdown's other-platform, screen reader and a few keyboard checks were not recorded**:
  `specs/022-search-dropdown-wide` T032 and T033. Walked and accepted by the owner: the desktop panel, the keyboard,
  closing, crossing 840dp and an Android tablet with touch. Not run: an iPad simulator (landscape) for quickstart
  sections 3, 5 and 6, and an Android device with a hardware keyboard for section 4. Not recorded: whether the live
  region announces the highlighted item under VoiceOver and TalkBack (section 8), Shift+Delete on a Mac keyboard
  (`Fn`+`Shift`+`Backspace`, row 4.7), where focus lands after Tab (row 5.6), what a second Escape does when the bar
  is collapsed with text (row 5.9), and the dialogs inside the popup on every platform (row 5.8). Seen and accepted:
  an outside click closes the panel and is swallowed, so it does not also open what is under it (FR-022).

## Infrastructure

- **No CI** (`.github/` does not exist) and **no static analysis** (no detekt, ktlint, spotless,
  `.editorconfig`, or `lint {}` block).
- **Test coverage gaps**: iOS has one test class (`PlatformTransportFailureTest`, run with
  `:core:network:iosSimulatorArm64Test`) and the root `test` task does not run it; the iOS `actual`s are otherwise
  covered only by the walkthrough in `specs/010-kmp-migration/baseline.md`. The Swift `FoundationModelsBridge` has
  no tests: `AppleLanguageModelTranslator` is tested against a fake bridge only. No tests at all for `:core:database` DAOs (`UserDataDao`'s restore transaction was checked on a device only, by making a
restore fail part-way and seeing the data unchanged), `:core:cloud` has only the Firebase error classifier test (the
sign-in providers, `FirebaseCloudAuth` and `FirestoreBackupStore` need Firebase and are exercised on a device), the Swift
`IdentityProviderBridge` has none, and in `:core:ui` only
  `GameUiMapper`, `PlatformPickerMapper`, `GenreMapper` and `HtmlUtils` are covered — the other mappers are not. In `:core:domain` the `radar/`,
  `release/`, `usecase/discover/` and `usecase/notification/` packages are covered, plus three of the twelve list use cases and
  `SetGameStatusUseCase`; in `usecase/search/` only `BrowseGenreUseCase`, `GetBrowseGenresUseCase` and the shared facet
  function are covered, so the other search, settings and translation use cases and the other list and detail ones are not. `:core:ai` has no test source set at all:
  `GeminiNanoClient` wraps `Generation.getClient()`, a static factory that would need static mocking to
  reach, and the logic actually worth testing (mapping ML Kit's types) is covered where it lands, in
  `:core:data`'s `GameDescriptionTranslatorImplTest`. No Compose UI tests — `ui-test-junit4` is
  wired into `:androidApp` but only the template `ExampleInstrumentedTest` exists. `androidApp/src/test/ExampleUnitTest.kt`
  is also an untouched template.
