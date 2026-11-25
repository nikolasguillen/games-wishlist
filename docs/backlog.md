# Backlog

Unrefined points: bugs, ideas, chores and improvements that are not scheduled. This is the inbox before
`docs/tech-debt.md` (deviations from `CLAUDE.md`) and `docs/roadmap.md` (features with an agreed shape).

**For AI agents:** these are notes, not tasks. Do not start on an item unless the user asked for it.

**When an item is done or dropped, delete it.** No "fixed in" note; `git log` is the history.

## Bugs

### Release notification card hidden for games saved only in a non-default list
- **Added:** 2026-11-03
- **Where:** `feature/game-detail/.../mapper/GameDetailUiMapper.kt:188` (`Game.isSaved`, feeds `isNotificationAvailable`), shown in `components/GameDetailSuccessContent.kt:165`
- **Platform:** all
- **Steps:** save a game to a list that is not the default wishlist, with no status or priority, then open its detail
- **Expected / Actual:** expected: the notification card appears for a game saved in any list; actual: it appears only if the game is in the default wishlist or has a status or priority
- **Hypothesis:** the `Game` model carries no flag for non-default list membership, so the gate cannot see it (unverified; the mapper's KDoc says the same). The eligibility check in `SyncReleaseNotificationsUseCase` already covers every list

## Features

### Upcoming releases widget
- **Added:** 2026-11-03
- **Why:** see the next releases from the home screen without opening the app
- **Scope:** an Android widget listing the next upcoming saved games, fed by the Radar release data; iOS is out of scope for now; no widget code exists yet
- **Where:** new Android code; data from the `:core:domain` radar use cases
- **Notes:** a new module or dependency edge must be called out first

### How Long To Beat data on game detail
- **Added:** 2026-11-03
- **Why:** show how long a game takes to finish, next to the rest of the detail info
- **Scope:** a time-to-beat figure on game detail, from IGDB's own time-to-beat data; no second data source
- **Where:** `:core:network` (`IgdbApiService`), `:core:data` (`GameMapper`), `feature/game-detail`
- **Notes:** IGDB's endpoint and field names are not checked against the current API docs

### Taste statistics in Settings (most liked genres, developers)
- **Added:** 2026-11-03
- **Why:** let the user see what the app infers about their taste
- **Scope:** a read-only stats view in Settings listing top genres and developers; "liked" still needs a definition
- **Where:** `feature/settings`; builds on `TasteProfile` and `TasteProfileBuilder` in `:core:domain`
- **Notes:** `TasteProfile` is keyed by IDs, so names must be resolved in the UI layer. Developer counts are split across sub-studios (see the multi-studio entry in `docs/tech-debt.md`). `docs/roadmap.md` says a Settings row needs a backend first; a read-only view over `TasteProfile` may qualify

### Per-list default game state: one list per game, or status tied to the list
- **Added:** 2026-11-03
- **Why:** each list should be able to define a "default state" that a game gets when added to it
- **Scope:** a design decision first, no code yet. Option A: a game can be in only one list. Option B: a game's status belongs to the list membership, not the game. Pros and cons are still to be discussed
- **Where:** `core/database` (`GameListCrossRef`, `DefaultWishlistEntity`, `games.status`), `ToggleWishlistUseCase`, `ListSelectorSheet`, `feature/lists`
- **Notes:** today `status` and `priority` live on the game itself, so a game in two lists shares them. Status is also read by the wishlist sections, by `TasteProfileBuilder` weights and by the "saved" query in `GameDao`. The cloud backup stores lists, so a schema change touches backup and restore

### Sign-in step in the welcome flow (first launch only, flow no longer skippable there)
- **Added:** 2026-11-07
- **Why:** let a new user sign in during first launch, so the cloud backup is available from the start instead of having to be found later in Settings → Account & backup
- **Scope:**
  - A new last page in the welcome flow (after `Platforms` and `Reminders`) with the existing sign-in providers.
  - On first launch the flow can no longer be skipped: the "Skip" button goes away on every page, which changes today's behaviour (`OnboardingScreen.kt:165` shows it on every page, citing FR-004, "a way out from anywhere").
  - When the flow is replayed from Settings ("Show welcome tour"), the sign-in page is left out and Skip stays available.
- **Where:** `feature/onboarding` (`OnboardingPage` is the closed set of pages, `buildOnboardingPages` in `mapper/OnboardingPageUiMapper.kt` decides which pages a launch shows, `OnboardingViewModel` handles `SkipClicked`, `OnboardingScreen.kt`); `core/navigation/Routes.kt` (`OnboardingRoute`); `shared/.../QuestLogNavDisplay.kt` (the `OnboardingRoute` entry and the Settings `onShowWelcomeTourClick`)
- **Notes:**
  - *Replay is not detectable today:* `OnboardingRoute` is a `data object`, so first launch and replay open the same route. The only difference is in `QuestLogNavDisplay.kt`'s `onFinish`, which checks `backStack.size == 1`. The page list and the Skip button both depend on it, so the feature needs an explicit signal, e.g. a route parameter (`OnboardingRoute` would stop being a `data object`, which affects `RoutesSerializationTest` and `GameNavSavedStateConfiguration`) or a ViewModel argument.
  - *Reuse:* `SignInUseCase`, `GetSignInProviderUseCase` and `ObserveAccountUseCase` are already in `:core:domain`, so `feature/onboarding` needs no new dependency edge. `ProviderSignInButton` lives in `feature/settings`, which onboarding must not depend on, so it would have to move to `:core:ui`. `AccountBackupViewModel` is the reference for sign-in errors and in-progress states.
  - *Not skippable means a blocking sign-in:* the last page then has to be completed by signing in, so a failed or cancelled sign-in, being offline, or a platform whose provider is unavailable must not trap the user. Decide what the exit looks like (e.g. a retry with an explanation) before building. Also decide what happens when the account already has cloud data (restore prompt?).
  - *Platforms:* the providers differ per platform (Google on Android and desktop, Apple on iOS), and the Apple half has never run on a device (see `docs/tech-debt.md`).
  - *Already signed in:* the owner says a signed-in user should never reach the first-launch flow, so no special case is planned.
  - *Spec:* dropping Skip reverses a deliberate requirement (FR-004), so this needs its own spec.

### Minimum score slider to filter search results
- **Added:** 2026-11-09
- **Why:** hide low-rated games when searching, without having to sort by rating and scroll to find where the good ones end
- **Scope:**
  - A single-thumb slider that sets a minimum score, placed inside the existing filter bottom sheet, so it follows the sheet's Apply flow and updates its match count.
  - The score is the one the cards already show (`Game.getDisplayRating()` in `core/ui/.../mapper/GameUiMapper.kt`: the Metacritic score when present, otherwise the rounded IGDB rating, otherwise 0).
  - Games with no rating (display rating 0) are hidden whenever the minimum is above 0.
  - Applies to game results only; developer and character results have no score and are untouched.
  - Does not add a data source and does not change the sort order.
- **Where:** `feature/search`: `SearchViewModel.kt` (`filterGames`, `calculateMatchCount`, `applyBottomSheetFilters`), `components/SearchFilterBottomSheet.kt`, and the `FilterBottomSheetState` and `GameFilterUiModel` models. Search filtering is client-side over `contentState.allGames`, so `core:network`, `core:data` and `core:database` should not need changes (to be confirmed).
- **Notes:**
  - `GameFilterUiModel` only models id-based multi-select chips (platform, genre, game type) with a `selected` flag, so a range value does not fit it. The slider needs its own field in `FilterBottomSheetState` and the filter state, not a new `GameFilterUiModel` subtype.
  - The wide-window search layout (`WideSearchLayout.kt`, `WideSearchPanel.kt`) may need the same control.
  - The slider needs strings in `strings.xml`, and the value formatting belongs in the ViewModel or a mapper, not in the composable.

### Continuous automatic backup to Firebase on data changes
- **Added:** 2026-11-25
- **Why:** keep data synced to the cloud without requiring manual backup from Settings, reducing data loss risk and improving reliability
- **Scope:**
  - Automatically trigger `BackUpUseCase` when Game, GameList or their relationships change in Room (insert/update/delete)
  - Debounce rapid-fire changes (e.g. bulk imports) into a single backup with a configurable window (needs decision: 5s? 30s?)
  - Only active when signed in; silently skip if offline (retry on next change)
  - Manual backup from Settings still works anytime
  - Log backups to Settings: show last sync time and sync status indicator (optional UI)
- **Where:** `:core:data` (new `AutoBackupService` or extend `BackupRepositoryImpl`), `:core:domain` (new usecase or extend existing), `feature/settings` (observe sync status), `:shared` (DI wiring)
- **Notes:**
  - Room's `invalidationTracker` or per-DAO `Flow<Unit>` for change detection — needs design choice on granularity
  - `BackUpUseCase` already exists and is used by manual backup; can be reused
  - iOS has no WorkManager, so the trigger must hook into `ReleaseRefreshRunner` or a similar shared lifecycle
  - This feature depends on the "Pro feature unlock" being implemented first (gated behind pro tier initially)
  - Stale graph: cannot verify exact location or dependencies; confirm in source before starting

### Pro feature unlock system
- **Added:** 2026-11-25
- **Why:** gate continuous backup and future premium features behind a "pro" tier, controlled remotely for A/B testing and monetization
- **Scope:**
  - A new `ProFeaturesRepository` that fetches enabled features (flags) from a remote source
  - Per-feature flags (e.g. `continuousBackup`, `advancedStats`, `higherResolutionImages`) with local caching and TTL
  - Graceful fallback: if remote fetch fails or user is offline, features default to disabled (safe default)
  - Settings screen shows "Free" / "Pro" badge; premium features show a lock icon if not unlocked
  - Code gates: `if (proFeaturesRepository.isEnabled("continuousBackup")) { enableAutoBackup() }`
  - Sync strategy not decided: at sign-in only, or periodic polling (1-3h), or both
- **Where:** new module or `:core:cloud` (extend existing), `:core:domain/repository/` (interface), `feature/settings` (UI), `:shared` (DI)
- **Notes:**
  - **Source of truth is not decided:** Firebase custom claim, Firestore user doc, custom REST endpoint, or in-app purchase receipt? Pick one before starting.
  - Consider: local cache TTL (how long before re-fetching), encryption at rest, rate limiting
  - Both iOS and Android must respect the same tier (shared feature list)
  - Relationship with in-app purchase (if any) is undefined — coordinate with the owner first
  - Open questions: should a user gain pro mid-session (refresh needed?), or only on next app launch?

## Tech debt

## Improvements

### Responsive layouts from the Claude Design mockups (desktop and tablets)
- **Added:** 2026-11-03
- **Where:** `feature/search/SearchScreen.kt` (expanded search first), then the other screens; `desktopApp`; the two-pane scene in `shared/.../SearchDetailScene.kt`
- **Platform:** large windows: desktop and tablets
- **Now → Better:** the expanded search layout is broken on large screens, and the desktop app mirrors the mobile layout; desired: layouts from the mockups, chosen by the space a screen is given, not by device type
- **Why:** one set of layouts serves desktop and tablets
- **Notes:** the broken expanded search is the first screen to fix. `specs/020-desktop-app/spec.md:18` says the goal was parity, not a redesign, so this needs its own spec. The mockups live in the owner's Claude chat, not the repo; where to keep them is to be decided. `specs/017-search-landscape-layout` and `specs/018-two-pane-search-detail` already cover Search on wide windows

### Haptic feedback on the like button in game detail
- **Added:** 2026-11-03
- **Where:** `feature/game-detail` (the favourite action fed by `GameDetailSuccessContent.kt:88`); the existing haptic is in `core/ui/.../gamecard/SaveToWishlistButton.kt`
- **Now → Better:** cards give `HapticFeedbackType.Confirm` on tap; the detail screen's toggle has no haptic call
- **Why:** consistent tactile confirmation

### Higher-resolution hero images on desktop
- **Added:** 2026-11-03
- **Where:** `core/data/.../mapper/GameMapper.kt` (`toIgdbImageUrl`, default `t_720p`), shown by `GameDetailHeroHeader` and `ImageGalleryPager`
- **Platform:** Desktop
- **Now → Better:** artwork and screenshots are requested at 720p; larger desktop windows likely look soft (unverified)
- **Why:** sharper hero on big windows without wasting bandwidth on phones

### Split wishlist games into released and upcoming
- **Added:** 2026-11-03
- **Where:** `feature/wishlist/.../mapper/WishlistUiMapper.kt` (`toWishlistSectionUiModel`), `StatusSectionHeader`
- **Now → Better:** a list is grouped by status only; desired: separate released from not-yet-released games
- **Why:** see at a glance what can be played now
- **Notes:** the design has open catches that are still to be discussed; how it fits with the status grouping is undecided

### Anchor the profile button at the bottom of the navigation rail on desktop and tablets
- **Added:** 2026-11-04
- **Where:** `shared/.../QuestLogNavigationSuite.kt` (the rail); `core/ui/.../component/MainScreenHeader.kt` (draws `ProfileIconButton` in the header's trailing slot); `shared/.../QuestLogNavDisplay.kt` (passes `onProfileClick` to Search, Radar and Lists)
- **Platform:** Desktop and tablets
- **Now → Better:** the profile button, which opens Settings, sits in the header of every top-level screen; desired: where the rail is shown on a large window it is anchored at the bottom of the rail and no longer appears in the header at all
- **Why:** a fixed position is visually easier to reach
- **Notes:** `MainScreenHeaderDefaults.Height` and the header's profile slot exist so top-level screens line up, so removing the button from the header on a wide window changes that slot too. Undecided: a phone in landscape also gets the rail, but its header is already crowded, so whether it follows is to be decided. Unverified: the rail comes from `NavigationSuiteScaffold`, whose items may not offer a bottom-anchored slot, so this could need a custom rail layout. Related to "Responsive layouts from the Claude Design mockups (desktop and tablets)"

### Show more cards per Discover row on wide windows (10 to 12 instead of 6)
- **Added:** 2026-11-04
- **Where:** `feature/search/.../mapper/DiscoverMapper.kt` (`DISCOVER_SHELF_ROW_SIZE = 6`, applied by `toDiscoverContentState` through `take` and `hasMore`); `DiscoverMapperTest.kt` asserts the value; the wide rows are `WideDiscoverFeed.kt` (spec `specs/021-discover-wide-layout`)
- **Platform:** Desktop and tablets (windows of at least 840dp)
- **Now → Better:** every Discover row is capped at 6 games, so on a wide window the row ends well before the edge; desired: a wide window shows more, around 10 to 12
- **Why:** the width is there to be used
- **Notes:** the cap is applied in the mapper, which both layouts share and which only sees the games, not the window, so a larger wide-only row means either passing the width class to the mapper or keeping more games in the state and trimming them in the UI; the compact feed must stay at 6. `specs/021-discover-wide-layout/spec.md` deliberately keeps rows at 6 (layout only, no state change), so this needs its own spec. "See all" and its grid would need to keep starting from the row's games. Unverified: how many games each lane actually holds, since the feed fetches the whole lane but its size was not checked

### Refetch a cached game detail when IGDB has newer data
- **Added:** 2026-11-05
- **Where:** `core/data/.../repository/GameRepositoryImpl.kt:628` (`refreshGameDetail`, the `detailsFetchedAt != null` branch), `GameEntity.detailsFetchedAt`
- **Platform:** all (seen on one device, expected everywhere: the code is shared)
- **Now → Better:** once a game's detail has been fetched, `refreshGameDetail` never calls the network for it again, so a game seen earlier keeps its old cover, artworks and screenshots. Discover has a 6 h TTL (`DISCOVER_LANE_CACHE_TTL`), so it showed the new image of The Elder Scrolls 6 while game detail showed the old one. Desired: when a cached game is opened, compare IGDB's `updated_at` with the saved one; if IGDB's is newer, clear the cached detail entry so that the next time the user opens the game it is fetched again.
- **Why:** the two screens disagree about the same game, and a cached detail never heals.
- **Notes:**
  - *Check:* a one-field query (`fields updated_at; where id = X;`), not a hash. IGDB's field name is not checked against the current API docs.
  - *What's missing:* `updated_at` is neither requested nor stored today. Storing it needs a new column on `GameEntity` (Room migration) and probably a field in the backup mapper, since backup stores `detailsFetchedAt`.
  - *How to clear:* resetting `detailsFetchedAt` to null is the likely way, since `refreshGameDetail` already treats a null as "catalogue result, fetch again". The check runs on open and the refetch on the next open, so the stale detail shows once more first.
  - *Open question:* whether the check runs on every open or at most once per some interval.
